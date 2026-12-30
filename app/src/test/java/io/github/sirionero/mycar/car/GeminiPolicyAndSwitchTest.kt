package io.github.sirionero.mycar.car

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeminiPolicyAndSwitchTest {

    @Before
    fun setUp() {
        setStateFlow("_enabled", false)
        setStateFlow("_shareNotifications", false)
        setStateFlow("_apiKey", "test-api-key")
        setStateFlow("_voiceMode", GeminiVoiceMode.ALWAYS)
    }

    @After
    fun tearDown() {
        setStateFlow("_enabled", true)
        setStateFlow("_shareNotifications", false)
        setStateFlow("_apiKey", "")
        setStateFlow("_voiceMode", GeminiVoiceMode.AUTO)
    }

    @Test
    fun disabledSwitchBlocksEveryAutomaticPath() = runBlocking {
        assertFalse(GeminiBrain.ready)
        assertFalse(GeminiBrain.isReadyForSummary())
        assertFalse(GeminiBrain.wantsGeminiVoice(hasLocalVoice = false))
        assertFalse(GeminiBrain.wantsGeminiVoice(hasLocalVoice = true))
        assertFalse(GeminiBrain.refreshModels(context = null, force = false))
        assertNull(GeminiBrain.synthesizeSpeechForText("Xin chào"))
    }

    @Test
    fun shareNotificationsSwitchGatesSummaryEvenWhenGeminiEnabled() {
        setStateFlow("_enabled", true)
        setStateFlow("_shareNotifications", false)
        assertTrue(GeminiBrain.ready)
        assertFalse(GeminiBrain.isReadyForSummary())

        setStateFlow("_shareNotifications", true)
        assertTrue(GeminiBrain.isReadyForSummary())
    }

    @Test
    fun generalQuestionSendsMinimalContext() {
        val sel = GeminiContextPolicy.select("Giá xăng RON 95 hôm nay bao nhiêu?", shareNotifications = true)
        assertFalse(sel.includeNotifications)
        assertFalse(sel.includeLocation)
        assertFalse(sel.includeAppsAndSites)
    }

    @Test
    fun notificationQuestionRespectsShareNotificationsSwitch() {
        val offSel = GeminiContextPolicy.select("Có tin nhắn Zalo mới không?", shareNotifications = false)
        assertFalse(offSel.includeNotifications)
        assertFalse(offSel.includeLocation)
        assertFalse(offSel.includeAppsAndSites)

        val onSel = GeminiContextPolicy.select("Có tin nhắn Zalo mới không?", shareNotifications = true)
        assertTrue(onSel.includeNotifications)
        assertFalse(onSel.includeLocation)
        assertFalse(onSel.includeAppsAndSites)

        val enSel = GeminiContextPolicy.select("Who texted me?", shareNotifications = true)
        assertTrue(enSel.includeNotifications)
    }

    @Test
    fun locationQuestionIncludesOnlyLocation() {
        val viSel = GeminiContextPolicy.select("Trạm xăng gần đây nhất ở đâu?", shareNotifications = true)
        assertTrue(viSel.includeLocation)
        assertFalse(viSel.includeNotifications)
        assertFalse(viSel.includeAppsAndSites)

        val enSel = GeminiContextPolicy.select("Where is the nearest coffee shop?", shareNotifications = true)
        assertTrue(enSel.includeLocation)
        assertFalse(enSel.includeNotifications)
        assertFalse(enSel.includeAppsAndSites)
    }

    @Test
    fun openOrPlayCommandIncludesOnlyAppsAndSites() {
        val openVi = GeminiContextPolicy.select("Mở ứng dụng Cinema", shareNotifications = true)
        assertTrue(openVi.includeAppsAndSites)
        assertFalse(openVi.includeNotifications)
        assertFalse(openVi.includeLocation)

        val playEn = GeminiContextPolicy.select("Play Daft Punk", shareNotifications = true)
        assertTrue(playEn.includeAppsAndSites)
        assertFalse(playEn.includeNotifications)
        assertFalse(playEn.includeLocation)
    }

    @Test
    fun notificationAndLiveQuestionsAreExcludedFromHistory() {
        assertFalse(GeminiContextPolicy.shouldKeepInHistory("Đọc tin nhắn mới nhất"))
        assertFalse(GeminiContextPolicy.shouldKeepInHistory("Read my notifications"))
        assertFalse(GeminiContextPolicy.shouldKeepInHistory("Giá xăng hôm nay bao nhiêu?"))
        assertFalse(GeminiContextPolicy.shouldKeepInHistory("Giá vàng SJC hôm nay"))
        assertFalse(GeminiContextPolicy.shouldKeepInHistory("What is the weather in Hanoi?"))
        assertTrue(GeminiContextPolicy.shouldKeepInHistory("Giải thích ngắn về phanh ABS"))
        assertTrue(GeminiContextPolicy.shouldKeepInHistory("How does a turbocharger work?"))
    }

    @Test
    fun liveQueriesAreDetected() {
        assertTrue(GeminiContextPolicy.isLiveQuery("Giá xăng RON 95 hôm nay"))
        assertTrue(GeminiContextPolicy.isLiveQuery("Giá vàng hôm nay"))
        assertTrue(GeminiContextPolicy.isLiveQuery("Current gold price"))
        assertFalse(GeminiContextPolicy.isLiveQuery("Mở YouTube"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> setStateFlow(fieldName: String, value: T) {
        val field = GeminiBrain::class.java.getDeclaredField(fieldName)
        field.isAccessible = true
        (field.get(GeminiBrain) as MutableStateFlow<T>).value = value
    }
}
