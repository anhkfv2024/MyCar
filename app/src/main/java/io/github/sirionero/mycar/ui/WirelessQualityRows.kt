package io.github.sirionero.mycar.ui

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.wireless.WirelessQuality

/**
 * Settings > Connection: wireless resolution cap, bitrate cap, and car audio codec preference.
 * Defaults (720p, 4 Mbps, PCM) keep wireless projection smooth on head units with small ACK
 * buffers while staying compatible with cars that require PCM.
 */
@Composable
internal fun WirelessQualityRows() {
    val context = LocalContext.current
    val res by WirelessQuality.resolution.collectAsState()
    val bitrate by WirelessQuality.bitRate.collectAsState()
    val codec by WirelessQuality.audioCodec.collectAsState()
    val lastSession by WirelessQuality.lastSessionInfo.collectAsState()

    var showRes by remember { mutableStateOf(false) }
    var showBitrate by remember { mutableStateOf(false) }
    var showCodec by remember { mutableStateOf(false) }

    val resLabel = @Composable { v: WirelessQuality.Resolution ->
        when (v) {
            WirelessQuality.Resolution.MAX -> stringResource(R.string.settings_wireless_res_max)
            WirelessQuality.Resolution.HD720 -> stringResource(R.string.settings_wireless_res_720p)
            WirelessQuality.Resolution.SD480 -> stringResource(R.string.settings_wireless_res_480p)
        }
    }
    val bitrateLabel = @Composable { v: WirelessQuality.BitRate ->
        when (v) {
            WirelessQuality.BitRate.AUTO -> stringResource(R.string.settings_wireless_bitrate_auto)
            WirelessQuality.BitRate.MBPS_6 -> stringResource(R.string.settings_wireless_bitrate_6)
            WirelessQuality.BitRate.MBPS_4 -> stringResource(R.string.settings_wireless_bitrate_4)
            WirelessQuality.BitRate.MBPS_2_5 -> stringResource(R.string.settings_wireless_bitrate_2_5)
        }
    }
    val codecLabel = @Composable { v: WirelessQuality.AudioCodec ->
        when (v) {
            WirelessQuality.AudioCodec.PCM -> stringResource(R.string.settings_audio_codec_pcm)
            WirelessQuality.AudioCodec.AAC -> stringResource(R.string.settings_audio_codec_aac)
        }
    }

    SettingsDivider()
    SettingsRow(
        stringResource(R.string.settings_wireless_res_title),
        Modifier.clickable { showRes = true },
        subtitle = resLabel(res),
        icon = Icons.Filled.Settings,
    )
    SettingsDivider()
    SettingsRow(
        stringResource(R.string.settings_wireless_bitrate_title),
        Modifier.clickable { showBitrate = true },
        subtitle = if (lastSession.isNotBlank()) "${bitrateLabel(bitrate)}\n$lastSession" else bitrateLabel(bitrate),
        icon = Icons.Filled.Settings,
    )
    SettingsDivider()
    SettingsRow(
        stringResource(R.string.settings_audio_codec_title),
        Modifier.clickable { showCodec = true },
        subtitle = codecLabel(codec),
        icon = Icons.Filled.Settings,
    )

    if (showRes) {
        val options = listOf(
            Pick(WirelessQuality.Resolution.MAX, stringResource(R.string.settings_wireless_res_max)),
            Pick(WirelessQuality.Resolution.HD720, stringResource(R.string.settings_wireless_res_720p)),
            Pick(WirelessQuality.Resolution.SD480, stringResource(R.string.settings_wireless_res_480p)),
        )
        PickDialog(
            title = stringResource(R.string.settings_wireless_res_title),
            options = options,
            selected = res,
            onPick = {
                WirelessQuality.setResolution(context, it)
                showRes = false
            },
            onDismiss = { showRes = false },
            note = stringResource(R.string.settings_wireless_quality_note),
        )
    }

    if (showBitrate) {
        val options = listOf(
            Pick(WirelessQuality.BitRate.AUTO, stringResource(R.string.settings_wireless_bitrate_auto)),
            Pick(WirelessQuality.BitRate.MBPS_6, stringResource(R.string.settings_wireless_bitrate_6)),
            Pick(WirelessQuality.BitRate.MBPS_4, stringResource(R.string.settings_wireless_bitrate_4)),
            Pick(WirelessQuality.BitRate.MBPS_2_5, stringResource(R.string.settings_wireless_bitrate_2_5)),
        )
        PickDialog(
            title = stringResource(R.string.settings_wireless_bitrate_title),
            options = options,
            selected = bitrate,
            onPick = {
                WirelessQuality.setBitRate(context, it)
                showBitrate = false
            },
            onDismiss = { showBitrate = false },
            note = stringResource(R.string.settings_wireless_quality_note),
        )
    }

    if (showCodec) {
        val options = listOf(
            Pick(WirelessQuality.AudioCodec.PCM, stringResource(R.string.settings_audio_codec_pcm)),
            Pick(WirelessQuality.AudioCodec.AAC, stringResource(R.string.settings_audio_codec_aac)),
        )
        PickDialog(
            title = stringResource(R.string.settings_audio_codec_title),
            options = options,
            selected = codec,
            onPick = {
                WirelessQuality.setAudioCodec(context, it)
                showCodec = false
            },
            onDismiss = { showCodec = false },
            note = stringResource(R.string.settings_audio_codec_note),
        )
    }
}
