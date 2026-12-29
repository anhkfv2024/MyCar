package io.github.sirionero.mycar.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.CarSettings
import io.github.sirionero.mycar.speech.PhoneVoice
import io.github.sirionero.mycar.speech.TtsLocaleHelper
import io.github.sirionero.mycar.speech.VoiceLanguages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.CheckCircle
import io.github.sirionero.mycar.AppLanguage
import io.github.sirionero.mycar.car.CarAssistant

/** The phone's text-to-speech as this screen finds it: the engine (its package and name), and whether it has a voice for the language. */
private class VoiceCheck(val engine: String?, val label: String?, val available: Boolean)

/**
 * Shows the active local TTS engine status and warns when it can't speak the app's active language
 * (e.g. Chinese-ROM vivo/iQOO default TTS lacking Vietnamese). Includes a button to open system
 * TTS settings and a button to test speaking through CarAssistant (including Gemini TTS fallback).
 */
@Composable
internal fun PhoneVoiceSection() {
    val context = LocalContext.current
    remember { PhoneVoice.load(context) }
    val silence by PhoneVoice.silence.collectAsState()
    val systemSpeech by CarSettings.systemSpeech.collectAsState()
    // Asked again each time the screen comes back: from Android's settings, a voice may be there now.
    val round = rememberResumeCount()
    // Check the app's active language even when no offline STT model is downloaded yet.
    val locale = remember(round, systemSpeech) {
        VoiceLanguages.speakingLocale(VoiceLanguages.current(context))
    }
    var check by remember { mutableStateOf<VoiceCheck?>(null) }
    DisposableEffect(round, locale) {
        // The first round comes with the screen's first resume.
        if (round == 0) return@DisposableEffect onDispose {}
        val main = Handler(Looper.getMainLooper())
        var engine: TextToSpeech? = null
        var over = false

        fun runCheck(targetPkg: String?, allowOemSwitch: Boolean) {
            val listener = TextToSpeech.OnInitListener { status ->
                main.post {
                    val tts = engine
                    if (over || tts == null) return@post
                    if (status != TextToSpeech.SUCCESS) {
                        check = VoiceCheck(targetPkg, null, available = false)
                        over = true
                        runCatching { tts.shutdown() }
                        return@post
                    }
                    val pkg = targetPkg ?: runCatching { tts.defaultEngine }.getOrNull()
                    val installed = runCatching { tts.engines }.getOrNull().orEmpty()
                    if (allowOemSwitch) {
                        val nonOem = TtsLocaleHelper.preferredNonOemEngine(
                            currentPkg = pkg,
                            langCode = locale.language,
                            installed = installed.map { it.name },
                            excluded = TtsLocaleHelper.excludedFor(locale.language),
                        )
                        if (nonOem != null) {
                            runCatching { tts.shutdown() }
                            runCheck(nonOem, allowOemSwitch = false)
                            return@post
                        }
                    }
                    val label = installed.firstOrNull { it.name == pkg }?.label
                    val result = TtsLocaleHelper.applyLocaleAndVoice(tts, locale)
                    check = VoiceCheck(pkg, label, result >= TextToSpeech.LANG_AVAILABLE)
                    over = true
                    runCatching { tts.shutdown() }
                }
            }
            engine = if (targetPkg.isNullOrBlank()) {
                TextToSpeech(context.applicationContext, listener)
            } else {
                TextToSpeech(context.applicationContext, listener, targetPkg)
            }
        }

        val preferredEngine = TtsLocaleHelper.preferredEngine(locale.language)
        runCheck(preferredEngine, allowOemSwitch = preferredEngine.isNullOrBlank())
        onDispose {
            if (!over) {
                over = true
                runCatching { engine?.shutdown() }
            }
        }
    }
    val found = check ?: return
    val s = silence
    // Silent in the car with this engine and language - unless it had no voice then and has one now: added since.
    val silentHere = s != null && s.engine == found.engine && s.language == locale.toLanguageTag() && !(s.noVoice && found.available)
    val needsWarning = !found.available || silentHere

    val language = locale.getDisplayLanguage(context.resources.configuration.locales[0]).ifEmpty { locale.toLanguageTag() }
    val engineName = found.label ?: found.engine
    val samplePhrase = if (AppLanguage.current(context) == AppLanguage.VIETNAMESE) {
        "Xin chào, giọng nói tiếng Việt trên myCar đang hoạt động."
    } else {
        "Hello, your myCar voice is working."
    }

    SettingsSection {
        if (needsWarning) {
            SettingsRow(
                stringResource(R.string.phone_voice_missing_title, language),
                subtitle = when {
                    engineName == null -> stringResource(R.string.phone_voice_no_engine_detail, language)
                    !found.available -> stringResource(R.string.phone_voice_missing_detail, engineName, language)
                    else -> stringResource(R.string.phone_voice_silent_detail, engineName, language)
                },
                icon = Icons.Filled.Warning,
                tint = MaterialTheme.colorScheme.error,
            )
        } else {
            SettingsRow(
                stringResource(R.string.phone_voice_ready_title, language),
                subtitle = stringResource(R.string.phone_voice_ready_detail, engineName ?: "?"),
                icon = Icons.Filled.CheckCircle,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Button(onClick = { openSpeechSettings(context) }) {
                Text(stringResource(R.string.phone_voice_open_settings))
            }
            OutlinedButton(
                onClick = {
                    CarAssistant.init(context)
                    CarAssistant.say(samplePhrase) {}
                },
            ) {
                Text(stringResource(R.string.phone_voice_test_button))
            }
        }
    }
}

/** Android's text-to-speech settings, where a voice or another engine is chosen; its Settings if a phone has no such page. */
private fun openSpeechSettings(context: Context) {
    val opened = runCatching { context.startActivity(Intent(TTS_SETTINGS)) }.isSuccess ||
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }.isSuccess
    if (!opened) MyCarLog.w("voice: neither the text-to-speech settings nor Android's settings opened")
}

/** The page of Android's Settings for text-to-speech (no constant for it in the SDK). */
private const val TTS_SETTINGS = "com.android.settings.TTS_SETTINGS"
