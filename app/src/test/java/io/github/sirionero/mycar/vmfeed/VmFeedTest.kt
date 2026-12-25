package io.github.sirionero.mycar.vmfeed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VmFeedTest {
    @Test
    fun `isFresh respects 30s ttl`() {
        assertFalse(VmFeedState(updatedAtMs = 0L).isFresh(nowMs = 10_000L))
        assertTrue(VmFeedState(updatedAtMs = 10_000L).isFresh(nowMs = 10_000L))
        assertTrue(VmFeedState(updatedAtMs = 10_000L).isFresh(nowMs = 40_000L))
        assertFalse(VmFeedState(updatedAtMs = 10_000L).isFresh(nowMs = 40_001L))
        assertFalse(VmFeedState(updatedAtMs = 20_000L).isFresh(nowMs = 10_000L))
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
}
