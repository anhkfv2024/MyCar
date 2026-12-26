package io.github.sirionero.mycar.car

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.SystemClock
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.notify.CarNotifications
import io.github.sirionero.mycar.speech.VoiceFocus
import io.github.sirionero.mycar.vmfeed.VmFeedReceiver
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Pure-JVM parser and JSON encoder for Gemini `generateContent` REST payloads.
 * Avoids `org.json` so JVM unit tests run reliably with `isReturnDefaultValues = true`.
 */
internal object GeminiResponseParser {

    enum class ActionType {
        NONE,
        NAVIGATE,
        PLAY_MEDIA,
        PAUSE_MEDIA,
        RESUME_MEDIA,
        NEXT_TRACK,
        PREVIOUS_TRACK,
        OPEN_APP;

        companion object {
            fun fromWire(raw: String): ActionType = when (raw.trim().lowercase(Locale.US)) {
                "navigate", "nav", "directions" -> NAVIGATE
                "play_media", "play", "play_music" -> PLAY_MEDIA
                "pause_media", "pause", "stop_media" -> PAUSE_MEDIA
                "resume_media", "resume", "continue" -> RESUME_MEDIA
                "next_track", "next", "skip" -> NEXT_TRACK
                "previous_track", "previous", "prev" -> PREVIOUS_TRACK
                "open_app", "open", "launch_app" -> OPEN_APP
                else -> NONE
            }
        }
    }

    data class ParsedReply(
        val speech: String,
        val action: ActionType = ActionType.NONE,
        val target: String = "",
    )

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

    /** Extracts the assistant response from a Gemini REST `candidates[0].content.parts[0].text` body. */
    fun parseApiEnvelope(httpBody: String): ParsedReply? {
        val text = extractFirstTextField(httpBody) ?: return null
        return parseModelText(text)
    }

    fun parseModelText(rawText: String): ParsedReply? {
        var cleaned = rawText.trim()
        if (cleaned.isEmpty()) return null
        val fence = Regex("""^```(?:json)?\s*(.*?)\s*```$""", RegexOption.DOT_MATCHES_ALL).matchEntire(cleaned)
        if (fence != null) cleaned = fence.groupValues[1].trim()

        if (cleaned.startsWith("{")) {
            val speech = findJsonStringField(cleaned, "speech")
            val actionRaw = findJsonStringField(cleaned, "action").orEmpty()
            val target = findJsonStringField(cleaned, "target").orEmpty().trim()
            if (!speech.isNullOrBlank()) {
                return ParsedReply(
                    speech = stripMarkdown(speech),
                    action = ActionType.fromWire(actionRaw),
                    target = target,
                )
            }
        }
        return ParsedReply(speech = stripMarkdown(cleaned), action = ActionType.NONE, target = "")
    }

    private fun extractFirstTextField(json: String): String? {
        val partsIdx = json.indexOf("\"parts\"")
        val searchFrom = if (partsIdx >= 0) partsIdx else 0
        return findJsonStringField(json, "text", searchFrom)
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

/**
 * Direct Gemini AI voice assistant brain for MyCar: answers natural Vietnamese/multilingual queries,
 * summarizes recent Zalo/Messenger/SMS notifications, and dispatches car actions (navigate, media,
 * open apps) using live vehicle/GPS/notification context.
 */
object GeminiBrain {

    private const val KEY_ENABLED = "gemini_assistant_enabled"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_MODEL = "gemini_model"
    private const val DEFAULT_MODEL = "gemini-2.5-flash"
    private const val FOLLOW_ON_MS = 5 * 60_000L
    private const val MAX_HISTORY_TURNS = 6
    private const val TIMEOUT_S = 15L
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    val MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash",
    )

    private var app: Context? = null

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _model = MutableStateFlow(DEFAULT_MODEL)
    val model: StateFlow<String> = _model.asStateFlow()

    val ready: Boolean get() = _enabled.value && _apiKey.value.isNotBlank()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    private val history = ArrayDeque<Pair<String, String>>()
    private var lastAt = 0L

    fun init(context: Context) {
        val ctx = context.applicationContext.also { app = it }
        _enabled.value = AppSettings.getString(ctx, KEY_ENABLED, "true") != "false"
        _apiKey.value = AppSettings.getString(ctx, KEY_API_KEY, "").trim()
        val savedModel = AppSettings.getString(ctx, KEY_MODEL, DEFAULT_MODEL)
        _model.value = if (savedModel in MODELS) savedModel else DEFAULT_MODEL
    }

    fun setEnabled(context: Context, on: Boolean) {
        _enabled.value = on
        AppSettings.putString(context.applicationContext, KEY_ENABLED, on.toString())
    }

    fun setApiKey(context: Context, key: String) {
        val clean = key.trim()
        _apiKey.value = clean
        AppSettings.putString(context.applicationContext, KEY_API_KEY, clean)
    }

    fun setModel(context: Context, modelId: String) {
        val chosen = if (modelId in MODELS) modelId else DEFAULT_MODEL
        _model.value = chosen
        AppSettings.putString(context.applicationContext, KEY_MODEL, chosen)
    }

    suspend fun ask(
        context: Context,
        navigator: CarNavigator,
        frame: CarEnvironment.Frame,
        heard: String,
    ): String? {
        val key = _apiKey.value
        if (!_enabled.value || key.isBlank()) return null

        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastAt >= FOLLOW_ON_MS) {
            history.clear()
        }

        val systemPrompt = buildSystemPrompt(context.applicationContext)
        val bodyJson = buildRequestJson(systemPrompt, heard)
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/${_model.value}:generateContent"

        val parsed = try {
            withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("x-goog-api-key", key)
                    .post(bodyJson.toRequestBody(JSON_MEDIA))
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (!response.isSuccessful) {
                        MyCarLog.w("gemini: HTTP ${response.code}")
                        return@withContext null
                    }
                    GeminiResponseParser.parseApiEnvelope(raw)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MyCarLog.w("gemini: request failed: ${e.message}")
            return AssistantLanguage.answer("I couldn't reach Gemini right now.")
        }

        if (parsed == null) {
            return AssistantLanguage.answer("Gemini didn't answer.")
        }

        lastAt = SystemClock.elapsedRealtime()
        history.addLast("user" to heard)
        history.addLast("model" to parsed.speech)
        while (history.size > MAX_HISTORY_TURNS) {
            history.removeFirst()
        }

        if (parsed.action != GeminiResponseParser.ActionType.NONE) {
            executeAction(context.applicationContext, navigator, frame, parsed)
        }
        return parsed.speech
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
                    withContext(Dispatchers.Main) {
                        AssistantCommands.handle(context, navigator, frame, "play ${reply.target}")
                    }
                }
            }
            GeminiResponseParser.ActionType.PAUSE_MEDIA -> {
                withContext(Dispatchers.Main) {
                    CarServices.media.pause()
                    VoiceFocus.afterRelease(CarServices.media.pauseLater())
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
                    withContext(Dispatchers.Main) {
                        AssistantCommands.handle(context, navigator, frame, "open ${reply.target}")
                    }
                }
            }
        }
    }

    private fun buildRequestJson(systemPrompt: String, heard: String): String = buildString {
        append("{\"system_instruction\":{\"parts\":[{\"text\":")
        append(GeminiResponseParser.jsonQuote(systemPrompt))
        append("}]},\"contents\":[")
        history.forEach { (role, text) ->
            append("{\"role\":")
            append(GeminiResponseParser.jsonQuote(role))
            append(",\"parts\":[{\"text\":")
            append(GeminiResponseParser.jsonQuote(text))
            append("}]},")
        }
        append("{\"role\":\"user\",\"parts\":[{\"text\":")
        append(GeminiResponseParser.jsonQuote(heard))
        append("}]}],\"generationConfig\":{\"temperature\":0.4,\"responseMimeType\":\"application/json\"}}")
    }

    private fun buildSystemPrompt(context: Context): String {
        val ctxBlock = buildContextBlock(context)
        val lang = AssistantLanguage.language.code
        return """
You are MyCar's concise in-car voice assistant. Always reply in language "$lang" (prefer natural Vietnamese if "vi").
Keep "speech" short (1-3 spoken sentences, no markdown, friendly for driving).
Always output valid JSON with exactly these fields:
{"speech":"spoken answer","action":"none|navigate|play_media|pause_media|resume_media|next_track|previous_track|open_app","target":"destination/song/app or empty string"}
Use "navigate" with a clear place/address query when the driver asks to find or go to a place.
Use "speech" to summarize notifications when asked about recent Zalo/Messenger/SMS messages.

Live car context:
$ctxBlock
        """.trimIndent()
    }

    private fun buildContextBlock(context: Context): String = buildString {
        val sdf = SimpleDateFormat("EEEE, yyyy-MM-dd HH:mm", Locale.US)
        appendLine("Time: ${sdf.format(Date())}")
        val lunar = runCatching { LunarCalendar.today() }.getOrNull()
        if (lunar != null) {
            appendLine("VN Lunar date: ${lunar.day}/${lunar.month}${if (lunar.leap) " (leap)" else ""}")
        }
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
        val vm = VmFeedReceiver.state.value
        if (vm.isFresh()) {
            appendLine("Speed: ${vm.speedKmh} km/h, Limit: ${vm.speedLimitKmh} km/h")
        }
        val now = CarServices.media.now.value
        if (now.title.isNotBlank()) {
            appendLine("Now playing: ${now.title} - ${now.artist} (${if (now.playing) "playing" else "paused"})")
        }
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
