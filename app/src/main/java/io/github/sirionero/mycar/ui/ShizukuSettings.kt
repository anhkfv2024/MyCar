package io.github.sirionero.mycar.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.shizuku.ShizukuAppEntry
import io.github.sirionero.mycar.shizuku.ShizukuHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Dedicated Shizuku page in Settings:
 * - Connection status & permission request
 * - One-tap grant for PROJECT_MEDIA & WRITE_SECURE_SETTINGS (replaces adb)
 * - Searchable list of installed Android apps queried & launched via Shizuku
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShizukuSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(ShizukuHelper.status(context)) }
    var includeSystem by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<ShizukuAppEntry>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(false) }
    var granting by remember { mutableStateOf(false) }

    fun refreshStatus() {
        status = ShizukuHelper.status(context)
    }

    fun loadApps() {
        loadingApps = true
        scope.launch {
            apps = withContext(Dispatchers.IO) {
                ShizukuHelper.listApps(context, includeSystem = includeSystem)
            }
            loadingApps = false
        }
    }

    DisposableEffect(Unit) {
        val permListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuHelper.REQUEST_CODE) {
                refreshStatus()
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    loadApps()
                }
            }
        }
        val binderReceived = Shizuku.OnBinderReceivedListener { refreshStatus() }
        val binderDead = Shizuku.OnBinderDeadListener { refreshStatus() }
        runCatching {
            Shizuku.addRequestPermissionResultListener(permListener)
            Shizuku.addBinderReceivedListener(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
        }
        onDispose {
            runCatching {
                Shizuku.removeRequestPermissionResultListener(permListener)
                Shizuku.removeBinderReceivedListener(binderReceived)
                Shizuku.removeBinderDeadListener(binderDead)
            }
        }
    }

    LaunchedEffect(status, includeSystem) {
        loadApps()
    }

    // Section 1: Status & Permission
    SettingsSection(
        title = stringResource(R.string.shizuku_status_title),
        footer = stringResource(R.string.shizuku_status_footer),
    ) {
        val statusText = when (status) {
            ShizukuHelper.Status.NOT_INSTALLED -> stringResource(R.string.shizuku_status_not_installed)
            ShizukuHelper.Status.NOT_RUNNING -> stringResource(R.string.shizuku_status_not_running)
            ShizukuHelper.Status.NEEDS_PERMISSION -> stringResource(R.string.shizuku_status_needs_permission)
            ShizukuHelper.Status.READY -> stringResource(R.string.shizuku_status_ready)
        }
        SettingsRow(
            title = statusText,
            subtitle = when (status) {
                ShizukuHelper.Status.NOT_INSTALLED -> stringResource(R.string.shizuku_action_install_hint)
                ShizukuHelper.Status.NOT_RUNNING -> stringResource(R.string.shizuku_action_start_hint)
                ShizukuHelper.Status.NEEDS_PERMISSION -> stringResource(R.string.shizuku_action_permission_hint)
                ShizukuHelper.Status.READY -> stringResource(R.string.shizuku_action_ready_hint)
            },
            trailing = {
                IconButton(onClick = {
                    refreshStatus()
                    loadApps()
                }) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.shizuku_refresh))
                }
            },
        )
        SettingsDivider()
        FlowRow(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (status) {
                ShizukuHelper.Status.NOT_INSTALLED -> Button(
                    onClick = { ShizukuHelper.openShizukuApp(context) },
                ) { Text(stringResource(R.string.shizuku_get_app)) }
                ShizukuHelper.Status.NOT_RUNNING -> Button(
                    onClick = { ShizukuHelper.openShizukuApp(context) },
                ) { Text(stringResource(R.string.shizuku_open_app)) }
                ShizukuHelper.Status.NEEDS_PERMISSION -> Button(
                    onClick = { ShizukuHelper.requestPermission() },
                ) { Text(stringResource(R.string.shizuku_request_permission)) }
                ShizukuHelper.Status.READY -> Button(
                    onClick = {
                        granting = true
                        scope.launch {
                            val (ok, detail) = withContext(Dispatchers.IO) {
                                ShizukuHelper.grantCarAudioPermissions(context)
                            }
                            granting = false
                            val msg = if (ok) {
                                context.getString(R.string.shizuku_grant_done)
                            } else {
                                context.getString(R.string.shizuku_grant_failed, detail)
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !granting,
                ) { Text(stringResource(R.string.shizuku_grant_audio_perms)) }
            }
            if (status == ShizukuHelper.Status.READY) {
                OutlinedButton(onClick = { ShizukuHelper.openShizukuApp(context) }) {
                    Text(stringResource(R.string.shizuku_open_app))
                }
            }
        }
        val audioMode by io.github.sirionero.mycar.audio.ShizukuAudioCapture.mode.collectAsState()
        val activeAudioStatus by io.github.sirionero.mycar.audio.ShizukuAudioCapture.activeStatus.collectAsState()
        var showAudioModePicker by remember { mutableStateOf(false) }
        val audioModeLabel = when (audioMode) {
            io.github.sirionero.mycar.audio.ShizukuAudioCapture.Mode.OFF -> stringResource(R.string.shizuku_audio_mode_off)
            io.github.sirionero.mycar.audio.ShizukuAudioCapture.Mode.REMOTE_SUBMIX -> stringResource(R.string.shizuku_audio_mode_submix)
            io.github.sirionero.mycar.audio.ShizukuAudioCapture.Mode.AUDIO_POLICY -> stringResource(R.string.shizuku_audio_mode_policy)
        }
        val subtitleText = if (activeAudioStatus.isNotBlank()) "$audioModeLabel\n• $activeAudioStatus" else audioModeLabel
        SettingsDivider()
        SettingsRow(
            stringResource(R.string.shizuku_audio_mode_title),
            Modifier.clickable { showAudioModePicker = true },
            subtitle = subtitleText,
            icon = Icons.Filled.Settings,
        )
        if (showAudioModePicker) {
            PickDialog(
                title = stringResource(R.string.shizuku_audio_mode_title),
                options = listOf(
                    Pick(io.github.sirionero.mycar.audio.ShizukuAudioCapture.Mode.OFF, stringResource(R.string.shizuku_audio_mode_off)),
                    Pick(io.github.sirionero.mycar.audio.ShizukuAudioCapture.Mode.REMOTE_SUBMIX, stringResource(R.string.shizuku_audio_mode_submix)),
                    Pick(io.github.sirionero.mycar.audio.ShizukuAudioCapture.Mode.AUDIO_POLICY, stringResource(R.string.shizuku_audio_mode_policy)),
                ),
                selected = audioMode,
                onPick = {
                    io.github.sirionero.mycar.audio.ShizukuAudioCapture.setMode(context, it)
                    showAudioModePicker = false
                },
                onDismiss = { showAudioModePicker = false },
                note = stringResource(R.string.shizuku_audio_mode_note),
            )
        }
    }

    VmFeedSection()

    // Section 2: Android Apps List via Shizuku
    remember { ShizukuHelper.loadSelected(context) }
    val selectedApps by ShizukuHelper.selectedApps.collectAsState()
    var onlySelected by remember { mutableStateOf(false) }

    val filtered = remember(apps, query, onlySelected, selectedApps) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            (!onlySelected || app.packageName in selectedApps) &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    SettingsSection(
        title = stringResource(R.string.shizuku_apps_title, filtered.size),
        footer = stringResource(
            if (status == ShizukuHelper.Status.READY) R.string.shizuku_apps_footer_ready
            else R.string.shizuku_apps_footer_fallback,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.shizuku_selected_count, selectedApps.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (selectedApps.isNotEmpty()) {
                TextButton(onClick = { ShizukuHelper.clearSelected(context) }) {
                    Text(stringResource(R.string.shizuku_clear_selected))
                }
            }
        }
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.shizuku_only_selected),
            checked = onlySelected,
            subtitle = stringResource(R.string.shizuku_only_selected_detail),
        ) { onlySelected = it }
        SettingsDivider()
        SwitchRow(
            title = stringResource(R.string.shizuku_include_system),
            checked = includeSystem,
            subtitle = stringResource(R.string.shizuku_include_system_detail),
        ) { includeSystem = it }
        SettingsDivider()
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.shizuku_search_apps)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (loadingApps) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                Text(stringResource(R.string.common_loading))
            }
        } else if (filtered.isEmpty()) {
            SettingsRow(
                title = stringResource(R.string.shizuku_apps_empty),
            )
        } else {
            filtered.forEachIndexed { _, app ->
                val isSelected = app.packageName in selectedApps
                SettingsDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { ShizukuHelper.setSelected(context, app.packageName, !isSelected) }
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { ShizukuHelper.setSelected(context, app.packageName, it) },
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (app.isSystem) "${app.packageName} · ${stringResource(R.string.shizuku_system_tag)}"
                            else app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        val ok = ShizukuHelper.launchApp(context, app.packageName)
                        if (!ok) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.shizuku_launch_failed, app.label),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.common_open),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
