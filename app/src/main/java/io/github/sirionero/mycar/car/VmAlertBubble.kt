package io.github.sirionero.mycar.car

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import io.github.sirionero.mycar.vmfeed.VmFeedPrefs
import io.github.sirionero.mycar.vmfeed.VmFeedReceiver
import io.github.sirionero.mycar.vmfeed.VmFeedState
import io.github.sirionero.mycar.vmfeed.VmIconCache
import io.github.sirionero.mycar.vmfeed.formatAlertDistance
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Returns the live [VmFeedState] when VM Feed is enabled and a broadcast arrived within the
 * 30-second TTL, or null otherwise (so callers fall back to their stock behavior).
 */
@Composable
internal fun rememberLiveVmFeed(): VmFeedState? {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { VmFeedPrefs.init(context) }
    val enabled by VmFeedPrefs.enabled.collectAsState()
    val feed by VmFeedReceiver.state.collectAsState()

    var expired by remember(feed.updatedAtMs) { mutableStateOf(!feed.isFresh()) }
    LaunchedEffect(feed.updatedAtMs) {
        if (feed.updatedAtMs <= 0L) {
            expired = true
        } else {
            val remaining = VmFeedState.DEFAULT_TTL_MS - (System.currentTimeMillis() - feed.updatedAtMs)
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
    modifier: Modifier = Modifier,
) {
    val iconBitmap = remember(alert.iconBase64) { VmIconCache.decode(alert.iconBase64) }
    val distanceText = remember(alert.distanceMeters) { formatAlertDistance(alert.distanceMeters) }
    val iconSize = if (compact) 30.dp else 38.dp

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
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
                    sizeDp = if (compact) 28 else 34,
                )
            }
        }
        if (distanceText.isNotEmpty()) {
            Text(
                text = distanceText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

/**
 * Draggable floating alert bubble shown over apps (including Shizuku VirtualDisplay apps)
 * whenever VM Feed is enabled, the bubble toggle is on, and live data is fresh.
 */
@Composable
internal fun VmAlertBubbleOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val bubbleOn by VmFeedPrefs.bubbleEnabled.collectAsState()
    val savedPos by VmFeedPrefs.bubblePos.collectAsState()
    val live = rememberLiveVmFeed()

    if (!visible || !bubbleOn || live == null) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
        val maxX = (containerW - bubbleSize.width).coerceAtLeast(1f)
        val maxY = (containerH - bubbleSize.height).coerceAtLeast(1f)

        var dragging by remember { mutableStateOf(false) }
        var offsetX by remember { mutableFloatStateOf(savedPos.first * maxX) }
        var offsetY by remember { mutableFloatStateOf(savedPos.second * maxY) }

        LaunchedEffect(savedPos, maxX, maxY) {
            if (!dragging) {
                offsetX = (savedPos.first * maxX).coerceIn(0f, maxX)
                offsetY = (savedPos.second * maxY).coerceIn(0f, maxY)
            }
        }

        val bgColor = if (live.overspeed) Color(0xFFB71C1C).copy(alpha = 0.92f)
        else Color(0xFF14181F).copy(alpha = 0.88f)
        val borderColor = if (live.overspeed) Color(0xFFFF5252) else Color.White.copy(alpha = 0.22f)

        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .onSizeChanged { bubbleSize = it }
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragCancel = {
                            dragging = false
                            VmFeedPrefs.setBubblePos(context, offsetX / maxX, offsetY / maxY)
                        },
                        onDragEnd = {
                            dragging = false
                            VmFeedPrefs.setBubblePos(context, offsetX / maxX, offsetY / maxY)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(0f, maxX)
                            offsetY = (offsetY + dragAmount.y).coerceIn(0f, maxY)
                        },
                    )
                },
            shape = RoundedCornerShape(18.dp),
            color = bgColor,
            shadowElevation = 8.dp,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, borderColor),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${live.speedKmh}",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 26.sp,
                    )
                    Text(
                        text = "km/h",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (live.speedLimitKmh > 0) {
                    VmSpeedLimitSign(limitKmh = live.speedLimitKmh, sizeDp = 38)
                }
                if (live.alerts.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        live.alerts.take(3).forEach { alert ->
                            VmAlertItemChip(alert = alert, compact = true)
                        }
                    }
                }
            }
        }
    }
}
