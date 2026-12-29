package io.github.sirionero.mycar.car


import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import io.github.sirionero.mycar.car.theme.*
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.car.theme.GsColors
import io.github.sirionero.mycar.car.theme.GsIconBox
import io.github.sirionero.mycar.car.theme.GsThemes
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.audio.AudioRoute
import io.github.sirionero.mycar.audio.KeepYes
import io.github.sirionero.mycar.audio.KeptYes
import io.github.sirionero.mycar.ui.CertSummary
import io.github.sirionero.mycar.webmusic.WebMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings that make sense while sitting in the car. The web page URL is edited here, with the
 * car's own on-screen keyboard ([CarKeyboard]); certificate management still needs a real
 * keyboard and file picker, so it stays on the phone's Settings screen.
 */
@Composable
fun CarSettingsScreen() {
    val scale by CarSettings.scale.collectAsState()
    val open by CarSettings.openOnConnect.collectAsState()
    val night by CarSettings.nightMode.collectAsState()
    val units by CarSettings.units.collectAsState()
    val keyboard by KeyboardSetting.choice.also { KeyboardSetting.init(LocalContext.current) }.collectAsState()
    val whatsNew by CarSettings.whatsNewAfterUpdates.collectAsState()
    val audioRoute by CarSettings.audioRoute.collectAsState()
    val speakDirections by CarSettings.speakDirections.collectAsState()
    val bluetoothWarning by CarSettings.bluetoothWarning.collectAsState()
    val locationWarning by CarSettings.locationWarning.collectAsState()
    val autoplay by CarSettings.autoplay.collectAsState()
    val radioFirst by CarSettings.radioFirst.collectAsState()
    val keepYes by KeptYes.setting.also { KeptYes.init(LocalContext.current) }.collectAsState()
    val playerSize by CarSettings.playerSize.collectAsState()
    val appGrid by CarSettings.appGrid.collectAsState()
    val miniPlayer by MiniPlayerSetting.on.collectAsState()
    val mapSuggestions by MapSuggestionsSetting.on.collectAsState()
    val videoCover by VideoCoverSetting.on.collectAsState()
    val webMusicOn by WebMusic.on.collectAsState()
    val theme by CarSettings.appTheme.collectAsState()
    val uiTheme by CarSettings.uiTheme.collectAsState()
    val experimentalFeatures by CarSettings.experimentalFeaturesEnabled.collectAsState()
    val carSensors by CarSettings.carSensorsEnabled.collectAsState()
    val systemSpeech by CarSettings.systemSpeech.collectAsState()
    val display by CarEnvironment.display.collectAsState()
    val vehicle by CarEnvironment.vehicle.collectAsState()
    val context = LocalContext.current
    val cert by produceState<CertSummary?>(null) {
        value = withContext(Dispatchers.Default) { CertSummary.read(context) }
    }

    Column(
        Modifier
            .fillMaxSize()
            // Where the driver left it this drive, not the top, when the screen comes back.
            .verticalScroll(rememberSettingsScroll())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        ScreenHeader(stringResource(R.string.common_settings))

        // Whether what's changed below is this car's own or every car's.
        ThisCarSettings()

        var section by remember { mutableStateOf(CarSettingsSection.ALL) }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                CarSettingsSection.ALL to R.string.car_settings_tab_all,
                CarSettingsSection.DISPLAY to R.string.car_settings_tab_display,
                CarSettingsSection.SPEED to R.string.car_settings_tab_speed,
                CarSettingsSection.AUDIO_AI to R.string.car_settings_tab_audio_ai,
                CarSettingsSection.SYSTEM to R.string.car_settings_tab_system,
            ).forEach { (tab, labelRes) ->
                GsButton(
                    onClick = { section = tab },
                    tone = if (section == tab) GsTone.Primary else GsTone.Neutral,
                ) {
                    Text(stringResource(labelRes), maxLines = 1)
                }
            }
        }

        if (section == CarSettingsSection.ALL || section == CarSettingsSection.DISPLAY) {
        ChoiceRow(
            stringResource(R.string.car_settings_open_on_connect),
            listOf(CarSettings.HOME to stringResource(R.string.car_settings_open_home)) + CarApps.all.filter { it.id != "settings" }.map { it.id to it.shownLabel },
            open,
        ) { CarSettings.setOpenOnConnect(it) }

        SidePanePicker()

        ChoiceRow(
            stringResource(R.string.car_settings_player_size),
            listOf(
                CarSettings.PLAYER_SMALL to stringResource(R.string.car_settings_size_small),
                CarSettings.PLAYER_MEDIUM to stringResource(R.string.car_settings_size_medium),
                CarSettings.PLAYER_LARGE to stringResource(R.string.car_settings_size_large),
                CarSettings.PLAYER_EXTRA to stringResource(R.string.car_settings_size_extra_large),
            ),
            playerSize,
        ) { CarSettings.setPlayerSize(it) }

        // With a music service in the car whose songs can have a video cover (Spotify Web): the cover
        // in the player beside the map, as the button on the cover sets it.
        if (WebMusic.CATALOG.any { it.id in webMusicOn && it.videoCovers.isNotEmpty() }) {
            ChoiceRow(
                stringResource(R.string.car_settings_cover),
                listOf(false to stringResource(R.string.car_settings_cover_still), true to stringResource(R.string.car_settings_cover_video)),
                videoCover,
            ) { VideoCoverSetting.setOn(it) }
            Text(
                stringResource(R.string.car_settings_cover_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ChoiceRow(
            stringResource(R.string.car_settings_mini_player),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            miniPlayer,
        ) { MiniPlayerSetting.setOn(it) }

        val floatingLyrics by LyricsOverlayPrefs.enabled.also { LyricsOverlayPrefs.init(context) }.collectAsState()
        ChoiceRow(
            stringResource(R.string.lyrics_floating_title),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            floatingLyrics,
        ) { LyricsOverlayPrefs.setEnabled(context, it) }

        ChoiceRow(
            stringResource(R.string.car_settings_map_suggestions),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            mapSuggestions,
        ) { MapSuggestionsSetting.setOn(it) }

        HomePagesSettings()

        DockPlacePicker()

        ChoiceRow(
            stringResource(R.string.car_settings_app_grid),
            listOf(
                AppGridLayout.PAGES to stringResource(R.string.car_settings_app_grid_pages),
                AppGridLayout.LIST to stringResource(R.string.car_settings_app_grid_list),
            ),
            appGrid,
        ) { CarSettings.setAppGrid(it) }

        HiddenAppsSettings()

        JollyCarSettings()

        ChoiceRow(
            stringResource(R.string.car_settings_size),
            listOf(
                0.83f to stringResource(R.string.car_settings_size_extra_small),
                0.9f to stringResource(R.string.car_settings_size_small),
                1f to stringResource(R.string.car_settings_size_normal),
                1.25f to stringResource(R.string.car_settings_size_large),
                1.5f to stringResource(R.string.car_settings_size_extra_large),
            ),
            scale,
        ) { CarSettings.setScale(it) }

        ChoiceRow(
            stringResource(R.string.car_settings_app_theme),
            listOf(
                AppTheme.PHONE to stringResource(R.string.car_settings_app_theme_phone),
                AppTheme.LIGHT to stringResource(R.string.car_settings_app_theme_light),
                AppTheme.DARK to stringResource(R.string.car_settings_app_theme_dark),
            ),
            theme,
        ) { CarSettings.setAppTheme(it) }

        WallpaperPicker()

        ChoiceRow(
            stringResource(R.string.car_settings_controls_theme),
            GsThemes.builtIn.map { it.id to it.shownName },
            uiTheme,
        ) { CarSettings.setUiTheme(it) }

        ChoiceRow(
            stringResource(R.string.car_settings_map_day_night),
            listOf(
                NightMode.AUTO to stringResource(R.string.car_settings_map_auto),
                NightMode.DAY to stringResource(R.string.car_settings_map_day),
                NightMode.NIGHT to stringResource(R.string.car_settings_map_night),
            ),
            night,
        ) { CarSettings.setNightMode(it) }

        ChoiceRow(
            stringResource(R.string.car_settings_units),
            listOf(
                Units.AUTO to stringResource(R.string.car_settings_units_auto),
                Units.IMPERIAL to stringResource(R.string.car_settings_units_imperial),
                Units.METRIC to stringResource(R.string.car_settings_units_metric),
                Units.UK to stringResource(R.string.car_settings_units_uk),
            ),
            units,
        ) { CarSettings.setUnits(it) }

        // The keyboard's letters: myCar's language's, or chosen here (KeyboardSetting).
        ChoiceRow(
            stringResource(R.string.car_keyboard_title),
            listOf(KeyboardLayout.AUTO to stringResource(R.string.car_keyboard_auto)) +
                KeyboardLayout.entries.map { it.id to it.shownName },
            keyboard,
            roomFor = ROOMY_NAMES,
        ) { KeyboardSetting.set(context, it) }
        Text(
            stringResource(R.string.car_keyboard_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val viInput by VietnameseInputSetting.choice.also { VietnameseInputSetting.init(context) }.collectAsState()
        ChoiceRow(
            stringResource(R.string.car_keyboard_vi_title),
            listOf(
                VietnameseInputSetting.AUTO to stringResource(R.string.car_keyboard_auto),
                ViInputMode.TELEX.id to "Telex",
                ViInputMode.VNI.id to "VNI",
                ViInputMode.OFF.id to stringResource(R.string.common_off),
            ),
            viInput,
        ) { VietnameseInputSetting.set(context, it) }
        Text(
            stringResource(R.string.car_keyboard_vi_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ChoiceRow(
            stringResource(R.string.car_settings_autoplay),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            autoplay,
        ) { CarSettings.setAutoplay(it) }

        }

        if (section == CarSettingsSection.ALL || section == CarSettingsSection.SPEED) {
        val vmFeedOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.enabled
            .also { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.init(context) }
            .collectAsState()
        val vmBubbleOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.bubbleEnabled.collectAsState()
        ChoiceRow(
            stringResource(R.string.vm_feed_enable_title),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            vmFeedOn,
        ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setEnabled(context, it) }
        if (vmFeedOn) {
            val vmBubbleSize by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.bubbleSize.collectAsState()
            val vmSoundOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.soundEnabled.collectAsState()
            ChoiceRow(
                stringResource(R.string.vm_feed_bubble_title),
                listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
                vmBubbleOn,
            ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setBubbleEnabled(context, it) }
            if (vmBubbleOn) {
                val vmBubbleStyle by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.bubbleStyle.collectAsState()
                ChoiceRow(
                    stringResource(R.string.vm_feed_bubble_style_title),
                    listOf(
                        io.github.sirionero.mycar.vmfeed.VmBubbleStyle.CARD to stringResource(R.string.vm_feed_style_card),
                        io.github.sirionero.mycar.vmfeed.VmBubbleStyle.HORIZONTAL to stringResource(R.string.vm_feed_style_horizontal),
                        io.github.sirionero.mycar.vmfeed.VmBubbleStyle.VERTICAL to stringResource(R.string.vm_feed_style_vertical),
                        io.github.sirionero.mycar.vmfeed.VmBubbleStyle.COMPACT to stringResource(R.string.vm_feed_style_compact),
                    ),
                    vmBubbleStyle,
                ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setBubbleStyle(context, it) }
                ChoiceRow(
                    stringResource(R.string.vm_feed_bubble_size_title),
                    listOf(
                        io.github.sirionero.mycar.vmfeed.VmBubbleSize.SMALL to stringResource(R.string.car_settings_size_small),
                        io.github.sirionero.mycar.vmfeed.VmBubbleSize.MEDIUM to stringResource(R.string.car_settings_size_medium),
                        io.github.sirionero.mycar.vmfeed.VmBubbleSize.LARGE to stringResource(R.string.car_settings_size_large),
                    ),
                    vmBubbleSize,
                ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setBubbleSize(context, it) }
            }
            ChoiceRow(
                stringResource(R.string.vm_feed_sound_title),
                listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
                vmSoundOn,
            ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setSoundEnabled(context, it) }
            if (vmSoundOn) {
                val vmVoiceOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.overspeedVoiceEnabled.collectAsState()
                val vmTol by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.overspeedToleranceKmh.collectAsState()
                ChoiceRow(
                    stringResource(R.string.vm_feed_voice_title),
                    listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
                    vmVoiceOn,
                ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setOverspeedVoiceEnabled(context, it) }
                ChoiceRow(
                    stringResource(R.string.vm_feed_tolerance_title),
                    listOf(0 to "+0 km/h", 3 to "+3 km/h", 5 to "+5 km/h"),
                    vmTol,
                ) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setOverspeedToleranceKmh(context, it) }
            }
        }
        }

        if (section == CarSettingsSection.ALL || section == CarSettingsSection.AUDIO_AI) {
        ChoiceRow(
            stringResource(R.string.car_settings_car_audio),
            listOf(
                AudioRoute.AUTO to stringResource(R.string.car_settings_car_audio_auto),
                AudioRoute.BLUETOOTH to stringResource(R.string.common_bluetooth),
                AudioRoute.CAR_LINK to stringResource(R.string.car_settings_car_audio_through_mycar),
            ),
            audioRoute,
        ) { CarSettings.setAudioRoute(it) }
        Text(
            stringResource(R.string.car_settings_car_audio_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChoiceRow(
            stringResource(R.string.car_settings_radio_first),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            radioFirst,
        ) { CarSettings.setRadioFirst(it) }
        Text(
            stringResource(R.string.car_settings_radio_first_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // How long Android's yes to the audio question is kept after a drive (audio/KeptYes.kt).
        ChoiceRow(
            stringResource(R.string.keep_yes_title),
            listOf(
                KeepYes.DRIVE to stringResource(R.string.keep_yes_drive),
                KeepYes.HOURS to stringResource(R.string.keep_yes_hours),
                KeepYes.REBOOT to stringResource(R.string.keep_yes_reboot),
            ),
            keepYes,
        ) { KeptYes.set(context, it) }
        Text(
            stringResource(R.string.keep_yes_car_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Shown with USB audio too: calls reach the car only over Bluetooth either way.
        ChoiceRow(
            stringResource(R.string.car_settings_bluetooth_warning),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            bluetoothWarning,
        ) { CarSettings.setBluetoothWarning(it) }
        ChoiceRow(
            stringResource(R.string.car_settings_location_warning),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            locationWarning,
        ) { CarSettings.setLocationWarning(it) }

        ChoiceRow(
            stringResource(R.string.car_settings_spoken_directions),
            listOf(false to stringResource(R.string.common_off), true to stringResource(R.string.common_on)),
            speakDirections,
        ) { CarSettings.setSpeakDirections(it) }
        Text(
            stringResource(R.string.car_settings_spoken_directions_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        AssistantPicker()

        ExperimentalFeatureRow(
            title = stringResource(R.string.car_settings_system_speech),
            description = stringResource(R.string.car_settings_system_speech_note),
            checked = systemSpeech,
        ) { CarSettings.setSystemSpeech(it) }

        val geminiKey by GeminiBrain.apiKey.collectAsState()
        if (geminiKey.isNotBlank()) {
            val geminiModel by GeminiBrain.model.collectAsState()
            val geminiModels by GeminiBrain.availableModels.collectAsState()
            val geminiVoiceMode by GeminiBrain.voiceMode.collectAsState()
            val modelOptions = listOf(GeminiBrain.MODEL_AUTO to stringResource(R.string.gemini_model_auto)) +
                geminiModels.take(3).map { it to it }
            ChoiceRow(
                stringResource(R.string.gemini_settings_model),
                modelOptions,
                geminiModel,
            ) { GeminiBrain.setModel(context, it) }
            ChoiceRow(
                stringResource(R.string.gemini_voice_title),
                listOf(
                    GeminiVoiceMode.AUTO to stringResource(R.string.gemini_voice_auto),
                    GeminiVoiceMode.ALWAYS to stringResource(R.string.gemini_voice_always),
                    GeminiVoiceMode.LOCAL to stringResource(R.string.gemini_voice_local),
                ),
                geminiVoiceMode,
            ) { GeminiBrain.setVoiceMode(context, it) }
            val testing by GeminiBrain.testing.collectAsState()
            val scope = rememberCoroutineScope()
            var testResult by remember { mutableStateOf<GeminiBrain.TestResult?>(null) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GsButton(
                    onClick = {
                        scope.launch { testResult = GeminiBrain.testConnection(context) }
                    },
                    enabled = !testing,
                    tone = GsTone.Tonal,
                    modifier = Modifier.height(56.dp),
                ) {
                    Text(
                        stringResource(if (testing) R.string.gemini_test_running else R.string.gemini_test_button),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                testResult?.let { res ->
                    Text(
                        text = if (res.ok) {
                            stringResource(R.string.gemini_test_ok, res.model, if (res.searchGrounded) "ON" else "OFF", res.latencyMs, res.reply)
                        } else {
                            stringResource(R.string.gemini_test_fail, res.error)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (res.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        }

        if (section == CarSettingsSection.ALL || section == CarSettingsSection.SYSTEM) {
        WebPageSetting()

        ScreenFit(vehicle)

        ChoiceRow(
            stringResource(R.string.car_settings_experimental),
            listOf(false to stringResource(R.string.car_settings_experimental_hide), true to stringResource(R.string.car_settings_experimental_show)),
            experimentalFeatures,
        ) { CarSettings.setExperimentalFeaturesEnabled(it) }
        if (experimentalFeatures) {
            ExperimentalFeaturesList(carSensors)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.car_settings_connection), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Info(stringResource(R.string.car_settings_info_phone), "${Build.MANUFACTURER} ${Build.MODEL}")
            Info(
                stringResource(R.string.car_settings_info_vehicle),
                if (vehicle == UNKNOWN_VEHICLE) stringResource(R.string.car_settings_unknown_vehicle) else vehicle.ifEmpty { "-" },
            )
            Info(stringResource(R.string.car_settings_info_video), display.ifEmpty { "-" })
            Info(stringResource(R.string.car_settings_info_certificate), cert?.headline ?: stringResource(R.string.car_settings_checking))
            ClusterTurnsSetting()
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.car_settings_about), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Info(stringResource(R.string.car_settings_version), io.github.sirionero.mycar.BuildConfig.VERSION_NAME)
            Info(stringResource(R.string.car_settings_build), io.github.sirionero.mycar.BuildConfig.VERSION_CODE.toString())
            ExperimentalFeatureRow(
                stringResource(R.string.car_settings_whats_new_after_updates),
                stringResource(R.string.car_settings_whats_new_after_updates_note),
                whatsNew,
            ) { CarSettings.setWhatsNewAfterUpdates(it) }
            GsButton(onClick = CarSettings::openWhatsNew, tone = GsTone.Tonal, modifier = Modifier.height(56.dp)) {
                Text(stringResource(R.string.car_settings_whats_new), style = MaterialTheme.typography.titleMedium)
            }
        }
        }
    }
}

private enum class CarSettingsSection { ALL, DISPLAY, SPEED, AUDIO_AI, SYSTEM }

/** The narrowest a choice gets before the row scrolls instead. */
private val ROOMY_CHOICE = 110.dp

/**
 * The same for choices with long names, the keyboards' ("Français · AZERTY", nine of them): sharing
 * the row at 1920x720 each had 115 dp, the names broke in two lines against the edges and
 * "Автоматически" in the middle of the word. Narrower than this each, the row scrolls instead.
 */
private val ROOMY_NAMES = 180.dp

/** [roomFor]: how wide each choice must be for them all to share the row; narrower, the row scrolls. */
@Composable
internal fun <T> ChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    roomFor: Dp = ROOMY_CHOICE,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        // Too narrow for each name whole (six choices at Extra large broke "Browse/r"): wider choices
        // that scroll, as the ones beside the map do.
        var width by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val roomy = width == 0 || with(density) { (width.toDp() - 12.dp * (options.size - 1)) / options.size } >= roomFor
        val scroll = rememberScrollState()
        Row(
            Modifier.fillMaxWidth().onSizeChanged { width = it.width }.then(if (roomy) Modifier else Modifier.horizontalScroll(scroll)),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            options.forEach { (value, label) ->
                val on = value == selected
                val scheme = MaterialTheme.colorScheme
                GsIconBox(
                    onClick = { onSelect(value) },
                    modifier = (if (roomy) Modifier.weight(1f) else Modifier.widthIn(min = ROOMY_CHOICE))
                        .height(64.dp),
                    colors = if (on) GsColors(scheme.primaryContainer, scheme.onPrimaryContainer)
                    else GsColors(scheme.surfaceContainerHigh, scheme.onSurface),
                    latched = on,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                        modifier = if (roomy) Modifier else Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Individually-switched experimental features, shown once the driver has opted into
 * experimental features as a whole. Each is its own row - a title, what it does, and a switch -
 * so the list reads fine whether there's one entry or several.
 */
@Composable
private fun ExperimentalFeaturesList(carSensors: Boolean) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ExperimentalFeatureRow(
            title = stringResource(R.string.car_vehicle_title),
            description = stringResource(R.string.car_settings_vehicle_data_note),
            checked = carSensors,
        ) { CarSettings.setCarSensorsEnabled(it) }
    }
}

@Composable
private fun ExperimentalFeatureRow(
    title: String,
    description: String,
    checked: Boolean,
    warning: Boolean = false,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            GsSwitch(checked, onCheckedChange)
        }
    }
}

/** The URL (or raw HTML) the Browser app shows. Edited with [CarKeyboard] - no phone in hand needed. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun WebPageSetting() {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf(AppSettings.startupUrl(context)) }
    val keyboardInView = remember { BringIntoViewRequester() }
    // The keyboard opens under the note: brought into sight, it could open below the screen's edge
    // and the tap seemed to do nothing. The car's Back closes it, not Settings.
    LaunchedEffect(editing) {
        if (editing) {
            withFrameNanos { }
            keyboardInView.bringIntoView()
        }
    }
    BackCloses(editing) { editing = false }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.car_settings_web_page), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Surface(
            onClick = { editing = !editing },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                url.ifEmpty { stringResource(R.string.car_settings_web_page_default) },
                style = MaterialTheme.typography.bodyLarge,
                color = if (url.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
        Text(
            stringResource(R.string.car_settings_web_page_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (editing) {
            CarKeyboard(
                url,
                onTextChange = {
                    url = it
                    AppSettings.setStartupUrl(context, it)
                },
                onSubmit = { editing = false },
                onDismiss = { editing = false },
                modifier = Modifier.bringIntoViewRequester(keyboardInView),
                // A web address: on a Greek or Russian keyboard, its Latin letters first.
                latinFirst = true,
            )
        }
    }
}

@Composable
private fun Info(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The vehicle's name when no profile matched (MyCarRunner): not a profile to save to. Shown in words. */
private const val UNKNOWN_VEHICLE = "Unknown vehicle"

/**
 * Nudges how much of the frame the UI keeps clear at the top and bottom, live, so a car's
 * display can be fitted from the driver's seat. Save writes it to this vehicle's profile.
 */
@Composable
private fun ScreenFit(vehicle: String) {
    val insets by CarEnvironment.insets.collectAsState()
    val frame by CarEnvironment.frame.collectAsState()
    val context = LocalContext.current.applicationContext
    var saved by remember { mutableStateOf<String?>(null) }
    val known = vehicle.isNotEmpty() && vehicle != UNKNOWN_VEHICLE
    val savedText = stringResource(R.string.car_settings_saved_to, vehicle)
    val notSavedText = stringResource(R.string.car_settings_save_failed)

    fun change(new: io.github.sirionero.mycar.Insets) {
        saved = null
        CarEnvironment.setInsets(new)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.car_settings_screen_fit), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Stepper(stringResource(R.string.car_settings_fit_top), insets.top) { change(insets.copy(top = (insets.top + it).coerceAtLeast(0))) }
        Stepper(stringResource(R.string.car_settings_fit_bottom), insets.bottom) { change(insets.copy(bottom = (insets.bottom + it).coerceAtLeast(0))) }
        Text(
            stringResource(R.string.car_settings_usable_height, frame.height - insets.top - insets.bottom, frame.height),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GsButton(
            onClick = {
                val ok = io.github.sirionero.mycar.VehicleProfiles.saveInsets(context, vehicle, insets)
                saved = if (ok) savedText else notSavedText
            },
            enabled = known,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(stringResource(if (known) R.string.car_settings_save_for_vehicle else R.string.car_settings_no_vehicle_profile)) }
        saved?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onStep: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1.1f))
        StepButton("−5", Modifier.weight(1f)) { onStep(-5) }
        StepButton("−1", Modifier.weight(1f)) { onStep(-1) }
        Text(
            stringResource(R.string.car_settings_pixels, value),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1.3f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        StepButton("+1", Modifier.weight(1f)) { onStep(1) }
        StepButton("+5", Modifier.weight(1f)) { onStep(5) }
    }
}

@Composable
private fun StepButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    GsIconBox(
        onClick = onClick,
        modifier = modifier.height(64.dp),
        colors = GsColors(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
        shape = MaterialTheme.shapes.large,
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

