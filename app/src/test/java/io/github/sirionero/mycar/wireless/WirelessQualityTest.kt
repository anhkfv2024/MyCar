package io.github.sirionero.mycar.wireless

import io.github.sirionero.mycar.ServiceDiscovery
import org.junit.Assert.assertEquals
import org.junit.Test

class WirelessQualityTest {

    private fun videoConfig(res: Int, fps: Int = 1) = ServiceDiscovery.VideoConfig(
        resolution = res,
        frameRate = fps,
        density = 160,
        widthMargin = 0,
        heightMargin = 0,
    )

    private fun audioSink(id: Int, codec: Int) = ServiceDiscovery.AudioService(
        serviceId = id,
        streamType = ServiceDiscovery.STREAM_MEDIA,
        codecType = codec,
        configs = emptyList(),
    )

    @Test
    fun chooseConfigIndexCapsWirelessResolution() {
        val configs = listOf(
            videoConfig(res = 3), // 1920x1080
            videoConfig(res = 2), // 1280x720
            videoConfig(res = 1), // 800x480
        )
        assertEquals(1, WirelessQuality.chooseConfigIndex(configs, 0, WirelessQuality.Resolution.HD720, wireless = true))
        assertEquals(2, WirelessQuality.chooseConfigIndex(configs, 0, WirelessQuality.Resolution.SD480, wireless = true))
        assertEquals(0, WirelessQuality.chooseConfigIndex(configs, 0, WirelessQuality.Resolution.MAX, wireless = true))
        assertEquals(0, WirelessQuality.chooseConfigIndex(configs, 0, WirelessQuality.Resolution.HD720, wireless = false))
    }

    @Test
    fun effectiveBitRateCapAppliesSelectedLimit() {
        assertEquals(8_000_000, WirelessQuality.effectiveBitRateCap(WirelessQuality.BitRate.AUTO, 8_000_000))
        assertEquals(4_000_000, WirelessQuality.effectiveBitRateCap(WirelessQuality.BitRate.MBPS_4, 8_000_000))
        assertEquals(2_500_000, WirelessQuality.effectiveBitRateCap(WirelessQuality.BitRate.MBPS_2_5, 8_000_000))
        assertEquals(6_000_000, WirelessQuality.effectiveBitRateCap(WirelessQuality.BitRate.MBPS_6, 8_000_000))
    }

    @Test
    fun pickMediaSinkRespectsPreferAac() {
        val sinks = listOf(
            audioSink(id = 1, codec = ServiceDiscovery.CODEC_PCM),
            audioSink(id = 2, codec = ServiceDiscovery.CODEC_AAC_LC),
        )
        assertEquals(1, ServiceDiscovery.pickMediaSink(sinks, preferAac = false)?.serviceId)
        assertEquals(2, ServiceDiscovery.pickMediaSink(sinks, preferAac = true)?.serviceId)
    }

    @Test
    fun pickMediaSinkFallsBackToPcmWhenNoAac() {
        val sinks = listOf(audioSink(id = 1, codec = ServiceDiscovery.CODEC_PCM))
        assertEquals(1, ServiceDiscovery.pickMediaSink(sinks, preferAac = true)?.serviceId)
    }

    @Test
    fun effectiveAacBitRateScalesMonoAndStereo() {
        assertEquals(192_000, WirelessQuality.effectiveAacBitRate(2, WirelessQuality.AacBitRate.KBPS_192))
        assertEquals(96_000, WirelessQuality.effectiveAacBitRate(1, WirelessQuality.AacBitRate.KBPS_192))
        assertEquals(256_000, WirelessQuality.effectiveAacBitRate(2, WirelessQuality.AacBitRate.KBPS_256))
        assertEquals(320_000, WirelessQuality.effectiveAacBitRate(2, WirelessQuality.AacBitRate.KBPS_320))
        assertEquals(64_000, WirelessQuality.effectiveAacBitRate(1, WirelessQuality.AacBitRate.KBPS_128))
    }
}
