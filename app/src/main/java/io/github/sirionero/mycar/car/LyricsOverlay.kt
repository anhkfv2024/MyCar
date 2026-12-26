package io.github.sirionero.mycar.car

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.media.CarMedia
import io.github.sirionero.mycar.media.Lyrics
import io.github.sirionero.mycar.media.LyricsAnswer
import io.github.sirionero.mycar.media.lyricsSong
import io.github.sirionero.mycar.xonos.Xonos
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object LyricsOverlayPrefs {
    private const val KEY_ENABLED = "lyrics_floating_enabled"
    private const val KEY_LARGE = "lyrics_floating_large"
    private const val KEY_POS = "lyrics_floating_pos"

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _large = MutableStateFlow(false)
    val large: StateFlow<Boolean> = _large.asStateFlow()

    private val _pos = MutableStateFlow(0.5f to 0.88f)
    val pos: StateFlow<Pair<Float, Float>> = _pos.asStateFlow()

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        _enabled.value = AppSettings.getString(app, KEY_ENABLED, "false") == "true"
        _large.value = AppSettings.getString(app, KEY_LARGE, "false") == "true"
        val raw = AppSettings.getString(app, KEY_POS, "0.5,0.88").split(',')
        if (raw.size == 2) {
            val x = raw[0].toFloatOrNull()?.coerceIn(0f, 1f)
            val y = raw[1].toFloatOrNull()?.coerceIn(0f, 1f)
            if (x != null && y != null) _pos.value = x to y
        }
    }

    fun setEnabled(context: Context, on: Boolean) {
        init(context)
        _enabled.value = on
        AppSettings.putString(context.applicationContext, KEY_ENABLED, on.toString())
    }

    fun toggleLarge(context: Context) {
        init(context)
        val next = !_large.value
        _large.value = next
        AppSettings.putString(context.applicationContext, KEY_LARGE, next.toString())
    }

    fun setPos(context: Context, x: Float, y: Float) {
        val clamped = x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f)
        _pos.value = clamped
        AppSettings.putString(context.applicationContext, KEY_POS, "${clamped.first},${clamped.second}")
    }
}

/**
 * Draggable translucent karaoke lyrics bar powered by LRCLIB / Music Assistant, floating over
 * full-screen maps and Shizuku apps. Double-tap toggles text size.
 */
@Composable
internal fun LyricsFloatingOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { LyricsOverlayPrefs.init(context) }
    val enabled by LyricsOverlayPrefs.enabled.collectAsState()
    val large by LyricsOverlayPrefs.large.collectAsState()
    val savedPos by LyricsOverlayPrefs.pos.collectAsState()
    if (!visible || !enabled) return

    val phase by CarServices.media.phase.collectAsStateWithLifecycle()
    val now by CarServices.media.now.collectAsStateWithLifecycle()
    val mediaApp by CarServices.mediaApp.collectAsStateWithLifecycle()
    if (phase != CarMedia.Phase.READY || !now.isActive || now.title.isBlank()) return

    val inside = mediaApp?.component?.let(Xonos::isInside) == true
    val song = remember(now.trackTitle, now.title, now.trackArtist, now.artist, now.album, now.durationMs, now.mediaId, inside) {
        now.lyricsSong(inside)
    }

    val answer by key(song.key) {
        produceState<LyricsAnswer?>(Lyrics.known(song), song.key) {
            Lyrics.known(song)?.let { value = it; return@produceState }
            delay(Lyrics.SETTLE_MS)
            value = Lyrics.find(context, song).getOrNull()
        }
    }
    val found = answer as? LyricsAnswer.Found ?: return
    val lines = found.result.lines
    if (lines.isEmpty()) return

    var position by remember(song.key) { mutableLongStateOf(now.currentPosition()) }
    LaunchedEffect(now, song.key) {
        while (true) {
            position = now.currentPosition()
            if (!now.playing) break
            delay(250L)
        }
    }

    val currentIdx = if (found.result.synced) lines.indexOfLast { it.timeMs <= position } else 0
    val currentLine = when {
        currentIdx >= 0 -> lines[currentIdx].text.ifBlank { "♪" }
        else -> "♫ ${now.title}"
    }
    val nextLine = if (found.result.synced) lines.getOrNull(currentIdx + 1)?.text?.takeIf { it.isNotBlank() } else null

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        var measured by remember { mutableStateOf(IntSize.Zero) }
        val maxX = (containerW - measured.width).coerceAtLeast(1f)
        val maxY = (containerH - measured.height).coerceAtLeast(1f)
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

        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .onSizeChanged { measured = it }
                .widthIn(min = 240.dp, max = (maxWidth * 0.80f).coerceAtLeast(240.dp))
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragCancel = {
                            dragging = false
                            LyricsOverlayPrefs.setPos(context, offsetX / currentMaxX, offsetY / currentMaxY)
                        },
                        onDragEnd = {
                            dragging = false
                            LyricsOverlayPrefs.setPos(context, offsetX / currentMaxX, offsetY / currentMaxY)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(0f, currentMaxX)
                            offsetY = (offsetY + dragAmount.y).coerceIn(0f, currentMaxY)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { LyricsOverlayPrefs.toggleLarge(context) })
                },
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0E131D).copy(alpha = 0.78f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            shadowElevation = 8.dp,
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    Modifier.weight(1f, fill = false),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = currentLine,
                        color = Color.White,
                        fontSize = if (large) 26.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!nextLine.isNullOrBlank()) {
                        Text(
                            text = nextLine,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = if (large) 16.sp else 13.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = { LyricsOverlayPrefs.setEnabled(context, false) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.common_close),
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
