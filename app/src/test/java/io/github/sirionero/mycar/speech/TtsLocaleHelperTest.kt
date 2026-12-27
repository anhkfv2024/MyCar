package io.github.sirionero.mycar.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsLocaleHelperTest {

    @Test
    fun detectReplyLanguageDetectsVietnameseAndAvoidsChineseForLatinText() {
        assertEquals(
            VoiceLanguage.VI,
            TtsLocaleHelper.detectReplyLanguage("Đang chỉ đường tới quán cà phê gần đây.", VoiceLanguage.ZH),
        )
        assertEquals(
            VoiceLanguage.VI,
            TtsLocaleHelper.detectReplyLanguage("Mình đã mở nhạc cho bạn rồi.", VoiceLanguage.EN),
        )
        assertEquals(
            VoiceLanguage.EN,
            TtsLocaleHelper.detectReplyLanguage("Navigating to the coffee shop now.", VoiceLanguage.ZH),
        )
        assertEquals(
            VoiceLanguage.VI,
            TtsLocaleHelper.detectReplyLanguage("Tin nhắn từ Minh: hẹn gặp", VoiceLanguage.EN),
        )
        assertEquals(
            VoiceLanguage.VI,
            TtsLocaleHelper.detectReplyLanguage("tìm quán cà phê", VoiceLanguage.EN),
        )
        assertEquals(
            VoiceLanguage.ZH,
            TtsLocaleHelper.detectReplyLanguage("正在为您导航到最近的加油站。", VoiceLanguage.ZH),
        )
    }

    @Test
    fun looksVietnameseMatchesDiacriticsAndCommonWords() {
        assertTrue(TtsLocaleHelper.looksVietnamese("tìm quán phở gần đây"))
        assertTrue(TtsLocaleHelper.looksVietnamese("mở bài hát mới"))
        assertTrue(TtsLocaleHelper.looksVietnamese("chỉ đường về nhà"))
        assertFalse(TtsLocaleHelper.looksVietnamese("Find Tim near the cafe"))
        assertFalse(TtsLocaleHelper.looksVietnamese("Play some jazz music"))
    }

    @Test
    fun rankEnginePackagesPrefersGoogleBeforeChineseOemEngines() {
        val ranked = TtsLocaleHelper.rankEnginePackages(
            installed = listOf(
                "com.xiaomi.mibrain.speech",
                "com.vivo.tts",
                "com.example.customtts",
                "com.google.android.tts",
                "com.samsung.SMT",
            ),
            excluded = setOf("com.samsung.SMT"),
        )
        assertEquals(
            listOf(
                "com.google.android.tts",
                "com.example.customtts",
                "com.xiaomi.mibrain.speech",
                "com.vivo.tts",
            ),
            ranked,
        )
    }
}
