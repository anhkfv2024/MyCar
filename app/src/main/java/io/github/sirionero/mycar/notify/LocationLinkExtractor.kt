package io.github.sirionero.mycar.notify

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** A map URL, `geo:` URI, or GPS coordinate pair extracted from a notification message. */
data class ExtractedLocation(
    val rawMatch: String,
    val summary: String,
    val isWebUrl: Boolean,
    val latLng: Pair<Double, Double>? = null,
    val query: String? = null,
)

/**
 * Pure-JVM extractor for location links and GPS coordinates sent via Zalo, Messenger, Telegram,
 * SMS, etc. Zero Android dependencies so JVM unit tests exercise it directly.
 */
object LocationLinkExtractor {

    private val MAP_URL_PATTERNS = listOf(
        Regex("""https?://(?:maps\.app\.goo\.gl|goo\.gl/maps)/[A-Za-z0-9_-]+(?:\?[^\s<>"]*)?""", RegexOption.IGNORE_CASE),
        Regex("""https?://(?:(?:www|m)\.)?google\.(?:com|com\.vn|[a-z]{2,3})/maps[^\s<>"]*""", RegexOption.IGNORE_CASE),
        Regex("""https?://maps\.google\.(?:com|com\.vn|[a-z]{2,3})/[^\s<>"]*""", RegexOption.IGNORE_CASE),
        Regex("""https?://maps\.apple\.com/\?[^\s<>"]+""", RegexOption.IGNORE_CASE),
        Regex("""https?://(?:www\.)?waze\.com/ul[^\s<>"]*""", RegexOption.IGNORE_CASE),
        Regex("""https?://wego\.here\.com/[^\s<>"]*""", RegexOption.IGNORE_CASE),
        Regex("""https?://(?:www\.)?openstreetmap\.org/[^\s<>"]*""", RegexOption.IGNORE_CASE),
        Regex("""https?://[^\s<>"]*vietmap\.(?:vn|live)[^\s<>"]*""", RegexOption.IGNORE_CASE),
        Regex("""https?://location\.zalo\.me/[^\s<>"]*""", RegexOption.IGNORE_CASE),
    )

    private val GEO_URI_REGEX = Regex(
        """geo:(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)(?:\?[^\s<>"]*)?""",
        RegexOption.IGNORE_CASE,
    )

    // Require >= 4 decimal places to avoid matching prices, ratios, or plain decimals.
    private val RAW_GPS_REGEX = Regex(
        """(?<![\d.])(-?\d{1,2}\.\d{4,8})\s*,\s*(-?\d{1,3}\.\d{4,8})(?![\d.])""",
    )

    private val EXACT_PIN_3D_4D = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val QUERY_COORD = Regex("""[?&](?:q|query|ll|daddr|destination)=(-?\d{1,2}\.\d+)\s*(?:,|%2C)\s*(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val AT_COORD = Regex("""@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)""")
    private val OSM_HASH_COORD = Regex("""#map=\d+/(-?\d{1,2}\.\d+)/(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val QUERY_TEXT = Regex("""[?&](?:q|query|daddr|destination)=([^&#]+)""", RegexOption.IGNORE_CASE)
    private val PATH_PLACE = Regex("""/maps/(?:place|search)/([^/?#]+)""", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCT = charArrayOf('.', ',', ';', ':', '!', '?', ')', '>', ']')

    fun extractFromTexts(texts: List<String>): ExtractedLocation? {
        for (text in texts) {
            if (text.isBlank()) continue
            extract(text)?.let { return it }
        }
        return null
    }

    fun extract(text: String): ExtractedLocation? {
        if (text.isBlank()) return null

        for (pattern in MAP_URL_PATTERNS) {
            val match = pattern.find(text) ?: continue
            val url = stripTrailingPunctuation(match.value)
            val coords = extractCoordsFromUrl(url)
            val query = if (coords == null) extractQueryFromUrl(url) else null
            val summary = formatSummary(coords, query, url)
            return ExtractedLocation(
                rawMatch = url,
                summary = summary,
                isWebUrl = true,
                latLng = coords,
                query = query,
            )
        }

        GEO_URI_REGEX.find(text)?.let { match ->
            val raw = stripTrailingPunctuation(match.value)
            val lat = match.groupValues[1].toDoubleOrNull()
            val lng = match.groupValues[2].toDoubleOrNull()
            val coords = validCoords(lat, lng)
            if (coords != null) {
                val query = extractQueryFromUrl(raw)
                return ExtractedLocation(
                    rawMatch = raw,
                    summary = formatSummary(coords, query, raw),
                    isWebUrl = false,
                    latLng = coords,
                    query = query,
                )
            }
        }

        RAW_GPS_REGEX.find(text)?.let { match ->
            val lat = match.groupValues[1].toDoubleOrNull()
            val lng = match.groupValues[2].toDoubleOrNull()
            val coords = validCoords(lat, lng)
            if (coords != null) {
                val label = String.format(Locale.US, "%.5f, %.5f", coords.first, coords.second)
                return ExtractedLocation(
                    rawMatch = match.value.trim(),
                    summary = label,
                    isWebUrl = false,
                    latLng = coords,
                )
            }
        }

        return null
    }

    /** Checks whether [url] already belongs to a Google Maps host. */
    fun isGoogleMapsHost(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
        return host == "maps.app.goo.gl" ||
            host == "goo.gl" ||
            host.startsWith("maps.google.") ||
            ((host.startsWith("google.") || host.startsWith("www.google.") || host.startsWith("m.google.")) &&
                url.contains("/maps", ignoreCase = true))
    }

    /**
     * Blocking helper (call on `Dispatchers.IO`) that follows short URL redirects (e.g.
     * `maps.app.goo.gl`) up to 4 hops to recover embedded coordinates or place name.
     */
    fun resolveRedirectIfNeeded(loc: ExtractedLocation, timeoutMs: Int = 3_500): ExtractedLocation {
        if (!loc.isWebUrl || loc.latLng != null || !loc.query.isNullOrBlank()) return loc
        var currentUrl = loc.rawMatch
        repeat(4) {
            val locationHeader = fetchRedirectLocation(currentUrl, timeoutMs) ?: return loc
            val nextUrl = runCatching { URI(currentUrl).resolve(locationHeader).toString() }.getOrDefault(locationHeader)
            val parsed = extract(nextUrl)
            if (parsed != null && (parsed.latLng != null || !parsed.query.isNullOrBlank())) {
                return parsed
            }
            val directCoords = extractCoordsFromUrl(nextUrl)
            val directQuery = if (directCoords == null) extractQueryFromUrl(nextUrl) else null
            if (directCoords != null || !directQuery.isNullOrBlank()) {
                return ExtractedLocation(
                    rawMatch = nextUrl,
                    summary = formatSummary(directCoords, directQuery, nextUrl),
                    isWebUrl = true,
                    latLng = directCoords,
                    query = directQuery,
                )
            }
            if (nextUrl == currentUrl) return loc
            currentUrl = nextUrl
        }
        return loc
    }

    fun toGoogleMapsUri(loc: ExtractedLocation): String = when {
        loc.latLng != null -> "google.navigation:q=${loc.latLng.first},${loc.latLng.second}"
        loc.isWebUrl -> loc.rawMatch
        !loc.query.isNullOrBlank() -> "google.navigation:q=" + URLEncoder.encode(loc.query, "UTF-8")
        else -> loc.rawMatch
    }

    fun toTemplateDestination(loc: ExtractedLocation): String = when {
        loc.latLng != null -> "${loc.latLng.first},${loc.latLng.second}"
        !loc.query.isNullOrBlank() -> loc.query
        else -> loc.rawMatch
    }

    private fun extractCoordsFromUrl(url: String): Pair<Double, Double>? {
        EXACT_PIN_3D_4D.find(url)?.let { m ->
            validCoords(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it }
        }
        QUERY_COORD.find(url)?.let { m ->
            validCoords(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it }
        }
        AT_COORD.find(url)?.let { m ->
            validCoords(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it }
        }
        OSM_HASH_COORD.find(url)?.let { m ->
            validCoords(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it }
        }
        return null
    }

    private fun extractQueryFromUrl(url: String): String? {
        QUERY_TEXT.find(url)?.let { m ->
            val decoded = decodeSafe(m.groupValues[1])
            if (decoded.isNotBlank() && !decoded.equals("0,0", ignoreCase = true)) {
                return decoded.replace(Regex("""^\d+\.?\d*,\d+\.?\d*\((.+)\)$"""), "$1").trim()
            }
        }
        PATH_PLACE.find(url)?.let { m ->
            val decoded = decodeSafe(m.groupValues[1])
            if (decoded.isNotBlank()) return decoded.trim()
        }
        return null
    }

    private fun decodeSafe(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value.replace('+', ' '))

    private fun validCoords(lat: Double?, lng: Double?): Pair<Double, Double>? {
        if (lat == null || lng == null) return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }

    private fun formatSummary(coords: Pair<Double, Double>?, query: String?, fallbackUrl: String): String = when {
        !query.isNullOrBlank() -> query
        coords != null -> String.format(Locale.US, "%.5f, %.5f", coords.first, coords.second)
        else -> runCatching { URI(fallbackUrl).host.orEmpty() }.getOrDefault("").ifBlank { fallbackUrl }
    }

    private fun stripTrailingPunctuation(raw: String): String {
        var s = raw
        while (s.isNotEmpty() && s.last() in TRAILING_PUNCT) {
            s = s.dropLast(1)
        }
        return s
    }

    private fun fetchRedirectLocation(url: String, timeoutMs: Int): String? {
        for (method in listOf("HEAD", "GET")) {
            val conn = runCatching { URL(url).openConnection() as? HttpURLConnection }.getOrNull() ?: return null
            try {
                conn.requestMethod = method
                conn.instanceFollowRedirects = false
                conn.connectTimeout = timeoutMs
                conn.readTimeout = timeoutMs
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")?.trim()
                    if (!loc.isNullOrEmpty()) return loc
                }
                if (method == "HEAD" && code == 405) continue
                return null
            } catch (_: Exception) {
                if (method == "GET") return null
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        return null
    }
}
