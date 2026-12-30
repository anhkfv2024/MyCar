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
 * Lightweight, zero-dependency web search snippet fetcher used when Gemini's built-in
 * `google_search` grounding hits quota (HTTP 429) on free-tier API keys.
 */
object LiveWebSearch {

    data class Snippet(
        val title: String,
        val text: String,
    )

    private const val MAX_SNIPPETS = 6
    private const val MAX_SNIPPET_LEN = 260
    private const val DEFAULT_TIMEOUT_MS = 5_000L

    private val RESULT_LINK_REGEX = Regex(
        """<a[^>]*class=["'][^"']*result__a[^"']*["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val RESULT_SNIPPET_REGEX = Regex(
        """<(?:a|div|span)[^>]*class=["'][^"']*result__snippet[^"']*["'][^>]*>(.*?)</(?:a|div|span)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(4L, TimeUnit.SECONDS)
        .readTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    suspend fun search(
        query: String,
        maxTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): List<Snippet> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()
        val cappedMs = maxTimeoutMs.coerceIn(1_000L, 8_000L)
        val encoded = URLEncoder.encode(cleanQuery, StandardCharsets.UTF_8.name())
        val url = "https://html.duckduckgo.com/html/?q=$encoded&kl=vn-vi"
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
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36")
                        .header("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        parseDuckDuckGoHtml(resp.body.string())
                    }
                }.getOrDefault(emptyList())
            }
        }.orEmpty()
    }

    /** Pure-JVM HTML parser for DuckDuckGo HTML search result pages. */
    internal fun parseDuckDuckGoHtml(html: String): List<Snippet> {
        val titles = RESULT_LINK_REGEX.findAll(html)
            .map { cleanHtmlText(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
        val snippets = RESULT_SNIPPET_REGEX.findAll(html)
            .map { cleanHtmlText(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
        val count = maxOf(titles.size, snippets.size).coerceAtMost(MAX_SNIPPETS)
        if (count == 0) return emptyList()
        return (0 until count).mapNotNull { i ->
            val t = titles.getOrNull(i).orEmpty()
            val s = snippets.getOrNull(i).orEmpty().take(MAX_SNIPPET_LEN)
            if (t.isBlank() && s.isBlank()) null else Snippet(title = t, text = s)
        }
    }

    internal fun formatForPrompt(snippets: List<Snippet>): String = buildString {
        snippets.forEachIndexed { idx, s ->
            append("${idx + 1}. ")
            if (s.title.isNotBlank()) append("${s.title}: ")
            appendLine(s.text)
        }
    }.trimEnd()

    internal fun cleanHtmlText(raw: String): String = raw
        .replace(HTML_TAG_REGEX, " ")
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
