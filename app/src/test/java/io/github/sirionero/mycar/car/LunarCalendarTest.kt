package io.github.sirionero.mycar.car

import org.junit.Assert.assertEquals
import org.junit.Test

class LunarCalendarTest {
    @Test
    fun knownVietnameseLunarDates() {
        // Tet 2025: 2025-01-29 -> 1/1/2025
        assertEquals(LunarDate(1, 1, 2025, leap = false), LunarCalendar.fromSolar(29, 1, 2025))
        // Tet 2026: 2026-02-17 -> 1/1/2026
        assertEquals(LunarDate(1, 1, 2026, leap = false), LunarCalendar.fromSolar(17, 2, 2026))
        // Mid-Autumn 2025: 2025-10-06 -> 15/8/2025
        assertEquals(LunarDate(15, 8, 2025, leap = false), LunarCalendar.fromSolar(6, 10, 2025))
        // 2026-12-23 -> 15/11/2026
        assertEquals(LunarDate(15, 11, 2026, leap = false), LunarCalendar.fromSolar(23, 12, 2026))
    }
}
