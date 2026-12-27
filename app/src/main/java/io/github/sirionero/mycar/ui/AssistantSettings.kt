package io.github.sirionero.mycar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.AssistantChoice
import io.github.sirionero.mycar.car.CarSettings
import io.github.sirionero.mycar.car.GeminiBrain
import io.github.sirionero.mycar.car.GeminiVoiceMode
import io.github.sirionero.mycar.car.PhoneAssistants
import kotlinx.coroutines.launch

/**
 * Which voice assistant the car's microphone and the steering wheel's voice button start, and how
 * myCar's own listens: the car Settings' choices, on the phone too, on the same keys.
 */
@Composable
internal fun AssistantSection() {
    val context = LocalContext.current
    val current by AssistantChoice.current.collectAsState()
    val systemSpeech by CarSettings.systemSpeech.collectAsState()
    val apps = remember { PhoneAssistants.installed(context) }
    SettingsSection(stringResource(R.string.assistant_picker_title), footer = stringResource(R.string.assistant_picker_footer)) {
        AssistantRow(PhoneAssistants.MYCAR, "myCar", current)
        SettingsDivider()
        AssistantRow(PhoneAssistants.PHONE, stringResource(R.string.assistant_choice_phone), current)
        apps.forEach { app ->
            SettingsDivider()
            AssistantRow(app.packageName, app.label, current)
        }
    }
    SettingsSection {
        SwitchRow(
            stringResource(R.string.car_settings_system_speech),
            systemSpeech,
            stringResource(R.string.car_settings_system_speech_note),
        ) { CarSettings.setSystemSpeech(it) }
    }
    GeminiAssistantSection()
}

@Composable
private fun GeminiAssistantSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on by GeminiBrain.enabled.collectAsState()
    val savedKey by GeminiBrain.apiKey.collectAsState()
    val model by GeminiBrain.model.collectAsState()
    val availableModels by GeminiBrain.availableModels.collectAsState()
    val activeModel by GeminiBrain.activeModel.collectAsState()
    val loadingModels by GeminiBrain.loadingModels.collectAsState()
    val voiceMode by GeminiBrain.voiceMode.collectAsState()
    var key by remember(savedKey) { mutableStateOf(savedKey) }
    var customModel by remember(model, availableModels) {
        mutableStateOf(if (model != GeminiBrain.MODEL_AUTO && model !in availableModels.take(8)) model else "")
    }

    LaunchedEffect(savedKey) {
        if (savedKey.isNotBlank()) GeminiBrain.refreshModels(context)
    }

    SettingsSection(stringResource(R.string.gemini_settings_title), footer = stringResource(R.string.gemini_settings_footer)) {
        SwitchRow(stringResource(R.string.gemini_settings_enable), on) { GeminiBrain.setEnabled(context, it) }
        SettingsDivider()
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text(stringResource(R.string.gemini_settings_api_key)) },
            placeholder = { Text(stringResource(R.string.gemini_settings_api_key_placeholder)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardActions = KeyboardActions(onDone = { GeminiBrain.setApiKey(context, key) }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged { if (!it.isFocused && key != savedKey) GeminiBrain.setApiKey(context, key) },
        )
    }

    SettingsSection(stringResource(R.string.gemini_voice_title)) {
        val voiceChoices = listOf(
            GeminiVoiceMode.AUTO to stringResource(R.string.gemini_voice_auto),
            GeminiVoiceMode.ALWAYS to stringResource(R.string.gemini_voice_always),
            GeminiVoiceMode.LOCAL to stringResource(R.string.gemini_voice_local),
        )
        voiceChoices.forEachIndexed { index, (mode, label) ->
            if (index > 0) SettingsDivider()
            SettingsRow(
                label,
                Modifier.selectable(mode == voiceMode, role = Role.RadioButton) { GeminiBrain.setVoiceMode(context, mode) },
                trailing = { RadioButton(selected = mode == voiceMode, onClick = null) },
            )
        }
    }

    SettingsSection(stringResource(R.string.gemini_settings_model)) {
        SettingsRow(
            stringResource(R.string.gemini_model_auto),
            Modifier.selectable(model == GeminiBrain.MODEL_AUTO, role = Role.RadioButton) {
                GeminiBrain.setModel(context, GeminiBrain.MODEL_AUTO)
            },
            subtitle = activeModel.takeIf { it.isNotBlank() }?.let { stringResource(R.string.gemini_model_active, it) },
            trailing = { RadioButton(selected = model == GeminiBrain.MODEL_AUTO, onClick = null) },
        )
        SettingsDivider()
        TextButton(
            onClick = {
                scope.launch {
                    if (key != savedKey) GeminiBrain.setApiKey(context, key)
                    GeminiBrain.refreshModels(context)
                }
            },
            enabled = !loadingModels && key.isNotBlank(),
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(stringResource(if (loadingModels) R.string.gemini_models_loading else R.string.gemini_models_refresh))
        }
        availableModels.take(8).forEach { id ->
            SettingsDivider()
            SettingsRow(
                id,
                Modifier.selectable(id == model, role = Role.RadioButton) { GeminiBrain.setModel(context, id) },
                trailing = { RadioButton(selected = id == model, onClick = null) },
            )
        }
        SettingsDivider()
        OutlinedTextField(
            value = customModel,
            onValueChange = { customModel = it },
            label = { Text(stringResource(R.string.gemini_model_custom)) },
            placeholder = { Text("gemini-flash-latest") },
            singleLine = true,
            keyboardActions = KeyboardActions(onDone = { if (customModel.isNotBlank()) GeminiBrain.setModel(context, customModel) }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged {
                    if (!it.isFocused && customModel.isNotBlank() && customModel.trim() != model) {
                        GeminiBrain.setModel(context, customModel)
                    }
                },
        )
    }
}

@Composable
private fun AssistantRow(id: String, label: String, current: String) {
    SettingsRow(
        label,
        Modifier.selectable(id == current, role = Role.RadioButton) { AssistantChoice.set(id) },
        trailing = { RadioButton(selected = id == current, onClick = null) },
    )
}
