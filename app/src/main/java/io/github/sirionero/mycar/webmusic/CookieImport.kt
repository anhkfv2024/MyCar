package io.github.sirionero.mycar.webmusic

/** One parsed cookie ready for `CookieManager.setCookie(url, header)`. */
internal data class ImportedCookie(
    val url: String,
    val header: String,
    val name: String,
    val domain: String,
)

/**
 * Pure parser for cookies pasted from an external browser, supporting:
 * 1. Netscape `cookies.txt` format (tab-separated, including `#HttpOnly_` lines).
 * 2. JSON array format (as exported by Cookie-Editor / EditThisCookie).
 * 3. Raw `Cookie:` header string (e.g. `SID=...; HSID=...`).
 *
 * Pure Kotlin (no Android classes) so it can be unit-tested on the JVM.
 */
internal object CookieImport {

    /**
     * Parses [raw] cookies for [domains] (e.g. `listOf("youtube.com", "google.com")`).
     * [defaultHost] is used when a raw `Cookie:` header has no domain information and [domains] is empty.
     */
    fun parse(raw: String, domains: List<String>, defaultHost: String): List<ImportedCookie> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        val allowed = domains.map { it.lowercase().removePrefix(".") }.filter { it.isNotEmpty() }

        return when {
            text.startsWith("[") -> parseJson(text, allowed)
            looksLikeNetscape(text) -> parseNetscape(text, allowed)
            else -> parseHeader(text, allowed, defaultHost)
        }
    }

    private fun looksLikeNetscape(text: String): Boolean =
        text.lineSequence().any { line ->
            val clean = line.trim()
            clean.isNotEmpty() && !clean.startsWith("# ") && clean.count { it == '\t' } >= 6
        }

    private fun parseNetscape(text: String, allowed: List<String>): List<ImportedCookie> {
        val out = mutableListOf<ImportedCookie>()
        for (rawLine in text.lineSequence()) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue
            var httpOnly = false
            if (line.startsWith("#HttpOnly_", ignoreCase = true)) {
                httpOnly = true
                line = line.substring("#HttpOnly_".length)
            } else if (line.startsWith("#")) {
                continue
            }
            val parts = line.split('\t')
            if (parts.size < 7) continue
            val domain = parts[0].trim().lowercase()
            val path = parts[2].trim().ifEmpty { "/" }
            val secure = parts[3].trim().equals("TRUE", ignoreCase = true)
            val expires = parts[4].trim().toLongOrNull() ?: 0L
            val name = parts[5].trim()
            val value = parts[6]
            if (name.isEmpty() || !domainAllowed(domain, allowed)) continue
            out += buildCookie(domain, name, value, path, secure, httpOnly, expires)
        }
        return out
    }

    private fun parseJson(text: String, allowed: List<String>): List<ImportedCookie> {
        val out = mutableListOf<ImportedCookie>()
        for (obj in splitJsonObjects(text)) {
            val fields = parseFlatJsonObject(obj)
            val name = fields["name"]?.trim().orEmpty()
            val value = fields["value"] ?: continue
            val domain = fields["domain"]?.trim()?.lowercase().orEmpty()
            if (name.isEmpty() || domain.isEmpty() || !domainAllowed(domain, allowed)) continue
            val path = fields["path"]?.trim()?.ifEmpty { "/" } ?: "/"
            val secure = fields["secure"].equals("true", ignoreCase = true)
            val httpOnly = fields["httpOnly"].equals("true", ignoreCase = true)
            val expires = fields["expirationDate"]?.toDoubleOrNull()?.toLong() ?: 0L
            out += buildCookie(domain, name, value, path, secure, httpOnly, expires)
        }
        return out
    }

    private fun parseHeader(text: String, allowed: List<String>, defaultHost: String): List<ImportedCookie> {
        val cleaned = text
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
            .let { if (it.startsWith("cookie:", ignoreCase = true)) it.substring(7).trim() else it }
        val pairs = cleaned.split(';').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val name = part.substring(0, idx).trim()
            val value = part.substring(idx + 1).trim()
            if (name.isEmpty() || name.equals("path", true) || name.equals("domain", true) || name.equals("expires", true) || name.equals("max-age", true)) {
                return@mapNotNull null
            }
            name to value
        }
        if (pairs.isEmpty()) return emptyList()
        val targets = if (allowed.isNotEmpty()) allowed else listOf(defaultHost.lowercase().removePrefix("."))
        val out = mutableListOf<ImportedCookie>()
        for (domain in targets) {
            if (domain.isEmpty()) continue
            for ((name, value) in pairs) {
                out += buildCookie(".$domain", name, value, path = "/", secure = true, httpOnly = false, expires = 0L)
            }
        }
        return out
    }

    private fun buildCookie(
        rawDomain: String,
        name: String,
        value: String,
        path: String,
        secure: Boolean,
        httpOnly: Boolean,
        expires: Long,
    ): ImportedCookie {
        val hasLeadingDot = rawDomain.startsWith(".")
        val host = rawDomain.removePrefix(".")
        val scheme = if (secure || name.startsWith("__Secure-") || name.startsWith("__Host-")) "https" else "https"
        val url = "$scheme://$host"
        val sb = StringBuilder()
        sb.append(name).append('=').append(value)
        sb.append("; Path=").append(path)
        // __Host- cookies must not include a Domain attribute per RFC 6265bis.
        if (!name.startsWith("__Host-") && (hasLeadingDot || host.isNotEmpty())) {
            sb.append("; Domain=").append(if (hasLeadingDot) rawDomain else host)
        }
        if (secure || name.startsWith("__Secure-") || name.startsWith("__Host-")) {
            sb.append("; Secure")
        }
        if (httpOnly) {
            sb.append("; HttpOnly")
        }
        if (expires > 0L) {
            sb.append("; Max-Age=").append((expires - (System.currentTimeMillis() / 1000L)).coerceAtLeast(1L))
        }
        return ImportedCookie(url = url, header = sb.toString(), name = name, domain = host)
    }

    private fun domainAllowed(rawDomain: String, allowed: List<String>): Boolean {
        if (allowed.isEmpty()) return rawDomain.removePrefix(".").isNotEmpty()
        val host = rawDomain.removePrefix(".")
        return allowed.any { host == it || host.endsWith(".$it") }
    }

    /** Splits a top-level JSON array string into its `{...}` object substrings. */
    private fun splitJsonObjects(json: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var inString = false
        var escape = false
        var start = -1
        for (i in json.indices) {
            val c = json[i]
            if (inString) {
                if (escape) {
                    escape = false
                } else if (c == '\\') {
                    escape = true
                } else if (c == '"') {
                    inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && start >= 0) {
                        result += json.substring(start, i + 1)
                        start = -1
                    }
                }
            }
        }
        return result
    }

    /** Extracts top-level scalar fields (`name`, `value`, `domain`, etc.) from a single JSON object. */
    private fun parseFlatJsonObject(obj: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var i = 1 // skip '{'
        val n = obj.length
        while (i < n) {
            while (i < n && (obj[i].isWhitespace() || obj[i] == ',')) i++
            if (i >= n || obj[i] == '}') break
            if (obj[i] != '"') break
            val (key, afterKey) = readJsonString(obj, i)
            i = afterKey
            while (i < n && obj[i].isWhitespace()) i++
            if (i >= n || obj[i] != ':') break
            i++
            while (i < n && obj[i].isWhitespace()) i++
            if (i >= n) break
            val (value, afterVal) = if (obj[i] == '"') {
                readJsonString(obj, i)
            } else {
                val start = i
                var depth = 0
                while (i < n && (depth > 0 || (obj[i] != ',' && obj[i] != '}'))) {
                    if (obj[i] == '{' || obj[i] == '[') depth++
                    else if (obj[i] == '}' || obj[i] == ']') depth--
                    i++
                }
                obj.substring(start, i).trim() to i
            }
            map[key] = value
            i = afterVal
        }
        return map
    }

    private fun readJsonString(s: String, startQuote: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startQuote + 1
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val next = s[i + 1]
                when (next) {
                    '"', '\\', '/' -> sb.append(next)
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (i + 5 < s.length) {
                            val code = s.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 4
                            }
                        }
                    }
                    else -> sb.append(next)
                }
                i += 2
            } else if (c == '"') {
                return sb.toString() to (i + 1)
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString() to i
    }
}
