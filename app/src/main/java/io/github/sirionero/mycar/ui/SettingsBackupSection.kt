package io.github.sirionero.mycar.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.SettingsBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsBackupSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = SettingsBackup.exportJson(context)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: return@runCatching false
                    true
                }.getOrDefault(false)
            }
            val msg = if (ok) {
                context.getString(R.string.backup_export_ok)
            } else {
                context.getString(R.string.backup_export_failed)
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: return@runCatching null
                    SettingsBackup.importJson(context, raw)
                }.getOrNull()
            }
            val msg = if (result != null) {
                context.getString(R.string.backup_import_ok, result.restoredPrefs)
            } else {
                context.getString(R.string.backup_import_failed)
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    SettingsSection(stringResource(R.string.backup_section_title)) {
        SettingsRow(
            title = stringResource(R.string.backup_row_title),
            subtitle = stringResource(R.string.backup_row_detail),
            icon = Icons.Filled.Settings,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Button(onClick = { exportLauncher.launch("mycar-settings-backup.json") }) {
                Text(stringResource(R.string.backup_export_button))
            }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                Text(stringResource(R.string.backup_import_button))
            }
        }
    }
}
