package io.github.sirionero.mycar

import io.github.sirionero.mycar.car.TripCompass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripAndParkedCarTest {

    @Test
    fun compassCardinalHandlesWrapAround() {
        assertEquals("N", TripCompass.cardinal(0f))
        assertEquals("N", TripCompass.cardinal(359f))
        assertEquals("N", TripCompass.cardinal(-10f))
        assertEquals("NE", TripCompass.cardinal(45f))
        assertEquals("E", TripCompass.cardinal(90f))
        assertEquals("SE", TripCompass.cardinal(135f))
        assertEquals("S", TripCompass.cardinal(180f))
        assertEquals("SW", TripCompass.cardinal(225f))
        assertEquals("W", TripCompass.cardinal(270f))
        assertEquals("NW", TripCompass.cardinal(315f))
    }

    @Test
    fun tripFormattersFormatDistanceAndDuration() {
        assertEquals("0.0 km", TripCompass.formatDistanceKm(0f))
        assertEquals("12.4 km", TripCompass.formatDistanceKm(12_400f))
        assertEquals("0m", TripCompass.formatDuration(0L))
        assertEquals("15m", TripCompass.formatDuration(15 * 60_000L))
        assertEquals("1h 05m", TripCompass.formatDuration(65 * 60_000L))
    }

    @Test
    fun parkedSpotRoundTripsAndValidatesBounds() {
        val spot = ParkedSpot(10.77689, 106.70098, 1_700_000_000_000L, "My|Car")
        val decoded = ParkedSpot.decode(spot.encode())!!
        assertEquals(10.77689, decoded.lat, 1e-6)
        assertEquals(106.70098, decoded.lng, 1e-6)
        assertEquals(1_700_000_000_000L, decoded.savedAtMs)
        assertEquals("My Car", decoded.carName)
        assertTrue(decoded.walkMapsUri().contains("travelmode=walking"))

        assertNull(ParkedSpot.decode(""))
        assertNull(ParkedSpot.decode("bad|data|123"))
        assertNull(ParkedSpot.decode("999.0|106.0|123"))
    }
}
