package io.github.sirionero.mycar.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.Insets
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.VehicleProfile
import io.github.sirionero.mycar.VehicleProfiles

/**
 * In-app editor for `vehicles.json` (resolution & insets overrides per head unit),
 * shown under Settings > My cars so drivers don't need adb to edit it.
 */
@Composable
internal fun VehicleProfilesSection() {
    val context = LocalContext.current
    var profiles by remember { mutableStateOf(VehicleProfiles.load(context)) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var adding by remember { mutableStateOf(false) }
    var rawOpen by remember { mutableStateOf(false) }

    SettingsSection(
        title = stringResource(R.string.vehicles_json_title),
        footer = stringResource(R.string.vehicles_json_footer),
    ) {
        if (profiles.isEmpty()) {
            SettingsRow(
                stringResource(R.string.vehicles_json_empty),
                subtitle = stringResource(R.string.vehicles_json_add),
                modifier = Modifier.clickable { adding = true },
            )
        } else {
            profiles.forEachIndexed { index, profile ->
                if (index > 0) SettingsDivider()
                val details = buildList {
                    profile.resolution?.let { add(it) }
                    profile.insets?.let { ins ->
                        add("T:${ins.top} B:${ins.bottom} L:${ins.left} R:${ins.right}")
                    }
                    if (profile.match.isNotEmpty()) {
                        add(profile.match.entries.joinToString(", ") { "${it.key}=${it.value}" })
                    }
                }.joinToString(" · ")
                SettingsRow(
                    profile.name,
                    modifier = Modifier.clickable { editingIndex = index },
                    subtitle = details.ifEmpty { null },
                    trailing = {
                        IconButton(onClick = {
                            val updated = profiles.toMutableList().apply { removeAt(index) }
                            if (VehicleProfiles.saveAll(context, updated)) {
                                profiles = updated
                                Toast.makeText(context, context.getString(R.string.vehicles_json_saved), Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.common_delete))
                        }
                    },
                )
            }
        }
        SettingsDivider()
        SettingsRow(
            stringResource(R.string.vehicles_json_add),
            modifier = Modifier.clickable { adding = true },
            icon = Icons.Filled.Add,
        )
        SettingsDivider()
        SettingsRow(
            stringResource(R.string.vehicles_json_raw),
            modifier = Modifier.clickable { rawOpen = true },
            icon = Icons.Filled.Edit,
        )
    }

    if (adding) {
        VehicleProfileDialog(
            initial = null,
            onSave = { profile ->
                val updated = profiles + profile
                if (VehicleProfiles.saveAll(context, updated)) {
                    profiles = updated
                    Toast.makeText(context, context.getString(R.string.vehicles_json_saved), Toast.LENGTH_SHORT).show()
                }
                adding = false
            },
            onDismiss = { adding = false },
        )
    }

    editingIndex?.let { idx ->
        val current = profiles.getOrNull(idx)
        if (current != null) {
            VehicleProfileDialog(
                initial = current,
                onSave = { profile ->
                    val updated = profiles.toMutableList().apply { set(idx, profile) }
                    if (VehicleProfiles.saveAll(context, updated)) {
                        profiles = updated
                        Toast.makeText(context, context.getString(R.string.vehicles_json_saved), Toast.LENGTH_SHORT).show()
                    }
                    editingIndex = null
                },
                onDismiss = { editingIndex = null },
            )
        } else {
            editingIndex = null
        }
    }

    if (rawOpen) {
        var text by remember { mutableStateOf(VehicleProfiles.readRaw(context)) }
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { rawOpen = false },
            title = { Text(stringResource(R.string.vehicles_json_raw)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            error = false
                        },
                        minLines = 8,
                        maxLines = 16,
                        isError = error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (error) {
                        Text(
                            stringResource(R.string.vehicles_json_invalid),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (VehicleProfiles.writeRaw(context, text)) {
                        profiles = VehicleProfiles.load(context)
                        Toast.makeText(context, context.getString(R.string.vehicles_json_saved), Toast.LENGTH_SHORT).show()
                        rawOpen = false
                    } else {
                        error = true
                    }
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(onClick = { rawOpen = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

@Composable
private fun VehicleProfileDialog(
    initial: VehicleProfile?,
    onSave: (VehicleProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var headUnitName by remember { mutableStateOf(initial?.match?.get("headUnitName").orEmpty()) }
    var carModel by remember { mutableStateOf(initial?.match?.get("carModel").orEmpty()) }
    var carYear by remember { mutableStateOf(initial?.match?.get("carYear").orEmpty()) }
    var resolution by remember { mutableStateOf(initial?.resolution.orEmpty()) }
    var top by remember { mutableStateOf((initial?.insets?.top ?: 0).toString()) }
    var bottom by remember { mutableStateOf((initial?.insets?.bottom ?: 0).toString()) }
    var left by remember { mutableStateOf((initial?.insets?.left ?: 0).toString()) }
    var right by remember { mutableStateOf((initial?.insets?.right ?: 0).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.vehicles_json_add else R.string.vehicles_json_edit,
                ),
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text(stringResource(R.string.cars_name)) },
                    placeholder = { Text("VinFast VF8 / Mazda CX-5") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    headUnitName,
                    { headUnitName = it },
                    label = { Text("headUnitName") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    carModel,
                    { carModel = it },
                    label = { Text("carModel") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    carYear,
                    { carYear = it },
                    label = { Text("carYear") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    resolution,
                    { resolution = it },
                    label = { Text(stringResource(R.string.vehicles_json_resolution)) },
                    placeholder = { Text("1280x720") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        top,
                        { top = it.filter { c -> c.isDigit() } },
                        label = { Text("Top") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        bottom,
                        { bottom = it.filter { c -> c.isDigit() } },
                        label = { Text("Bottom") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        left,
                        { left = it.filter { c -> c.isDigit() } },
                        label = { Text("Left") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        right,
                        { right = it.filter { c -> c.isDigit() } },
                        label = { Text("Right") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val match = buildMap {
                        if (headUnitName.isNotBlank()) put("headUnitName", headUnitName.trim())
                        if (carModel.isNotBlank()) put("carModel", carModel.trim())
                        if (carYear.isNotBlank()) put("carYear", carYear.trim())
                    }
                    onSave(
                        VehicleProfile(
                            name = name.trim(),
                            match = match,
                            resolution = resolution.trim().ifEmpty { null },
                            insets = Insets(
                                top = top.toIntOrNull() ?: 0,
                                bottom = bottom.toIntOrNull() ?: 0,
                                left = left.toIntOrNull() ?: 0,
                                right = right.toIntOrNull() ?: 0,
                            ),
                        ),
                    )
                },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
