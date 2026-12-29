package io.github.sirionero.mycar.car

import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pure-JVM helpers for compass heading and trip formatting. */
object TripCompass {
    private val CARDINALS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    fun cardinal(bearingDeg: Float): String {
        val norm = ((bearingDeg % 360f) + 360f) % 360f
        val idx = (((norm + 22.5f) / 45f).toInt()) % CARDINALS.size
        return CARDINALS[idx]
    }

    fun formatDistanceKm(meters: Float): String {
        val km = (meters / 1000f).coerceAtLeast(0f)
        return String.format(Locale.US, "%.1f km", km)
    }

    fun formatDuration(elapsedMs: Long): String {
        val totalMin = (elapsedMs / 60_000L).coerceAtLeast(0L)
        val h = totalMin / 60L
        val m = totalMin % 60L
        return if (h > 0L) "${h}h ${m.toString().padStart(2, '0')}m" else "${m}m"
    }
}

/** Lightweight in-memory trip computer fed by active GPS updates (zero extra polling). */
object TripTracker {
    data class State(
        val distanceMeters: Float = 0f,
        val startedAtMs: Long = 0L,
        val maxSpeedKmh: Int = 0,
        val bearingDeg: Float? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var lastLat: Double? = null
    private var lastLng: Double? = null

    fun onLocation(lat: Double, lng: Double, speedKmh: Int, bearing: Float?, nowMs: Long) {
        val cur = _state.value
        val started = if (cur.startedAtMs == 0L) nowMs else cur.startedAtMs
        var delta = 0f
        val pLat = lastLat
        val pLng = lastLng
        if (pLat != null && pLng != null) {
            val d = haversineMeters(pLat, pLng, lat, lng)
            // Ignore GPS jitter while parked or impossible single-step jumps.
            if (d in 3.0..500.0) delta = d.toFloat()
        }
        lastLat = lat
        lastLng = lng
        val nextBearing = bearing?.takeIf { it.isFinite() && speedKmh >= 5 } ?: cur.bearingDeg
        _state.value = State(
            distanceMeters = cur.distanceMeters + delta,
            startedAtMs = started,
            maxSpeedKmh = maxOf(cur.maxSpeedKmh, speedKmh),
            bearingDeg = nextBearing,
        )
    }

    fun reset(nowMs: Long = System.currentTimeMillis()) {
        lastLat = null
        lastLng = null
        _state.value = State(startedAtMs = nowMs)
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }
}
