package io.github.sirionero.mycar.car

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.cinema.Cinema
import io.github.sirionero.mycar.media.CarMedia
import io.github.sirionero.mycar.notify.CarNotifications
import io.github.sirionero.mycar.shizuku.ShizukuHelper
import io.github.sirionero.mycar.shizuku.ShizukuVirtualDisplay
import io.github.sirionero.mycar.speech.TtsLocaleHelper
import io.github.sirionero.mycar.speech.VoiceFocus
import io.github.sirionero.mycar.speech.VoiceLanguage
import io.github.sirionero.mycar.speech.VoiceLanguages
import io.github.sirionero.mycar.vmfeed.VmFeedReceiver
import io.github.sirionero.mycar.webmusic.WebMusic
import io.github.sirionero.mycar.webmusic.WebMusicPlayer
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * Pure-JVM parser, model ranker, audio decoder, and JSON encoder for Gemini REST payloads.
 * Avoids `org.json` and `android.*` so JVM unit tests run reliably with `isReturnDefaultValues = true`.
 */
object GeminiResponseParser {

    enum class ActionType {
        NONE,
        NAVIGATE,
        PLAY_MEDIA,
        SEARCH_VIDEO,
        SEARCH_WEB,
        PAUSE_MEDIA,
        RESUME_MEDIA,
        NEXT_TRACK,
        PREVIOUS_TRACK,
        OPEN_APP,
        CALL,
        STOP_NAVIGATION;

        companion object {
            fun fromWire(raw: String): ActionType = when (raw.trim().lowercase(Locale.US)) {
                "navigate", "nav", "directions", "map", "route" -> NAVIGATE
                "play_media", "play", "play_music", "search_music" -> PLAY_MEDIA
                "search_video", "search_youtube", "youtube", "play_video", "watch_video" -> SEARCH_VIDEO
                "search_web", "web_search", "google_search", "open_url", "browse" -> SEARCH_WEB
                "pause_media", "pause", "stop_media" -> PAUSE_MEDIA
                "resume_media", "resume", "continue" -> RESUME_MEDIA
                "next_track", "next", "skip" -> NEXT_TRACK
                "previous_track", "previous", "prev" -> PREVIOUS_TRACK
                "open_app", "open", "launch_app", "open_screen" -> OPEN_APP
                "call", "phone_call", "dial" -> CALL
                "stop_navigation", "cancel_route", "end_route" -> STOP_NAVIGATION
                else -> NONE
            }
        }
    }

    data class ParsedReply(
        val speech: String,
        val action: ActionType = ActionType.NONE,
        val target: String = "",
    )

    data class AudioInlineData(
        val pcmBytes: ByteArray,
        val sampleRate: Int = 24_000,
    )

    private val EXCLUDED_CHAT_TOKENS = listOf(
        "-tts", "tts-", "-image", "image-", "imagen", "embedding", "-live", "live-",
        "aqa", "robotics", "computer-use", "veo", "-audio", "audio-", "transcribe",
        "translate", "thinking-exp", "learnlm",
    )

    private val VERSION_REGEX = Regex("""^gemini-(\d+)(?:\.(\d+))?""")
    private val SNAPSHOT_SUFFIX = Regex("""(?:-\d{3}|-\d{2}-\d{2,4}|-\d{4,})$""")
    private val RATE_REGEX = Regex("""rate=(\d+)""", RegexOption.IGNORE_CASE)
    private val CTRL_TOKEN_REGEX = Regex("""<ctrl\d+>""")
    private val FENCE_REGEX = Regex("""```(?:json)?""", RegexOption.IGNORE_CASE)

    /** Offers one-tap AI summarization for grouped bursts or long messages while driving. */
    fun shouldOfferSummary(text: String, lineCount: Int): Boolean =
        lineCount >= 2 || text.trim().length >= 160

    fun jsonQuote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append(String.format(Locale.US, "\\u%04x", c.code)) else append(c)
            }
        }
        append('"')
    }

    /** Extracts the assistant response from a Gemini REST response, skipping `thought: true` parts. */
    fun parseApiEnvelope(httpBody: String): ParsedReply? {
        val text = extractNonThoughtText(httpBody) ?: return null
        return parseModelText(text)
    }

    fun parseModelText(rawText: String): ParsedReply? {
        val stripped = rawText.replace(CTRL_TOKEN_REGEX, "").trim()
        if (stripped.isEmpty()) return null

        val candidates = collectTopLevelJsonObjects(stripped)
        for (obj in candidates.asReversed()) {
            val speech = findJsonStringField(obj, "speech")
                ?: findJsonStringField(obj, "reply")
                ?: findJsonStringField(obj, "answer")
            if (!speech.isNullOrBlank()) {
                val actionRaw = findJsonStringField(obj, "action").orEmpty()
                val target = (
                    findJsonStringField(obj, "target")
                        ?: findJsonStringField(obj, "query")
                        ?: findJsonStringField(obj, "url")
                    ).orEmpty().trim()
                return ParsedReply(
                    speech = stripMarkdown(speech),
                    action = ActionType.fromWire(actionRaw),
                    target = target,
                )
            }
        }

        val cleaned = stripped.replace(FENCE_REGEX, "").replace("```", "").trim()
        if (cleaned.isEmpty()) return null
        return ParsedReply(speech = stripMarkdown(cleaned), action = ActionType.NONE, target = "")
    }

    private val BOGUS_MODEL_IDS = setOf("gemini-3.8-flash", "gemini-3.7-flash", "gemini-3.5-flash-lite")

    fun sanitizeModelIds(ids: List<String>): List<String> =
        ids.filter { it.isNotBlank() && it !in BOGUS_MODEL_IDS }

    fun hasGroundingMetadata(httpBody: String): Boolean =
        httpBody.contains("\"groundingMetadata\"") || httpBody.contains("\"webSearchQueries\"")

    fun extractApiErrorMessage(httpBody: String): String? {
        val errIdx = httpBody.indexOf("\"error\"")
        if (errIdx < 0) return null
        val objStart = httpBody.indexOf('{', errIdx)
        val obj = if (objStart >= 0) {
            findMatchingBrace(httpBody, objStart)?.let { httpBody.substring(objStart, it + 1) }
        } else {
            null
        } ?: httpBody.substring(errIdx)
        val status = findJsonStringField(obj, "status")?.trim().orEmpty()
        val message = findJsonStringField(obj, "message")?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val combined = when {
            status.isNotEmpty() && message.isNotEmpty() -> "$status: $message"
            message.isNotEmpty() -> message
            status.isNotEmpty() -> status
            else -> return null
        }
        return if (combined.length > 180) combined.take(177) + "…" else combined
    }

    private fun extractNonThoughtText(json: String): String? {
        val candIdx = json.indexOf("\"candidates\"").coerceAtLeast(0)
        val partsIdx = json.indexOf("\"parts\"", candIdx)
        if (partsIdx >= 0) {
            val arrStart = json.indexOf('[', partsIdx)
            val arrEnd = if (arrStart >= 0) findMatchingBracket(json, arrStart) else null
            if (arrStart >= 0 && arrEnd != null) {
                val texts = mutableListOf<String>()
                var i = arrStart + 1
                while (i < arrEnd) {
                    while (i < arrEnd && json[i].isWhitespace()) i++
                    if (i >= arrEnd) break
                    if (json[i] != '{') {
                        i++
                        continue
                    }
                    val objEnd = findMatchingBrace(json, i) ?: break
                    val partObj = json.substring(i, objEnd + 1)
                    if (!isThoughtPart(partObj)) {
                        findJsonStringField(partObj, "text")?.let { if (it.isNotBlank()) texts.add(it) }
                    }
                    i = objEnd + 1
                }
                if (texts.isNotEmpty()) return texts.joinToString("\n")
            }
        }
        return findJsonStringField(json, "text", candIdx)
    }

    private fun isThoughtPart(partObj: String): Boolean {
        var i = 0
        var depth = 0
        while (i < partObj.length) {
            val c = partObj[i]
            when {
                c == '"' -> {
                    val parsed = readJsonString(partObj, i) ?: return false
                    if (depth == 1 && parsed.first == "thought") {
                        var j = parsed.second
                        while (j < partObj.length && partObj[j].isWhitespace()) j++
                        if (j < partObj.length && partObj[j] == ':') {
                            j++
                            while (j < partObj.length && partObj[j].isWhitespace()) j++
                            return partObj.startsWith("true", startIndex = j)
                        }
                    }
                    i = parsed.second
                    continue
                }
                c == '{' || c == '[' -> depth++
                c == '}' || c == ']' -> depth--
            }
            i++
        }
        return false
    }

    private fun collectTopLevelJsonObjects(s: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < s.length) {
            if (s[i] == '{') {
                val end = findMatchingBrace(s, i)
                if (end != null) {
                    out.add(s.substring(i, end + 1))
                    i = end + 1
                    continue
                }
            }
            i++
        }
        return out
    }

    fun parseModelsList(rawJson: String): List<String> {
        val found = extractGenerateContentModelIds(rawJson)
            .filter { id ->
                val lower = id.lowercase(Locale.US)
                lower.startsWith("gemini-") && EXCLUDED_CHAT_TOKENS.none { it in lower }
            }
            .distinct()
        return rankModelsForAuto(found)
    }

    fun parseTtsModelsList(rawJson: String): List<String> {
        val found = extractGenerateContentModelIds(rawJson)
            .filter { id ->
                val lower = id.lowercase(Locale.US)
                lower.startsWith("gemini-") && "tts" in lower
            }
            .distinct()
        return found.sortedWith(
            compareByDescending<String> { versionScore(it) }
                .thenBy { id ->
                    val l = id.lowercase(Locale.US)
                    when {
                        "flash-lite" in l -> 0
                        "flash" in l -> 1
                        "pro" in l -> 2
                        else -> 3
                    }
                }
                .thenBy { it },
        )
    }

    fun rankModelsForAuto(models: List<String>): List<String> =
        models.distinct().sortedWith(
            compareBy<String> { modelTier(it) }
                .thenByDescending { versionScore(it) }
                .thenBy { it },
        )

    private fun modelTier(id: String): Int {
        val l = id.lowercase(Locale.US)
        val hasSnapshot = SNAPSHOT_SUFFIX.containsMatchIn(l)
        val isPreview = "preview" in l || "exp" in l || hasSnapshot
        return when {
            "flash" in l && "lite" !in l && !isPreview && "latest" !in l -> 0
            l == "gemini-flash-latest" -> 1
            "flash" in l && "lite" !in l && isPreview -> 2
            "flash" in l && "lite" in l && !isPreview && "latest" !in l -> 3
            l == "gemini-flash-lite-latest" -> 4
            else -> 5
        }
    }

    private fun versionScore(id: String): Int {
        val m = VERSION_REGEX.find(id.lowercase(Locale.US)) ?: return 0
        val major = m.groupValues[1].toIntOrNull() ?: 0
        val minor = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return major * 100 + minor
    }

    private fun extractGenerateContentModelIds(rawJson: String): List<String> {
        val out = mutableListOf<String>()
        val keyIdx = rawJson.indexOf("\"models\"")
        if (keyIdx < 0) return out
        val arrStart = rawJson.indexOf('[', keyIdx)
        if (arrStart < 0) return out
        var i = arrStart + 1
        while (i < rawJson.length) {
            while (i < rawJson.length && rawJson[i].isWhitespace()) i++
            if (i >= rawJson.length || rawJson[i] == ']') break
            if (rawJson[i] != '{') {
                i++
                continue
            }
            val objEnd = findMatchingBrace(rawJson, i) ?: break
            val obj = rawJson.substring(i, objEnd + 1)
            val methodsIdx = obj.indexOf("\"supportedGenerationMethods\"")
            val supportsGenerate = if (methodsIdx >= 0) {
                val mStart = obj.indexOf('[', methodsIdx)
                val mEnd = if (mStart >= 0) findMatchingBracket(obj, mStart) else null
                if (mStart >= 0 && mEnd != null) {
                    obj.substring(mStart, mEnd + 1).contains("\"generateContent\"")
                } else {
                    false
                }
            } else {
                false
            }
            if (supportsGenerate) {
                val name = findJsonStringField(obj, "name")?.removePrefix("models/")?.trim()
                if (!name.isNullOrBlank()) out.add(name)
            }
            i = objEnd + 1
        }
        return out
    }

    private fun findMatchingBrace(s: String, openIdx: Int): Int? = findMatchingDelimiter(s, openIdx, '{', '}')

    private fun findMatchingBracket(s: String, openIdx: Int): Int? = findMatchingDelimiter(s, openIdx, '[', ']')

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

    fun parseAudioInlineData(httpBody: String): AudioInlineData? {
        val inlineIdx = httpBody.indexOf("\"inlineData\"").takeIf { it >= 0 }
            ?: httpBody.indexOf("\"inline_data\"").takeIf { it >= 0 }
            ?: return null
        val objStart = httpBody.indexOf('{', inlineIdx)
        if (objStart < 0) return null
        val objEnd = findMatchingBrace(httpBody, objStart) ?: return null
        val obj = httpBody.substring(objStart, objEnd + 1)
        val mime = findJsonStringField(obj, "mimeType") ?: findJsonStringField(obj, "mime_type").orEmpty()
        val rate = RATE_REGEX.find(mime)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 } ?: 24_000
        val b64 = findJsonStringField(obj, "data") ?: return null
        val bytes = runCatching { Base64.getMimeDecoder().decode(b64) }.getOrNull() ?: return null
        return if (bytes.isNotEmpty()) AudioInlineData(bytes, rate) else null
    }

    internal fun findJsonStringField(json: String, fieldName: String, startIndex: Int = 0): String? {
        val needle = "\"$fieldName\""
        var from = startIndex
        while (true) {
            val keyPos = json.indexOf(needle, from)
            if (keyPos < 0) return null
            var i = keyPos + needle.length
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length || json[i] != ':') {
                from = keyPos + needle.length
                continue
            }
            i++
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length || json[i] != '"') {
                from = i
                continue
            }
            return readJsonString(json, i)?.first
        }
    }

    private fun readJsonString(s: String, quoteStart: Int): Pair<String, Int>? {
        val out = StringBuilder()
        var i = quoteStart + 1
        while (i < s.length) {
            val c = s[i]
            when (c) {
                '"' -> return out.toString() to (i + 1)
                '\\' -> {
                    if (i + 1 >= s.length) return null
                    val next = s[i + 1]
                    when (next) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (i + 5 >= s.length) return null
                            val code = s.substring(i + 2, i + 6).toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            i += 4
                        }
                        else -> out.append(next)
                    }
                    i += 2
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return null
    }

    private fun stripMarkdown(raw: String): String = raw
        .replace(Regex("""[*_#`]+"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

enum class GeminiVoiceMode(val id: String) {
    AUTO("auto"),
    ALWAYS("always"),
    LOCAL("local");

    companion object {
        fun fromId(id: String): GeminiVoiceMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/**
 * Pure-JVM policy deciding which live car context fields are sent to Gemini for a given utterance.
 * Keeps data sharing minimal and prevents notification text from lingering in conversation history.
 */
object GeminiContextPolicy {
    data class Selection(
        val includeNotifications: Boolean,
        val includeLocation: Boolean,
        val includeAppsAndSites: Boolean,
    )

    private val MARKS = Regex("\\p{Mn}+")

    private val NOTIFICATION_KEYWORDS = listOf(
        "tin nhan", "thong bao", "ai nhan", "doc tin", "co tin", "tra loi tin", "zalo", "messenger",
        "whatsapp", "telegram", "viber", "sms", "mail", "email", "inbox", "hop thu",
        "message", "messages", "notification", "notifications", "texted", "who texted", "unread",
        "read my", "reply to", "missed call", "cuoc goi nho",
    )

    private val LOCATION_KEYWORDS = listOf(
        "gan day", "o dau", "tai day", "chi duong", "dan duong", "duong di", "bao xa", "toi day",
        "tram xang", "cua hang", "quan an", "nha hang", "cafe", "ca phe", "benh vien", "nha thuoc",
        "bai do", "atm", "ngan hang", "khach san", "san bay", "toa do", "vi tri", "dia chi",
        "thanh pho nao", "tinh nao", "quan nao", "phuong nao", "thoi tiet", "troi co mua",
        "nearby", "near me", "around here", "where am i", "where is", "navigate", "directions",
        "how far", "route to", "take me to", "gas station", "fuel", "restaurant", "coffee",
        "hospital", "pharmacy", "parking", "hotel", "airport", "location", "address", "weather",
        "gps", "coordinates",
    )

    private val APP_OR_SITE_KEYWORDS = listOf(
        "mo ", "bat ", "chay ", "khoi dong", "phat ", "nghe ", "xem ", "tim video", "youtube",
        "open ", "launch ", "start ", "play ", "listen ", "watch ", "put on ", "switch to ",
        "browser", "cinema", "webmusic", "zing", "nhaccuatui", "spotify", "netflix", "shizuku",
    )

    private val LIVE_QUERY_KEYWORDS = listOf(
        "hom nay", "bay gio", "hien tai", "moi nhat", "gia xang", "gia dau", "gia vang",
        "ty gia", "usd", "chung khoan", "vnindex", "bitcoin", "thoi tiet", "tin tuc",
        "ket qua", "ty so", "xo so", "gia ", "today", "right now", "latest", "current price",
        "fuel price", "gas price", "gold price", "exchange rate", "stock", "weather", "news",
        "score",
    )

    fun mentionsNotifications(heard: String): Boolean {
        val f = fold(heard)
        return NOTIFICATION_KEYWORDS.any { it in f }
    }

    fun isLiveQuery(heard: String): Boolean {
        val f = fold(heard)
        return LIVE_QUERY_KEYWORDS.any { it in f }
    }

    fun needsLocation(heard: String): Boolean {
        val f = fold(heard)
        return LOCATION_KEYWORDS.any { it in f }
    }

    fun needsAppsOrSites(heard: String): Boolean {
        val f = " ${fold(heard)} "
        return APP_OR_SITE_KEYWORDS.any { key ->
            if (key.endsWith(" ")) f.contains(" $key") else key in f
        }
    }

    fun select(heard: String, shareNotifications: Boolean): Selection = Selection(
        includeNotifications = shareNotifications && mentionsNotifications(heard),
        includeLocation = needsLocation(heard),
        includeAppsAndSites = needsAppsOrSites(heard),
    )

    fun shouldKeepInHistory(heard: String): Boolean =
        !mentionsNotifications(heard) && !isLiveQuery(heard)

    internal fun fold(raw: String): String =
        Normalizer.normalize(raw.lowercase(Locale.ROOT).trim(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
}

/**
 * Direct Gemini AI voice assistant brain for MyCar: automatically discovers modern models from
 * the user's Google AI Studio key, enables Google Search grounding for live queries, dispatches
 * rich car/media/browser/Cinema/Shizuku actions, and optionally synthesizes Gemini TTS audio
 * when the phone lacks a matching local voice.
 */
object GeminiBrain {

    data class Answer(
        val text: String,
        val audio: GeminiResponseParser.AudioInlineData? = null,
    )

    data class TestResult(
        val ok: Boolean,
        val model: String = "",
        val searchGrounded: Boolean = false,
        val latencyMs: Long = 0L,
        val reply: String = "",
        val error: String = "",
    )

    const val MODEL_AUTO = "auto"

    private const val KEY_ENABLED = "gemini_assistant_enabled"
    private const val KEY_SHARE_NOTIFICATIONS = "gemini_share_notifications"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_MODEL_CHOICE = "gemini_model_choice"
    private const val KEY_VOICE_MODE = "gemini_voice_mode"
    private const val KEY_CACHED_MODELS = "gemini_cached_models"
    private const val KEY_CACHED_TTS_MODELS = "gemini_cached_tts_models"
    private const val KEY_LAST_WORKING_MODEL = "gemini_last_working_model"

    private const val FOLLOW_ON_MS = 5 * 60_000L
    private const val MAX_HISTORY_TURNS = 6
    private const val TOTAL_ASK_TIMEOUT_MS = 20_000L
    private const val TEST_TIMEOUT_MS = 30_000L
    private const val TIMEOUT_S = 30L
    private const val MODEL_FETCH_TIMEOUT_S = 8L
    private const val TTS_TIMEOUT_S = 8L
    private const val GEMINI_TTS_VOICE = "Kore"
    private const val MEDIA_CONNECT_WAIT_MS = 2_500L
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val MARKS = Regex("\\p{Mn}+")

    val FALLBACK_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-flash-latest",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
        "gemini-flash-lite-latest",
        "gemini-2.5-pro",
    )

    private val FALLBACK_TTS_MODELS = listOf(
        "gemini-2.5-flash-preview-tts",
    )

    private var app: Context? = null

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _shareNotifications = MutableStateFlow(false)
    val shareNotifications: StateFlow<Boolean> = _shareNotifications.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _model = MutableStateFlow(MODEL_AUTO)
    val model: StateFlow<String> = _model.asStateFlow()

    private val _availableModels = MutableStateFlow(FALLBACK_MODELS)
    val availableModels: StateFlow<List<String>> = _availableModels.asStateFlow()

    private val _activeModel = MutableStateFlow("")
    val activeModel: StateFlow<String> = _activeModel.asStateFlow()

    private val _loadingModels = MutableStateFlow(false)
    val loadingModels: StateFlow<Boolean> = _loadingModels.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _lastError = MutableStateFlow("")
    val lastError: StateFlow<String> = _lastError.asStateFlow()

    private val _voiceMode = MutableStateFlow(GeminiVoiceMode.AUTO)
    val voiceMode: StateFlow<GeminiVoiceMode> = _voiceMode.asStateFlow()

    @Volatile private var cachedTtsModels: List<String> = FALLBACK_TTS_MODELS
    @Volatile private var modelsFetchedThisSession = false
    @Volatile private var lastWorkingAutoModel: String? = null

    val ready: Boolean get() = _enabled.value && _apiKey.value.isNotBlank()

    private const val COOLDOWN_429_MS = 2L * 60_000L
    private const val COOLDOWN_404_MS = 30L * 60_000L

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8L, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val modelHttpClient = OkHttpClient.Builder()
        .connectTimeout(MODEL_FETCH_TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(MODEL_FETCH_TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(MODEL_FETCH_TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val ttsHttpClient = OkHttpClient.Builder()
        .connectTimeout(TTS_TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(TTS_TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(TTS_TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val history = ArrayDeque<Pair<String, String>>()
    private var lastAt = 0L
    private val modelCooldownUntilMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun markModelCooldown(model: String, withSearch: Boolean, httpCode: Int) {
        val duration = when (httpCode) {
            429 -> COOLDOWN_429_MS
            404 -> COOLDOWN_404_MS
            else -> return
        }
        val key = if (withSearch) "$model:search" else "$model:chat"
        modelCooldownUntilMs[key] = System.currentTimeMillis() + duration
    }

    private fun filterReadyModels(candidates: List<String>, withSearch: Boolean): List<String> {
        val now = System.currentTimeMillis()
        val ready = candidates.filter { model ->
            val key = if (withSearch) "$model:search" else "$model:chat"
            val until = modelCooldownUntilMs[key] ?: 0L
            now >= until
        }
        return ready.ifEmpty { candidates }
    }

    fun init(context: Context) {
        val ctx = context.applicationContext.also { app = it }
        _enabled.value = AppSettings.getString(ctx, KEY_ENABLED, "true") != "false"
        _shareNotifications.value = AppSettings.getString(ctx, KEY_SHARE_NOTIFICATIONS, "false") == "true"
        _apiKey.value = AppSettings.getString(ctx, KEY_API_KEY, "").trim()
        lastWorkingAutoModel = AppSettings.getString(ctx, KEY_LAST_WORKING_MODEL, "")
            .trim()
            .takeIf { it.isNotEmpty() && GeminiResponseParser.sanitizeModelIds(listOf(it)).isNotEmpty() }
        val rawModel = AppSettings.getString(ctx, KEY_MODEL_CHOICE, MODEL_AUTO).trim()
        val validModel = if (rawModel.isBlank() || (rawModel != MODEL_AUTO && GeminiResponseParser.sanitizeModelIds(listOf(rawModel)).isEmpty())) {
            if (rawModel.isNotBlank() && rawModel != MODEL_AUTO) {
                AppSettings.putString(ctx, KEY_MODEL_CHOICE, MODEL_AUTO)
            }
            MODEL_AUTO
        } else {
            rawModel
        }
        _model.value = validModel
        _voiceMode.value = GeminiVoiceMode.fromId(AppSettings.getString(ctx, KEY_VOICE_MODE, GeminiVoiceMode.AUTO.id))
        val savedModels = GeminiResponseParser.sanitizeModelIds(
            AppSettings.getString(ctx, KEY_CACHED_MODELS, "")
                .split(',')
                .map { it.trim() },
        )
        _availableModels.value = if (savedModels.isNotEmpty()) savedModels else FALLBACK_MODELS
        val savedTts = AppSettings.getString(ctx, KEY_CACHED_TTS_MODELS, "")
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        cachedTtsModels = if (savedTts.isNotEmpty()) savedTts else FALLBACK_TTS_MODELS
    }

    fun setEnabled(context: Context, on: Boolean) {
        _enabled.value = on
        AppSettings.putString(context.applicationContext, KEY_ENABLED, on.toString())
    }

    fun setShareNotifications(context: Context, on: Boolean) {
        _shareNotifications.value = on
        AppSettings.putString(context.applicationContext, KEY_SHARE_NOTIFICATIONS, on.toString())
    }

    fun setApiKey(context: Context, key: String) {
        val clean = key.trim()
        val changed = clean != _apiKey.value
        _apiKey.value = clean
        AppSettings.putString(context.applicationContext, KEY_API_KEY, clean)
        if (changed) {
            modelsFetchedThisSession = false
            lastWorkingAutoModel = null
            AppSettings.putString(context.applicationContext, KEY_LAST_WORKING_MODEL, "")
            _activeModel.value = ""
            _lastError.value = ""
        }
    }

    private fun rememberWorkingModel(context: Context, modelId: String) {
        if (modelId.isBlank()) return
        lastWorkingAutoModel = modelId
        AppSettings.putString(context.applicationContext, KEY_LAST_WORKING_MODEL, modelId)
    }

    /**
     * Returns a validated internet [Network] when the active network is missing or is an
     * offline car Wi-Fi AP (e.g. wireless Android Auto head unit). Returns null when the
     * default active network is already validated or no validated network exists.
     */
    @Suppress("DEPRECATION")
    internal fun findAlternateInternetNetwork(context: Context?): android.net.Network? {
        val ctx = context ?: app ?: return null
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        val active = cm.activeNetwork
        if (active != null) {
            val activeCaps = cm.getNetworkCapabilities(active)
            if (activeCaps != null &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) {
                return null
            }
        }
        val candidates = runCatching { cm.allNetworks.toList() }.getOrDefault(emptyList())
        var fallback: android.net.Network? = null
        for (net in candidates) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (validated && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return net
            if (validated && fallback == null) fallback = net
        }
        return fallback
    }

    internal fun bindInternetClient(base: OkHttpClient, context: Context? = app): OkHttpClient {
        val net = findAlternateInternetNetwork(context) ?: return base
        return base.newBuilder()
            .socketFactory(net.socketFactory)
            .dns { host -> net.getAllByName(host).toList() }
            .build()
    }

    @Suppress("DEPRECATION")
    private fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        if (findAlternateInternetNetwork(context) != null) return true
        val active = cm.activeNetwork
        if (active != null) {
            val caps = cm.getNetworkCapabilities(active)
            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return true
            }
        }
        val networks = runCatching { cm.allNetworks.toList() }.getOrDefault(emptyList())
        return networks.any { net ->
            val caps = cm.getNetworkCapabilities(net) ?: return@any false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
        }
    }

    fun setModel(context: Context, modelId: String) {
        val chosen = modelId.trim().ifBlank { MODEL_AUTO }
        _model.value = chosen
        AppSettings.putString(context.applicationContext, KEY_MODEL_CHOICE, chosen)
    }

    fun setVoiceMode(context: Context, mode: GeminiVoiceMode) {
        _voiceMode.value = mode
        AppSettings.putString(context.applicationContext, KEY_VOICE_MODE, mode.id)
    }

    suspend fun refreshModels(context: Context? = app, force: Boolean = false): Boolean {
        val ctx = context?.applicationContext ?: app
        val key = _apiKey.value
        if ((!_enabled.value && !force) || key.isBlank()) return false
        _loadingModels.value = true
        return try {
            withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
                    .header("x-goog-api-key", key)
                    .get()
                    .build()
                bindInternetClient(modelHttpClient, ctx).newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (!response.isSuccessful) {
                        val detail = GeminiResponseParser.extractApiErrorMessage(raw).orEmpty()
                        val msg = "HTTP ${response.code}${if (detail.isNotBlank()) ": $detail" else ""}"
                        _lastError.value = msg
                        MyCarLog.w("gemini: models list HTTP ${response.code}")
                        return@withContext false
                    }
                    val chatModels = GeminiResponseParser.sanitizeModelIds(GeminiResponseParser.parseModelsList(raw))
                    val ttsModels = GeminiResponseParser.parseTtsModelsList(raw)
                    if (chatModels.isNotEmpty()) {
                        _availableModels.value = chatModels
                        ctx?.let { AppSettings.putString(it, KEY_CACHED_MODELS, chatModels.joinToString(",")) }
                        _lastError.value = ""
                    }
                    if (ttsModels.isNotEmpty()) {
                        cachedTtsModels = ttsModels
                        ctx?.let { AppSettings.putString(it, KEY_CACHED_TTS_MODELS, ttsModels.joinToString(",")) }
                    }
                    modelsFetchedThisSession = true
                    MyCarLog.i("gemini: discovered ${chatModels.size} chat models, ${ttsModels.size} tts models")
                    chatModels.isNotEmpty()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.javaClass.simpleName
            _lastError.value = msg
            MyCarLog.w("gemini: failed to refresh models ($msg)")
            false
        } finally {
            _loadingModels.value = false
        }
    }

    suspend fun testConnection(context: Context, keyOverride: String? = null): TestResult {
        val appCtx = context.applicationContext
        if (keyOverride != null) setApiKey(appCtx, keyOverride)
        val key = _apiKey.value
        if (key.isBlank()) {
            return TestResult(ok = false, error = appCtx.getString(R.string.gemini_test_no_key))
        }
        val isVi = VoiceLanguages.current(appCtx) == VoiceLanguage.VI
        if (!isOnline(appCtx)) {
            return TestResult(
                ok = false,
                error = if (isVi) "Không có kết nối mạng" else "No internet connection",
            )
        }
        _testing.value = true
        val startMs = SystemClock.elapsedRealtime()
        return try {
            val refreshed = refreshModels(appCtx, force = true)
            val modelErr = _lastError.value
            if (!refreshed && (modelErr.contains("API_KEY", ignoreCase = true) || modelErr.startsWith("HTTP 401") || modelErr.startsWith("HTTP 403"))) {
                return TestResult(ok = false, error = modelErr)
            }
            val chosen = _model.value
            val isAuto = chosen == MODEL_AUTO
            val candidates = if (isAuto) {
                (listOfNotNull(lastWorkingAutoModel) +
                    GeminiResponseParser.rankModelsForAuto(GeminiResponseParser.sanitizeModelIds(_availableModels.value)) +
                    FALLBACK_MODELS).distinct().take(6)
            } else {
                listOf(chosen, "gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-flash-latest").distinct()
            }
            val testPrompt = if (isVi) {
                "Giá xăng RON 95 hôm nay tại Việt Nam khoảng bao nhiêu? Trả lời ngắn gọn 1 câu."
            } else {
                "What is today's date? Reply in one short sentence."
            }
            val systemPrompt = buildSystemPrompt(appCtx, testPrompt, includeContext = false)
            var lastErr = modelErr.ifBlank { "No response" }
            for (candidate in candidates) {
                val outcome = callCandidate(
                    key,
                    candidate,
                    systemPrompt,
                    testPrompt,
                    withSearchTool = true,
                    maxTimeoutMs = TEST_TIMEOUT_MS,
                )
                val finalOutcome = if (outcome is CallHttpError &&
                    (outcome.code == 400 || outcome.code == 429) &&
                    !outcome.detail.contains("API_KEY", ignoreCase = true)
                ) {
                    MyCarLog.i("gemini-test: $candidate HTTP ${outcome.code} with google_search - retrying without search")
                    callCandidate(
                        key,
                        candidate,
                        systemPrompt,
                        testPrompt,
                        withSearchTool = false,
                        maxTimeoutMs = TEST_TIMEOUT_MS,
                    )
                } else {
                    outcome
                }
                when (finalOutcome) {
                    is CallSuccess -> {
                        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                        _activeModel.value = candidate
                        _lastError.value = ""
                        if (isAuto) rememberWorkingModel(appCtx, candidate)
                        return TestResult(
                            ok = true,
                            model = candidate,
                            searchGrounded = finalOutcome.searchGrounded,
                            latencyMs = elapsed,
                            reply = finalOutcome.reply.speech,
                        )
                    }
                    is CallHttpError -> {
                        lastErr = "HTTP ${finalOutcome.code}${if (finalOutcome.detail.isNotBlank()) ": ${finalOutcome.detail}" else ""}"
                        if (finalOutcome.code == 401 || finalOutcome.code == 403 || finalOutcome.detail.contains("API_KEY", ignoreCase = true)) {
                            break
                        }
                    }
                    NETWORK_ERROR -> {
                        lastErr = _lastError.value.ifBlank { "Network error" }
                        if (!isOnline(appCtx)) break
                    }
                }
            }
            TestResult(ok = false, error = lastErr)
        } finally {
            _testing.value = false
        }
    }

    suspend fun ask(
        context: Context,
        navigator: CarNavigator,
        frame: CarEnvironment.Frame,
        heard: String,
    ): Answer? {
        val key = _apiKey.value
        if (!_enabled.value || key.isBlank()) return null

        val appCtx = context.applicationContext
        val isVi = TtsLocaleHelper.looksVietnamese(heard) || VoiceLanguages.current(appCtx) == VoiceLanguage.VI
        offlineLunarTodayReply(heard, isVi)?.let { return Answer(it) }
        if (!isOnline(appCtx)) {
            val msg = if (isVi) "Không có kết nối mạng. Thông tin này chưa được kiểm tra trực tuyến."
            else "No internet connection. This information hasn't been verified online."
            return Answer(msg)
        }

        val deadline = SystemClock.elapsedRealtime() + TOTAL_ASK_TIMEOUT_MS
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastAt >= FOLLOW_ON_MS) {
            history.clear()
        }

        val chosen = _model.value
        val isAuto = chosen == MODEL_AUTO
        if (isAuto && !modelsFetchedThisSession) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining > 1_500L) {
                runCatching { withTimeoutOrNull(remaining.coerceAtMost(3_000L)) { refreshModels(appCtx) } }
            }
        }

        val candidates = if (isAuto) {
            (listOfNotNull(lastWorkingAutoModel) +
                GeminiResponseParser.rankModelsForAuto(GeminiResponseParser.sanitizeModelIds(_availableModels.value)) +
                FALLBACK_MODELS)
                .distinct()
                .take(6)
        } else {
            listOf(chosen, "gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-flash-latest").distinct()
        }

        val isLive = GeminiContextPolicy.isLiveQuery(heard)
        val mentionsNotif = GeminiContextPolicy.mentionsNotifications(heard)
        val systemPrompt = buildSystemPrompt(appCtx, heard)

        var parsed: GeminiResponseParser.ParsedReply? = null
        var searchVerified = false
        var searchQuotaHit = false
        var networkFailed = false
        var timedOut = false
        var lastHttpError: CallHttpError? = null
        var search429Count = 0
        var fallbackCandidate: String? = null

        // When the user provides a Tavily API key, use it first for live non-notification queries:
        // only the plain query text is sent (no GPS, notifications, app list, or history).
        if (isLive && !mentionsNotif && LiveWebSearch.hasTavilyKey) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining > 1_500L) {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val year = today.substring(0, 4)
                val tavilyQuery = if (heard.contains(year)) heard else "$heard $today"
                val tavily = LiveWebSearch.searchTavily(
                    query = tavilyQuery,
                    maxTimeoutMs = (remaining - 1_500L).coerceAtMost(8_000L),
                )
                if (tavily != null && (tavily.answer.isNotBlank() || tavily.snippets.isNotEmpty())) {
                    val contextText = buildString {
                        if (tavily.answer.isNotBlank()) appendLine("Direct summary: ${tavily.answer}")
                        if (tavily.snippets.isNotEmpty()) append(LiveWebSearch.formatForPrompt(tavily.snippets))
                    }.trim()
                    val summaryPrompt = buildWebSummaryPrompt(appCtx, heard, today)
                    val userText = "Question: $heard\n\nLive web search results ($today):\n$contextText"
                    val summaryCandidates = (listOfNotNull(lastWorkingAutoModel) + candidates).distinct().take(3)
                    var summarized = false
                    for (sc in summaryCandidates) {
                        val sumRemaining = deadline - SystemClock.elapsedRealtime()
                        if (sumRemaining <= 400L) break
                        val res = callCandidate(
                            key = key,
                            candidate = sc,
                            systemPrompt = summaryPrompt,
                            heard = userText,
                            withSearchTool = false,
                            maxTimeoutMs = sumRemaining,
                            includeHistory = false,
                        )
                        if (res is CallSuccess) {
                            parsed = res.reply
                            searchVerified = true
                            summarized = true
                            _activeModel.value = sc
                            _lastError.value = ""
                            if (isAuto) rememberWorkingModel(appCtx, sc)
                            MyCarLog.i("gemini: summarized Tavily results via $sc")
                            break
                        }
                    }
                    if (!summarized) {
                        val direct = LiveWebSearch.selectDirectTavilyReply(
                            answer = tavily.answer,
                            snippets = tavily.snippets,
                            isVi = isVi,
                        )
                        if (direct.isNotBlank()) {
                            parsed = GeminiResponseParser.ParsedReply(
                                speech = direct,
                                action = GeminiResponseParser.ActionType.NONE,
                                target = "",
                            )
                            searchVerified = true
                            _lastError.value = ""
                            MyCarLog.i("gemini: returning direct Tavily answer")
                        }
                    }
                }
            }
        }

        if (parsed == null) for (candidate in filterReadyModels(candidates, withSearch = true)) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 400L) {
                timedOut = true
                break
            }
            val outcome = callCandidate(
                key = key,
                candidate = candidate,
                systemPrompt = systemPrompt,
                heard = heard,
                withSearchTool = true,
                maxTimeoutMs = remaining,
                includeHistory = !isLive,
            )
            when (outcome) {
                is CallSuccess -> {
                    if (isLive && !outcome.searchGrounded) {
                        MyCarLog.i("gemini: $candidate answered live query without groundingMetadata - trying next")
                        if (parsed == null) {
                            parsed = outcome.reply
                            searchVerified = false
                        }
                        continue
                    }
                    parsed = outcome.reply
                    searchVerified = outcome.searchGrounded
                    _activeModel.value = candidate
                    _lastError.value = ""
                    if (isAuto) rememberWorkingModel(appCtx, candidate)
                    break
                }
                NETWORK_ERROR -> {
                    networkFailed = true
                    if (!isOnline(appCtx)) break
                }
                is CallHttpError -> {
                    lastHttpError = outcome
                    markModelCooldown(candidate, withSearch = true, httpCode = outcome.code)
                    val invalidKey = outcome.code == 401 || outcome.code == 403 ||
                        outcome.detail.contains("API_KEY", ignoreCase = true)
                    if (invalidKey) break
                    if (outcome.code == 429) {
                        searchQuotaHit = true
                        search429Count++
                    }
                    if (fallbackCandidate == null && (outcome.code == 400 || outcome.code == 429)) {
                        fallbackCandidate = candidate
                    }
                    // Free-tier google_search quota is often exhausted project-wide; fall back quickly.
                    if (isLive && search429Count >= 2) break
                }
            }
        }

        // Fallback for live queries when native google_search is unavailable/quota-limited:
        // fetch fresh Google News RSS headlines directly and summarize via Gemini regular chat quota.
        // If Gemini chat quota also fails, speak the top fresh headlines directly instead of showing 429.
        if (isLive && !mentionsNotif && !searchVerified && (searchQuotaHit || parsed == null || fallbackCandidate != null)) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining > 1_500L) {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val snippets = LiveWebSearch.search(
                    query = heard,
                    isVi = isVi,
                    maxTimeoutMs = (remaining - 800L).coerceAtMost(6_000L),
                )
                if (snippets.isNotEmpty()) {
                    val webContext = LiveWebSearch.formatForPrompt(snippets)
                    val summaryPrompt = buildWebSummaryPrompt(appCtx, heard, today)
                    val userText = "Question: $heard\n\nLatest news headlines ($today):\n$webContext"
                    val summaryCandidates = (listOfNotNull(fallbackCandidate, lastWorkingAutoModel) + candidates).distinct().take(3)
                    var summarized = false
                    for (sc in summaryCandidates) {
                        val sumRemaining = deadline - SystemClock.elapsedRealtime()
                        if (sumRemaining <= 400L) break
                        val res = callCandidate(
                            key = key,
                            candidate = sc,
                            systemPrompt = summaryPrompt,
                            heard = userText,
                            withSearchTool = false,
                            maxTimeoutMs = sumRemaining,
                            includeHistory = false,
                        )
                        if (res is CallSuccess) {
                            parsed = res.reply
                            searchVerified = true
                            summarized = true
                            _activeModel.value = sc
                            _lastError.value = ""
                            if (isAuto) rememberWorkingModel(appCtx, sc)
                            MyCarLog.i("gemini: summarized live RSS via $sc (${snippets.size} items)")
                            break
                        }
                    }
                    if (!summarized) {
                        parsed = GeminiResponseParser.ParsedReply(
                            speech = LiveWebSearch.formatDirectReply(snippets),
                            action = GeminiResponseParser.ActionType.NONE,
                            target = "",
                        )
                        searchVerified = true
                        _lastError.value = ""
                        MyCarLog.i("gemini: returning direct live RSS headlines (${snippets.size} items)")
                    }
                }
            }
        }

        // Only fall back without search for non-live queries; never feed old training-memory prices as "today".
        if (parsed == null && !isLive && fallbackCandidate != null) {
            val retryRemaining = deadline - SystemClock.elapsedRealtime()
            if (retryRemaining > 400L) {
                MyCarLog.i("gemini: retrying $fallbackCandidate without search for non-live query")
                val fallback = callCandidate(
                    key = key,
                    candidate = fallbackCandidate,
                    systemPrompt = systemPrompt,
                    heard = heard,
                    withSearchTool = false,
                    maxTimeoutMs = retryRemaining,
                    includeHistory = true,
                )
                if (fallback is CallSuccess) {
                    parsed = fallback.reply
                    searchVerified = false
                    _activeModel.value = fallbackCandidate
                    _lastError.value = ""
                    if (isAuto) rememberWorkingModel(appCtx, fallbackCandidate)
                }
            }
        }

        if (parsed == null) {
            val http = lastHttpError
            val msg = when {
                http != null && (http.code == 401 || http.code == 403 || http.detail.contains("API_KEY", ignoreCase = true)) ->
                    if (isVi) "Khóa API Gemini không hợp lệ (HTTP ${http.code}). Hãy kiểm tra trong Cài đặt Trợ lý."
                    else "Invalid Gemini API key (HTTP ${http.code}). Check Assistant settings."
                isLive && searchQuotaHit ->
                    if (isVi) "Hết hạn mức tìm kiếm trực tuyến Gemini (HTTP 429). Không trả dữ liệu cũ; hãy thử lại sau."
                    else "Gemini online search quota reached (HTTP 429). Skipping outdated data; try again later."
                http?.code == 429 ->
                    if (isVi) "Gemini đang hết hạn mức hoặc bị giới hạn (HTTP 429). Thông tin chưa được kiểm tra."
                    else "Gemini rate limit or quota reached (HTTP 429). This information hasn't been verified."
                http != null ->
                    if (isVi) "Gemini lỗi HTTP ${http.code}. Thông tin chưa được kiểm tra trực tuyến."
                    else "Gemini error HTTP ${http.code}. This information hasn't been verified online."
                timedOut ->
                    if (isVi) "Hết thời gian chờ tìm kiếm (20 giây). Thông tin chưa được kiểm tra trực tuyến."
                    else "Search timed out after 20 seconds. This information hasn't been verified online."
                networkFailed ->
                    if (isVi) "Không kết nối được tới Gemini. Hãy kiểm tra mạng internet. Thông tin chưa được kiểm tra."
                    else "I couldn't reach Gemini right now. Check your internet connection. This information hasn't been verified."
                else ->
                    if (isVi) "Gemini chưa phản hồi được. Thông tin chưa được kiểm tra."
                    else "Gemini didn't answer. This information hasn't been verified."
            }
            return Answer(msg)
        }

        val finalSpeech = if (parsed.action == GeminiResponseParser.ActionType.NONE && !searchVerified) {
            val note = if (isVi) "Lưu ý: thông tin này chưa được kiểm tra trực tuyến."
            else "Note: this information hasn't been verified online."
            val sep = if (parsed.speech.endsWith(".") || parsed.speech.endsWith("!") || parsed.speech.endsWith("?")) " " else ". "
            "${parsed.speech}$sep$note"
        } else {
            parsed.speech
        }

        lastAt = SystemClock.elapsedRealtime()
        if (GeminiContextPolicy.shouldKeepInHistory(heard)) {
            history.addLast("user" to heard)
            history.addLast("model" to parsed.speech)
            while (history.size > MAX_HISTORY_TURNS) {
                history.removeFirst()
            }
        }

        if (parsed.action != GeminiResponseParser.ActionType.NONE) {
            MyCarLog.i("gemini: action=${parsed.action.name}")
            executeAction(appCtx, navigator, frame, parsed)
        }

        val hasLocalVoice = withContext(Dispatchers.Main) { CarAssistant.prepareVoiceForText(finalSpeech) }
        val wantGeminiVoice = _voiceMode.value == GeminiVoiceMode.ALWAYS ||
            (_voiceMode.value == GeminiVoiceMode.AUTO && !hasLocalVoice)
        val audio = if (wantGeminiVoice) synthesizeSpeech(finalSpeech) else null
        return Answer(finalSpeech, audio)
    }

    private suspend fun callCandidate(
        key: String,
        candidate: String,
        systemPrompt: String,
        heard: String,
        withSearchTool: Boolean,
        maxTimeoutMs: Long = TIMEOUT_S * 1000L,
        includeHistory: Boolean = true,
    ): Any {
        val bodyJson = buildRequestJson(systemPrompt, heard, withSearchTool, includeHistory)
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$candidate:generateContent"
        val cappedMs = maxTimeoutMs.coerceIn(500L, TIMEOUT_S * 1000L)
        val baseBound = bindInternetClient(httpClient)
        val client = if (cappedMs < TIMEOUT_S * 1000L) {
            baseBound.newBuilder()
                .connectTimeout(cappedMs.coerceAtMost(5_000L), TimeUnit.MILLISECONDS)
                .readTimeout(cappedMs, TimeUnit.MILLISECONDS)
                .callTimeout(cappedMs, TimeUnit.MILLISECONDS)
                .build()
        } else {
            baseBound
        }
        return try {
            withTimeoutOrNull(cappedMs + 100L) {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url(endpoint)
                        .header("x-goog-api-key", key)
                        .post(bodyJson.toRequestBody(JSON_MEDIA))
                        .build()
                    client.newCall(request).execute().use { response ->
                        val raw = response.body.string()
                        if (!response.isSuccessful) {
                            val code = response.code
                            val detail = GeminiResponseParser.extractApiErrorMessage(raw).orEmpty()
                            val msg = "HTTP $code${if (detail.isNotBlank()) ": $detail" else ""}"
                            _lastError.value = msg
                            MyCarLog.w("gemini: $candidate (search=$withSearchTool) HTTP $code")
                            return@withContext CallHttpError(code, detail)
                        }
                        val parsed = GeminiResponseParser.parseApiEnvelope(raw)
                        if (parsed == null) {
                            val msg = "Empty or unparseable response"
                            _lastError.value = msg
                            MyCarLog.w("gemini: $candidate (search=$withSearchTool) $msg")
                            return@withContext CallHttpError(response.code, msg)
                        }
                        CallSuccess(parsed, GeminiResponseParser.hasGroundingMetadata(raw))
                    }
                }
            } ?: run {
                _lastError.value = "Timeout"
                MyCarLog.w("gemini: $candidate timed out")
                NETWORK_ERROR
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = friendlyNetworkError(e)
            _lastError.value = msg
            MyCarLog.w("gemini: $candidate request failed (${e.javaClass.simpleName})")
            NETWORK_ERROR
        }
    }

    private fun friendlyNetworkError(e: Exception): String = when (e) {
        is java.io.InterruptedIOException -> "Timeout (quá thời gian chờ)"
        is java.net.UnknownHostException -> "Không kết nối được máy chủ (DNS)"
        is java.net.ConnectException -> "Không thể kết nối máy chủ"
        else -> e.javaClass.simpleName
    }

    internal fun isReadyForSummary(): Boolean =
        _enabled.value && _shareNotifications.value && _apiKey.value.isNotBlank()

    internal suspend fun summarizeNotification(
        context: Context,
        sender: String,
        text: String,
    ): String? {
        val key = _apiKey.value
        if (!_enabled.value || !_shareNotifications.value || key.isBlank() || text.isBlank()) return null
        val appCtx = context.applicationContext
        val chosen = _model.value
        val isAuto = chosen == MODEL_AUTO
        if (isAuto && !modelsFetchedThisSession) {
            runCatching { refreshModels(appCtx) }
        }
        val candidates = if (isAuto) {
            (listOfNotNull(lastWorkingAutoModel) +
                GeminiResponseParser.rankModelsForAuto(GeminiResponseParser.sanitizeModelIds(_availableModels.value)) +
                FALLBACK_MODELS)
                .distinct()
                .take(3)
        } else {
            listOf(chosen, "gemini-2.5-flash", "gemini-flash-latest").distinct()
        }
        val lang = if (TtsLocaleHelper.looksVietnamese(text)) {
            VoiceLanguage.VI
        } else {
            VoiceLanguages.current(appCtx)
        }
        val sys = """
Summarize the incoming car notification message(s) in ONE short spoken sentence (max 25 words) in language "${lang.code}".
No markdown, no quotes, no preamble. Capture the key point clearly for a driver.
Output ONLY a raw JSON object: {"speech":"one-sentence summary","action":"none","target":""}
        """.trimIndent()
        val payload = "From: ${sender.ifBlank { "Unknown" }}\nMessages:\n${text.take(1500)}"
        val bodyJson = buildString {
            append("{\"system_instruction\":{\"parts\":[{\"text\":")
            append(GeminiResponseParser.jsonQuote(sys))
            append("}]},\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":")
            append(GeminiResponseParser.jsonQuote(payload))
            append("}]}],\"generationConfig\":{\"temperature\":0.2,\"responseMimeType\":\"application/json\"}}")
        }
        for (candidate in candidates) {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$candidate:generateContent"
            val summary = try {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url(endpoint)
                        .header("x-goog-api-key", key)
                        .post(bodyJson.toRequestBody(JSON_MEDIA))
                        .build()
                    bindInternetClient(httpClient).newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            MyCarLog.w("gemini-summary: $candidate HTTP ${response.code}")
                            return@withContext null
                        }
                        GeminiResponseParser.parseApiEnvelope(response.body.string())?.speech
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MyCarLog.w("gemini-summary: $candidate failed (${e.javaClass.simpleName})")
                null
            }
            if (!summary.isNullOrBlank()) {
                _activeModel.value = candidate
                if (isAuto) rememberWorkingModel(appCtx, candidate)
                return summary.trim()
            }
        }
        return null
    }

    internal fun wantsGeminiVoice(hasLocalVoice: Boolean): Boolean {
        if (!_enabled.value || _apiKey.value.isBlank()) return false
        return _voiceMode.value == GeminiVoiceMode.ALWAYS ||
            (_voiceMode.value == GeminiVoiceMode.AUTO && !hasLocalVoice)
    }

    internal suspend fun synthesizeSpeechForText(text: String): GeminiResponseParser.AudioInlineData? =
        synthesizeSpeech(text)

    private suspend fun synthesizeSpeech(text: String): GeminiResponseParser.AudioInlineData? {
        val key = _apiKey.value
        if (!_enabled.value || key.isBlank() || text.isBlank()) return null
        val ttsCandidates = (cachedTtsModels + FALLBACK_TTS_MODELS).distinct()
        val bodyJson = buildString {
            append("{\"contents\":[{\"parts\":[{\"text\":")
            append(GeminiResponseParser.jsonQuote(text))
            append("}]}],\"generationConfig\":{\"responseModalities\":[\"AUDIO\"],")
            append("\"speechConfig\":{\"voiceConfig\":{\"prebuiltVoiceConfig\":{\"voiceName\":")
            append(GeminiResponseParser.jsonQuote(GEMINI_TTS_VOICE))
            append("}}}}}")
        }
        for (ttsModel in ttsCandidates) {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$ttsModel:generateContent"
            val audio = try {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url(endpoint)
                        .header("x-goog-api-key", key)
                        .post(bodyJson.toRequestBody(JSON_MEDIA))
                        .build()
                    bindInternetClient(ttsHttpClient).newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            MyCarLog.w("gemini-tts: $ttsModel HTTP ${response.code}")
                            return@withContext null
                        }
                        GeminiResponseParser.parseAudioInlineData(response.body.string())
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MyCarLog.w("gemini-tts: $ttsModel failed (${e.javaClass.simpleName})")
                null
            }
            if (audio != null) return audio
        }
        return null
    }

    private suspend fun executeAction(
        context: Context,
        navigator: CarNavigator,
        frame: CarEnvironment.Frame,
        reply: GeminiResponseParser.ParsedReply,
    ) {
        when (reply.action) {
            GeminiResponseParser.ActionType.NONE -> Unit
            GeminiResponseParser.ActionType.NAVIGATE -> {
                if (reply.target.isNotBlank()) {
                    LocationNavigator.navigateToQuery(context, navigator, frame, reply.target)
                }
            }
            GeminiResponseParser.ActionType.PLAY_MEDIA -> {
                if (reply.target.isNotBlank()) {
                    playMediaQuery(context, navigator, reply.target)
                }
            }
            GeminiResponseParser.ActionType.SEARCH_VIDEO -> {
                if (reply.target.isNotBlank()) {
                    val url = if (reply.target.startsWith("http://") || reply.target.startsWith("https://")) {
                        reply.target
                    } else {
                        "https://m.youtube.com/results?search_query=" + Uri.encode(reply.target)
                    }
                    withContext(Dispatchers.Main) {
                        CinemaAsks.send(CinemaAsks.Page(url, SystemClock.elapsedRealtime(), agreed = true))
                    }
                }
            }
            GeminiResponseParser.ActionType.SEARCH_WEB -> {
                if (reply.target.isNotBlank()) {
                    val url = if (reply.target.startsWith("http://") || reply.target.startsWith("https://")) {
                        reply.target
                    } else {
                        "https://www.google.com/search?q=" + Uri.encode(reply.target)
                    }
                    withContext(Dispatchers.Main) {
                        BrowserRequests.open(navigator, url)
                    }
                }
            }
            GeminiResponseParser.ActionType.PAUSE_MEDIA -> {
                withContext(Dispatchers.Main) {
                    CarServices.media.pause()
                    VoiceFocus.afterRelease(CarServices.media.pauseLater())
                    CinemaNow.pause?.invoke()
                    val pip = CinemaPip.session.value
                    if (pip is PipSession.Media && pip.playback.playing) {
                        CinemaPip.togglePlayPause()
                    }
                }
            }
            GeminiResponseParser.ActionType.RESUME_MEDIA -> {
                withContext(Dispatchers.Main) {
                    if (CarServices.mediaApp.value != null) CarServices.media.resume()
                    else CarServices.reopenLastMedia(autoplay = true)
                }
            }
            GeminiResponseParser.ActionType.NEXT_TRACK -> {
                withContext(Dispatchers.Main) { CarServices.media.next() }
            }
            GeminiResponseParser.ActionType.PREVIOUS_TRACK -> {
                withContext(Dispatchers.Main) { CarServices.media.previous() }
            }
            GeminiResponseParser.ActionType.OPEN_APP -> {
                if (reply.target.isNotBlank()) {
                    openAppOrScreen(context, navigator, frame, reply.target)
                }
            }
            GeminiResponseParser.ActionType.CALL -> {
                if (reply.target.isNotBlank()) {
                    withContext(Dispatchers.Main) {
                        AssistantCommands.executeEnglish(context, navigator, frame, "call ${reply.target}")
                    }
                }
            }
            GeminiResponseParser.ActionType.STOP_NAVIGATION -> {
                withContext(Dispatchers.Main) { CarServices.nav.stopNavigating() }
            }
        }
    }

    private suspend fun playMediaQuery(context: Context, navigator: CarNavigator, rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return
        val media = CarServices.media
        val playedOnMedia = withContext(Dispatchers.Main) {
            val phase = media.phase.value
            val readyNow = phase == CarMedia.Phase.READY && (media.canSearchLibrary || media.now.value.canSearch)
            if (readyNow) {
                media.playBestMatch(query)
                navigator.media()
                return@withContext true
            }
            if ((media.appLabel == null || phase == CarMedia.Phase.IDLE || phase == CarMedia.Phase.REJECTED) &&
                CarServices.reopenLastMedia()
            ) {
                navigator.media()
                withTimeoutOrNull(MEDIA_CONNECT_WAIT_MS) {
                    while (media.phase.value != CarMedia.Phase.READY ||
                        (!media.canSearchLibrary && !media.now.value.canSearch)
                    ) delay(200)
                }
                if (media.canSearchLibrary || media.now.value.canSearch) {
                    media.playBestMatch(query)
                    return@withContext true
                }
            }
            false
        }
        if (playedOnMedia) return

        val enabledWeb = WebMusic.enabled().filter { it.search != null }
        val foldedQuery = foldAccent(query)
        val matchedService = enabledWeb.firstOrNull { foldedQuery.contains(foldAccent(it.name)) } ?: enabledWeb.firstOrNull()
        if (matchedService != null) {
            withContext(Dispatchers.Main) {
                CarServices.openMedia(WebMusic.mediaApp(context, matchedService))
                navigator.media()
                WebMusicPlayer.search(matchedService, query)
            }
            return
        }

        val ytUrl = "https://m.youtube.com/results?search_query=" + Uri.encode(query)
        withContext(Dispatchers.Main) {
            CinemaAsks.send(CinemaAsks.Page(ytUrl, SystemClock.elapsedRealtime(), agreed = true))
        }
    }

    private suspend fun openAppOrScreen(
        context: Context,
        navigator: CarNavigator,
        frame: CarEnvironment.Frame,
        rawTarget: String,
    ) {
        val folded = foldAccent(rawTarget)
        val openedScreen = withContext(Dispatchers.Main) {
            when {
                folded in setOf("home", "trang chu", "man hinh chinh") -> {
                    navigator.home(); true
                }
                folded in setOf("apps", "ung dung", "all apps") -> {
                    navigator.apps(); true
                }
                folded in setOf("dashboard", "bang dieu khien") -> {
                    navigator.dashboard(); true
                }
                folded in setOf("settings", "cai dat", "thiet lap") -> {
                    navigator.settings(); true
                }
                folded in setOf("phone", "dialer", "dien thoai") -> {
                    BuiltInApps.Phone.open(navigator); true
                }
                folded in setOf("messages", "tin nhan", "thong bao", "notifications") -> {
                    navigator.dashboard(); true
                }
                folded in setOf("browser", "web", "trinh duyet") -> {
                    BuiltInApps.Web.open(navigator); true
                }
                folded in setOf("cinema", "rap phim", "phim") -> {
                    BuiltInApps.Cinema.open(navigator); true
                }
                folded in setOf("weather", "thoi tiet") -> {
                    navigator.weather(); true
                }
                folded in setOf("speedometer", "dong ho toc do", "toc do") -> {
                    BuiltInApps.Speedometer.open(navigator); true
                }
                folded in setOf("music", "media", "nhac") -> {
                    if (CarServices.mediaApp.value != null || CarServices.reopenLastMedia(autoplay = false)) {
                        navigator.media(); true
                    } else {
                        false
                    }
                }
                folded in setOf("screen sharing", "shizuku", "ung dung dien thoai") -> {
                    BuiltInApps.ScreenSharing.open(navigator); true
                }
                else -> false
            }
        }
        if (openedScreen) return

        val cinemaSite = Cinema.sites.value.firstOrNull { site ->
            val sn = foldAccent(site.name)
            val sh = foldAccent(site.host)
            sn == folded || (folded.length >= 3 && (sn.contains(folded) || sh.contains(folded)))
        }
        if (cinemaSite != null) {
            withContext(Dispatchers.Main) {
                CinemaAsks.send(CinemaAsks.Page(cinemaSite.url, SystemClock.elapsedRealtime(), agreed = true))
            }
            return
        }

        val reply = withContext(Dispatchers.Main) {
            AssistantCommands.executeEnglish(context, navigator, frame, "open $rawTarget")
        }
        if (!AssistantCommands.missed(reply)) return

        if (ShizukuHelper.status(context) == ShizukuHelper.Status.READY) {
            val matchedPkg = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = pm.queryIntentActivities(intent, 0)
                resolved.firstOrNull { foldAccent(it.loadLabel(pm).toString()) == folded }?.activityInfo?.packageName
                    ?: if (folded.length >= 3) {
                        resolved.firstOrNull { foldAccent(it.loadLabel(pm).toString()).contains(folded) }?.activityInfo?.packageName
                    } else {
                        null
                    }
            }
            if (matchedPkg != null) {
                withContext(Dispatchers.Main) {
                    BuiltInApps.ScreenSharing.open(navigator)
                    ShizukuVirtualDisplay.openInSlot(context, ShizukuVirtualDisplay.Slot.PRIMARY, matchedPkg) {}
                }
            }
        }
    }

    internal fun offlineLunarTodayReply(
        heard: String,
        isVi: Boolean,
        lunar: LunarDate? = runCatching { LunarCalendar.today() }.getOrNull(),
    ): String? {
        if (lunar == null) return null
        val q = foldAccent(heard)
        val asksLunar = q.contains("am lich") || q.contains("lunar")
        if (!asksLunar) return null
        val otherDay = q.contains("ngay mai") || q.contains("hom qua") ||
            q.contains("tomorrow") || q.contains("yesterday") ||
            q.contains("tuan sau") || q.contains("thang sau") || q.contains("nam sau") ||
            q.contains("tet")
        if (otherDay) return null
        val asksToday = q.contains("hom nay") || q.contains("today") ||
            q.contains("ngay may") || q.contains("bao nhieu") || q.contains("date")
        if (!asksToday) return null
        return if (isVi) {
            val leap = if (lunar.leap) " nhuận" else ""
            "Hôm nay là ngày ${lunar.day} tháng ${lunar.month}$leap năm ${lunar.year} âm lịch."
        } else {
            val leap = if (lunar.leap) " (leap)" else ""
            "Today's lunar date is ${lunar.day}/${lunar.month}$leap/${lunar.year}."
        }
    }

    private fun foldAccent(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT).trim(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace('đ', 'd')
            .replace('Đ', 'd')

    private fun buildRequestJson(
        systemPrompt: String,
        heard: String,
        withSearchTool: Boolean,
        includeHistory: Boolean = true,
    ): String = buildString {
        append("{\"system_instruction\":{\"parts\":[{\"text\":")
        append(GeminiResponseParser.jsonQuote(systemPrompt))
        append("}]},\"contents\":[")
        if (includeHistory) {
            history.forEach { (role, text) ->
                append("{\"role\":")
                append(GeminiResponseParser.jsonQuote(role))
                append(",\"parts\":[{\"text\":")
                append(GeminiResponseParser.jsonQuote(text))
                append("}]},")
            }
        }
        append("{\"role\":\"user\",\"parts\":[{\"text\":")
        append(GeminiResponseParser.jsonQuote(heard))
        append("}]}],")
        if (withSearchTool) {
            append("\"tools\":[{\"google_search\":{}}],")
            append("\"generationConfig\":{\"temperature\":0.1}}")
        } else {
            append("\"generationConfig\":{\"temperature\":0.4,\"responseMimeType\":\"application/json\"}}")
        }
    }

    private fun buildSystemPrompt(
        context: Context,
        heard: String,
        includeContext: Boolean = true,
    ): String {
        val ctxBlock = if (includeContext) {
            buildContextBlock(context, GeminiContextPolicy.select(heard, _shareNotifications.value))
        } else {
            ""
        }
        val effectiveLang = if (TtsLocaleHelper.looksVietnamese(heard)) {
            VoiceLanguage.VI
        } else {
            VoiceLanguages.current(context).takeIf { it != VoiceLanguage.EN } ?: AssistantLanguage.language
        }
        val lang = effectiveLang.code
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return buildString {
            append(
                """
You are MyCar's concise in-car voice assistant. Today's date is $today.
Always reply in language "$lang". Always reply in natural Vietnamese ("vi") when language is "vi" or the driver spoke Vietnamese; never reply in Chinese unless the driver explicitly spoke Chinese.
For real-time facts, prices (fuel, gold, currency, stocks), news, weather forecasts, sports, or nearby places: you MUST run Google Search targeting the latest data as of $today (include the year/date in your search query). Do NOT answer current prices from old training memory, and always mention the update date or adjustment period of the data you found. If you cannot verify data for today/recently, say clearly that it could not be verified online.
Keep "speech" short (1-3 spoken sentences, no markdown, friendly for driving).
Output ONLY a single raw JSON object (no markdown fences, no extra prose):
{"speech":"concise spoken reply","action":"none|navigate|play_media|search_video|search_web|pause_media|resume_media|next_track|previous_track|open_app|call|stop_navigation","target":"query/place/song/url/app/contact or empty"}
Action rules:
- "navigate": driver wants directions or to find/go to a physical place/address ("target" = specific place name or address).
- "play_media": driver wants to play/listen to a song, artist, or music genre ("target" = song/artist query).
- "search_video": driver wants to watch or search a video/YouTube/TV ("target" = search query or video URL).
- "search_web": driver explicitly asks to open a website or search on the browser screen ("target" = URL or search query). For factual questions (prices, weather, news, sports), answer directly in "speech" using Google Search with action "none".
- "open_app": driver wants to open an app or car screen ("target" = app or screen name).
- "call": driver wants to call a contact or phone number ("target" = contact name or number).
- "pause_media" / "resume_media" / "next_track" / "previous_track" / "stop_navigation": transport and route controls.
                """.trimIndent(),
            )
            if (ctxBlock.isNotBlank()) {
                append("\n\nLive car context:\n")
                append(ctxBlock.trimEnd())
            }
        }
    }

    private fun buildWebSummaryPrompt(context: Context, heard: String, today: String): String {
        val effectiveLang = if (TtsLocaleHelper.looksVietnamese(heard)) {
            VoiceLanguage.VI
        } else {
            VoiceLanguages.current(context).takeIf { it != VoiceLanguage.EN } ?: AssistantLanguage.language
        }
        val lang = effectiveLang.code
        return """
You are MyCar's concise in-car voice assistant. Today's date is $today.
Summarize ONLY the provided live web search results in 1-2 short spoken sentences in language "$lang" (no markdown).
Mention the update date or adjustment period if present in the results. Do NOT invent or use old prices from memory.
If the snippets don't contain the answer, say clearly that the latest information wasn't found.
Output ONLY a raw JSON object: {"speech":"concise spoken summary","action":"none","target":""}
        """.trimIndent()
    }

    private fun buildContextBlock(
        context: Context,
        selection: GeminiContextPolicy.Selection,
    ): String = buildString {
        val sdf = SimpleDateFormat("EEEE, yyyy-MM-dd HH:mm", Locale.US)
        appendLine("Time: ${sdf.format(Date())}")
        val lunar = runCatching { LunarCalendar.today() }.getOrNull()
        if (lunar != null) {
            appendLine("VN Lunar date: ${lunar.day}/${lunar.month}${if (lunar.leap) " (leap)" else ""}")
        }
        if (selection.includeLocation) {
            val hasLoc = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasLoc) {
                val lm = context.getSystemService(LocationManager::class.java)
                val loc = runCatching {
                    lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                }.getOrNull()
                if (loc != null) {
                    appendLine(String.format(Locale.US, "GPS: %.5f, %.5f", loc.latitude, loc.longitude))
                }
            }
        }
        val vm = VmFeedReceiver.state.value
        if (vm.isFresh()) {
            appendLine("Speed: ${vm.speedKmh} km/h, Limit: ${vm.speedLimitKmh} km/h")
        }
        val now = CarServices.mediaOrNull()?.now?.value
        if (now != null && now.title.isNotBlank()) {
            appendLine("Now playing: ${now.title} - ${now.artist} (${if (now.playing) "playing" else "paused"})")
        }
        if (selection.includeAppsAndSites) {
            appendLine("Car screens: Home, Apps, Dashboard, Settings, Phone, Browser, Cinema, Weather, Media, ScreenSharing")
            val webMusicNames = WebMusic.enabled().map { it.name }
            if (webMusicNames.isNotEmpty()) {
                appendLine("Enabled WebMusic: ${webMusicNames.joinToString(", ")}")
            }
            val cinemaNames = Cinema.sites.value.take(8).map { it.name }
            if (cinemaNames.isNotEmpty()) {
                appendLine("Cinema sites: ${cinemaNames.joinToString(", ")}")
            }
            val shizukuPkgs = ShizukuHelper.selectedApps.value
            if (shizukuPkgs.isNotEmpty()) {
                val pm = context.packageManager
                val labels = shizukuPkgs.take(12).mapNotNull { pkg ->
                    runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
                }
                if (labels.isNotEmpty()) appendLine("Shizuku apps: ${labels.joinToString(", ")}")
            }
        }
        if (selection.includeNotifications) {
            val recentNotifs = CarNotifications.history.value.take(8)
            if (recentNotifs.isNotEmpty()) {
                appendLine("Recent notifications (newest first):")
                recentNotifs.forEach { n ->
                    val body = if (n.lines.isNotEmpty()) {
                        n.lines.takeLast(3).joinToString(" | ") { line ->
                            if (line.sender != null) "${line.sender}: ${line.text}" else line.text
                        }
                    } else {
                        n.text
                    }
                    appendLine("- [${n.appLabel}] ${n.title}: $body")
                }
            } else {
                appendLine("Recent notifications: none")
            }
        }
    }

    private class CallSuccess(
        val reply: GeminiResponseParser.ParsedReply,
        val searchGrounded: Boolean,
    )

    private class CallHttpError(
        val code: Int,
        val detail: String,
    )

    private val NETWORK_ERROR = Any()
}
