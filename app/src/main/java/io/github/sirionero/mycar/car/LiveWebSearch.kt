package io.github.sirionero.mycar.car

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Lightweight, zero-dependency live headline fetcher using Google News RSS.
 * Used when Gemini's built-in `google_search` grounding hits quota (HTTP 429) on free-tier keys.
 */
object LiveWebSearch {

    data class Snippet(
        val title: String,
        val text: String,
    )

    private const val MAX_SNIPPETS = 6
    private const val MAX_SNIPPET_LEN = 260
    private const val DEFAULT_TIMEOUT_MS = 6_000L

    private val ITEM_REGEX = Regex(
        """<item>(.*?)</item>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val TITLE_REGEX = Regex(
        """<title>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val PUB_DATE_REGEX = Regex(
        """<pubDate>(.*?)</pubDate>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val SOURCE_REGEX = Regex(
        """<source[^>]*>(.*?)</source>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val CDATA_REGEX = Regex("""<!\[CDATA\[(.*?)]]>""", RegexOption.DOT_MATCHES_ALL)
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(4L, TimeUnit.SECONDS)
        .readTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    suspend fun search(
        query: String,
        isVi: Boolean = true,
        maxTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): List<Snippet> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()
        val withRecency = if (cleanQuery.contains("when:")) cleanQuery else "$cleanQuery when:7d"
        val encoded = URLEncoder.encode(withRecency, StandardCharsets.UTF_8.name())
        val localeParams = if (isVi) "hl=vi&gl=VN&ceid=VN:vi" else "hl=en-US&gl=US&ceid=US:en"
        val url = "https://news.google.com/rss/search?q=$encoded&$localeParams"
        val cappedMs = maxTimeoutMs.coerceIn(1_000L, 8_000L)
        val client = if (cappedMs != DEFAULT_TIMEOUT_MS) {
            baseClient.newBuilder()
                .connectTimeout(cappedMs.coerceAtMost(4_000L), TimeUnit.MILLISECONDS)
                .readTimeout(cappedMs, TimeUnit.MILLISECONDS)
                .callTimeout(cappedMs, TimeUnit.MILLISECONDS)
                .build()
        } else {
            baseClient
        }
        return withTimeoutOrNull(cappedMs + 100L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        parseGoogleNewsRss(resp.body.string())
                    }
                }.getOrDefault(emptyList())
            }
        }.orEmpty()
    }

    /** Pure-JVM XML parser for Google News RSS search feeds. */
    internal fun parseGoogleNewsRss(xml: String): List<Snippet> =
        ITEM_REGEX.findAll(xml)
            .mapNotNull { match ->
                val block = match.groupValues[1]
                val rawTitle = TITLE_REGEX.find(block)?.groupValues?.get(1).orEmpty()
                val title = cleanXmlText(rawTitle).take(MAX_SNIPPET_LEN)
                if (title.isBlank()) return@mapNotNull null
                val pubDate = cleanXmlText(PUB_DATE_REGEX.find(block)?.groupValues?.get(1).orEmpty())
                val source = cleanXmlText(SOURCE_REGEX.find(block)?.groupValues?.get(1).orEmpty())
                val shortDate = pubDate.substringBefore(" GMT").substringAfter(", ").take(17).trim()
                val meta = listOf(source, shortDate).filter { it.isNotBlank() }.joinToString(" · ")
                Snippet(title = title, text = meta)
            }
            .take(MAX_SNIPPETS)
            .toList()

    internal fun formatForPrompt(snippets: List<Snippet>): String = buildString {
        snippets.forEachIndexed { idx, s ->
            append("${idx + 1}. ${s.title}")
            if (s.text.isNotBlank()) append(" (${s.text})")
            appendLine()
        }
    }.trimEnd()

    /** Direct spoken fallback when even Gemini's regular chat quota returns HTTP 429. */
    internal fun formatDirectReply(snippets: List<Snippet>): String =
        snippets.take(2).joinToString(". ") { s ->
            if (s.text.isNotBlank()) "${s.title} (${s.text})" else s.title
        }.trim()

    internal fun cleanXmlText(raw: String): String {
        val unwrapped = CDATA_REGEX.replace(raw) { it.groupValues[1] }
        return unwrapped
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }
}
