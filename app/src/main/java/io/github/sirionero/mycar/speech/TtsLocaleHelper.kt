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
        "com.coloros.speechassist",
        "com.heytap.speechassist",
        "com.iflytek.speechcloud",
        "com.huawei.hiai",
    )

    private val VIETNAMESE_COMMON_WORDS = Regex(
        """(?:^|[^\p{L}\p{N}])(tìm|chỉ đường|đường|quán|gần đây|tin nhắn|tóm tắt|mở|bài hát|nhạc|thời tiết|mấy giờ)(?:$|[^\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE,
    )

    private val preferredByLang = ConcurrentHashMap<String, String>()
    private val unsupportedByLang = ConcurrentHashMap.newKeySet<Pair<String, String>>()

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
                    pkg !in CHINESE_OEM_ENGINES -> 100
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

    fun nextCandidateEngine(engine: TextToSpeech, currentPkg: String?, langCode: String): String? {
        val code = langCode.lowercase(Locale.US)
        markUnsupported(code, currentPkg)
        val installed = runCatching { engine.engines }.getOrNull().orEmpty().map { it.name }
        val excluded = unsupportedByLang.filter { it.first == code }.map { it.second }.toSet()
        return rankEnginePackages(installed, excluded).firstOrNull()
    }

    fun applyLocaleAndVoice(engine: TextToSpeech, locale: Locale): Int {
        val res = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        val currentVoice = runCatching { engine.voice }.getOrNull()
        if (res >= TextToSpeech.LANG_AVAILABLE &&
            (currentVoice?.locale == null || currentVoice.locale.language.equals(locale.language, ignoreCase = true))
        ) {
            return res
        }
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val best = voices
            .filter { v ->
                v.locale?.language.equals(locale.language, ignoreCase = true) &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features.orEmpty()
            }
            .sortedWith(
                compareByDescending<android.speech.tts.Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality },
            )
            .firstOrNull()
        return if (best != null && runCatching { engine.setVoice(best) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
            TextToSpeech.LANG_AVAILABLE
        } else {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
    }
}
