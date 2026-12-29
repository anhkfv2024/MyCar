package io.github.sirionero.mycar.car

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sirionero.mycar.vmfeed.VmAlert
import io.github.sirionero.mycar.vmfeed.VmBubbleStyle
import io.github.sirionero.mycar.vmfeed.VmFeedPrefs
import io.github.sirionero.mycar.vmfeed.VmFeedReceiver
import io.github.sirionero.mycar.vmfeed.VmFeedState
import io.github.sirionero.mycar.vmfeed.VmIconCache
import io.github.sirionero.mycar.vmfeed.formatAlertDistance
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Returns the live [VmFeedState] when VM Feed is enabled and a broadcast arrived within its
 * effective monotonic TTL (30s moving, 5 min stationary), or null otherwise so callers fall back
 * to GPS speedometer behavior.
 */
@Composable
internal fun rememberLiveVmFeed(): VmFeedState? {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { VmFeedPrefs.init(context) }
    val enabled by VmFeedPrefs.enabled.collectAsState()
    val feed by VmFeedReceiver.state.collectAsState()

    var expired by remember(feed.updatedAtMs, feed.speedKmh) { mutableStateOf(!feed.isFresh()) }
    LaunchedEffect(feed.updatedAtMs, feed.speedKmh) {
        if (feed.updatedAtMs <= 0L) {
            expired = true
        } else {
            val remaining = feed.effectiveTtlMs() - (SystemClock.elapsedRealtime() - feed.updatedAtMs)
            if (remaining <= 0L) {
                expired = true
            } else {
                expired = false
                delay(remaining)
                expired = true
            }
        }
    }

    return if (enabled && !expired) feed else null
}

@Composable
private fun rememberBubbleGpsSpeed(context: Context, active: Boolean): Int {
    val hasPermission = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var gpsSpeedKmh by remember { mutableIntStateOf(0) }

    DisposableEffect(active, hasPermission) {
        if (!active || !hasPermission) {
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
    return gpsSpeedKmh
}

@Composable
internal fun VmSpeedLimitSign(
    limitKmh: Int,
    sizeDp: Int = 36,
    modifier: Modifier = Modifier,
) {
    if (limitKmh <= 0) return
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border((sizeDp * 0.11f).dp, Color(0xFFD32F2F), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$limitKmh",
            color = Color.Black,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (sizeDp * 0.40f).sp,
            maxLines = 1,
        )
    }
}

@Composable
internal fun VmAlertItemChip(
    alert: VmAlert,
    compact: Boolean = false,
    scale: Float = 1f,
    transparent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val iconBitmap = remember(alert.iconBase64) { VmIconCache.decode(alert.iconBase64) }
    val distanceText = remember(alert.distanceMeters) { formatAlertDistance(alert.distanceMeters) }
    val iconSize = ((if (compact) 30f else 38f) * scale).dp

    Column(
        modifier = modifier
            .then(
                if (transparent) {
                    Modifier.padding(horizontal = (4f * scale).dp, vertical = (2f * scale).dp)
                } else {
                    Modifier
                        .clip(RoundedCornerShape((10f * scale).dp))
                        .background(Color.Black.copy(alpha = 0.18f))
                        .padding(
                            horizontal = ((if (compact) 6f else 10f) * scale).dp,
                            vertical = ((if (compact) 4f else 6f) * scale).dp,
                        )
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((2f * scale).dp),
    ) {
        when {
            iconBitmap != null -> {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(iconSize),
                    contentScale = ContentScale.Fit,
                )
            }
            alert.speedLimitValue > 0 -> {
                VmSpeedLimitSign(
                    limitKmh = alert.speedLimitValue,
                    sizeDp = ((if (compact) 28f else 34f) * scale).roundToInt(),
                )
            }
        }
        if (distanceText.isNotEmpty()) {
            Text(
                text = distanceText,
                fontSize = (11f * scale).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun VmSpeedReadout(
    speedKmh: Int,
    overspeed: Boolean,
    scale: Float,
) {
    val speedColor = if (overspeed) Color(0xFFFF5252) else Color.White
    val unitColor = if (overspeed) Color(0xFFFF8A80) else Color.White.copy(alpha = 0.72f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "$speedKmh",
            color = speedColor,
            fontSize = (24f * scale).sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = (26f * scale).sp,
            maxLines = 1,
        )
        Text(
            text = "km/h",
            color = unitColor,
            fontSize = (10f * scale).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun VmLimitOrBadge(
    live: VmFeedState?,
    scale: Float,
    sizeDp: Int = 38,
) {
    if (live != null && live.speedLimitKmh > 0) {
        VmSpeedLimitSign(
            limitKmh = live.speedLimitKmh,
            sizeDp = (sizeDp * scale).roundToInt(),
        )
    } else if (live == null) {
        Box(
            modifier = Modifier
                .size((34f * scale).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.5.dp, Color.White.copy(alpha = 0.30f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "VM",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = (11f * scale).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Draggable translucent floating alert bubble shown over apps (including Shizuku VirtualDisplay
 * apps) whenever VM Feed and the bubble toggle are enabled. Supports 4 Vietmap-inspired layouts
 * ([VmBubbleStyle]): Compact, Vertical, Horizontal, and 2-tier Card.
 */
@Composable
internal fun VmAlertBubbleOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { VmFeedPrefs.init(context) }
    val enabled by VmFeedPrefs.enabled.collectAsState()
    val bubbleOn by VmFeedPrefs.bubbleEnabled.collectAsState()
    val bubbleSizePref by VmFeedPrefs.bubbleSize.collectAsState()
    val bubbleStyle by VmFeedPrefs.bubbleStyle.collectAsState()
    val toleranceKmh by VmFeedPrefs.overspeedToleranceKmh.collectAsState()
    val savedPos by VmFeedPrefs.bubblePos.collectAsState()
    val live = rememberLiveVmFeed()

    if (!visible || !enabled || !bubbleOn) return

    val scale = bubbleSizePref.scale
    val gpsSpeedKmh = rememberBubbleGpsSpeed(context, active = live == null)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
        val maxX = (containerW - bubbleSize.width).coerceAtLeast(1f)
        val maxY = (containerH - bubbleSize.height).coerceAtLeast(1f)
        val currentMaxX by rememberUpdatedState(maxX)
        val currentMaxY by rememberUpdatedState(maxY)

        var dragging by remember { mutableStateOf(false) }
        var offsetX by remember { mutableFloatStateOf(savedPos.first * maxX) }
        var offsetY by remember { mutableFloatStateOf(savedPos.second * maxY) }

        LaunchedEffect(savedPos, maxX, maxY) {
            if (!dragging) {
                offsetX = (savedPos.first * maxX).coerceIn(0f, maxX)
                offsetY = (savedPos.second * maxY).coerceIn(0f, maxY)
            }
        }

        val overspeed = live?.isEffectiveOverspeed(toleranceKmh) == true
        val shownSpeed = live?.speedKmh ?: gpsSpeedKmh
        val alerts = live?.alerts.orEmpty().take(3)
        val glassBg = Color(0xFF151922).copy(alpha = 0.72f)
        val borderColor = if (overspeed) Color(0xFFFF4D4F).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.18f)
        val dividerColor = Color.White.copy(alpha = 0.14f)
        val shape = RoundedCornerShape(
            if (bubbleStyle == VmBubbleStyle.COMPACT || bubbleStyle == VmBubbleStyle.HORIZONTAL) {
                (26f * scale).dp
            } else {
                (18f * scale).dp
            },
        )

        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .onSizeChanged { bubbleSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragCancel = {
                            dragging = false
                            VmFeedPrefs.setBubblePos(context, offsetX / currentMaxX, offsetY / currentMaxY)
                        },
                        onDragEnd = {
                            dragging = false
                            VmFeedPrefs.setBubblePos(context, offsetX / currentMaxX, offsetY / currentMaxY)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(0f, currentMaxX)
                            offsetY = (offsetY + dragAmount.y).coerceIn(0f, currentMaxY)
                        },
                    )
                },
            shape = shape,
            color = glassBg,
            shadowElevation = 6.dp,
            border = BorderStroke(if (overspeed) 1.8.dp else 1.dp, borderColor),
        ) {
            when (bubbleStyle) {
                VmBubbleStyle.COMPACT -> {
                    Row(
                        modifier = Modifier.padding(horizontal = (12f * scale).dp, vertical = (7f * scale).dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((10f * scale).dp),
                    ) {
                        VmSpeedReadout(shownSpeed, overspeed, scale)
                        VmLimitOrBadge(live, scale, sizeDp = 38)
                    }
                }

                VmBubbleStyle.VERTICAL -> {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .padding(horizontal = (10f * scale).dp, vertical = (9f * scale).dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy((7f * scale).dp),
                    ) {
                        VmLimitOrBadge(live, scale, sizeDp = 36)
                        VmSpeedReadout(shownSpeed, overspeed, scale)
                        if (alerts.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.fillMaxWidth(),
                                thickness = 0.8.dp,
                                color = dividerColor,
                            )
                            alerts.forEach { alert ->
                                VmAlertItemChip(alert = alert, compact = true, scale = scale, transparent = true)
                            }
                        }
                    }
                }

                VmBubbleStyle.HORIZONTAL -> {
                    Row(
                        modifier = Modifier
                            .height(IntrinsicSize.Min)
                            .padding(horizontal = (12f * scale).dp, vertical = (7f * scale).dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((10f * scale).dp),
                    ) {
                        VmSpeedReadout(shownSpeed, overspeed, scale)
                        VmLimitOrBadge(live, scale, sizeDp = 38)
                        if (alerts.isNotEmpty()) {
                            VerticalDivider(
                                modifier = Modifier.fillMaxHeight().padding(vertical = (4f * scale).dp),
                                thickness = 0.8.dp,
                                color = dividerColor,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy((6f * scale).dp)) {
                                alerts.forEach { alert ->
                                    VmAlertItemChip(alert = alert, compact = true, scale = scale, transparent = true)
                                }
                            }
                        }
                    }
                }

                VmBubbleStyle.CARD -> {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .padding(horizontal = (12f * scale).dp, vertical = (9f * scale).dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy((8f * scale).dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy((14f * scale).dp, Alignment.CenterHorizontally),
                        ) {
                            VmLimitOrBadge(live, scale, sizeDp = 40)
                            VmSpeedReadout(shownSpeed, overspeed, scale)
                        }
                        if (alerts.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.fillMaxWidth(),
                                thickness = 0.8.dp,
                                color = dividerColor,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy((8f * scale).dp, Alignment.CenterHorizontally),
                            ) {
                                alerts.forEach { alert ->
                                    VmAlertItemChip(alert = alert, compact = true, scale = scale, transparent = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
