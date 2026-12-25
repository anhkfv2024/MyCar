package io.github.sirionero.mycar.vmfeed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class VmAlert(
    val distanceMeters: Int,
    val speedLimitValue: Int,
    val type: Int,
    val iconBase64: String,
)

data class VmFeedState(
    val speedKmh: Int = 0,
    val speedLimitKmh: Int = 0,
    val overspeed: Boolean = false,
    val alerts: List<VmAlert> = emptyList(),
    val updatedAtMs: Long = 0L,
) {
    fun isFresh(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = DEFAULT_TTL_MS): Boolean =
        updatedAtMs > 0L && (nowMs - updatedAtMs) in 0L..ttlMs

    companion object {
        const val DEFAULT_TTL_MS = 30_000L
    }
}

internal object VmIconCache {
    private val cache = object : LruCache<String, ImageBitmap>(24) {}

    fun decode(iconBase64: String): ImageBitmap? {
        if (iconBase64.isBlank()) return null
        synchronized(cache) {
            cache.get(iconBase64)?.let { return it }
        }
        val decoded = runCatching {
            val bytes = Base64.decode(iconBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() ?: return null
        synchronized(cache) {
            cache.put(iconBase64, decoded)
        }
        return decoded
    }
}

internal fun formatAlertDistance(meters: Int): String {
    if (meters <= 0) return ""
    return if (meters >= 1000) {
        String.format(Locale.US, "%.1f km", meters / 1000f)
    } else {
        "$meters m"
    }
}

object VmFeedPrefs {
    private const val KEY_ENABLED = "vm_feed_enabled"
    private const val KEY_BUBBLE_ENABLED = "vm_feed_bubble_enabled"
    private const val KEY_BUBBLE_X = "vm_feed_bubble_x_frac"
    private const val KEY_BUBBLE_Y = "vm_feed_bubble_y_frac"

    private const val DEFAULT_X = 0.03f
    private const val DEFAULT_Y = 0.14f

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _bubbleEnabled = MutableStateFlow(true)
    val bubbleEnabled: StateFlow<Boolean> = _bubbleEnabled.asStateFlow()

    private val _bubblePos = MutableStateFlow(DEFAULT_X to DEFAULT_Y)
    val bubblePos: StateFlow<Pair<Float, Float>> = _bubblePos.asStateFlow()

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        _enabled.value = AppSettings.getString(app, KEY_ENABLED, "false") == "true"
        _bubbleEnabled.value = AppSettings.getString(app, KEY_BUBBLE_ENABLED, "true") != "false"
        val x = AppSettings.getString(app, KEY_BUBBLE_X, DEFAULT_X.toString()).toFloatOrNull()?.coerceIn(0f, 1f) ?: DEFAULT_X
        val y = AppSettings.getString(app, KEY_BUBBLE_Y, DEFAULT_Y.toString()).toFloatOrNull()?.coerceIn(0f, 1f) ?: DEFAULT_Y
        _bubblePos.value = x to y
    }

    fun setEnabled(context: Context, on: Boolean) {
        _enabled.value = on
        AppSettings.putString(context.applicationContext, KEY_ENABLED, on.toString())
    }

    fun setBubbleEnabled(context: Context, on: Boolean) {
        _bubbleEnabled.value = on
        AppSettings.putString(context.applicationContext, KEY_BUBBLE_ENABLED, on.toString())
    }

    fun setBubblePos(context: Context, xFrac: Float, yFrac: Float) {
        val x = xFrac.coerceIn(0f, 1f)
        val y = yFrac.coerceIn(0f, 1f)
        _bubblePos.value = x to y
        val app = context.applicationContext
        AppSettings.putString(app, KEY_BUBBLE_X, x.toString())
        AppSettings.putString(app, KEY_BUBBLE_Y, y.toString())
    }
}

object VmFeedReceiver {
    const val ACTION_VM_FEED = "org.ungoogled.VM_FEED"

    private val _state = MutableStateFlow(VmFeedState())
    val state: StateFlow<VmFeedState> = _state.asStateFlow()

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_VM_FEED) return
            val rawAlerts = IntentCompat.getParcelableArrayExtra(intent, "alerts", Bundle::class.java)
            val parsedAlerts = rawAlerts.orEmpty().mapNotNull { item ->
                val b = item as? Bundle ?: return@mapNotNull null
                VmAlert(
                    distanceMeters = b.getInt("distance_m", 0),
                    speedLimitValue = b.getInt("value", 0),
                    type = b.getInt("type", 4),
                    iconBase64 = b.getString("icon_base64").orEmpty(),
                )
            }
            _state.value = VmFeedState(
                speedKmh = intent.getIntExtra("speed", 0),
                speedLimitKmh = intent.getIntExtra("speed_limit", 0),
                overspeed = intent.getBooleanExtra("overspeed", false),
                alerts = parsedAlerts,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    fun register(context: Context) {
        val app = context.applicationContext
        VmFeedPrefs.init(app)
        if (registered) return
        registered = true
        runCatching {
            ContextCompat.registerReceiver(
                app,
                receiver,
                IntentFilter(ACTION_VM_FEED),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }.onFailure {
            registered = false
            MyCarLog.w("vm feed register failed: ${it.message}")
        }
    }
}
