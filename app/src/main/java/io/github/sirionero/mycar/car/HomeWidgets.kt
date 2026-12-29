package io.github.sirionero.mycar.car

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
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

/**
 * Cockpit-style speedometer widget: sweeping arc gauge with ticks, big centered speed readout,
 * Vietmap speed limit sign (or clean standby badge), compass heading pill, and trip stat cards.
 * Adapts smoothly to full, half, and quarter Home tiles. Tap to reset trip; hold to edit slot.
 */
@Composable
internal fun SpeedometerWidget(onHold: () -> Unit, modifier: Modifier = Modifier) {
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

    val shownSpeed = liveVm?.speedKmh ?: gpsSpeed
    val limitKmh = liveVm?.speedLimitKmh ?: 0
    val overspeed = liveVm?.isEffectiveOverspeed(toleranceKmh) == true
    val sourceLabel = if (liveVm != null) "VM LIVE" else "GPS"
    val accent = when {
        overspeed -> androidx.compose.ui.graphics.Color(0xFFFF4D4F)
        limitKmh > 0 && shownSpeed >= limitKmh - 5 -> androidx.compose.ui.graphics.Color(0xFFFFB020)
        else -> androidx.compose.ui.graphics.Color(0xFF38BDF8)
    }
    val headingDeg = trip.bearingDeg
    val headingCardinal = headingDeg?.let(TripCompass::cardinal) ?: "--"
    val headingAngleText = headingDeg?.let { "${it.toInt()}°" } ?: "—"
    val elapsedMs = if (trip.startedAtMs > 0L) (System.currentTimeMillis() - trip.startedAtMs).coerceAtLeast(0L) else 0L

    WidgetCard(
        onClick = { TripTracker.reset() },
        onHold = onHold,
        modifier = modifier,
    ) {
        // High-contrast dark cockpit backing so gauges and text always pop over bright wallpapers.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(
                            androidx.compose.ui.graphics.Color(0xE0131A26),
                            androidx.compose.ui.graphics.Color(0xEB0B0F17),
                        ),
                    ),
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            val isWide = maxWidth >= 420.dp
            val gaugeSize = if (isWide) {
                minOf(maxHeight - 28.dp, maxWidth * 0.46f).coerceIn(150.dp, 260.dp)
            } else {
                minOf(maxWidth - 28.dp, maxHeight * 0.56f).coerceIn(110.dp, 190.dp)
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        SpeedArcGauge(
                            speedKmh = shownSpeed,
                            maxKmh = maxOf(160, ((shownSpeed + 39) / 40) * 40),
                            accent = accent,
                            sourceLabel = sourceLabel,
                            size = gaugeSize,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // Top row: Speed limit sign + Compass card
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LimitBadgePanel(limitKmh = limitKmh, overspeed = overspeed, modifier = Modifier.weight(1f))
                            CompassPanel(
                                cardinal = headingCardinal,
                                angleText = headingAngleText,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // Bottom row: Trip computer stat cards
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TripStatCard(
                                    label = stringResource(R.string.car_widget_trip_distance),
                                    value = TripCompass.formatDistanceKm(trip.distanceMeters),
                                    modifier = Modifier.weight(1f),
                                )
                                TripStatCard(
                                    label = stringResource(R.string.car_widget_trip_time),
                                    value = TripCompass.formatDuration(elapsedMs),
                                    modifier = Modifier.weight(1f),
                                )
                                TripStatCard(
                                    label = stringResource(R.string.car_widget_trip_max),
                                    value = "${trip.maxSpeedKmh}",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                stringResource(R.string.car_widget_trip_reset_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.50f),
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "$headingCardinal $headingAngleText",
                            style = MaterialTheme.typography.labelLarge,
                            color = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold,
                        )
                        if (limitKmh > 0) {
                            VmSpeedLimitSign(limitKmh = limitKmh, sizeDp = 38)
                        } else {
                            Text(
                                sourceLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.65f),
                            )
                        }
                    }
                    SpeedArcGauge(
                        speedKmh = shownSpeed,
                        maxKmh = maxOf(160, ((shownSpeed + 39) / 40) * 40),
                        accent = accent,
                        sourceLabel = sourceLabel,
                        size = gaugeSize,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TripStatCard(
                            label = stringResource(R.string.car_widget_trip_distance),
                            value = TripCompass.formatDistanceKm(trip.distanceMeters),
                            modifier = Modifier.weight(1f),
                        )
                        TripStatCard(
                            label = stringResource(R.string.car_widget_trip_time),
                            value = TripCompass.formatDuration(elapsedMs),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedArcGauge(
    speedKmh: Int,
    maxKmh: Int,
    accent: androidx.compose.ui.graphics.Color,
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
            val stroke = this.size.minDimension * 0.085f
            val inset = stroke * 0.7f
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            val startAngle = 140f
            val sweepTotal = 260f

            // Background track arc
            drawArc(
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f),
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
            // Soft outer glow arc
            if (fraction > 0.01f) {
                drawArc(
                    color = accent.copy(alpha = 0.28f),
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = stroke * 1.45f,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    ),
                )
                drawArc(
                    color = accent,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = stroke,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    ),
                )
            }
            // Subtle inner tick marks
            val radius = this.size.minDimension / 2f - inset - stroke * 0.95f
            val center = androidx.compose.ui.geometry.Offset(this.size.width / 2f, this.size.height / 2f)
            val ticks = 8
            for (i in 0..ticks) {
                val angleDeg = startAngle + (sweepTotal / ticks) * i
                val rad = Math.toRadians(angleDeg.toDouble())
                val inner = radius - if (i % 2 == 0) stroke * 0.45f else stroke * 0.25f
                val p1 = androidx.compose.ui.geometry.Offset(
                    center.x + (kotlin.math.cos(rad) * inner).toFloat(),
                    center.y + (kotlin.math.sin(rad) * inner).toFloat(),
                )
                val p2 = androidx.compose.ui.geometry.Offset(
                    center.x + (kotlin.math.cos(rad) * radius).toFloat(),
                    center.y + (kotlin.math.sin(rad) * radius).toFloat(),
                )
                drawLine(
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = if (i % 2 == 0) 0.55f else 0.25f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (i % 2 == 0) 3f else 2f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                speedKmh.toString(),
                fontSize = if (size >= 180.dp) 62.sp else 42.sp,
                fontWeight = FontWeight.Bold,
                color = androidx.compose.ui.graphics.Color.White,
                maxLines = 1,
            )
            Text(
                "km/h",
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                sourceLabel,
                style = MaterialTheme.typography.labelSmall,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.60f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun LimitBadgePanel(limitKmh: Int, overspeed: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (overspeed) {
                    androidx.compose.ui.graphics.Color(0x55FF4D4F)
                } else {
                    androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f)
                },
            )
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (limitKmh > 0) {
            VmSpeedLimitSign(limitKmh = limitKmh, sizeDp = 50)
        } else {
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(50.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "—",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                )
            }
        }
        Text(
            stringResource(R.string.car_widget_speed_limit),
            style = MaterialTheme.typography.labelSmall,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompassPanel(cardinal: String, angleText: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(50.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(androidx.compose.ui.graphics.Color(0x3338BDF8)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                cardinal,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = androidx.compose.ui.graphics.Color(0xFF38BDF8),
                maxLines = 1,
            )
        }
        Text(
            "${stringResource(R.string.car_widget_compass)} · $angleText",
            style = MaterialTheme.typography.labelSmall,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TripStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = androidx.compose.ui.graphics.Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

