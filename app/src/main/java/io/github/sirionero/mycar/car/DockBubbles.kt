package io.github.sirionero.mycar.car

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.car.BubblePlaces.Bubble
import io.github.sirionero.mycar.car.design.LocalIconShape
import io.github.sirionero.mycar.car.design.MyCarCarTheme
import io.github.sirionero.mycar.car.design.MyCarMotion
import io.github.sirionero.mycar.car.design.MyCarSize
import io.github.sirionero.mycar.car.design.MyCarSpace
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where the driver left each bubble, on its key (one of the car's own settings, [CarProfileRules.PER_CAR]).
 * Compose state, not a flow: a bubble let go is drawn at its new place in the frame its drag ends, with
 * nothing in between that would spring it back for a frame.
 */
internal object BubbleSetting {
    const val KEY = "car_dock_bubbles"
    private var app: Context? = null
    var spots by mutableStateOf<Map<String, BubblePlaces.Spot>>(emptyMap())
        private set

    fun init(context: Context) {
        val app = context.applicationContext.also { this.app = it }
        spots = BubblePlaces.parse(AppSettings.getString(app, KEY, ""))
    }

    fun move(id: String, spot: BubblePlaces.Spot) {
        spots = spots + (id to spot)
        app?.let { AppSettings.putString(it, KEY, BubblePlaces.saved(spots)) }
    }

    /** Every bubble back where it starts, as the dock had them down the left. */
    fun reset() {
        spots = emptyMap()
        app?.let { AppSettings.putString(it, KEY, "") }
    }
}

/**
 * The foot a screen off Home keeps clear of the maxi bubble itself, for a screen that paints its own
 * picture under it (the app grid's wallpaper, the player's cover) and keeps only its controls clear.
 */
internal val LocalScreenFoot = compositionLocalOf { 0.dp }

/** How far up from its foot a screen off Home keeps clear of the maxi bubble. */
internal val BubblePackFoot: Dp get() = BubblePlaces.packRoom(MyCarSize.TouchTarget.value).dp

/**
 * Roger's welcome: armed when the driver picks Roger over a bar, from the car or the phone, and played
 * the next time the dashboards show (see [rememberRogerIntro]): the bubbles leave the bar they were in and
 * scatter to their places, and the motto comes up. Kept until it has played.
 */
internal object RogerIntro {
    const val KEY = "car_roger_intro"
    private var app: Context? = null

    /** The bar the bubbles leave, while the welcome waits to play. */
    var from by mutableStateOf<DockPlace?>(null)
        private set

    fun init(context: Context) {
        val app = context.applicationContext.also { this.app = it }
        from = AppSettings.getString(app, KEY, "").takeIf { it.isNotEmpty() }?.let(DockPlace::byId)?.takeIf { it.bar }
    }

    fun arm(bar: DockPlace) {
        if (!bar.bar) return
        from = bar
        app?.let { AppSettings.putString(it, KEY, bar.id) }
    }

    fun done() {
        if (from == null) return
        from = null
        app?.let { AppSettings.putString(it, KEY, "") }
    }
}

/**
 * The dock as bubbles (DockPlace.BUBBLES, "Roger"): the clock, the next turn, the map, the song, the apps,
 * the Jolly key, the microphone and the app grid, each a bubble its icon fills. On the dashboards each is
 * where the driver put it, over the map too: held, a bubble lifts; dragged, it follows the finger and stays
 * where it's let go (beside the others, if let go over one), for the next drives too. Held and let go
 * without moving, it does what holding it does in the dock (an app's menu, the full player, the Jolly
 * key's choice); a tap is a tap. Never moved, they start as the dock had them, down the left. Off the
 * dashboards (the app grid, the settings, an app) they fly together into one maxi bubble across the foot,
 * which the screen keeps clear of, and back to their places on the way home.
 */
@Composable
internal fun DockBubbles(navigator: CarNavigator) {
    val dock = rememberDockState(navigator)
    val spots = BubbleSetting.spots
    val gathered = navigator.current != CarScreen.Home
    val introFrom = RogerIntro.from
    var bubblesExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(navigator.current) {
        if (navigator.current != CarScreen.Home) {
            bubblesExpanded = false
        }
    }
    LaunchedEffect(bubblesExpanded, gathered) {
        if (bubblesExpanded) {
            delay(6_000L)
            bubblesExpanded = false
        }
    }
    CompositionLocalProvider(LocalDockPlace provides DockPlace.BUBBLES) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val areaW = maxWidth.value
            val areaH = maxHeight.value
            val middle = dock.slots.take(MAX_MIDDLE)
            val square = MyCarSize.TouchTarget.value
            val wide = (MyCarSize.DockWidth - MyCarSpace.S).value
            val head = listOf(Bubble(CLOCK, wide, square)) + middle.map { Bubble(it.key, it.extent.value, square) }
            val jolly = if (dock.jollyOn) Bubble(JOLLY, square, square) else null
            // From the foot up as the dock has them (the grid, the microphone, the Jolly key), and across the
            // maxi bubble the other way round, as in a dock across the foot.
            val foot = listOfNotNull(Bubble(GRID, square, square), Bubble(MIC, square, square), jolly)
            val tail = foot.reversed()
            val scattered = remember(head, foot, spots, areaW, areaH) { BubblePlaces.arrange(head, foot, spots, areaW, areaH) }
            val pack = remember(head, tail, areaW, areaH) { BubblePlaces.pack(head, tail, areaW, areaH) }
            val shown = if (gathered) pack.bubbles else scattered
            val songShown = dock.mediaShown && "media" in shown
            SideEffect {
                navigator.dockShowsSong = songShown
            }
            val order = head.map { it.id } + tail.map { it.id }
            // Roger's welcome plays on the dashboards only; left for another screen, it plays again next time.
            val intro = if (introFrom != null && !gathered) {
                rememberRogerIntro(introFrom, head, tail, scattered, order, areaW, areaH)
            } else {
                null
            }
            val bubblesVisible = bubblesExpanded || intro != null

            PackBubble(pack.box, gathered && bubblesVisible)
            intro?.let { RogerIntroBackdrop(it) }
            val others: (String) -> List<BubblePlaces.Box> = { id -> scattered.filterKeys { it != id }.values.toList() }
            AnimatedVisibility(
                visible = bubblesVisible,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
            ) {
                Box(Modifier.fillMaxSize()) {
                    order.forEachIndexed { i, id ->
                        val box = shown[id] ?: return@forEachIndexed
                        val slot = middle.firstOrNull { it.key == id }
                        key(id) {
                            DockBubble(
                                id, box, areaW, areaH, others,
                                pill = id == CLOCK || slot?.wide == true,
                                // The clock, the next turn, the microphone and the grid have no picture of their own to fill it.
                                plain = id == CLOCK || id == MIC || id == GRID || slot?.wide == true,
                                gathered = gathered,
                                order = i,
                                intro = intro,
                            ) {
                                when {
                                    id == CLOCK -> DockClock(navigator)
                                    id == JOLLY -> DockJolly(navigator, dock.entries, dock.running, dock.frame)
                                    id == MIC -> DockAssistant()
                                    id == GRID -> DockGridButton(navigator)
                                    else -> slot?.content?.invoke()
                                }
                            }
                        }
                    }
                }
            }
            if (intro == null) {
                if (gathered) {
                    val bottomOffset = if (bubblesExpanded) (areaH - pack.box.y + 4f).coerceAtLeast(0f).dp else 0.dp
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 14.dp,
                            topEnd = 14.dp,
                            bottomStart = if (bubblesExpanded) 14.dp else 0.dp,
                            bottomEnd = if (bubblesExpanded) 14.dp else 0.dp,
                        ),
                        color = Color.Black.copy(alpha = if (bubblesExpanded) 0.68f else 0.42f),
                        contentColor = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = bottomOffset)
                            .clickable { bubblesExpanded = !bubblesExpanded },
                    ) {
                        Box(
                            Modifier.width(52.dp).height(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (bubblesExpanded) Icons.Filled.KeyboardArrowDown
                                else Icons.Filled.KeyboardArrowUp,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp),
                        color = Color.Black.copy(alpha = if (bubblesExpanded) 0.68f else 0.42f),
                        contentColor = Color.White,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .clickable { bubblesExpanded = !bubblesExpanded },
                    ) {
                        Box(
                            Modifier.width(20.dp).height(44.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (bubblesExpanded) Icons.AutoMirrored.Filled.KeyboardArrowLeft
                                else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            intro?.let { RogerMotto(it) }
        }
    }
}

/**
 * One bubble at [box] (dp, in the car's screen [areaW] by [areaH]), flying there from where it was: the
 * dock's own button inside, its icon filling the round (a pill for the clock and the next turn), lifted
 * off the screen by its shadow. [plain] ones (the clock, the microphone, the grid) are dark glass.
 */
@Composable
private fun DockBubble(
    id: String,
    box: BubblePlaces.Box,
    areaW: Float,
    areaH: Float,
    others: (String) -> List<BubblePlaces.Box>,
    pill: Boolean,
    plain: Boolean,
    gathered: Boolean,
    order: Int,
    intro: RogerIntroPlay?,
    content: @Composable () -> Unit,
) {
    val hold = remember { BubbleHold() }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // Where it rests, in dp: it flies there, the next one a moment after the one before, when it gathers
    // into the maxi bubble or goes back; let go after a drag, it glides into its free place at once.
    val pos = remember { Animatable(Offset(box.x, box.y), Offset.VectorConverter) }
    val glideNow = remember { BooleanArray(1) }
    LaunchedEffect(box.x, box.y) {
        val to = Offset(box.x, box.y)
        if (pos.value == to) return@LaunchedEffect
        if (glideNow[0]) glideNow[0] = false else delay(order * STAGGER_MS)
        pos.animateTo(to, spring(dampingRatio = 0.72f, stiffness = 400f))
    }
    // Coming into being (a new app, the first frame): it pops up where it goes.
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(MyCarMotion.ScreenMs, easing = MyCarMotion.Decelerate)) }
    val areaNow by rememberUpdatedState(areaW to areaH)
    val othersNow by rememberUpdatedState(others)
    val boxNow by rememberUpdatedState(box)
    var held by remember { mutableStateOf(false) }
    // How far the finger has taken it from where it rests, in pixels.
    var moved by remember { mutableStateOf(Offset.Zero) }
    val lift by animateFloatAsState(
        if (held) LIFTED else 1f,
        tween(MyCarMotion.PressMs, easing = MyCarMotion.Decelerate),
        label = "bubbleLift",
    )
    val shadow by animateDpAsState(if (held) 14.dp else 7.dp, tween(MyCarMotion.PressMs), label = "bubbleShadow")
    val shape = if (pill) RoundedCornerShape(percent = 50) else CircleShape
    // Moved on the dashboards only, and not while Roger's welcome flies them out.
    val draggable = !gathered && intro == null
    Box(
        Modifier
            .offset {
                val at = intro?.at(id) ?: pos.value
                IntOffset((at.x.dp.toPx() + moved.x).roundToInt(), (at.y.dp.toPx() + moved.y).roundToInt())
            }
            .size(box.w.dp, box.h.dp)
            .then(
                if (!draggable) Modifier else Modifier.pointerInput(id) {
                    dragAfterHold(
                        onHold = { held = true },
                        onDrag = { by ->
                            // Inside the car's screen whichever way, from where it rests to either edge.
                            val p = pos.value
                            val b = boxNow
                            val (w, h) = areaNow
                            val px = density.density
                            val next = moved + by
                            moved = Offset(
                                next.x.coerceIn(-p.x * px, (w - p.x - b.w) * px),
                                next.y.coerceIn(-p.y * px, (h - p.y - b.h) * px),
                            )
                        },
                        onEnd = { dragged ->
                            if (dragged) {
                                val b = boxNow
                                val (w, h) = areaNow
                                val px = density.density
                                val from = Offset(pos.value.x + moved.x / px, pos.value.y + moved.y / px)
                                val dropped = BubblePlaces.inside(b.copy(x = from.x, y = from.y), w, h)
                                val at = BubblePlaces.clear(dropped, othersNow(id), w, h)
                                // Drawn where the finger left it in this very frame, then gliding to its free place.
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { pos.snapTo(from) }
                                glideNow[0] = true
                                BubbleSetting.move(id, BubblePlaces.spotOf(at, w, h))
                                MyCarLog.i("dock bubble: $id let go at ${at.x.roundToInt()},${at.y.roundToInt()} dp")
                            } else {
                                // Held and let go: what holding it does in the dock, or else its tap.
                                (hold.longPress ?: hold.tap)?.invoke()
                            }
                            moved = Offset.Zero
                            held = false
                        },
                        tapAfterHold = false,
                        // Taken away while held (off to another screen, Roger's welcome): back where it rests, nothing done.
                        onCancel = {
                            moved = Offset.Zero
                            held = false
                        },
                    )
                },
            )
            // After the gesture in the chain: a lifted bubble doesn't scale the finger's moves.
            .graphicsLayer {
                val grow = intro?.scale(id) ?: 1f
                val s = lift * grow * (0.6f + 0.4f * appear.value)
                scaleX = s
                scaleY = s
                alpha = appear.value
                rotationZ = intro?.turn(id) ?: 0f
            }
            // Not clipped: the Jolly key's flourish goes past the bubble, as past its slot in the dock.
            .shadow(shadow, shape, clip = false)
            .then(if (plain) Modifier.bubbleGlass(shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        // Dark whatever the car's theme, as the player's glass: the bubbles float over the map and the wallpaper.
        MyCarCarTheme(dark = true) {
            CompositionLocalProvider(
                LocalBubbleHold provides if (draggable) hold else null,
                LocalDockItemShape provides shape,
                LocalIconShape provides shape,
                LocalDockIconSize provides box.h.dp,
                LocalContentColor provides Color.White,
            ) { content() }
        }
    }
}

/** Dark glass, for a bubble without an icon of its own to fill it and for the maxi bubble round them. */
private fun Modifier.bubbleGlass(shape: Shape, see: Float = 0.94f): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    drawOutline(outline, Brush.verticalGradient(listOf(Color(0xFF3B3B41).copy(alpha = see), Color(0xFF17171A).copy(alpha = see))))
    // A sheen over the upper half and light along the rim, brightest on top, as the icons' glass.
    drawOutline(outline, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f), 0.5f to Color.White.copy(alpha = 0f)))
    drawOutline(
        outline,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.55f),
            0.45f to Color.White.copy(alpha = 0.10f),
            1f to Color.White.copy(alpha = 0.24f),
        ),
        style = Stroke(1.5.dp.toPx()),
    )
}

/**
 * The maxi bubble the bubbles gather in off the dashboards, at [box]: glass round them all, which takes
 * the taps between them (they'd fall on the screen under it), there as they fly in and gone as they leave.
 */
@Composable
private fun PackBubble(box: BubblePlaces.Box, gathered: Boolean) {
    val shown by animateFloatAsState(
        if (gathered) 1f else 0f,
        tween(MyCarMotion.ScreenMs + 80, easing = MyCarMotion.Decelerate),
        label = "maxiBubble",
    )
    if (!gathered && shown == 0f) return
    val shape = RoundedCornerShape(percent = 50)
    Box(
        Modifier
            .offset(box.x.dp, box.y.dp)
            .size(box.w.dp, box.h.dp)
            .graphicsLayer {
                alpha = shown
                val s = 0.9f + 0.1f * shown
                scaleX = s
                scaleY = s
            }
            .shadow(16.dp, shape, clip = false)
            .bubbleGlass(shape, see = 0.82f)
            .then(if (gathered) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier),
    )
}

/** Roger's welcome in flight: where each bubble is at its time, and how it turns and grows on the way. */
internal class RogerIntroPlay(
    private val bar: Map<String, BubblePlaces.Box>,
    private val targets: Map<String, BubblePlaces.Box>,
    /** Where each one is halfway (top left, dp): out across the screen in a fan, whatever its place. */
    private val scatter: Map<String, Offset>,
    private val order: Map<String, Int>,
    val from: DockPlace,
    val time: Animatable<Float, AnimationVector1D>,
) {
    val ids: Collection<String> get() = targets.keys

    private fun startOf(id: String) = FLY_AT + (order[id] ?: 0) * FLY_STAGGER

    /** How far along its flight, from 0 (in the bar) to 1 (landed). */
    fun flown(id: String): Float = ((time.value - startOf(id)) / FLY_MS).coerceIn(0f, 1f)

    /** When it lands. */
    fun landsAt(id: String): Float = startOf(id) + FLY_MS

    fun barBox(id: String): BubblePlaces.Box? = bar[id]

    fun target(id: String): BubblePlaces.Box? = targets[id]

    /**
     * Its place (top left, in dp) [p] of the way along its flight: out of the bar into the screen, through its
     * point of the fan halfway, and round to where it lands - even when that's right beside the bar it left.
     */
    fun pointAt(id: String, p: Float): Offset? {
        val a = bar[id] ?: return null
        val b = targets[id] ?: return null
        val s = scatter[id] ?: return Offset(a.x + (b.x - a.x) * p, a.y + (b.y - a.y) * p)
        // A curve that passes through the fan's point at its middle: the control point that many times further.
        val kx = 2 * s.x - (a.x + b.x) / 2
        val ky = 2 * s.y - (a.y + b.y) / 2
        val e = easeInOut(p)
        val u = 1 - e
        return Offset(u * u * a.x + 2 * u * e * kx + e * e * b.x, u * u * a.y + 2 * u * e * ky + e * e * b.y)
    }

    fun at(id: String): Offset? = pointAt(id, flown(id))

    fun scale(id: String): Float {
        val t = time.value
        val start = startOf(id)
        return if (t < start) {
            // Lifting off the bar before it flies.
            1f + 0.16f * sin(PI.toFloat() * ((t - (start - LIFT_MS)) / LIFT_MS).coerceIn(0f, 1f))
        } else {
            1f + 0.14f * sin(PI.toFloat() * flown(id))
        }
    }

    fun turn(id: String): Float {
        val side = if ((order[id] ?: 0) % 2 == 0) 1f else -1f
        return 16f * sin(PI.toFloat() * flown(id)) * side
    }
}

@Composable
private fun rememberRogerIntro(
    from: DockPlace,
    head: List<Bubble>,
    tail: List<Bubble>,
    targets: Map<String, BubblePlaces.Box>,
    order: List<String>,
    areaW: Float,
    areaH: Float,
): RogerIntroPlay {
    val time = remember(from) { Animatable(0f) }
    LaunchedEffect(from) {
        MyCarLog.i("dock: Roger's welcome, the bubbles leaving the ${from.id} bar")
        time.animateTo(INTRO_MS, tween(INTRO_MS.toInt(), easing = LinearEasing))
        RogerIntro.done()
    }
    val bar = remember(from, head, tail, areaW, areaH) {
        BubblePlaces.inBar(from.upright, from == DockPlace.RIGHT || from == DockPlace.BOTTOM, head, tail, areaW, areaH)
    }
    val scatter = remember(from, bar, areaW, areaH) { fanOut(from, bar, areaW, areaH) }
    return remember(from, bar, scatter, targets, order) {
        RogerIntroPlay(bar, targets, scatter, order.withIndex().associate { it.value to it.index }, from, time)
    }
}

/**
 * Where each bubble flies through on its way out of the bar [from]: points round an oval in the middle of the
 * screen, spread in a fan that opens away from the bar, in the bar's own order (the top of a bar down the left
 * goes up, its foot down), so their courses open out instead of crossing.
 */
private fun fanOut(from: DockPlace, bar: Map<String, BubblePlaces.Box>, areaW: Float, areaH: Float): Map<String, Offset> {
    val ids = bar.entries.sortedBy { (_, b) -> if (from.upright) b.y else b.x }.map { it.key }
    val n = ids.size
    val cx = areaW / 2
    val cy = areaH / 2
    val pi = PI.toFloat()
    return ids.withIndex().associate { (i, id) ->
        val t = if (n > 1) i.toFloat() / (n - 1) else 0.5f
        val sweep = (t - 0.5f) * FAN * pi
        val angle = when (from) {
            DockPlace.RIGHT -> pi - sweep
            DockPlace.TOP -> pi / 2 - sweep
            DockPlace.BOTTOM -> -pi / 2 + sweep
            else -> sweep
        }
        val b = bar.getValue(id)
        id to Offset(cx + kotlin.math.cos(angle) * areaW * FAN_RX - b.w / 2, cy + sin(angle) * areaH * FAN_RY - b.h / 2)
    }
}

/**
 * Under the flying bubbles: the screen darkening, the bar they leave sliding off its edge, and behind each
 * bubble its course in gold dots, a star where it lands. All in the drawing, off one clock.
 */
@Composable
private fun RogerIntroBackdrop(intro: RogerIntroPlay) {
    Canvas(Modifier.fillMaxSize()) {
        val t = intro.time.value
        val dim = when {
            t < SCRIM_IN -> 0f
            t < SCRIM_IN + 500f -> (t - SCRIM_IN) / 500f
            t < OUT_AT -> 1f
            else -> (1f - (t - OUT_AT) / (INTRO_MS - OUT_AT)).coerceAtLeast(0f)
        }
        if (dim > 0f) drawRect(Color.Black.copy(alpha = 0.5f * dim))
        // The bar, there as they lift, then sliding off its edge and fading as they go.
        val leave = ((t - FLY_AT) / 700f).coerceIn(0f, 1f)
        if (leave < 1f) {
            val across = (if (intro.from.upright) BubblePlaces.BAR_WIDE else BubblePlaces.BAR_HIGH).dp.toPx()
            val shift = across * FastOutSlowInEasing.transform(leave)
            val (topLeft, barSize) = when (intro.from) {
                DockPlace.RIGHT -> Offset(size.width - across + shift, 0f) to Size(across, size.height)
                DockPlace.TOP -> Offset(0f, -shift) to Size(size.width, across)
                DockPlace.BOTTOM -> Offset(0f, size.height - across + shift) to Size(size.width, across)
                else -> Offset(-shift, 0f) to Size(across, size.height)
            }
            val a = 1f - leave
            drawRect(Color(0xFF121214).copy(alpha = 0.86f * a), topLeft, barSize)
            val edge = Color.White.copy(alpha = 0.22f * a)
            when (intro.from) {
                DockPlace.RIGHT -> drawLine(edge, topLeft, topLeft.copy(y = size.height), 1.5f)
                DockPlace.TOP -> drawLine(edge, Offset(0f, topLeft.y + across), Offset(size.width, topLeft.y + across), 1.5f)
                DockPlace.BOTTOM -> drawLine(edge, topLeft, topLeft.copy(x = size.width), 1.5f)
                else -> drawLine(edge, Offset(topLeft.x + across, 0f), Offset(topLeft.x + across, size.height), 1.5f)
            }
        }
        // The courses: gold dots from the bar to where each bubble is, fading once it has landed.
        val dot = 2.4.dp.toPx()
        intro.ids.forEach { id ->
            val box = intro.target(id) ?: return@forEach
            val flown = intro.flown(id)
            if (flown <= 0f) return@forEach
            val landed = t - intro.landsAt(id)
            val fade = if (landed < 250f) 1f else (1f - (landed - 250f) / 1100f).coerceAtLeast(0f)
            if (fade <= 0f) return@forEach
            val half = Offset(box.w / 2, box.h / 2)
            var p = 0f
            while (p <= flown) {
                val at = intro.pointAt(id, p) ?: break
                val c = Offset((at.x + half.x).dp.toPx(), (at.y + half.y).dp.toPx())
                drawCircle(Gold.copy(alpha = 0.9f * fade * (0.35f + 0.65f * p)), dot, c)
                p += 0.05f
            }
            // Where it lands, a star that flares and goes.
            if (landed in 0f..650f) {
                val k = landed / 650f
                val c = Offset((box.x + half.x).dp.toPx(), (box.y + half.y).dp.toPx())
                drawStar(c, (box.h * 0.75f).dp.toPx() * sin(PI.toFloat() * k), Color.White.copy(alpha = 0.9f * (1f - k)), Gold.copy(alpha = 1f - k))
            }
        }
    }
}

/** A four-pointed star of [radius] at [center]: [core] in the middle, [glow] round it. */
private fun DrawScope.drawStar(center: Offset, radius: Float, core: Color, glow: Color) {
    if (radius <= 0f) return
    val path = Path().apply {
        val waist = radius * 0.22f
        moveTo(center.x, center.y - radius)
        lineTo(center.x + waist, center.y - waist)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + waist, center.y + waist)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - waist, center.y + waist)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - waist, center.y - waist)
        close()
    }
    drawCircle(glow.copy(alpha = glow.alpha * 0.35f), radius * 0.55f, center)
    drawPath(path, glow)
    drawCircle(core, radius * 0.16f, center)
}

/**
 * Over everything, once the bubbles are out: a sailing ship, then the motto, word by word, in gold, and
 * all of it gone again by the end of the welcome.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RogerMotto(intro: RogerIntroPlay) {
    val top = stringResource(R.string.car_roger_motto_top)
    val bottom = stringResource(R.string.car_roger_motto_bottom)
    val topWords = remember(top) { top.split(' ').filter { it.isNotEmpty() } }
    val bottomWords = remember(bottom) { bottom.split(' ').filter { it.isNotEmpty() } }
    val time = intro.time
    fun shown(at: Float): Float {
        val t = time.value
        val inn = ((t - at) / WORD_IN).coerceIn(0f, 1f)
        val out = if (t < OUT_AT) 1f else (1f - (t - OUT_AT) / (INTRO_MS - OUT_AT)).coerceIn(0f, 1f)
        return MyCarMotion.Decelerate.transform(inn) * out
    }
    val rise = with(LocalDensity.current) { 16.dp.toPx() }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.sym_sailing),
            contentDescription = null,
            tint = Gold,
            modifier = Modifier
                .size(56.dp)
                .graphicsLayer {
                    val a = shown(MOTTO_AT - 250f)
                    alpha = a
                    val s = 0.6f + 0.4f * a
                    scaleX = s
                    scaleY = s
                    rotationZ = -12f * (1f - a)
                },
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.Center) {
            topWords.forEachIndexed { i, word ->
                Text(
                    "$word ",
                    style = MaterialTheme.typography.headlineSmall.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 12f)),
                    color = Color(0xFFF7F1E1),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.graphicsLayer {
                        val a = shown(MOTTO_AT + i * WORD_GAP)
                        alpha = a
                        translationY = (1f - a) * rise
                    },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.Center) {
            val from = MOTTO_AT + topWords.size * WORD_GAP + 160f
            bottomWords.forEachIndexed { i, word ->
                Text(
                    "$word ",
                    style = MaterialTheme.typography.displaySmall.copy(
                        brush = Brush.verticalGradient(listOf(Color(0xFFFFEBB0), Gold, Color(0xFFD9932B))),
                        shadow = Shadow(Gold.copy(alpha = 0.55f), blurRadius = 22f),
                    ),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer {
                        val a = shown(from + i * WORD_GAP)
                        alpha = a
                        translationY = (1f - a) * rise
                        val s = 0.92f + 0.08f * a
                        scaleX = s
                        scaleY = s
                    },
                )
            }
        }
    }
}

/** The welcome's gold: the courses, the stars, the motto. */
private val Gold = Color(0xFFF2C14E)

/** Slow out of the bar, fast across, gently down: its middle at the middle of the time. */
private fun easeInOut(x: Float): Float = if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).let { it * it * it } / 2

private const val CLOCK = "clock"
private const val JOLLY = "jolly"
private const val MIC = "mic"
private const val GRID = "grid"

/** At most this many bubbles from the dock's middle (the next turn, the map, the song, the apps). */
private const val MAX_MIDDLE = 8

private const val LIFTED = 1.08f

/** Each bubble flies this long after the one before it, into the maxi bubble and back. */
private const val STAGGER_MS = 22L

// Roger's welcome, in ms from its start.
private const val INTRO_MS = 4600f
private const val LIFT_MS = 300f
private const val FLY_AT = 450f
private const val FLY_STAGGER = 70f
private const val FLY_MS = 1300f
private const val SCRIM_IN = 650f
private const val MOTTO_AT = 1500f
private const val WORD_GAP = 120f
private const val WORD_IN = 340f
private const val OUT_AT = 3800f

/** How much of a turn the fan the bubbles fly out in opens, and its oval's half width and height (of the screen's). */
private const val FAN = 1.6f
private const val FAN_RX = 0.36f
private const val FAN_RY = 0.34f
