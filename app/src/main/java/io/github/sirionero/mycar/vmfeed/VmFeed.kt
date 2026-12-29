package io.github.sirionero.mycar.vmfeed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VmBubbleSize(val id: String, val scale: Float) {
    SMALL("small", 0.80f),
    MEDIUM("medium", 1.0f),
    LARGE("large", 1.25f),
    ;

    companion object {
        fun fromId(id: String): VmBubbleSize =
            entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

enum class VmBubbleStyle(val id: String) {
    COMPACT("compact"),
    VERTICAL("vertical"),
    HORIZONTAL("horizontal"),
    CARD("card"),
    ;

    companion object {
        fun fromId(id: String): VmBubbleStyle =
            entries.firstOrNull { it.id == id } ?: CARD
    }
}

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
    val packetsReceived: Int = 0,
) {
    fun effectiveTtlMs(): Long = if (speedKmh <= 3) STATIONARY_TTL_MS else MOVING_TTL_MS

    /**
     * Evaluates overspeed with optional tolerance (+0/+3/+5 km/h) when both current speed and
     * limit are known; otherwise falls back to the feed's [overspeed] flag.
     */
    fun isEffectiveOverspeed(toleranceKmh: Int): Boolean =
        if (speedLimitKmh > 0 && speedKmh > 0) {
            speedKmh > speedLimitKmh + toleranceKmh.coerceAtLeast(0)
        } else {
            overspeed
        }

    fun isFresh(nowMs: Long = SystemClock.elapsedRealtime(), ttlMs: Long = effectiveTtlMs()): Boolean {
        if (updatedAtMs <= 0L) return false
        val ageMs = nowMs - updatedAtMs
        return ageMs >= -CLOCK_SKEW_TOLERANCE_MS && ageMs <= ttlMs
    }

    companion object {
        const val MOVING_TTL_MS = 30_000L
        const val STATIONARY_TTL_MS = 300_000L
        const val DEFAULT_TTL_MS = MOVING_TTL_MS
        private const val CLOCK_SKEW_TOLERANCE_MS = 2_000L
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
    private const val KEY_ENABLED = "vm_feed_v2_enabled"
    private const val KEY_BUBBLE_ENABLED = "vm_feed_bubble_enabled"
    private const val KEY_BUBBLE_SIZE = "vm_feed_bubble_size"
    private const val KEY_BUBBLE_STYLE = "vm_feed_bubble_style"
    private const val KEY_SOUND_ENABLED = "vm_feed_sound_enabled"
    private const val KEY_OVERSPEED_VOICE = "vm_feed_overspeed_voice_enabled"
    private const val KEY_OVERSPEED_TOLERANCE = "vm_feed_overspeed_tolerance_kmh"
    private const val KEY_BUBBLE_X = "vm_feed_bubble_x_frac"
    private const val KEY_BUBBLE_Y = "vm_feed_bubble_y_frac"

    private const val DEFAULT_X = 0.03f
    private const val DEFAULT_Y = 0.14f

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _bubbleEnabled = MutableStateFlow(true)
    val bubbleEnabled: StateFlow<Boolean> = _bubbleEnabled.asStateFlow()

    private val _bubbleSize = MutableStateFlow(VmBubbleSize.MEDIUM)
    val bubbleSize: StateFlow<VmBubbleSize> = _bubbleSize.asStateFlow()

    private val _bubbleStyle = MutableStateFlow(VmBubbleStyle.CARD)
    val bubbleStyle: StateFlow<VmBubbleStyle> = _bubbleStyle.asStateFlow()

    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _overspeedVoiceEnabled = MutableStateFlow(true)
    val overspeedVoiceEnabled: StateFlow<Boolean> = _overspeedVoiceEnabled.asStateFlow()

    private val _overspeedToleranceKmh = MutableStateFlow(0)
    val overspeedToleranceKmh: StateFlow<Int> = _overspeedToleranceKmh.asStateFlow()

    private val _bubblePos = MutableStateFlow(DEFAULT_X to DEFAULT_Y)
    val bubblePos: StateFlow<Pair<Float, Float>> = _bubblePos.asStateFlow()

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        _enabled.value = AppSettings.getString(app, KEY_ENABLED, "true") != "false"
        _bubbleEnabled.value = AppSettings.getString(app, KEY_BUBBLE_ENABLED, "true") != "false"
        _bubbleSize.value = VmBubbleSize.fromId(AppSettings.getString(app, KEY_BUBBLE_SIZE, VmBubbleSize.MEDIUM.id))
        _bubbleStyle.value = VmBubbleStyle.fromId(AppSettings.getString(app, KEY_BUBBLE_STYLE, VmBubbleStyle.CARD.id))
        _soundEnabled.value = AppSettings.getString(app, KEY_SOUND_ENABLED, "true") != "false"
        _overspeedVoiceEnabled.value = AppSettings.getString(app, KEY_OVERSPEED_VOICE, "true") != "false"
        _overspeedToleranceKmh.value = AppSettings.getString(app, KEY_OVERSPEED_TOLERANCE, "0").toIntOrNull()?.coerceIn(0, 15) ?: 0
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

    fun setBubbleSize(context: Context, size: VmBubbleSize) {
        _bubbleSize.value = size
        AppSettings.putString(context.applicationContext, KEY_BUBBLE_SIZE, size.id)
    }

    fun setBubbleStyle(context: Context, style: VmBubbleStyle) {
        _bubbleStyle.value = style
        AppSettings.putString(context.applicationContext, KEY_BUBBLE_STYLE, style.id)
    }

    fun setSoundEnabled(context: Context, on: Boolean) {
        _soundEnabled.value = on
        AppSettings.putString(context.applicationContext, KEY_SOUND_ENABLED, on.toString())
    }

    fun setOverspeedVoiceEnabled(context: Context, on: Boolean) {
        _overspeedVoiceEnabled.value = on
        AppSettings.putString(context.applicationContext, KEY_OVERSPEED_VOICE, on.toString())
    }

    fun setOverspeedToleranceKmh(context: Context, kmh: Int) {
        val clamped = kmh.coerceIn(0, 15)
        _overspeedToleranceKmh.value = clamped
        AppSettings.putString(context.applicationContext, KEY_OVERSPEED_TOLERANCE, clamped.toString())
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

internal object VmAlertSound {
    private const val OVERSPEED_COOLDOWN_MS = 10_000L
    private const val OVERSPEED_VOICE_COOLDOWN_MS = 20_000L
    private const val ALERT_COOLDOWN_MS = 15_000L
    private const val NEAR_ALERT_METERS = 500
    private const val TONE_VOLUME = 90
    private const val OVERSPEED_MS = 180
    private const val OVERSPEED_GAP_MS = 260L
    private const val ALERT_MS = 150

    private val main = Handler(Looper.getMainLooper())
    private var lastOverspeedAt = 0L
    private var lastOverspeedVoiceAt = 0L
    private var lastAlertAt = 0L
    private var lastAlertKey: String? = null
    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun onFeed(state: VmFeedState, nowMs: Long = SystemClock.elapsedRealtime()) {
        if (!VmFeedPrefs.enabled.value || !VmFeedPrefs.soundEnabled.value) return
        val overspeedNow = state.isEffectiveOverspeed(VmFeedPrefs.overspeedToleranceKmh.value)
        if (overspeedNow) {
            if (lastOverspeedAt == 0L || nowMs - lastOverspeedAt >= OVERSPEED_COOLDOWN_MS) {
                lastOverspeedAt = nowMs
                playTone(ToneGenerator.TONE_PROP_BEEP2, OVERSPEED_MS)
                main.postDelayed({ playTone(ToneGenerator.TONE_PROP_BEEP2, OVERSPEED_MS) }, OVERSPEED_GAP_MS)
                if (VmFeedPrefs.overspeedVoiceEnabled.value &&
                    (lastOverspeedVoiceAt == 0L || nowMs - lastOverspeedVoiceAt >= OVERSPEED_VOICE_COOLDOWN_MS)
                ) {
                    lastOverspeedVoiceAt = nowMs
                    speakOverspeed(state.speedLimitKmh)
                }
                return
            }
        } else {
            lastOverspeedAt = 0L
            lastOverspeedVoiceAt = 0L
        }

        val near = state.alerts.firstOrNull { it.distanceMeters in 1..NEAR_ALERT_METERS }
        if (near != null) {
            val key = "${near.type}:${near.speedLimitValue}:${near.iconBase64.hashCode()}"
            if (key != lastAlertKey || nowMs - lastAlertAt >= ALERT_COOLDOWN_MS) {
                lastAlertKey = key
                lastAlertAt = nowMs
                playTone(ToneGenerator.TONE_PROP_BEEP, ALERT_MS)
            }
        } else if (state.alerts.isEmpty()) {
            lastAlertKey = null
        }
    }

    private fun speakOverspeed(limitKmh: Int) {
        val ctx = appContext ?: return
        val lang = io.github.sirionero.mycar.AppLanguage.current(ctx)
        val phrase = if (lang == io.github.sirionero.mycar.AppLanguage.VIETNAMESE) {
            if (limitKmh > 0) "Vượt quá tốc độ giới hạn $limitKmh ki lô mét giờ." else "Vượt quá tốc độ giới hạn."
        } else {
            if (limitKmh > 0) "Over speed limit, $limitKmh kilometers per hour." else "Over the speed limit."
        }
        io.github.sirionero.mycar.car.CarAssistant.sayWarning(phrase)
    }

    private fun playTone(toneType: Int, durationMs: Int) {
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME) }.getOrNull() ?: return
        runCatching {
            tone.startTone(toneType, durationMs)
            main.postDelayed({ runCatching { tone.release() } }, durationMs + 100L)
        }.onFailure {
            runCatching { tone.release() }
        }
    }
}

class VmFeedManifestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        VmAlertSound.init(context)
        VmFeedReceiver.ingest(intent)
    }
}

object VmFeedReceiver {
    const val ACTION_VM_FEED = "org.ungoogled.VM_FEED"
    private val VIETMAP_PACKAGES = listOf("vn.vietmap.live.feed", "vn.vietmap.live")

    private val _state = MutableStateFlow(VmFeedState())
    val state: StateFlow<VmFeedState> = _state.asStateFlow()

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ingest(intent)
        }
    }

    fun register(context: Context) {
        val app = context.applicationContext
        VmFeedPrefs.init(app)
        VmAlertSound.init(app)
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

    fun ingest(intent: Intent) {
        if (intent.action != ACTION_VM_FEED) return
        runCatching {
            val alerts = extractAlerts(intent)
            val prev = _state.value
            val speed = intent.getIntExtra("speed", 0)
            val limit = intent.getIntExtra("speed_limit", 0)
            val overspeed = intent.getBooleanExtra("overspeed", false)
            val next = VmFeedState(
                speedKmh = speed,
                speedLimitKmh = limit,
                overspeed = overspeed,
                alerts = alerts,
                updatedAtMs = SystemClock.elapsedRealtime(),
                packetsReceived = prev.packetsReceived + 1,
            )
            _state.value = next
            VmAlertSound.onFeed(next, next.updatedAtMs)
            if (prev.packetsReceived == 0 ||
                prev.speedLimitKmh != limit ||
                prev.overspeed != overspeed ||
                prev.alerts.size != alerts.size
            ) {
                MyCarLog.i(
                    "vm feed #${next.packetsReceived}: speed=$speed limit=$limit overspeed=$overspeed alerts=${alerts.size}",
                )
            }
        }.onFailure {
            MyCarLog.w("vm feed ingest failed: ${it.message}")
        }
    }

    private fun extractAlerts(intent: Intent): List<VmAlert> {
        val rawArray: Array<*>? = runCatching {
            IntentCompat.getParcelableArrayExtra(intent, "alerts", Bundle::class.java)
        }.getOrNull() ?: runCatching {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayExtra("alerts")
        }.getOrNull()

        val bundles: List<Bundle> = if (rawArray != null) {
            rawArray.mapNotNull { it as? Bundle }
        } else {
            runCatching {
                IntentCompat.getParcelableArrayListExtra(intent, "alerts", Bundle::class.java)
            }.getOrNull().orEmpty()
        }

        return bundles.map { b ->
            VmAlert(
                distanceMeters = b.getInt("distance_m", 0),
                speedLimitValue = b.getInt("value", 0),
                type = b.getInt("type", 4),
                iconBase64 = b.getString("icon_base64").orEmpty(),
            )
        }
    }

    fun sendSampleAlert(context: Context) {
        val app = context.applicationContext
        val alert1 = Bundle().apply {
            putInt("distance_m", 180)
            putInt("value", 50)
            putInt("type", 4)
            putString("icon_base64", "")
        }
        val alert2 = Bundle().apply {
            putInt("distance_m", 450)
            putInt("value", 0)
            putInt("type", 4)
            putString("icon_base64", sampleCameraIconBase64())
        }
        val intent = Intent(ACTION_VM_FEED).apply {
            setPackage(app.packageName)
            putExtra("speed", 64)
            putExtra("speed_limit", 60)
            putExtra("overspeed", true)
            putExtra("alerts", arrayOf(alert1, alert2))
        }
        ingest(intent)
        runCatching { app.sendBroadcast(intent) }
    }

    fun isVietmapInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return VIETMAP_PACKAGES.any { pkg ->
            runCatching {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                true
            }.getOrDefault(false)
        }
    }

    private fun sampleCameraIconBase64(): String = runCatching {
        val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 158, 11) }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(211, 47, 47)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val lens = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 24, 31) }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(24f, 24f, 21f, bg)
        canvas.drawCircle(24f, 24f, 21f, ring)
        canvas.drawRoundRect(12f, 17f, 36f, 33f, 4f, 4f, body)
        canvas.drawRoundRect(18f, 13f, 30f, 19f, 2f, 2f, body)
        canvas.drawCircle(24f, 25f, 5f, lens)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrDefault("")
}
