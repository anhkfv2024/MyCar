package io.github.sirionero.mycar.car

import android.graphics.Rect
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.hypot
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.car.app.model.Template
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.host.CarAppConnection

/**
 * Shows a connected templated app: its own drawing surface, with host chrome over the top.
 *
 * The surface is a plain SurfaceView. Because the whole car UI is a Presentation on a
 * VirtualDisplay wired to the encoder, a SurfaceView here is composited by SurfaceFlinger into
 * that display like any other layer - so the app's map reaches the head unit down the existing
 * H.264 pipe without myCar ever touching a pixel of it.
 */
@Composable
fun CarAppStage(
    connection: CarAppConnection,
    status: CarAppConnection.Status,
    frame: CarEnvironment.Frame,
    /** Inside the home screen's map pane: no title bar, the template gets the whole area. */
    embedded: Boolean = false,
    /** The title bar's button, at its right end: Stop for an app on its own screen; none if null. */
    endLabel: String? = stringResource(R.string.car_template_stop),
    /** Over the app's drawing and under the template's chrome, whose cards and buttons stay on top: Home's mini player. */
    overMap: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
    onDisconnect: () -> Unit,
) {
    val template by connection.template.collectAsStateWithLifecycle()
    // "Map suggestions at start" off: the app's first list over the map (Vela's places) folds away behind
    // a button, and the map has the whole of its area until the driver opens it (see StartFold).
    val start = remember(connection) { MapStart.of(connection) }
    val suggestions by MapSuggestionsSetting.on.collectAsState()
    val foldedNow = remember(start, template) { start.see(template) }
    val fold = CardFold(folded = foldedNow && !start.opened && !suggestions, open = start::open)

    androidx.compose.runtime.CompositionLocalProvider(LocalCarAppConnection provides connection) {
        Box(Modifier.fillMaxSize()) {
            // The app's own drawing goes underneath; everything else is the host's rendering of
            // the template it described, laid over the top.
            if (status.surfaceRequested) {
                AppSurface(connection, frame, template, fold.folded, Modifier.fillMaxSize())
            }
            // Not under a template that covers the map (a list, a search): composed there, its buttons
            // took the knob's turns unseen, and pressing it paused or skipped behind the list.
            if (!isContentTemplate(template)) overMap()
            // The bubbles (the dock as Roger) float over all of it: the app's cards and buttons stay where
            // the app puts them, as without bubbles, or every app would grow a bar of its own again.
            androidx.compose.runtime.CompositionLocalProvider(LocalCardFold provides fold) {
                TemplateChrome(template, Modifier.fillMaxSize().padding(top = if (embedded) 0.dp else CHROME_BAR))
            }
            if (!embedded) ChromeBar(status, endLabel, onDisconnect, Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * A SurfaceView lent to the app for as long as it is on screen.
 *
 * The app writes into this from its own process, so the surface must outlive the handoff;
 * [SurfaceHolder.Callback] is what tells us when that stops being true.
 */
@Composable
private fun AppSurface(
    connection: CarAppConnection,
    frame: CarEnvironment.Frame,
    template: Template?,
    /** The template's card folded away: the app has the whole surface to show its map in. */
    folded: Boolean,
    modifier: Modifier = Modifier,
) {
    val minPanePx = with(androidx.compose.ui.platform.LocalDensity.current) { MAP_PANE_MIN_EDGE.roundToPx() }

    // A fresh SurfaceView - and so a fresh Surface - for every size, the way Android Auto hands an
    // app a new surface rather than resizing the old one. A resized SurfaceView keeps the same
    // BufferQueue, and apps that draw through their own VirtualDisplay build the
    // new one on it before releasing the old: the old display's disconnect then takes the new one's
    // connection with it and the map freezes for good. The nav bar hiding for the search keyboard
    // and the lyrics pane opening both resize this area.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val epoch by connection.surfaceEpoch.collectAsState()
        androidx.compose.runtime.key(constraints.maxWidth, constraints.maxHeight, epoch) {
            // Per surface: one made again at the same size (epoch) is lent with the whole surface as its
            // visible area, and is told the real one again after that, starting from no size.
            var size by remember { mutableStateOf(0 to 0) }
            // The app lays its map out around whatever the host covers, so a template change moves the
            // visible area even though the surface itself hasn't changed.
            LaunchedEffect(template, size, minPanePx, folded) {
                val (width, height) = size
                if (width > 0 && height > 0) {
                    val visible = if (folded) Rect(0, 0, width, height) else visibleAreaFor(template, width, height, minPanePx)
                    connection.reportAreas(visible = visible, stable = visible)
                }
            }
            SurfaceHost(connection, frame, onSize = { size = it }, Modifier.fillMaxSize())
        }
    }

    DisposableEffect(connection) { onDispose { connection.detachSurface() } }
}

@Composable
private fun SurfaceHost(
    connection: CarAppConnection,
    frame: CarEnvironment.Frame,
    onSize: (Pair<Int, Int>) -> Unit,
    modifier: Modifier,
) {
    AndroidView(
        modifier = modifier
            .pointerInput(connection) {
                // Consume pointer moves immediately on Main pass so parent HorizontalPager cannot
                // steal horizontal map drags at touch slop (page switching stays on side pane / PageDots).
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var pastSlop = false
                    var pinched = false
                    var totalPan = Offset.Zero
                    var lastUpPos = down.position
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                        val active = event.changes.filter { it.pressed }
                        if (active.size >= 2) {
                            pinched = true
                            val prevCentroid = active.fold(Offset.Zero) { acc, c -> acc + c.previousPosition } / active.size.toFloat()
                            val currCentroid = active.fold(Offset.Zero) { acc, c -> acc + c.position } / active.size.toFloat()
                            val pan = currCentroid - prevCentroid
                            val prevSpan = active.map { (it.previousPosition - prevCentroid).getDistance() }.average().toFloat()
                            val currSpan = active.map { (it.position - currCentroid).getDistance() }.average().toFloat()
                            val zoom = if (prevSpan > 0f && currSpan > 0f) currSpan / prevSpan else 1f
                            if (pan != Offset.Zero) connection.surfaceScroll(-pan.x, -pan.y)
                            if (zoom != 1f && zoom.isFinite()) connection.surfaceScale(currCentroid.x, currCentroid.y, zoom)
                        } else if (active.size == 1 && !pinched) {
                            val change = active[0]
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.position - change.previousPosition
                            totalPan += delta
                            val wasPastSlop = pastSlop
                            if (!pastSlop && totalPan.getDistance() >= slop) {
                                pastSlop = true
                            }
                            if (pastSlop) {
                                val step = if (wasPastSlop) delta else totalPan
                                if (step != Offset.Zero) connection.surfaceScroll(-step.x, -step.y)
                            }
                            lastUpPos = change.position
                        }
                        if (active.isEmpty()) {
                            val up = event.changes.lastOrNull()
                            if (up != null) {
                                lastUpPos = up.position
                                if (!pinched) tracker.addPosition(up.uptimeMillis, up.position)
                            }
                            if (!pastSlop && !pinched) {
                                connection.surfaceClick(lastUpPos.x, lastUpPos.y)
                            } else if (pastSlop && !pinched) {
                                val v = tracker.calculateVelocity()
                                if (hypot(v.x, v.y) >= FLING_MIN_PX_S) {
                                    connection.surfaceFling(v.x, v.y)
                                }
                            }
                            break
                        }
                    }
                }
            },
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) = Unit

                    override fun surfaceChanged(
                        holder: SurfaceHolder,
                        format: Int,
                        width: Int,
                        height: Int,
                    ) {
                        MyCarLog.i("stage: surface ready at ${width}x$height")
                        onSize(width to height)
                        connection.attachSurface(holder.surface, width, height, frame.densityDpi)
                    }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        MyCarLog.i("stage: surface destroyed")
                        // Only this view's own surface: a replaced view's teardown can land after
                        // its successor has already lent the app a new one.
                        connection.detachSurface(holder.surface)
                    }
                })
            }
        },
    )
}

@Composable
private fun ChromeBar(
    status: CarAppConnection.Status,
    endLabel: String?,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    // Solid, in the dock's colour, so the two frame the app together; and exactly CHROME_BAR tall,
    // so the app's own controls start right under it rather than under a taller bar.
    Surface(
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        modifier = modifier.fillMaxWidth().height(CHROME_BAR),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            // Everything but the end button, which keeps the right end.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status.app ?: stringResource(R.string.car_template_car_app),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // Once the app draws, its own screen says the rest.
                if (!status.surfaceAttached) {
                    Text(
                        " · " + stringResource(R.string.car_template_waiting),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            // The bar's whole height to hit, and wider than the pill it shows.
            if (endLabel != null) Box(
                Modifier.fillMaxHeight().clickable(onClick = onDisconnect).padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    endLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(scheme.surfaceContainerHighest, CircleShape)
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** Height of [ChromeBar]; the template's own chrome starts below it. */
internal val CHROME_BAR = 44.dp

/** Slower than this when the finger lifts and it was a drag that stopped, not a fling. */
private const val FLING_MIN_PX_S = 400f

