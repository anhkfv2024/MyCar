package io.github.sirionero.mycar.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickQuestionsTest {

    @Test
    fun effectiveFallsBackToLocalizedDefaultsWhenEmpty() {
        assertEquals(QuickQuestions.DEFAULT_VI, QuickQuestions.effective(emptyList(), isVi = true))
        assertEquals(QuickQuestions.DEFAULT_EN, QuickQuestions.effective(emptyList(), isVi = false))
    }

    @Test
    fun parseTrimsDeduplicatesAndCapsMaxItems() {
        val raw = (listOf("  Giá xăng   hôm nay ", "giá xăng hôm nay", "", "   ") +
            (1..15).map { "Câu hỏi $it" }).joinToString("\n")
        val parsed = QuickQuestions.parse(raw)
        assertEquals(QuickQuestions.MAX_ITEMS, parsed.size)
        assertEquals("Giá xăng hôm nay", parsed.first())
    }

    @Test
    fun serializeAndParseRoundTrip() {
        val items = listOf("Giá vàng hôm nay", "Mở YouTube", "Thời tiết Hà Nội")
        assertEquals(items, QuickQuestions.parse(QuickQuestions.serialize(items)))
    }

    @Test
    fun addToListIgnoresBlankAndDuplicateEntries() {
        val base = listOf("Thời tiết hôm nay")
        assertEquals(base, QuickQuestions.addToList(base, "   "))
        assertEquals(base, QuickQuestions.addToList(base, "thời tiết hôm nay"))
        val added = QuickQuestions.addToList(base, "  Mở   nhạc Bolero ")
        assertEquals(listOf("Thời tiết hôm nay", "Mở nhạc Bolero"), added)
        assertTrue(QuickQuestions.addToList(List(QuickQuestions.MAX_ITEMS) { "Q$it" }, "Extra").size == QuickQuestions.MAX_ITEMS)
    }
}
