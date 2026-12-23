package io.github.sirionero.mycar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.audio.AudioRoute
import io.github.sirionero.mycar.audio.CarRoutes
import io.github.sirionero.mycar.car.CarProfileRules
import io.github.sirionero.mycar.car.CarProfiles
import io.github.sirionero.mycar.car.CarSettings
import java.util.Date

/**
 * My cars, on the phone: the cars myCar remembers, and for each its page, with its name, whether it
 * keeps settings of its own, its audio, and the way into its car screen settings ([onEditScreen]:
 * the Car screen group, with that car's settings in use while it's open, see [CarProfiles.edit]).
 */
@Composable
internal fun MyCarsSettings(open: String?, onOpen: (String?) -> Unit, onEditScreen: (String) -> Unit) {
    val cars by CarProfiles.cars.collectAsState()
    val car = cars.firstOrNull { it.id == open }
    val context = LocalContext.current
    // The debug build's CI shots: cars as if driven (car-preview.sh, phone-cars).
    LaunchedEffect(Unit) {
        if (io.github.sirionero.mycar.BuildConfig.DEBUG) {
            (context as? android.app.Activity)?.intent?.getStringExtra("fakeCars")?.let { CarProfiles.seedForPreview(it.split(',')) }
        }
    }
    // A car forgotten (or trimmed) while its page was open: back to the list.
    LaunchedEffect(open, car == null) { if (open != null && car == null) onOpen(null) }
    if (car == null) CarList(cars, onOpen) else CarPage(car, onEditScreen)
}

@Composable
private fun CarList(cars: List<CarProfileRules.Car>, onOpen: (String) -> Unit) {
    val drive by CarProfiles.drive.collectAsState()
    SettingsSection(header = androidx.compose.ui.text.AnnotatedString(stringResource(R.string.cars_intro))) {
        if (cars.isEmpty()) {
            SettingsRow(
                stringResource(R.string.cars_none),
                icon = ImageVector.vectorResource(R.drawable.sym_garage),
            )
        }
        cars.forEachIndexed { i, car ->
            if (i > 0) SettingsDivider()
            val whenText = if (car.id == drive) stringResource(R.string.cars_connected_now) else lastDrive(car)
            val settings = stringResource(if (car.own) R.string.cars_own_on else R.string.cars_own_off)
            SettingsRow(
                carName(car),
                Modifier.clickable { onOpen(car.id) },
                subtitle = listOfNotNull(whenText, settings).joinToString(" · "),
                icon = ImageVector.vectorResource(R.drawable.sym_directions_car),
                trailing = { Chevron() },
            )
        }
    }
    VehicleProfilesSection()
}

@Composable
private fun CarPage(car: CarProfileRules.Car, onEditScreen: (String) -> Unit) {
    val drive by CarProfiles.drive.collectAsState()
    val connected = car.id == drive
    var renaming by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    val name = carName(car)

    SettingsSection(name) {
        SettingsRow(
            stringResource(R.string.cars_name),
            Modifier.clickable { renaming = true },
            subtitle = listOfNotNull(name, if (connected) stringResource(R.string.cars_connected_now) else lastDrive(car)).joinToString(" · "),
            icon = ImageVector.vectorResource(R.drawable.sym_directions_car),
        )
        SettingsDivider()
        SwitchRow(stringResource(R.string.cars_own_on), car.own, stringResource(R.string.cars_own_detail)) {
            CarProfiles.setOwn(car.id, it)
        }
    }

    // The audio route is kept for each car anyway (CarRoutes), with settings of its own or not.
    val driveRoute by CarSettings.audioRoute.collectAsState()
    var route by remember(car.key) { mutableStateOf(CarRoutes.routeFor(car.key)) }
    // Read again when its own settings are turned on (the route copied with them) or copied again.
    LaunchedEffect(driveRoute, car) { route = CarRoutes.routeFor(car.key) }
    val auto = stringResource(R.string.settings_audio_auto)
    val bluetooth = stringResource(R.string.common_bluetooth)
    val throughMyCar = stringResource(R.string.settings_audio_mycar)
    fun label(value: AudioRoute) = when (value) {
        AudioRoute.AUTO -> auto
        AudioRoute.BLUETOOTH -> bluetooth
        AudioRoute.CAR_LINK -> throughMyCar
    }
    SettingsSection(stringResource(R.string.settings_audio_title)) {
        // A car with settings of its own has its own route too: "the same as every car" would let every
        // car's choice change it, so it's offered only to the cars that follow every car's settings.
        val same = listOf(Pick<AudioRoute?>(null, stringResource(R.string.cars_route_same, label(CarSettings.everyCarRoute()))))
        PickRow(
            stringResource(R.string.settings_audio_title),
            (if (car.own) emptyList() else same) + AudioRoute.entries.map { Pick<AudioRoute?>(it, label(it)) },
            if (car.own) route ?: CarSettings.everyCarRoute() else route,
        ) {
            CarSettings.setCarRoute(car.key, it)
            route = it
        }
        if (car.own) {
            SettingsDivider()
            val radioFirst = CarProfiles.valueOf(car.id, CarProfileRules.RADIO_FIRST) == "true"
            SwitchRow(
                stringResource(R.string.car_settings_radio_first),
                radioFirst,
                stringResource(R.string.settings_radio_first_detail),
            ) { CarProfiles.putFor(car.id, CarProfileRules.RADIO_FIRST, it.toString()) }
        }
    }

    if (car.own) {
        // During a drive the settings in use are the drive's car's: another car's wait for the end.
        val canEdit = drive == null || connected
        SettingsSection(
            stringResource(R.string.settings_group_car),
            footer = if (canEdit) null else stringResource(R.string.cars_edit_busy),
        ) {
            SettingsRow(
                stringResource(R.string.cars_edit_screen),
                if (canEdit) Modifier.clickable { onEditScreen(car.id) } else Modifier,
                subtitle = stringResource(R.string.cars_edit_screen_detail),
                icon = ImageVector.vectorResource(R.drawable.sym_view_cozy),
                titleColor = if (canEdit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                trailing = { if (canEdit) Chevron() },
            )
            SettingsDivider()
            SettingsRow(
                stringResource(R.string.cars_clear),
                Modifier.clickable { clearing = true },
                subtitle = stringResource(R.string.cars_clear_detail),
            )
        }
    }

    if (!connected) {
        SettingsSection {
            SettingsRow(
                stringResource(R.string.cars_forget),
                Modifier.clickable { forgetting = true },
                subtitle = stringResource(R.string.cars_forget_detail),
                titleColor = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (renaming) RenameDialog(car, onDone = { renaming = false })
    if (clearing) {
        Confirm(
            stringResource(R.string.cars_clear_confirm, name),
            stringResource(R.string.cars_clear_yes),
            onYes = { CarProfiles.copyEveryCarAgain(car.id) },
            onDone = { clearing = false },
        )
    }
    if (forgetting) {
        Confirm(
            stringResource(R.string.cars_forget_confirm, name),
            stringResource(R.string.cars_forget_yes),
            onYes = { CarProfiles.forget(car.id) },
            onDone = { forgetting = false },
        )
    }
}

/**
 * Over the Car screen group (and the connection's), which car its settings are for: the car being
 * edited from My cars (with [onDone]), the drive's car with settings of its own, or every car but
 * those with settings of their own. Nothing when every car has the same.
 */
@Composable
internal fun CarProfileBanner(onDone: () -> Unit) {
    val cars by CarProfiles.cars.collectAsState()
    val active by CarProfiles.activeId.collectAsState()
    val editing by CarProfiles.editing.collectAsState()
    val car = cars.firstOrNull { it.id == active }
    val own = cars.filter { it.own }
    val separator = stringResource(R.string.common_list_separator)
    val names = own.map { carName(it) }
    val text = when {
        car != null && editing == car.id -> stringResource(R.string.cars_banner_editing, carName(car))
        car != null -> stringResource(R.string.cars_banner_driving, carName(car))
        own.isNotEmpty() -> stringResource(R.string.cars_banner_all, names.joinToString(separator))
        else -> return
    }
    SettingsCard {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                ImageVector.vectorResource(R.drawable.sym_directions_car),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            if (car != null && editing == car.id) {
                TextButton(onClick = onDone) { Text(stringResource(R.string.common_done)) }
            }
        }
    }
}

@Composable
private fun RenameDialog(car: CarProfileRules.Car, onDone: () -> Unit) {
    var text by remember { mutableStateOf(if (car.named) car.name else "") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.cars_name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text,
                    { text = it.take(40) },
                    singleLine = true,
                    placeholder = { Text(car.name.takeIf { !car.named && it.isNotEmpty() } ?: stringResource(R.string.cars_unnamed)) },
                )
                Text(
                    stringResource(R.string.cars_name_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                CarProfiles.rename(car.id, text)
                onDone()
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun Confirm(question: String, yes: String, onYes: () -> Unit, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        text = { Text(question) },
        confirmButton = {
            TextButton(onClick = {
                onYes()
                onDone()
            }) { Text(yes) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** The car's name as the driver sees it: given, or the car's own, or "Car without a name". */
@Composable
internal fun carName(car: CarProfileRules.Car): String = car.name.ifEmpty { stringResource(R.string.cars_unnamed) }

@Composable
private fun lastDrive(car: CarProfileRules.Car): String? {
    if (car.seen <= 0) return null
    val context = LocalContext.current
    val day = android.text.format.DateFormat.getMediumDateFormat(context).format(Date(car.seen))
    return stringResource(R.string.cars_last_drive, day)
}

@Composable
private fun Chevron() = Icon(
    Icons.AutoMirrored.Filled.KeyboardArrowRight,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)
