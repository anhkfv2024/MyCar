package io.github.sirionero.mycar.wireless

import android.content.Context
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.ServiceDiscovery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Driver preferences for wireless video resolution, bitrate cap, and car audio codec.
 * Stored via [AppSettings] strings so changes take effect on the next session without
 * altering wired connections or breaking head units that require PCM.
 */
object WirelessQuality {
    enum class Resolution(val id: String, val maxWidth: Int?) {
        MAX("max", null),
        HD720("720p", 1280),
        SD480("480p", 800),
        ;

        companion object {
            fun byId(id: String?): Resolution = entries.firstOrNull { it.id == id } ?: HD720
        }
    }

    enum class BitRate(val id: String, val capBps: Int) {
        AUTO("auto", 0),
        MBPS_6("6", 6_000_000),
        MBPS_4("4", 4_000_000),
        MBPS_2_5("2.5", 2_500_000),
        ;

        companion object {
            fun byId(id: String?): BitRate = entries.firstOrNull { it.id == id } ?: MBPS_4
        }
    }

    enum class AudioCodec(val id: String) {
        PCM("pcm"),
        AAC("aac"),
        ;

        companion object {
            fun byId(id: String?): AudioCodec = entries.firstOrNull { it.id == id } ?: PCM
        }
    }

    enum class AacBitRate(val id: String, val bps: Int) {
        KBPS_128("128", 128_000),
        KBPS_192("192", 192_000),
        KBPS_256("256", 256_000),
        KBPS_320("320", 320_000),
        ;

        companion object {
            fun byId(id: String?): AacBitRate = entries.firstOrNull { it.id == id } ?: KBPS_192
        }
    }

    private const val KEY_RESOLUTION = "wireless_video_resolution"
    private const val KEY_BITRATE = "wireless_video_bitrate"
    private const val KEY_AUDIO_CODEC = "car_audio_codec_pref"
    private const val KEY_AAC_BITRATE = "car_audio_aac_bitrate"
    private const val KEY_LAST_SESSION = "wireless_last_session_info"

    private val _resolution = MutableStateFlow(Resolution.HD720)
    val resolution: StateFlow<Resolution> = _resolution.asStateFlow()

    private val _bitRate = MutableStateFlow(BitRate.MBPS_4)
    val bitRate: StateFlow<BitRate> = _bitRate.asStateFlow()

    private val _audioCodec = MutableStateFlow(AudioCodec.PCM)
    val audioCodec: StateFlow<AudioCodec> = _audioCodec.asStateFlow()

    private val _aacBitRate = MutableStateFlow(AacBitRate.KBPS_192)
    val aacBitRate: StateFlow<AacBitRate> = _aacBitRate.asStateFlow()

    private val _lastSessionInfo = MutableStateFlow("")
    val lastSessionInfo: StateFlow<String> = _lastSessionInfo.asStateFlow()

    @Volatile private var appCtx: Context? = null

    fun init(context: Context) {
        val app = context.applicationContext.also { appCtx = it }
        _resolution.value = Resolution.byId(AppSettings.getString(app, KEY_RESOLUTION, Resolution.HD720.id))
        _bitRate.value = BitRate.byId(AppSettings.getString(app, KEY_BITRATE, BitRate.MBPS_4.id))
        _audioCodec.value = AudioCodec.byId(AppSettings.getString(app, KEY_AUDIO_CODEC, AudioCodec.PCM.id))
        _aacBitRate.value = AacBitRate.byId(AppSettings.getString(app, KEY_AAC_BITRATE, AacBitRate.KBPS_192.id))
        _lastSessionInfo.value = AppSettings.getString(app, KEY_LAST_SESSION, "")
    }

    fun recordSessionInfo(info: String) {
        _lastSessionInfo.value = info
        appCtx?.let { AppSettings.putString(it, KEY_LAST_SESSION, info) }
    }

    fun setResolution(context: Context, value: Resolution) {
        _resolution.value = value
        AppSettings.putString(context.applicationContext, KEY_RESOLUTION, value.id)
    }

    fun setBitRate(context: Context, value: BitRate) {
        _bitRate.value = value
        AppSettings.putString(context.applicationContext, KEY_BITRATE, value.id)
    }

    fun setAudioCodec(context: Context, value: AudioCodec) {
        _audioCodec.value = value
        AppSettings.putString(context.applicationContext, KEY_AUDIO_CODEC, value.id)
    }

    fun setAacBitRate(context: Context, value: AacBitRate) {
        _aacBitRate.value = value
        AppSettings.putString(context.applicationContext, KEY_AAC_BITRATE, value.id)
    }

    fun effectiveAacBitRate(channels: Int, pref: AacBitRate = _aacBitRate.value): Int =
        if (channels == 1) (pref.bps / 2).coerceAtLeast(64_000) else pref.bps

    fun preferAac(): Boolean = _audioCodec.value == AudioCodec.AAC

    /**
     * Pure-JVM helper selecting a video config index for wireless sessions.
     * Wired sessions and [Resolution.MAX] always keep [defaultIndex].
     * For [Resolution.HD720]/[Resolution.SD480], picks the largest offered config whose
     * longer side does not exceed [Resolution.maxWidth]; falls back to [defaultIndex] if
     * none fits (e.g. a car offering only one config).
     */
    internal fun chooseConfigIndex(
        configs: List<ServiceDiscovery.VideoConfig>,
        defaultIndex: Int,
        pref: Resolution,
        wireless: Boolean,
    ): Int {
        if (!wireless || pref.maxWidth == null || configs.isEmpty()) return defaultIndex
        val cap = pref.maxWidth
        val fits = configs.withIndex().mapNotNull { (idx, cfg) ->
            val size = cfg.pixelSize() ?: return@mapNotNull null
            val longSide = maxOf(size.first, size.second)
            if (longSide <= cap) idx to (size.first * size.second) else null
        }
        return fits.maxByOrNull { it.second }?.first ?: defaultIndex
    }

    /**
     * Pure-JVM helper capping the wireless encoder bitrate.
     * Returns [defaultMax] when [pref] is [BitRate.AUTO].
     */
    internal fun effectiveBitRateCap(
        pref: BitRate,
        defaultMax: Int,
    ): Int = if (pref.capBps > 0) pref.capBps.coerceAtMost(defaultMax) else defaultMax
}
