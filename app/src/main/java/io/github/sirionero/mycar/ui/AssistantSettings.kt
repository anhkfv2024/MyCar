package io.github.sirionero.mycar.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.AssistantChoice
import io.github.sirionero.mycar.car.CarSettings
import io.github.sirionero.mycar.car.GeminiBrain
import io.github.sirionero.mycar.car.GeminiVoiceMode
import io.github.sirionero.mycar.car.LiveWebSearch
import io.github.sirionero.mycar.car.PhoneAssistants
import io.github.sirionero.mycar.car.QuickQuestions
import io.github.sirionero.mycar.speech.VoiceLanguage
import io.github.sirionero.mycar.speech.VoiceLanguages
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
    QuickQuestionsSection()
    GeminiAssistantSection()
}

@Composable
private fun GeminiAssistantSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on by GeminiBrain.enabled.collectAsState()
    val shareNotifs by GeminiBrain.shareNotifications.collectAsState()
    val assistantChoice by AssistantChoice.current.collectAsState()
    val savedKey by GeminiBrain.apiKey.collectAsState()
    val model by GeminiBrain.model.collectAsState()
    val availableModels by GeminiBrain.availableModels.collectAsState()
    val activeModel by GeminiBrain.activeModel.collectAsState()
    val loadingModels by GeminiBrain.loadingModels.collectAsState()
    val testing by GeminiBrain.testing.collectAsState()
    val voiceMode by GeminiBrain.voiceMode.collectAsState()
    var key by remember(savedKey) { mutableStateOf(savedKey) }
    var showKey by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<GeminiBrain.TestResult?>(null) }
    var customModel by remember(model, availableModels) {
        mutableStateOf(if (model != GeminiBrain.MODEL_AUTO && model !in availableModels.take(8)) model else "")
    }

    LaunchedEffect(on, savedKey) {
        if (on && savedKey.isNotBlank()) GeminiBrain.refreshModels(context)
    }

    SettingsSection(stringResource(R.string.gemini_settings_title), footer = stringResource(R.string.gemini_settings_footer)) {
        if (on && assistantChoice != PhoneAssistants.MYCAR) {
            SettingsRow(
                stringResource(R.string.gemini_assistant_not_selected),
                Modifier.selectable(selected = false, role = Role.Button) { AssistantChoice.set(PhoneAssistants.MYCAR) },
            )
            SettingsDivider()
        }
        SwitchRow(stringResource(R.string.gemini_settings_enable), on) { GeminiBrain.setEnabled(context, it) }
        SettingsDivider()
        SwitchRow(
            stringResource(R.string.gemini_settings_share_notifications),
            shareNotifs,
            stringResource(R.string.gemini_settings_share_notifications_note),
        ) { GeminiBrain.setShareNotifications(context, it) }
        SettingsDivider()
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                GeminiBrain.setApiKey(context, it)
            },
            label = { Text(stringResource(R.string.gemini_settings_api_key)) },
            placeholder = { Text(stringResource(R.string.gemini_settings_api_key_placeholder)) },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "••••" else "ABC")
                }
            },
            keyboardActions = KeyboardActions(onDone = { GeminiBrain.setApiKey(context, key) }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged { if (!it.isFocused && key.trim() != savedKey) GeminiBrain.setApiKey(context, key) },
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            FilledTonalButton(
                onClick = {
                    scope.launch {
                        testResult = GeminiBrain.testConnection(context, key)
                    }
                },
                enabled = !testing,
            ) {
                Text(stringResource(if (testing) R.string.gemini_test_running else R.string.gemini_test_button))
            }
            testResult?.let { res ->
                val bg = if (res.ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
                val fg = if (res.ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                Surface(
                    color = bg,
                    contentColor = fg,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        text = if (res.ok) {
                            stringResource(R.string.gemini_test_ok, res.model, if (res.searchGrounded) "ON" else "OFF", res.latencyMs, res.reply)
                        } else {
                            stringResource(R.string.gemini_test_fail, res.error)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }

    val savedTavilyKey by LiveWebSearch.tavilyApiKey.collectAsState()
    var tavilyKey by remember(savedTavilyKey) { mutableStateOf(savedTavilyKey) }
    var showTavilyKey by remember { mutableStateOf(false) }

    SettingsSection(
        stringResource(R.string.tavily_settings_title),
        footer = stringResource(R.string.tavily_settings_footer),
    ) {
        OutlinedTextField(
            value = tavilyKey,
            onValueChange = {
                tavilyKey = it
                LiveWebSearch.setTavilyApiKey(context, it)
            },
            label = { Text(stringResource(R.string.tavily_settings_api_key)) },
            placeholder = { Text(stringResource(R.string.tavily_settings_api_key_placeholder)) },
            singleLine = true,
            visualTransformation = if (showTavilyKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showTavilyKey = !showTavilyKey }) {
                    Text(if (showTavilyKey) "••••" else "ABC")
                }
            },
            keyboardActions = KeyboardActions(onDone = { LiveWebSearch.setTavilyApiKey(context, tavilyKey) }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged {
                    if (!it.isFocused && tavilyKey.trim() != savedTavilyKey) {
                        LiveWebSearch.setTavilyApiKey(context, tavilyKey)
                    }
                },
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
                    if (key.trim() != savedKey) GeminiBrain.setApiKey(context, key)
                    GeminiBrain.refreshModels(context, force = true)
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
            onValueChange = {
                customModel = it
                if (it.isNotBlank()) GeminiBrain.setModel(context, it)
            },
            label = { Text(stringResource(R.string.gemini_model_custom)) },
            placeholder = { Text("gemini-2.5-flash") },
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

@Composable
private fun QuickQuestionsSection() {
    val context = LocalContext.current
    val saved by QuickQuestions.questions.collectAsState()
    val isVi = VoiceLanguages.current(context) == VoiceLanguage.VI
    val items = QuickQuestions.effective(saved, isVi)
    var draft by remember { mutableStateOf("") }

    SettingsSection(
        stringResource(R.string.assistant_quick_questions_title),
        footer = stringResource(R.string.assistant_quick_questions_footer),
    ) {
        items.forEachIndexed { index, q ->
            if (index > 0) SettingsDivider()
            SettingsRow(
                q,
                trailing = {
                    TextButton(onClick = { QuickQuestions.remove(context, q) }) {
                        Text(stringResource(R.string.assistant_quick_questions_remove))
                    }
                },
            )
        }
        SettingsDivider()
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(stringResource(R.string.assistant_quick_questions_add_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (draft.isNotBlank()) {
                    QuickQuestions.add(context, draft)
                    draft = ""
                }
            }),
            trailingIcon = {
                TextButton(
                    onClick = {
                        QuickQuestions.add(context, draft)
                        draft = ""
                    },
                    enabled = draft.isNotBlank() && items.size < QuickQuestions.MAX_ITEMS,
                ) {
                    Text(stringResource(R.string.assistant_quick_questions_add))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (saved.isNotEmpty()) {
            SettingsDivider()
            TextButton(
                onClick = { QuickQuestions.resetDefaults(context) },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Text(stringResource(R.string.assistant_quick_questions_reset))
            }
        }
    }
}
