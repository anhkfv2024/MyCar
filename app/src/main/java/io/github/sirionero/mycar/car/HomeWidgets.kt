package io.github.sirionero.mycar.car

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.design.MyCarMotion
import io.github.sirionero.mycar.car.design.MyCarPalette
import io.github.sirionero.mycar.car.design.MyCarSpace
import io.github.sirionero.mycar.car.design.PanelShape
import io.github.sirionero.mycar.car.design.glassPanel
import io.github.sirionero.mycar.car.design.raisedPanel
import io.github.sirionero.mycar.car.design.rememberWallpaper
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The weather on a page of Home: now, big, then as much of the next hours and the coming days as
 * the tile has room for. A tap opens the whole forecast.
 */
@Composable
internal fun WeatherWidget(onHold: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val navigator = LocalCarNavigator.current
    val state by Weather.state.collectAsState()
    // A page stays up all drive; [Weather.refresh] only goes out once its reading is half an hour old.
    LaunchedEffect(Unit) {
        while (true) {
            Weather.refresh(context)
            delay(WIDGET_REFRESH_MS)
        }
    }

    WidgetCard(onClick = navigator::weather, onHold = onHold, modifier = modifier) {
        when (val s = state) {
            WeatherState.Loading -> WidgetNote(stringResource(R.string.car_weather_loading))
            is WeatherState.Unavailable -> WidgetNote(stringResource(s.reason))
            is WeatherState.Ready -> BoxWithConstraints(Modifier.fillMaxSize().padding(MyCarSpace.L)) {
                val w = s.data
                val today = w.days.firstOrNull()
                val hours = (maxWidth / HOUR_WIDTH).toInt().coerceIn(3, 8)
                // Each further part only where the ones above it leave room for it.
                val showHours = maxHeight >= NOW_AND_HOURS
                val days = if (showHours) ((maxHeight - NOW_AND_HOURS) / (DAY_ROW + MyCarSpace.M)).toInt().coerceIn(0, 4) else 0
                Column(verticalArrangement = Arrangement.spacedBy(MyCarSpace.M)) {
                    Text(
                        w.place,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MyCarSpace.M)) {
                        WeatherIcon(w.code, w.isDay, size = 56.dp)
                        Text("${w.temp}°", fontSize = 48.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    val highLow = today?.let {
                        stringResource(R.string.car_widget_high, it.high) + "  " + stringResource(R.string.car_widget_low, it.low)
                    }
                    Text(
                        listOfNotNull(weatherWords(w.code), highLow).joinToString("  ·  "),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showHours) {
                        Row(Modifier.fillMaxWidth().padding(top = MyCarSpace.S)) {
                            w.hours.take(hours).forEach { h ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(h.time)).replace(":00", ""),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                    WeatherIcon(h.code, h.isDay, size = 28.dp, modifier = Modifier.padding(vertical = MyCarSpace.XS))
                                    Text("${h.temp}°", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    w.days.drop(1).take(days).forEach { d ->
                        Row(
                            Modifier.fillMaxWidth().height(DAY_ROW),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(MyCarSpace.M),
                        ) {
                            Text(
                                SimpleDateFormat("EEE", Locale.getDefault()).format(Date(d.date)),
                                Modifier.width(56.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            WeatherIcon(d.code, true, size = 24.dp)
                            Text(
                                "${d.low}° / ${d.high}°",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * What's coming up in the phone's calendar, on a page of Home: today's date, then as many of the
 * next events as fit, from the same week the dashboard shows. A tap opens the dashboard.
 */
@Composable
internal fun AgendaWidget(onHold: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val navigator = LocalCarNavigator.current
    fun allowedNow() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(allowedNow()) }
    fun todayNow(): String {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }
    // The day too: the page stays up all drive, and a drive past midnight kept yesterday's date.
    var today by remember { mutableStateOf(todayNow()) }
    // Read again now and then, as the page stays up all drive and the day moves on under it - or
    // the calendar is allowed on the phone meanwhile.
    val events by produceState(cachedAgenda) {
        while (true) {
            allowed = allowedNow()
            today = todayNow()
            value = withContext(Dispatchers.IO) { fetchAgenda(context) }.also { cachedAgenda = it }
            delay(WIDGET_REFRESH_MS)
        }
    }

    WidgetCard(onClick = navigator::dashboard, onHold = onHold, modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(MyCarSpace.L)) {
            val fit = ((maxHeight - 64.dp) / EVENT_ROW).toInt().coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(MyCarSpace.S)) {
                Text(
                    today.replaceFirstChar { it.titlecase(Locale.getDefault()) },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(stringResource(R.string.car_dashboard_coming_up), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val list = events
                when {
                    !allowed -> WidgetText(stringResource(R.string.car_dashboard_allow_calendar))
                    list == null -> WidgetText(stringResource(R.string.car_dashboard_calendar_loading))
                    list.isEmpty() -> WidgetText(stringResource(R.string.car_dashboard_nothing_coming))
                    else -> list.take(fit).forEach { EventLine(it) }
                }
            }
        }
    }
}

/** One event: a bar of colour, then when and what, on two lines so a long title still reads. */
@Composable
private fun EventLine(event: AgendaEvent) {
    Row(Modifier.fillMaxWidth().height(EVENT_ROW - MyCarSpace.S), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .padding(vertical = MyCarSpace.XS)
                .clip(RoundedCornerShape(2.dp))
                .background(MyCarPalette.Accent),
        )
        Column(Modifier.padding(start = MyCarSpace.M)) {
            Text(
                eventWhen(event),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                event.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WidgetText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun BoxScope.WidgetNote(text: String) {
    Text(
        text,
        Modifier.align(Alignment.Center).padding(MyCarSpace.XL),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/**
 * A widget's card: frosted glass over the wallpaper, or a plain surface without one, raised off it
 * as a panel (see Panels.kt) - not [raised] where the panel round it is (beside the map). Tapped it
 * opens the widget's own screen, held it changes the page, and it gives a touch under the finger.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WidgetCard(
    onClick: (() -> Unit)?,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
    raised: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = PanelShape
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) CARD_PRESSED_SCALE else 1f,
        tween(MyCarMotion.PressMs, easing = MyCarMotion.Decelerate),
        label = "widgetPress",
    )
    val glass = rememberWallpaper() != null
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            // The panel's rim, its own or the one round it, stands for the glass's own.
            .then(if (raised) Modifier.raisedPanel() else Modifier.clip(shape))
            .then(if (glass) Modifier.glassPanel(shape, surface.copy(alpha = 0.62f), rim = false) else Modifier.background(surface))
            .combinedClickable(
                interactionSource = source,
                indication = LocalIndication.current,
                onLongClick = onHold,
                onClick = onClick ?: {},
            ),
        content = content,
    )
}

/** How often a widget looks again: the weather only goes out when its reading is old. */
private const val WIDGET_REFRESH_MS = 5 * 60 * 1000L

/** A widget card gives less than an icon does under the finger: it's much bigger. */
private const val CARD_PRESSED_SCALE = 0.98f

private val HOUR_WIDTH = 64.dp

/** The weather now and the row of hours under it, gaps included. */
private val NOW_AND_HOURS = 232.dp
private val DAY_ROW = 32.dp
private val EVENT_ROW = 56.dp

/** Full-screen standalone Speedometer car app (`BuiltInApps.Speedometer`). */
@Composable
fun SpeedometerScreen() {
    val navigator = LocalCarNavigator.current
    SpeedometerCockpit(
        edgeToEdge = true,
        isFullScreenApp = true,
        onToggleFullScreen = { navigator.close() },
        onHold = null,
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * Cockpit-style speedometer widget for Home pages: sweeping outer-tick arc gauge with multi-stop
 * cyan-to-amber glow, Vietnamese speed limit sign, glowing cyan compass ring, and 3 bordered trip
 * stat cards. Supports both split tiles and 100% edge-to-edge full-page / full-screen modes.
 */
@Composable
internal fun SpeedometerWidget(
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
    edgeToEdge: Boolean = false,
) {
    val navigator = LocalCarNavigator.current
    if (edgeToEdge) {
        SpeedometerCockpit(
            edgeToEdge = true,
            isFullScreenApp = false,
            onToggleFullScreen = { BuiltInApps.Speedometer.open(navigator) },
            onHold = onHold,
            modifier = modifier,
        )
    } else {
        WidgetCard(
            onClick = { BuiltInApps.Speedometer.open(navigator) },
            onHold = onHold,
            modifier = modifier,
        ) {
            SpeedometerCockpit(
                edgeToEdge = false,
                isFullScreenApp = false,
                onToggleFullScreen = { BuiltInApps.Speedometer.open(navigator) },
                onHold = onHold,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpeedometerCockpit(
    edgeToEdge: Boolean,
    isFullScreenApp: Boolean,
    onToggleFullScreen: () -> Unit,
    onHold: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val liveVm = rememberLiveVmFeed()
    val toleranceKmh by io.github.sirionero.mycar.vmfeed.VmFeedPrefs.overspeedToleranceKmh.collectAsState()
    val trip by TripTracker.state.collectAsState()
    val hasLocPerm = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var gpsSpeed by remember { mutableStateOf(0) }

    androidx.compose.runtime.DisposableEffect(hasLocPerm) {
        if (!hasLocPerm) {
            onDispose {}
        } else {
            val mgr = context.getSystemService(android.location.LocationManager::class.java)
            val listener = object : android.location.LocationListener {
                override fun onLocationChanged(location: android.location.Location) {
                    val spd = if (location.hasSpeed()) (location.speed * 3.6f).toInt().coerceAtLeast(0) else 0
                    gpsSpeed = spd
                    TripTracker.onLocation(
                        lat = location.latitude,
                        lng = location.longitude,
                        speedKmh = spd,
                        bearing = if (location.hasBearing()) location.bearing else null,
                        nowMs = System.currentTimeMillis(),
                    )
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            runCatching {
                mgr?.requestLocationUpdates(
                    android.location.LocationManager.GPS_PROVIDER,
                    1_000L,
                    0f,
                    listener,
                    android.os.Looper.getMainLooper(),
                )
            }
            onDispose { runCatching { mgr?.removeUpdates(listener) } }
        }
    }

    val view = androidx.compose.ui.platform.LocalView.current
    var sensorHeading by remember { mutableStateOf<Float?>(null) }
    androidx.compose.runtime.DisposableEffect(context) {
        val sm = context.getSystemService(android.hardware.SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)
            ?: sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        if (sm == null || sensor == null) {
            onDispose {}
        } else {
            val rotMatrix = FloatArray(9)
            val remapped = FloatArray(9)
            val orientation = FloatArray(3)
            val listener = object : android.hardware.SensorEventListener {
                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                    android.hardware.SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    val displayRotation = runCatching { view.display?.rotation }.getOrNull() ?: android.view.Surface.ROTATION_0
                    val matrix = when (displayRotation) {
                        android.view.Surface.ROTATION_90 -> {
                            android.hardware.SensorManager.remapCoordinateSystem(
                                rotMatrix,
                                android.hardware.SensorManager.AXIS_Y,
                                android.hardware.SensorManager.AXIS_MINUS_X,
                                remapped,
                            )
                            remapped
                        }
                        android.view.Surface.ROTATION_180 -> {
                            android.hardware.SensorManager.remapCoordinateSystem(
                                rotMatrix,
                                android.hardware.SensorManager.AXIS_MINUS_X,
                                android.hardware.SensorManager.AXIS_MINUS_Y,
                                remapped,
                            )
                            remapped
                        }
                        android.view.Surface.ROTATION_270 -> {
                            android.hardware.SensorManager.remapCoordinateSystem(
                                rotMatrix,
                                android.hardware.SensorManager.AXIS_MINUS_Y,
                                android.hardware.SensorManager.AXIS_X,
                                remapped,
                            )
                            remapped
                        }
                        else -> rotMatrix
                    }
                    android.hardware.SensorManager.getOrientation(matrix, orientation)
                    val deg = (((Math.toDegrees(orientation[0].toDouble()).toFloat()) % 360f) + 360f) % 360f
                    val prev = sensorHeading
                    if (prev == null) {
                        sensorHeading = deg
                    } else {
                        val diff = kotlin.math.abs(((deg - prev + 540f) % 360f) - 180f)
                        if (diff >= 2f) sensorHeading = deg
                    }
                }

                override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) = Unit
            }
            runCatching {
                sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
            }
            onDispose { runCatching { sm.unregisterListener(listener) } }
        }
    }

    val shownSpeed = liveVm?.speedKmh ?: gpsSpeed
    val limitKmh = liveVm?.speedLimitKmh ?: 0
    val overspeed = liveVm?.isEffectiveOverspeed(toleranceKmh) == true
    val sourceLabel = if (liveVm != null) "VM LIVE" else "GPS"
    val unitColor = if (overspeed) androidx.compose.ui.graphics.Color(0xFFFF5252) else androidx.compose.ui.graphics.Color(0xFF22D3EE)
    val headingDeg = if (shownSpeed >= 5 && trip.bearingDeg != null) {
        trip.bearingDeg
    } else {
        sensorHeading ?: trip.bearingDeg
    }
    val headingCardinal = headingDeg?.let(TripCompass::cardinal) ?: "N"
    val headingAngleText = headingDeg?.let { "${it.toInt()}°" } ?: "0°"
    val elapsedMs = if (trip.startedAtMs > 0L) (System.currentTimeMillis() - trip.startedAtMs).coerceAtLeast(0L) else 0L

    val holdModifier = if (edgeToEdge && onHold != null) {
        Modifier.combinedClickable(
            onClick = onToggleFullScreen,
            onLongClick = onHold,
        )
    } else {
        Modifier
    }

    BoxWithConstraints(
        modifier = modifier
            .then(holdModifier)
            .background(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.Color(0xFF101C2E),
                        androidx.compose.ui.graphics.Color(0xFF0A101A),
                        androidx.compose.ui.graphics.Color(0xFF060A11),
                    ),
                ),
            )
            .padding(
                horizontal = if (edgeToEdge) 24.dp else 18.dp,
                vertical = if (edgeToEdge) 18.dp else 14.dp,
            ),
    ) {
        val isWide = maxWidth >= 420.dp
        val gaugeSize = if (isWide) {
            minOf(maxHeight * 0.88f, maxWidth * 0.45f).coerceIn(170.dp, 320.dp)
        } else {
            minOf(maxWidth - 24.dp, maxHeight * 0.54f).coerceIn(120.dp, 210.dp)
        }

        if (isWide) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Box(
                    modifier = Modifier.weight(0.96f),
                    contentAlignment = Alignment.Center,
                ) {
                    SpeedArcGauge(
                        speedKmh = shownSpeed,
                        maxKmh = maxOf(160, ((shownSpeed + 39) / 40) * 40),
                        overspeed = overspeed,
                        unitColor = unitColor,
                        sourceLabel = sourceLabel,
                        size = gaugeSize,
                    )
                }
                Column(
                    modifier = Modifier.weight(1.04f),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LimitBadgePanel(
                            limitKmh = limitKmh,
                            overspeed = overspeed,
                            large = gaugeSize >= 220.dp,
                            modifier = Modifier.weight(1f),
                        )
                        CompassPanel(
                            cardinal = headingCardinal,
                            angleText = headingAngleText,
                            large = gaugeSize >= 220.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = { TripTracker.reset() },
                                onLongClick = onHold,
                            ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TripStatCard(
                                label = stringResource(R.string.car_widget_trip_distance),
                                value = TripCompass.formatDistanceKm(trip.distanceMeters),
                                large = gaugeSize >= 220.dp,
                                modifier = Modifier.weight(1f),
                            )
                            TripStatCard(
                                label = stringResource(R.string.car_widget_trip_time),
                                value = TripCompass.formatDuration(elapsedMs),
                                large = gaugeSize >= 220.dp,
                                modifier = Modifier.weight(1f),
                            )
                            TripStatCard(
                                label = stringResource(R.string.car_widget_trip_max),
                                value = "${trip.maxSpeedKmh}",
                                large = gaugeSize >= 220.dp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            stringResource(R.string.car_widget_trip_reset_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 36.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "$headingCardinal · $headingAngleText",
                        style = MaterialTheme.typography.labelLarge,
                        color = androidx.compose.ui.graphics.Color(0xFF22D3EE),
                        fontWeight = FontWeight.Bold,
                    )
                    RoadLimitCircle(limitKmh = limitKmh, sizeDp = 38)
                }
                SpeedArcGauge(
                    speedKmh = shownSpeed,
                    maxKmh = maxOf(160, ((shownSpeed + 39) / 40) * 40),
                    overspeed = overspeed,
                    unitColor = unitColor,
                    sourceLabel = sourceLabel,
                    size = gaugeSize,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { TripTracker.reset() },
                            onLongClick = onHold,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TripStatCard(
                        label = stringResource(R.string.car_widget_trip_distance),
                        value = TripCompass.formatDistanceKm(trip.distanceMeters),
                        large = false,
                        modifier = Modifier.weight(1f),
                    )
                    TripStatCard(
                        label = stringResource(R.string.car_widget_trip_time),
                        value = TripCompass.formatDuration(elapsedMs),
                        large = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Top-right full-screen toggle (⤢ on Home widget/page, ✕ on standalone full-screen app).
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(38.dp)
                .height(38.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(androidx.compose.ui.graphics.Color(0xFF172233))
                .then(
                    Modifier.combinedClickable(
                        onClick = onToggleFullScreen,
                        onLongClick = onHold,
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (isFullScreenApp) "✕" else "⤢",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            )
        }
    }
}

@Composable
private fun SpeedArcGauge(
    speedKmh: Int,
    maxKmh: Int,
    overspeed: Boolean,
    unitColor: androidx.compose.ui.graphics.Color,
    sourceLabel: String,
    size: androidx.compose.ui.unit.Dp,
) {
    val fraction by animateFloatAsState(
        targetValue = (speedKmh.toFloat() / maxKmh.coerceAtLeast(1)).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 350),
        label = "speedArc",
    )
    Box(
        modifier = Modifier.width(size).height(size),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = androidx.compose.ui.geometry.Offset(this.size.width / 2f, this.size.height / 2f)
            val startAngle = 138f
            val sweepTotal = 264f

            // 1. Outer fine bezel arc framing the tick ring
            val outerInset = minDim * 0.025f
            val outerSize = androidx.compose.ui.geometry.Size(this.size.width - outerInset * 2, this.size.height - outerInset * 2)
            drawArc(
                color = androidx.compose.ui.graphics.Color(0xFF2B3B52),
                startAngle = startAngle - 3f,
                sweepAngle = sweepTotal + 6f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(outerInset, outerInset),
                size = outerSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )

            // 2. 32 radial tick marks around the outside of the main progress track
            val tickOuterR = minDim / 2f - minDim * 0.055f
            val totalTicks = 32
            for (i in 0..totalTicks) {
                val isMajor = i % 4 == 0
                val tickLen = if (isMajor) minDim * 0.046f else minDim * 0.026f
                val angleDeg = startAngle + (sweepTotal / totalTicks) * i
                val rad = Math.toRadians(angleDeg.toDouble())
                val r1 = tickOuterR - tickLen
                val p1 = androidx.compose.ui.geometry.Offset(
                    center.x + (kotlin.math.cos(rad) * r1).toFloat(),
                    center.y + (kotlin.math.sin(rad) * r1).toFloat(),
                )
                val p2 = androidx.compose.ui.geometry.Offset(
                    center.x + (kotlin.math.cos(rad) * tickOuterR).toFloat(),
                    center.y + (kotlin.math.sin(rad) * tickOuterR).toFloat(),
                )
                drawLine(
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = if (isMajor) 0.72f else 0.24f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (isMajor) 2.6f else 1.5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }

            // 3. Recessed main gauge track inside the outer tick ring
            val stroke = minDim * 0.088f
            val trackInset = minDim * 0.145f
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - trackInset * 2, this.size.height - trackInset * 2)
            val topLeft = androidx.compose.ui.geometry.Offset(trackInset, trackInset)

            drawArc(
                color = androidx.compose.ui.graphics.Color(0xFF1A2332),
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )

            // 4. Multi-stop glowing progress arc (Cyan -> Teal -> Amber, or Red on overspeed)
            val arcBrush = if (overspeed) {
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.Color(0xFFFF8A65),
                        androidx.compose.ui.graphics.Color(0xFFFF3D00),
                    ),
                    start = androidx.compose.ui.geometry.Offset(0f, this.size.height),
                    end = androidx.compose.ui.geometry.Offset(this.size.width, 0f),
                )
            } else {
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.Color(0xFF00E5FF),
                        androidx.compose.ui.graphics.Color(0xFF34D399),
                        androidx.compose.ui.graphics.Color(0xFFFBBF24),
                    ),
                    start = androidx.compose.ui.geometry.Offset(0f, this.size.height * 0.85f),
                    end = androidx.compose.ui.geometry.Offset(this.size.width * 0.75f, this.size.height * 0.15f),
                )
            }
            // Keep a glowing start cap at 0 km/h so the dial looks alive even when parked
            val activeSweep = (sweepTotal * fraction).coerceAtLeast(4.5f)
            drawArc(
                brush = arcBrush,
                startAngle = startAngle,
                sweepAngle = activeSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                alpha = 0.28f,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = stroke * 1.55f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
            drawArc(
                brush = arcBrush,
                startAngle = startAngle,
                sweepAngle = activeSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                sourceLabel,
                fontSize = if (size >= 200.dp) 13.sp else 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.2.sp,
                color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
            )
            Text(
                speedKmh.toString(),
                fontSize = if (size >= 210.dp) 68.sp else 46.sp,
                fontWeight = FontWeight.Bold,
                color = androidx.compose.ui.graphics.Color.White,
                maxLines = 1,
            )
            Text(
                "km/h",
                fontSize = if (size >= 210.dp) 20.sp else 15.sp,
                color = unitColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun RoadLimitCircle(limitKmh: Int, sizeDp: Int) {
    val ringDp = (sizeDp * 0.125f).dp
    Box(
        modifier = Modifier
            .width(sizeDp.dp)
            .height(sizeDp.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.Color(0xFFEA3323))
            .padding(ringDp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (limitKmh > 0) limitKmh.toString() else "--",
            fontSize = (sizeDp * 0.37f).sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (limitKmh > 0) androidx.compose.ui.graphics.Color(0xFF0F172A) else androidx.compose.ui.graphics.Color(0xFF64748B),
            maxLines = 1,
        )
    }
}

@Composable
private fun LimitBadgePanel(limitKmh: Int, overspeed: Boolean, large: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val borderColor = if (overspeed) androidx.compose.ui.graphics.Color(0xFFFF4D4F) else androidx.compose.ui.graphics.Color(0xFF28374A)
    val fill = if (overspeed) androidx.compose.ui.graphics.Color(0xFF2C161D) else androidx.compose.ui.graphics.Color(0xFF151E2C)
    Column(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, borderColor, shape)
            .padding(vertical = if (large) 16.dp else 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RoadLimitCircle(limitKmh = limitKmh, sizeDp = if (large) 66 else 52)
        Text(
            stringResource(R.string.car_widget_speed_limit),
            fontSize = if (large) 14.sp else 12.sp,
            color = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompassPanel(cardinal: String, angleText: String, large: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val badgeSize = if (large) 66.dp else 52.dp
    Column(
        modifier = modifier
            .clip(shape)
            .background(androidx.compose.ui.graphics.Color(0xFF151E2C))
            .border(1.dp, androidx.compose.ui.graphics.Color(0xFF28374A), shape)
            .padding(vertical = if (large) 16.dp else 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(badgeSize)
                .height(badgeSize)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(androidx.compose.ui.graphics.Color(0xFF0A2233))
                .border(
                    width = 2.5.dp,
                    color = androidx.compose.ui.graphics.Color(0xFF06B6D4),
                    shape = androidx.compose.foundation.shape.CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                cardinal,
                fontSize = if (large) 23.sp else 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = androidx.compose.ui.graphics.Color(0xFF22D3EE),
                maxLines = 1,
            )
        }
        Text(
            "${stringResource(R.string.car_widget_compass)} · $angleText",
            fontSize = if (large) 14.sp else 12.sp,
            color = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TripStatCard(label: String, value: String, large: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(androidx.compose.ui.graphics.Color(0xFF151E2C))
            .border(1.dp, androidx.compose.ui.graphics.Color(0xFF28374A), shape)
            .padding(horizontal = 10.dp, vertical = if (large) 13.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            value,
            fontSize = if (large) 19.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.ui.graphics.Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            fontSize = if (large) 12.sp else 11.sp,
            color = androidx.compose.ui.graphics.Color(0xFF94A3B8),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

