package io.github.sirionero.mycar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ParkedSpot(
    val lat: Double,
    val lng: Double,
    val savedAtMs: Long,
    val carName: String = "",
) {
    fun coordsLabel(): String = String.format(Locale.US, "%.5f, %.5f", lat, lng)

    fun walkMapsUri(): String =
        String.format(Locale.US, "https://www.google.com/maps/dir/?api=1&destination=%.6f,%.6f&travelmode=walking", lat, lng)

    fun shareText(): String =
        "${coordsLabel()}\n${walkMapsUri()}"

    fun encode(): String = "$lat|$lng|$savedAtMs|${carName.replace("|", " ")}"

    companion object {
        fun decode(raw: String): ParkedSpot? {
            if (raw.isBlank()) return null
            val parts = raw.split('|', limit = 4)
            if (parts.size < 3) return null
            val lat = parts[0].toDoubleOrNull() ?: return null
            val lng = parts[1].toDoubleOrNull() ?: return null
            val ts = parts[2].toLongOrNull() ?: return null
            if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
            return ParkedSpot(lat = lat, lng = lng, savedAtMs = ts, carName = parts.getOrNull(3).orEmpty())
        }
    }
}

/**
 * Automatically remembers the last known GPS location when the car disconnects (zero background
 * battery cost) so the driver can walk back to the car or share the parking pin later.
 */
object ParkedCar {
    private const val KEY = "parked_car_spot"

    private val _spot = MutableStateFlow<ParkedSpot?>(null)
    val spot: StateFlow<ParkedSpot?> = _spot.asStateFlow()

    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val raw = AppSettings.getString(context.applicationContext, KEY, "")
        _spot.value = ParkedSpot.decode(raw)
    }

    fun saveLastKnown(context: Context, carName: String = "") {
        val app = context.applicationContext
        val hasFine = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return
        val mgr = app.getSystemService(LocationManager::class.java) ?: return
        val candidates = listOfNotNull(
            runCatching { mgr.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull(),
            runCatching { mgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull(),
            runCatching { mgr.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull(),
        )
        val best: Location = candidates.maxByOrNull { it.time } ?: return
        val next = ParkedSpot(
            lat = best.latitude,
            lng = best.longitude,
            savedAtMs = System.currentTimeMillis(),
            carName = carName,
        )
        loaded = true
        _spot.value = next
        AppSettings.putString(app, KEY, next.encode())
    }

    fun clear(context: Context) {
        loaded = true
        _spot.value = null
        AppSettings.putString(context.applicationContext, KEY, "")
    }
}
