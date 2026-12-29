package io.github.sirionero.mycar.speech

import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Smart reply language detection and Android local TTS engine/voice selection.
 * Prevents Chinese domestic ROM default TTS engines (XiaoAi, Vivo, Breeno, iFlytek, etc.)
 * from reading Vietnamese or English replies aloud with a Chinese voice when another engine
 * (such as Google Speech Recognition & Synthesis) is installed.
 */
object TtsLocaleHelper {

    private val PREFERRED_ORDER = listOf(
        "com.google.android.tts",
        "com.samsung.SMT",
        "org.k2fsa.sherpa.onnx.tts.engine",
        "org.rhvoice.rhvoice",
        "com.acapelagroup.android.tts",
        "com.reecedunn.espeak",
    )

    private val CHINESE_OEM_ENGINES = setOf(
        "com.xiaomi.mibrain.speech",
        "com.vivo.tts",
        "com.vivo.ai.copilot",
        "com.vivo.assistant",
        "com.vivo.agent",
        "com.iqoo.tts",
        "com.coloros.speechassist",
        "com.heytap.speechassist",
        "com.iflytek.speechcloud",
        "com.iflytek.tts",
        "com.baidu.duersdk.opensdk",
        "com.sogou.speech",
        "com.huawei.hiai",
    )

    private val VIETNAMESE_COMMON_WORDS = Regex(
        """(?:^|[^\p{L}\p{N}])(tìm|chỉ đường|đường|quán|gần đây|tin nhắn|tóm tắt|mở|bài hát|nhạc|thời tiết|mấy giờ)(?:$|[^\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE,
    )

    private val preferredByLang = ConcurrentHashMap<String, String>()
    private val unsupportedByLang = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    fun isChineseOemEngine(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return pkg in CHINESE_OEM_ENGINES ||
            pkg.startsWith("com.vivo.") ||
            pkg.startsWith("com.iqoo.") ||
            pkg.startsWith("com.iflytek.")
    }

    /**
     * When the system default engine is a Chinese OEM engine and we need a non-Chinese language
     * (e.g. Vietnamese), pick a non-OEM installed engine immediately instead of waiting for a
     * failed speak call.
     */
    fun preferredNonOemEngine(
        currentPkg: String?,
        langCode: String,
        installed: List<String>,
        excluded: Set<String> = emptySet(),
    ): String? {
        if (langCode.equals("zh", ignoreCase = true)) return null
        if (!isChineseOemEngine(currentPkg)) return null
        return rankEnginePackages(installed, excluded)
            .firstOrNull { !isChineseOemEngine(it) && it != currentPkg }
    }

    fun looksVietnamese(text: String): Boolean {
        if (text.any { it in "đĐăĂơƠưƯ" || it in '\u1EA0'..'\u1EF9' }) return true
        return VIETNAMESE_COMMON_WORDS.containsMatchIn(text)
    }

    fun detectReplyLanguage(text: String, fallback: VoiceLanguage): VoiceLanguage {
        if (text.any { it in "đĐăĂơƠưƯ" || it in '\u1EA0'..'\u1EF9' }) return VoiceLanguage.VI
        val hasHan = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
        if (fallback == VoiceLanguage.ZH && hasHan) return VoiceLanguage.ZH
        if (looksVietnamese(text)) return VoiceLanguage.VI
        val hasLatin = text.any { it in 'a'..'z' || it in 'A'..'Z' }
        if (fallback == VoiceLanguage.ZH && hasLatin && !hasHan) {
            return VoiceLanguage.EN
        }
        return fallback
    }

    fun rankEnginePackages(installed: List<String>, excluded: Set<String>): List<String> =
        installed
            .filter { it.isNotBlank() && it !in excluded }
            .distinct()
            .sortedBy { pkg ->
                val known = PREFERRED_ORDER.indexOf(pkg)
                when {
                    known >= 0 -> known
                    !isChineseOemEngine(pkg) -> 100
                    else -> 200
                }
            }

    fun preferredEngine(langCode: String): String? =
        preferredByLang[langCode.lowercase(Locale.US)]

    fun recordPreferredEngine(langCode: String, pkg: String) {
        if (pkg.isBlank()) return
        preferredByLang[langCode.lowercase(Locale.US)] = pkg
    }

    fun markUnsupported(langCode: String, pkg: String?) {
        if (pkg.isNullOrBlank()) return
        val code = langCode.lowercase(Locale.US)
        unsupportedByLang.add(code to pkg)
        preferredByLang.remove(code, pkg)
    }

    fun excludedFor(langCode: String): Set<String> {
        val code = langCode.lowercase(Locale.US)
        return unsupportedByLang.filter { it.first == code }.map { it.second }.toSet()
    }

    fun nextCandidateEngine(engine: TextToSpeech, currentPkg: String?, langCode: String): String? {
        val code = langCode.lowercase(Locale.US)
        markUnsupported(code, currentPkg)
        val installed = runCatching { engine.engines }.getOrNull().orEmpty().map { it.name }
        val excluded = excludedFor(code)
        return rankEnginePackages(installed, excluded).firstOrNull()
    }

    fun applyLocaleAndVoice(engine: TextToSpeech, locale: Locale): Int {
        val res = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val matchingInstalled = voices
            .filter { v ->
                v.locale?.language.equals(locale.language, ignoreCase = true) &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features.orEmpty()
            }
            .sortedWith(
                compareByDescending<android.speech.tts.Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality },
            )

        // When the engine enumerates voices, trust only an actual installed voice matching the
        // target language. CN OEM engines (vivo/iQOO) and Google TTS without vi-VN data may
        // return LANG_AVAILABLE while still speaking with an English or Chinese voice.
        if (voices.isNotEmpty()) {
            val best = matchingInstalled.firstOrNull() ?: return TextToSpeech.LANG_NOT_SUPPORTED
            val currentVoice = runCatching { engine.voice }.getOrNull()
            val currentOk = currentVoice != null &&
                currentVoice.locale?.language.equals(locale.language, ignoreCase = true) &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in currentVoice.features.orEmpty()
            if (currentOk && res >= TextToSpeech.LANG_AVAILABLE) {
                return res
            }
            return if (runCatching { engine.setVoice(best) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
                TextToSpeech.LANG_AVAILABLE
            } else {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
        }

        // Engine does not expose a voice list: only accept setLanguage when current voice
        // does not contradict the requested language.
        val currentVoice = runCatching { engine.voice }.getOrNull()
        return if (res >= TextToSpeech.LANG_AVAILABLE &&
            (currentVoice?.locale == null || currentVoice.locale.language.equals(locale.language, ignoreCase = true))
        ) {
            res
        } else {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
    }
}
