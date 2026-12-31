package io.github.sirionero.mycar.car

import android.content.Context
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Lightweight, zero-dependency live web search helper.
 *
 * Privacy guarantee: only the plain search query string is sent to Tavily or Google News RSS.
 * Never sends GPS, notifications, messages, app lists, conversation history, or Gemini API keys.
 */
object LiveWebSearch {

    data class Snippet(
        val title: String,
        val text: String,
        val timestampMs: Long = 0L,
    )

    data class TavilyResult(
        val answer: String,
        val snippets: List<Snippet>,
    )

    private const val KEY_TAVILY_API_KEY = "tavily_api_key"
    private const val TAVILY_ENDPOINT = "https://api.tavily.com/search"
    private const val MAX_SNIPPETS = 6
    private const val MAX_SNIPPET_LEN = 320
    private const val DEFAULT_TIMEOUT_MS = 6_000L
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val _tavilyApiKey = MutableStateFlow("")
    val tavilyApiKey: StateFlow<String> = _tavilyApiKey.asStateFlow()

    val hasTavilyKey: Boolean get() = _tavilyApiKey.value.isNotBlank()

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

    fun init(context: Context) {
        _tavilyApiKey.value = AppSettings.getString(context.applicationContext, KEY_TAVILY_API_KEY, "").trim()
    }

    fun setTavilyApiKey(context: Context, key: String) {
        val clean = key.trim()
        _tavilyApiKey.value = clean
        AppSettings.putString(context.applicationContext, KEY_TAVILY_API_KEY, clean)
    }

    /**
     * Queries Tavily Search API with ONLY the plain query text (no GPS, notifications, or history).
     * Never logs the API key, query text, or response body.
     */
    suspend fun searchTavily(
        query: String,
        maxTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): TavilyResult? {
        val key = _tavilyApiKey.value
        val cleanQuery = query.trim()
        if (key.isBlank() || cleanQuery.isEmpty()) return null
        val cappedMs = maxTimeoutMs.coerceIn(1_500L, 10_000L)
        val client = clientFor(cappedMs)
        val bodyJson = buildTavilyRequestJson(cleanQuery)
        return withTimeoutOrNull(cappedMs + 100L) {
            withContext(Dispatchers.IO) {
                try {
                    val req = Request.Builder()
                        .url(TAVILY_ENDPOINT)
                        .header("Authorization", "Bearer $key")
                        .post(bodyJson.toRequestBody(JSON_MEDIA))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            MyCarLog.w("tavily: HTTP ${resp.code}")
                            return@withContext null
                        }
                        parseTavilyResponse(resp.body.string())
                    }
                } catch (e: Exception) {
                    MyCarLog.w("tavily: request failed (${e.javaClass.simpleName})")
                    null
                }
            }
        }
    }

    /** Fallback live headline fetcher using Google News RSS when no Tavily key is configured. */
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
        val client = clientFor(cappedMs)
        return withTimeoutOrNull(cappedMs + 100L) {
            withContext(Dispatchers.IO) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@withContext emptyList()
                        parseGoogleNewsRss(resp.body.string())
                    }
                } catch (e: Exception) {
                    MyCarLog.w("rss-search: request failed (${e.javaClass.simpleName})")
                    emptyList()
                }
            }
        }.orEmpty()
    }

    private fun clientFor(cappedMs: Long): OkHttpClient {
        val bound = GeminiBrain.bindInternetClient(baseClient)
        return if (cappedMs != DEFAULT_TIMEOUT_MS) {
            bound.newBuilder()
                .connectTimeout(cappedMs.coerceAtMost(4_000L), TimeUnit.MILLISECONDS)
                .readTimeout(cappedMs, TimeUnit.MILLISECONDS)
                .callTimeout(cappedMs, TimeUnit.MILLISECONDS)
                .build()
        } else {
            bound
        }
    }

    /** Pure-JVM JSON builder containing ONLY the query text and safe search flags. */
    internal fun buildTavilyRequestJson(query: String): String = buildString {
        append("{\"query\":")
        append(GeminiResponseParser.jsonQuote(query.trim()))
        append(",\"search_depth\":\"basic\",\"max_results\":5,\"include_answer\":true,\"days\":7}")
    }

    /** Pure-JVM JSON parser for Tavily `/search` responses. */
    internal fun parseTavilyResponse(rawJson: String): TavilyResult? {
        val answer = GeminiResponseParser.findJsonStringField(rawJson, "answer").orEmpty()
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        val snippets = mutableListOf<Snippet>()
        val resultsIdx = rawJson.indexOf("\"results\"")
        if (resultsIdx >= 0) {
            val arrStart = rawJson.indexOf('[', resultsIdx)
            val arrEnd = if (arrStart >= 0) findMatchingDelimiter(rawJson, arrStart, '[', ']') else null
            if (arrStart >= 0 && arrEnd != null) {
                var i = arrStart + 1
                while (i < arrEnd && snippets.size < MAX_SNIPPETS) {
                    while (i < arrEnd && rawJson[i].isWhitespace()) i++
                    if (i >= arrEnd || rawJson[i] != '{') {
                        i++
                        continue
                    }
                    val objEnd = findMatchingDelimiter(rawJson, i, '{', '}') ?: break
                    val obj = rawJson.substring(i, objEnd + 1)
                    val title = GeminiResponseParser.findJsonStringField(obj, "title").orEmpty()
                        .replace(WHITESPACE_REGEX, " ")
                        .trim()
                    val content = GeminiResponseParser.findJsonStringField(obj, "content").orEmpty()
                        .replace(WHITESPACE_REGEX, " ")
                        .trim()
                        .take(MAX_SNIPPET_LEN)
                    if (title.isNotBlank() || content.isNotBlank()) {
                        snippets.add(Snippet(title = title, text = content))
                    }
                    i = objEnd + 1
                }
            }
        }
        return if (answer.isNotBlank() || snippets.isNotEmpty()) {
            TavilyResult(answer = answer, snippets = snippets)
        } else {
            null
        }
    }

    /** Pure-JVM XML parser for Google News RSS feeds, deduping trailing source name and sorting newest first. */
    internal fun parseGoogleNewsRss(xml: String): List<Snippet> =
        ITEM_REGEX.findAll(xml)
            .mapNotNull { match ->
                val block = match.groupValues[1]
                val rawTitle = cleanXmlText(TITLE_REGEX.find(block)?.groupValues?.get(1).orEmpty())
                if (rawTitle.isBlank()) return@mapNotNull null
                val pubDate = cleanXmlText(PUB_DATE_REGEX.find(block)?.groupValues?.get(1).orEmpty())
                val source = cleanXmlText(SOURCE_REGEX.find(block)?.groupValues?.get(1).orEmpty())
                val cleanedTitle = if (source.isNotBlank() && rawTitle.endsWith(" - $source")) {
                    rawTitle.removeSuffix(" - $source").trim()
                } else {
                    rawTitle
                }.take(MAX_SNIPPET_LEN)
                val shortDate = pubDate.substringBefore(" GMT").substringAfter(", ").take(17).trim()
                val meta = listOf(source, shortDate).filter { it.isNotBlank() }.joinToString(" · ")
                Snippet(
                    title = cleanedTitle,
                    text = meta,
                    timestampMs = parseRssDateMs(pubDate),
                )
            }
            .sortedByDescending { it.timestampMs }
            .take(MAX_SNIPPETS)
            .toList()

    internal fun formatForPrompt(snippets: List<Snippet>): String = buildString {
        snippets.forEachIndexed { idx, s ->
            append("${idx + 1}. ")
            if (s.title.isNotBlank()) append(s.title)
            if (s.text.isNotBlank()) {
                if (s.title.isNotBlank()) append(": ")
                append(s.text)
            }
            appendLine()
        }
    }.trimEnd()

    /** Direct spoken fallback when Gemini cannot summarize. */
    internal fun formatDirectReply(snippets: List<Snippet>): String =
        snippets.take(2).joinToString(". ") { s ->
            when {
                s.title.isNotBlank() && s.text.isNotBlank() -> "${s.title} (${s.text})"
                s.title.isNotBlank() -> s.title
                else -> s.text
            }
        }.trim()

    /**
     * Picks the best direct Tavily fallback when Gemini summarization fails:
     * keeps [answer] when it is genuinely in the driver's language, otherwise prefers
     * Vietnamese snippets instead of speaking an English auto-summary (even one that
     * quotes Vietnamese proper nouns like "Bính Ngọ" or "Hà Nội").
     */
    internal fun selectDirectTavilyReply(
        answer: String,
        snippets: List<Snippet>,
        isVi: Boolean,
    ): String {
        val cleanAnswer = answer.trim()
        if (!isVi) {
            return cleanAnswer.ifBlank { formatDirectReply(snippets) }
        }
        val answerIsVi = cleanAnswer.isNotBlank() &&
            io.github.sirionero.mycar.speech.TtsLocaleHelper.looksVietnamese(cleanAnswer) &&
            !looksMostlyEnglish(cleanAnswer)
        if (answerIsVi) {
            return cleanAnswer
        }
        val viSnippets = snippets.filter {
            (io.github.sirionero.mycar.speech.TtsLocaleHelper.looksVietnamese(it.title) && !looksMostlyEnglish(it.title)) ||
                (io.github.sirionero.mycar.speech.TtsLocaleHelper.looksVietnamese(it.text) && !looksMostlyEnglish(it.text))
        }
        if (viSnippets.isNotEmpty()) {
            return formatDirectReply(viSnippets)
        }
        return cleanAnswer.ifBlank { formatDirectReply(snippets) }
    }

    private fun looksMostlyEnglish(text: String): Boolean =
        ENGLISH_STOP_WORDS_REGEX.findAll(text).take(3).count() >= 3

    private val ENGLISH_STOP_WORDS_REGEX = Regex(
        """\b(?:the|is|are|was|were|this|that|with|from|according|sources|considered|specifically|today|month|year|note)\b""",
        RegexOption.IGNORE_CASE,
    )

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

    private fun parseRssDateMs(pubDate: String): Long {
        if (pubDate.isBlank()) return 0L
        return runCatching {
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(pubDate)?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun findMatchingDelimiter(s: String, openIdx: Int, open: Char, close: Char): Int? {
        var depth = 0
        var inString = false
        var escape = false
        for (i in openIdx until s.length) {
            val c = s[i]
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
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }
}
