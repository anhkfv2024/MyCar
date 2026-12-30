package io.github.sirionero.mycar.car

import android.content.Context
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.speech.VoiceLanguage
import io.github.sirionero.mycar.speech.VoiceLanguages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Customizable quick-question chips shown in [AssistantOverlay] when the driver taps the mic.
 * Stored as newline-separated text in [AppSettings]; falls back to built-in defaults when empty.
 */
object QuickQuestions {
    private const val KEY_QUESTIONS = "assistant_quick_questions"
    const val MAX_ITEMS = 12

    val DEFAULT_VI = listOf(
        "Tìm cây xăng gần nhất",
        "Tìm trạm sạc gần nhất",
        "Tìm quán ăn gần đây",
        "Giá xăng hôm nay",
        "Thời tiết hôm nay",
        "Mấy giờ rồi?",
    )

    val DEFAULT_EN = listOf(
        "Find the nearest gas station",
        "Find the nearest EV charger",
        "Find nearby restaurants",
        "Fuel prices today",
        "Weather today",
        "What time is it?",
    )

    private val _questions = MutableStateFlow(emptyList<String>())
    val questions: StateFlow<List<String>> = _questions.asStateFlow()

    fun init(context: Context) {
        val raw = AppSettings.getString(context.applicationContext, KEY_QUESTIONS, "")
        _questions.value = parse(raw)
    }

    /** Returns the user's custom list if saved, otherwise the localized defaults. */
    fun effective(custom: List<String>, isVi: Boolean): List<String> =
        custom.ifEmpty { if (isVi) DEFAULT_VI else DEFAULT_EN }

    fun effectiveFor(context: Context): List<String> =
        effective(_questions.value, VoiceLanguages.current(context) == VoiceLanguage.VI)

    fun add(context: Context, text: String) {
        val isVi = VoiceLanguages.current(context) == VoiceLanguage.VI
        val base = effective(_questions.value, isVi)
        val updated = addToList(base, text)
        if (updated == _questions.value) return
        save(context, updated)
    }

    fun remove(context: Context, text: String) {
        val isVi = VoiceLanguages.current(context) == VoiceLanguage.VI
        val base = effective(_questions.value, isVi)
        val updated = base.filterNot { it == text }
        save(context, updated)
    }

    fun resetDefaults(context: Context) {
        save(context, emptyList())
    }

    private fun save(context: Context, list: List<String>) {
        _questions.value = list
        AppSettings.putString(context.applicationContext, KEY_QUESTIONS, serialize(list))
    }

    internal fun parse(raw: String): List<String> = raw
        .lineSequence()
        .map { it.trim().replace(Regex("\\s+"), " ") }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .take(MAX_ITEMS)
        .toList()

    internal fun serialize(list: List<String>): String =
        list.joinToString("\n") { it.replace('\n', ' ').trim() }

    internal fun addToList(current: List<String>, rawText: String): List<String> {
        val clean = rawText.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return current
        if (current.any { it.equals(clean, ignoreCase = true) }) return current
        return (current + clean).take(MAX_ITEMS)
    }
}
