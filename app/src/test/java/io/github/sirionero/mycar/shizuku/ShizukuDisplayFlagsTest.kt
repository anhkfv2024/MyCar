package io.github.sirionero.mycar.shizuku

import java.lang.reflect.InvocationTargetException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuDisplayFlagsTest {

    @Test
    fun api34TiersPutTrustedOwnFocusFirstAndOmitRotateAndDestroy() {
        val tiers = ShizukuDisplayFlags.tiers(sdkInt = 34, skipTrusted = false)
        val expectedFirst = ShizukuDisplayFlags.BASE or
            ShizukuDisplayFlags.TRUSTED or
            ShizukuDisplayFlags.OWN_DISPLAY_GROUP or
            ShizukuDisplayFlags.ALWAYS_UNLOCKED or
            ShizukuDisplayFlags.TOUCH_FEEDBACK_DISABLED or
            ShizukuDisplayFlags.OWN_FOCUS or
            ShizukuDisplayFlags.STEAL_TOP_FOCUS_DISABLED

        assertEquals(expectedFirst, tiers.first())
        assertEquals(0, tiers.last() and ShizukuDisplayFlags.TRUSTED)
        assertTrue(tiers.size == 6)

        tiers.forEach { flags ->
            assertEquals(
                "ROTATES_WITH_CONTENT must stay off for 1:1 car touch coordinates",
                0,
                flags and ShizukuDisplayFlags.ROTATES_WITH_CONTENT,
            )
            assertEquals(
                "DESTROY_CONTENT_ON_REMOVAL must stay off so nav routes survive close",
                0,
                flags and ShizukuDisplayFlags.DESTROY_CONTENT_ON_REMOVAL,
            )
        }
    }

    @Test
    fun skipTrustedReturnsOnlyUntrustedTiers() {
        val tiers = ShizukuDisplayFlags.tiers(sdkInt = 34, skipTrusted = true)
        assertTrue(tiers.isNotEmpty())
        tiers.forEach { flags ->
            assertEquals(0, flags and ShizukuDisplayFlags.TRUSTED)
        }
    }

    @Test
    fun isTrustedDeniedDetectsWrappedSecurityException() {
        val sec = SecurityException("Requires ADD_TRUSTED_DISPLAY permission to create a trusted virtual display.")
        val wrapped = InvocationTargetException(sec)

        assertTrue(ShizukuDisplayFlags.isTrustedDenied(ShizukuDisplayFlags.BASE or ShizukuDisplayFlags.TRUSTED, wrapped))
        assertFalse(ShizukuDisplayFlags.isTrustedDenied(ShizukuDisplayFlags.BASE, wrapped))
        assertFalse(
            ShizukuDisplayFlags.isTrustedDenied(
                ShizukuDisplayFlags.BASE or ShizukuDisplayFlags.TRUSTED,
                SecurityException("other permission denied"),
            ),
        )
    }

    @Test
    fun splitRatioCyclingAndFormatting() {
        assertEquals(0.6f, ShizukuVirtualDisplay.nextSplitRatio(0.5f), 0.001f)
        assertEquals(0.7f, ShizukuVirtualDisplay.nextSplitRatio(0.6f), 0.001f)
        assertEquals(0.4f, ShizukuVirtualDisplay.nextSplitRatio(0.7f), 0.001f)
        assertEquals(0.5f, ShizukuVirtualDisplay.nextSplitRatio(0.4f), 0.001f)

        assertEquals("50:50", ShizukuVirtualDisplay.formatSplitRatio(0.5f))
        assertEquals("60:40", ShizukuVirtualDisplay.formatSplitRatio(0.6f))
        assertEquals("70:30", ShizukuVirtualDisplay.formatSplitRatio(0.7f))
        assertEquals("40:60", ShizukuVirtualDisplay.formatSplitRatio(0.4f))
    }
}
