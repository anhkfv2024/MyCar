package io.github.sirionero.mycar.vmfeed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VmFeedTest {
    @Test
    fun `isFresh respects moving 30s ttl`() {
        assertFalse(VmFeedState(speedKmh = 45, updatedAtMs = 0L).isFresh(nowMs = 10_000L))
        assertTrue(VmFeedState(speedKmh = 45, updatedAtMs = 10_000L).isFresh(nowMs = 10_000L))
        assertTrue(VmFeedState(speedKmh = 45, updatedAtMs = 10_000L).isFresh(nowMs = 40_000L))
        assertFalse(VmFeedState(speedKmh = 45, updatedAtMs = 10_000L).isFresh(nowMs = 40_001L))
    }

    @Test
    fun `isFresh keeps stationary feed alive for 5 minutes`() {
        assertTrue(VmFeedState(speedKmh = 0, updatedAtMs = 10_000L).isFresh(nowMs = 130_000L))
        assertTrue(VmFeedState(speedKmh = 3, updatedAtMs = 10_000L).isFresh(nowMs = 310_000L))
        assertFalse(VmFeedState(speedKmh = 0, updatedAtMs = 10_000L).isFresh(nowMs = 310_001L))
    }

    @Test
    fun `isFresh tolerates slight negative clock skew`() {
        assertTrue(VmFeedState(speedKmh = 40, updatedAtMs = 10_000L).isFresh(nowMs = 8_500L))
        assertFalse(VmFeedState(speedKmh = 40, updatedAtMs = 10_000L).isFresh(nowMs = 7_999L))
    }

    @Test
    fun `formatAlertDistance formats meters and kilometers`() {
        assertEquals("", formatAlertDistance(0))
        assertEquals("", formatAlertDistance(-50))
        assertEquals("250 m", formatAlertDistance(250))
        assertEquals("999 m", formatAlertDistance(999))
        assertEquals("1.0 km", formatAlertDistance(1000))
        assertEquals("1.5 km", formatAlertDistance(1500))
    }

    @Test
    fun `bubbleSize fromId resolves known and unknown ids`() {
        assertEquals(VmBubbleSize.SMALL, VmBubbleSize.fromId("small"))
        assertEquals(VmBubbleSize.MEDIUM, VmBubbleSize.fromId("medium"))
        assertEquals(VmBubbleSize.LARGE, VmBubbleSize.fromId("large"))
        assertEquals(VmBubbleSize.MEDIUM, VmBubbleSize.fromId("unknown"))
    }

    @Test
    fun `bubbleStyle fromId resolves known and unknown ids`() {
        assertEquals(VmBubbleStyle.COMPACT, VmBubbleStyle.fromId("compact"))
        assertEquals(VmBubbleStyle.VERTICAL, VmBubbleStyle.fromId("vertical"))
        assertEquals(VmBubbleStyle.HORIZONTAL, VmBubbleStyle.fromId("horizontal"))
        assertEquals(VmBubbleStyle.CARD, VmBubbleStyle.fromId("card"))
        assertEquals(VmBubbleStyle.CARD, VmBubbleStyle.fromId("unknown"))
    }

    @Test
    fun `isEffectiveOverspeed respects tolerance and falls back to flag`() {
        assertFalse(VmFeedState(speedKmh = 60, speedLimitKmh = 60, overspeed = false).isEffectiveOverspeed(0))
        assertTrue(VmFeedState(speedKmh = 61, speedLimitKmh = 60, overspeed = false).isEffectiveOverspeed(0))
        assertFalse(VmFeedState(speedKmh = 63, speedLimitKmh = 60, overspeed = true).isEffectiveOverspeed(3))
        assertTrue(VmFeedState(speedKmh = 64, speedLimitKmh = 60, overspeed = false).isEffectiveOverspeed(3))
        assertFalse(VmFeedState(speedKmh = 65, speedLimitKmh = 60, overspeed = true).isEffectiveOverspeed(5))
        assertTrue(VmFeedState(speedKmh = 66, speedLimitKmh = 60, overspeed = true).isEffectiveOverspeed(5))
        // Fallback to raw flag when limit or speed is unavailable
        assertTrue(VmFeedState(speedKmh = 0, speedLimitKmh = 0, overspeed = true).isEffectiveOverspeed(5))
        assertFalse(VmFeedState(speedKmh = 0, speedLimitKmh = 0, overspeed = false).isEffectiveOverspeed(5))
    }
}
