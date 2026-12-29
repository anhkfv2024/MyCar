package io.github.sirionero.mycar.car

import io.github.sirionero.mycar.car.design.rememberWallpaper
import io.github.sirionero.mycar.car.design.wallpaperBackground
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.car.theme.GsColors
import io.github.sirionero.mycar.car.theme.GsIconBox
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.Words
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private object DashboardPrefs {
    const val KEY_SHOW_LUNAR = "dashboard_show_lunar"
    const val KEY_SHOW_SPEED = "dashboard_show_speed"
    const val KEY_SHOW_SHORTCUTS = "dashboard_show_shortcuts"
    const val KEY_SPEED_LIMIT = "dashboard_speed_limit_kmh"
    val SPEED_LIMITS = listOf(0, 50, 60, 80, 100, 120)

    fun showLunar(context: Context): Boolean = AppSettings.getString(context, KEY_SHOW_LUNAR, "true") != "false"
    fun setShowLunar(context: Context, on: Boolean) = AppSettings.putString(context, KEY_SHOW_LUNAR, on.toString())
    fun showSpeed(context: Context): Boolean = AppSettings.getString(context, KEY_SHOW_SPEED, "true") != "false"
    fun setShowSpeed(context: Context, on: Boolean) = AppSettings.putString(context, KEY_SHOW_SPEED, on.toString())
    fun showShortcuts(context: Context): Boolean = AppSettings.getString(context, KEY_SHOW_SHORTCUTS, "true") != "false"
    fun setShowShortcuts(context: Context, on: Boolean) = AppSettings.putString(context, KEY_SHOW_SHORTCUTS, on.toString())
    fun speedLimit(context: Context): Int = AppSettings.getString(context, KEY_SPEED_LIMIT, "60").toIntOrNull() ?: 60
    fun setSpeedLimit(context: Context, limit: Int) = AppSettings.putString(context, KEY_SPEED_LIMIT, limit.toString())
}

/**
 * Opened from the nav bar clock: today's solar & Vietnamese lunar date, live GPS speed with a
 * tap-to-cycle warning threshold, quick shortcuts, weather, calendar and notifications.
 * Each added card is on by default and can be toggled from the customize button.
 */
@Composable
fun CarDashboardScreen() {
    val context = LocalContext.current.applicationContext
    var showLunar by remember { mutableStateOf(DashboardPrefs.showLunar(context)) }
    var showSpeed by remember { mutableStateOf(DashboardPrefs.showSpeed(context)) }
    var showShortcuts by remember { mutableStateOf(DashboardPrefs.showShortcuts(context)) }
    var speedLimit by remember { mutableIntStateOf(DashboardPrefs.speedLimit(context)) }
    var customizeOpen by remember { mutableStateOf(false) }
    LaunchedEffect(context) { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.init(context) }
    val vmFeedOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.enabled.collectAsState()
    val vmBubbleOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.bubbleEnabled.collectAsState()

    val wallpaper = rememberWallpaper()
    val glass = wallpaper != null

    Column(
        Modifier
            .fillMaxSize()
            .then(wallpaper?.let { Modifier.wallpaperBackground(it) } ?: Modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp)
            // As bubbles off Home: the last card scrolls up clear of the maxi bubble, the wallpaper goes on under it.
            .padding(bottom = LocalScreenFoot.current),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                ScreenHeader(stringResource(R.string.car_dashboard_title))
                if (showLunar) {
                    val lunar = remember { LunarCalendar.today() }
                    val solarText = remember {
                        SimpleDateFormat("EEEE, dd/MM/yyyy", Locale.getDefault()).format(Date())
                    }
                    val lunarText = stringResource(
                        if (lunar.leap) R.string.car_dashboard_lunar_leap else R.string.car_dashboard_lunar,
                        lunar.day,
                        lunar.month,
                    )
                    Text(
                        "$solarText  ·  $lunarText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { customizeOpen = true }) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.car_dashboard_customize),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showShortcuts) {
            QuickShortcutsRow(glass = glass)
        }
        if (showSpeed) {
            SpeedCard(
                context = context,
                limitKmh = speedLimit,
                glass = glass,
                onCycleLimit = {
                    val idx = DashboardPrefs.SPEED_LIMITS.indexOf(speedLimit)
                    val next = DashboardPrefs.SPEED_LIMITS[(idx + 1) % DashboardPrefs.SPEED_LIMITS.size]
                    speedLimit = next
                    DashboardPrefs.setSpeedLimit(context, next)
                },
            )
        }
        WeatherCard(context, glass = glass)
        AgendaCard(context, glass = glass)
        NotificationsSection()
    }

    if (customizeOpen) {
        AlertDialog(
            onDismissRequest = { customizeOpen = false },
            title = { Text(stringResource(R.string.car_dashboard_customize)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DashboardToggleRow(
                        label = stringResource(R.string.car_dashboard_show_lunar),
                        checked = showLunar,
                        onChange = { showLunar = it; DashboardPrefs.setShowLunar(context, it) },
                    )
                    DashboardToggleRow(
                        label = stringResource(R.string.car_dashboard_show_speed),
                        checked = showSpeed,
                        onChange = { showSpeed = it; DashboardPrefs.setShowSpeed(context, it) },
                    )
                    DashboardToggleRow(
                        label = stringResource(R.string.car_dashboard_show_shortcuts),
                        checked = showShortcuts,
                        onChange = { showShortcuts = it; DashboardPrefs.setShowShortcuts(context, it) },
                    )
                    DashboardToggleRow(
                        label = stringResource(R.string.vm_feed_enable_title),
                        checked = vmFeedOn,
                        onChange = { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setEnabled(context, it) },
                    )
                    if (vmFeedOn) {
                        val vmSoundOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.soundEnabled.collectAsState()
                        val vmBubbleSize by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.bubbleSize.collectAsState()
                        DashboardToggleRow(
                            label = stringResource(R.string.vm_feed_bubble_title),
                            checked = vmBubbleOn,
                            onChange = { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setBubbleEnabled(context, it) },
                        )
                        if (vmBubbleOn) {
                            val sizeLabel = when (vmBubbleSize) {
                                io.github.sirionero.mycar.vmfeed.VmBubbleSize.SMALL -> stringResource(R.string.car_settings_size_small)
                                io.github.sirionero.mycar.vmfeed.VmBubbleSize.MEDIUM -> stringResource(R.string.car_settings_size_medium)
                                io.github.sirionero.mycar.vmfeed.VmBubbleSize.LARGE -> stringResource(R.string.car_settings_size_large)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    stringResource(R.string.vm_feed_bubble_size_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    val entries = io.github.sirionero.mycar.vmfeed.VmBubbleSize.entries
                                    val next = entries[(entries.indexOf(vmBubbleSize) + 1) % entries.size]
                                    io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setBubbleSize(context, next)
                                }) {
                                    Text(sizeLabel)
                                }
                            }
                            val vmBubbleStyle by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.bubbleStyle.collectAsState()
                            val styleLabel = when (vmBubbleStyle) {
                                io.github.sirionero.mycar.vmfeed.VmBubbleStyle.COMPACT -> stringResource(R.string.vm_feed_style_compact)
                                io.github.sirionero.mycar.vmfeed.VmBubbleStyle.VERTICAL -> stringResource(R.string.vm_feed_style_vertical)
                                io.github.sirionero.mycar.vmfeed.VmBubbleStyle.HORIZONTAL -> stringResource(R.string.vm_feed_style_horizontal)
                                io.github.sirionero.mycar.vmfeed.VmBubbleStyle.CARD -> stringResource(R.string.vm_feed_style_card)
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    stringResource(R.string.vm_feed_bubble_style_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    val entries = io.github.sirionero.mycar.vmfeed.VmBubbleStyle.entries
                                    val next = entries[(entries.indexOf(vmBubbleStyle) + 1) % entries.size]
                                    io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setBubbleStyle(context, next)
                                }) {
                                    Text(styleLabel)
                                }
                            }
                        }
                        DashboardToggleRow(
                            label = stringResource(R.string.vm_feed_sound_title),
                            checked = vmSoundOn,
                            onChange = { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setSoundEnabled(context, it) },
                        )
                        if (vmSoundOn) {
                            val vmVoiceOn by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.overspeedVoiceEnabled.collectAsState()
                            val vmTol by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.overspeedToleranceKmh.collectAsState()
                            DashboardToggleRow(
                                label = stringResource(R.string.vm_feed_voice_title),
                                checked = vmVoiceOn,
                                onChange = { io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setOverspeedVoiceEnabled(context, it) },
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    stringResource(R.string.vm_feed_tolerance_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    val choices = listOf(0, 3, 5)
                                    val next = choices[(choices.indexOf(vmTol) + 1) % choices.size]
                                    io.github.sirionero.mycar.vmfeed.VmFeedPrefs.setOverspeedToleranceKmh(context, next)
                                }) {
                                    Text("+$vmTol km/h")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { customizeOpen = false }) {
                    Text(stringResource(R.string.common_done))
                }
            },
        )
    }
}

@Composable
private fun DashboardToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun dashboardCardColors(glass: Boolean, alert: Boolean = false): GsColors {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = MaterialTheme.colorScheme.onSurface
    val container = when {
        alert -> MaterialTheme.colorScheme.errorContainer.copy(alpha = if (glass) 0.72f else 0.90f)
        glass -> base.copy(alpha = 0.74f)
        else -> base
    }
    val border = when {
        alert -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        glass -> fg.copy(alpha = 0.16f)
        else -> Color.Unspecified
    }
    return GsColors(container, fg, border)
}

@Composable
private fun QuickShortcutsRow(glass: Boolean) {
    val navigator = LocalCarNavigator.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ShortcutButton(
            label = stringResource(R.string.car_dashboard_shortcut_map),
            icon = Icons.Filled.LocationOn,
            onClick = { navigator.home() },
            glass = glass,
            modifier = Modifier.weight(1f),
        )
        ShortcutButton(
            label = stringResource(R.string.car_dashboard_shortcut_music),
            icon = Icons.Filled.PlayArrow,
            onClick = { navigator.media() },
            glass = glass,
            modifier = Modifier.weight(1f),
        )
        ShortcutButton(
            label = stringResource(R.string.car_dashboard_shortcut_cinema),
            icon = Icons.Filled.PlayArrow,
            onClick = { navigator.open("cinema") },
            glass = glass,
            modifier = Modifier.weight(1f),
        )
        ShortcutButton(
            label = stringResource(R.string.car_dashboard_shortcut_phone),
            icon = Icons.Filled.Call,
            onClick = { navigator.open("dialer") },
            glass = glass,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ShortcutButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    glass: Boolean,
    modifier: Modifier = Modifier,
) {
    GsIconBox(
        onClick = onClick,
        colors = dashboardCardColors(glass),
        shape = MaterialTheme.shapes.large,
        modifier = modifier,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SpeedCard(
    context: Context,
    limitKmh: Int,
    glass: Boolean,
    onCycleLimit: () -> Unit,
) {
    val liveVm = rememberLiveVmFeed()
    val hasPermission = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var gpsSpeedKmh by remember { mutableIntStateOf(0) }

    DisposableEffect(hasPermission, liveVm != null) {
        if (!hasPermission || liveVm != null) {
            onDispose {}
        } else {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    gpsSpeedKmh = if (location.hasSpeed()) (location.speed * 3.6f).toInt().coerceAtLeast(0) else 0
                }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            runCatching {
                manager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, listener, Looper.getMainLooper())
            }
            onDispose {
                runCatching { manager?.removeUpdates(listener) }
            }
        }
    }

    val toleranceKmh by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.overspeedToleranceKmh.collectAsState()
    val shownSpeed = liveVm?.speedKmh ?: gpsSpeedKmh
    val shownLimit = liveVm?.speedLimitKmh ?: limitKmh
    val overLimit = liveVm?.isEffectiveOverspeed(toleranceKmh) ?: (limitKmh > 0 && shownSpeed > limitKmh + toleranceKmh)
    val fgColor = MaterialTheme.colorScheme.onSurface
    val speedColor = if (overLimit) MaterialTheme.colorScheme.error else fgColor

    GsIconBox(
        onClick = { if (liveVm == null) onCycleLimit() },
        colors = dashboardCardColors(glass, alert = overLimit),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (liveVm == null && !hasPermission) {
                    Text(
                        stringResource(R.string.car_dashboard_speed_no_permission),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "$shownSpeed",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = speedColor,
                        )
                        Text(
                            stringResource(R.string.car_dashboard_speed_unit),
                            style = MaterialTheme.typography.titleMedium,
                            color = speedColor,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (liveVm != null && shownLimit > 0) {
                            VmSpeedLimitSign(limitKmh = shownLimit, sizeDp = 42)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (liveVm != null) {
                                    stringResource(R.string.vm_feed_source_label)
                                } else {
                                    stringResource(R.string.car_dashboard_speed_label)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = fgColor,
                            )
                            Text(
                                if (overLimit && shownLimit > 0) {
                                    stringResource(R.string.car_dashboard_speed_over, shownLimit)
                                } else if (shownLimit > 0) {
                                    stringResource(R.string.car_dashboard_speed_limit, shownLimit)
                                } else {
                                    stringResource(R.string.car_dashboard_speed_limit_off)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (overLimit) fgColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (liveVm != null && liveVm.alerts.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    liveVm.alerts.forEach { alert ->
                        VmAlertItemChip(alert = alert, compact = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherCard(context: Context, glass: Boolean) {
    val state by Weather.state.collectAsState()
    val navigator = LocalCarNavigator.current
    LaunchedEffect(Unit) { Weather.refresh(context) }

    GsIconBox(
        onClick = { navigator.weather() },
        colors = dashboardCardColors(glass),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val s = state) {
                WeatherState.Loading -> Text(stringResource(R.string.car_dashboard_weather_loading), style = MaterialTheme.typography.bodyLarge)
                is WeatherState.Unavailable -> Text(
                    stringResource(s.reason), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is WeatherState.Ready -> {
                    val w = s.data
                    WeatherIcon(w.code, w.isDay, size = 44.dp)
                    Column {
                        Text(
                            "${w.temp}${w.tempUnit}  ·  ${weatherWords(w.code)}",
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                        )
                        Text(w.place, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaCard(context: Context, glass: Boolean) {
    val events by produceState<List<AgendaEvent>?>(cachedAgenda) {
        value = withContext(Dispatchers.IO) { fetchAgenda(context) }.also { cachedAgenda = it }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.car_dashboard_coming_up), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        val list = events
        // Without the calendar the list is empty too: "nothing in the next week" said there were no plans.
        val allowed = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        when {
            !allowed -> Text(
                stringResource(R.string.car_dashboard_allow_calendar),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            list == null -> Text(stringResource(R.string.car_dashboard_calendar_loading), style = MaterialTheme.typography.bodyMedium)
            list.isEmpty() -> Text(
                stringResource(R.string.car_dashboard_nothing_coming),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> list.forEach { EventRow(it, glass = glass) }
        }
    }
}

@Composable
private fun EventRow(event: AgendaEvent, glass: Boolean) {
    val cardColors = dashboardCardColors(glass)
    Surface(
        color = cardColors.container,
        contentColor = cardColors.content,
        border = if (glass) BorderStroke(1.dp, cardColors.border) else null,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                eventWhen(event),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                event.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Today" events show just a time; later days get a weekday so a week's list stays readable. */
internal fun eventWhen(event: AgendaEvent): String {
    val zone = if (event.allDay) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
    val start = Calendar.getInstance(zone).apply { timeInMillis = event.startMillis }
    val today = Calendar.getInstance()
    val sameDay = start.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        start.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    val time = if (event.allDay) Words.get(R.string.car_dashboard_all_day) else DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(event.startMillis))
    if (sameDay || (event.allDay && start.before(today))) return time
    return SimpleDateFormat("EEE", Locale.getDefault()).apply { timeZone = zone }.format(Date(event.startMillis)) + " " + time
}

internal data class AgendaEvent(val title: String, val startMillis: Long, val allDay: Boolean)

@Volatile internal var cachedAgenda: List<AgendaEvent>? = null

/** Loads the weather and the agenda ahead of time, so the dashboard opens with both in place. */
fun warmDashboard(context: Context) {
    Weather.refresh(context, force = true)
    cachedAgenda = fetchAgenda(context)
}

/**
 * Empty list means no permission or nothing scheduled. Looks from the start of today so an
 * event already under way still shows, a week ahead so tomorrow's does too, and skips ones
 * that have finished.
 */
internal fun fetchAgenda(context: Context): List<AgendaEvent> {
    if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
        return emptyList()
    }

    val now = System.currentTimeMillis()
    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val end = startOfToday + 7 * 24 * 60 * 60 * 1000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
        .appendPath(startOfToday.toString())
        .appendPath(end.toString())
        .build()

    val events = mutableListOf<AgendaEvent>()
    val projection = arrayOf(
        CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
    )
    runCatching {
        context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")
            ?.use { cursor: Cursor ->
                while (cursor.moveToNext() && events.size < 10) {
                    val allDay = cursor.getInt(3) == 1
                    // All-day events are stored in UTC midnight, so "ended" means the day is over, not the instant.
                    if (!allDay && cursor.getLong(2) < now) continue
                    events.add(AgendaEvent(cursor.getString(0) ?: Words.get(R.string.car_dashboard_untitled), cursor.getLong(1), allDay))
                }
            }
    }.onFailure { MyCarLog.w("calendar query failed: ${it.message}") }
    return events
}
