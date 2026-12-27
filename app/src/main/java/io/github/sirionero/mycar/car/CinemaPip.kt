package io.github.sirionero.mycar.car

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.viewinterop.AndroidView
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.BuildConfig
import io.github.sirionero.mycar.R
import io.github.sirionero.mycar.cinema.Cinema
import io.github.sirionero.mycar.cinema.CinemaSite
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class PipSize(val id: String, val widthDp: Int) {
    SMALL("small", 220),
    MEDIUM("medium", 300),
    LARGE("large", 400);

    fun toggleZoom(): PipSize = when (this) {
        SMALL -> LARGE
        MEDIUM -> LARGE
        LARGE -> SMALL
    }

    companion object {
        fun fromId(id: String): PipSize = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

internal sealed interface PipSession {
    val title: String

    class Web(
        val site: CinemaSite,
        var webView: WebView?,
        val shared: Boolean,
        var customView: View? = null,
        var customCallback: WebChromeClient.CustomViewCallback? = null,
        var currentUrl: String? = null,
        var displayId: Int? = runCatching { webView?.context?.display?.displayId }.getOrNull(),
    ) : PipSession {
        override val title: String get() = site.name
    }

    class Media(
        val media: CinemaMedia,
        val playback: Playback,
    ) : PipSession {
        override val title: String get() = media.title
    }
}

/**
 * Holds a live Cinema web or media session while floating in Picture-in-Picture over Maps,
 * Shizuku apps, or any other screen. Transfers ownership cleanly back to `CinemaScreen` on expand
 * without tearing down the `WebView` or `MediaPlayer`, and transparently recreates the `WebView`
 * when the underlying `VirtualDisplay` changes (e.g. exiting and re-entering Car Preview).
 */
internal object CinemaPip {

    private const val KEY_SIZE = "cinema_pip_size"
    private const val KEY_POS = "cinema_pip_pos"

    private val _session = MutableStateFlow<PipSession?>(null)
    val session: StateFlow<PipSession?> = _session.asStateFlow()

    private val _size = MutableStateFlow(PipSize.MEDIUM)
    val size: StateFlow<PipSize> = _size.asStateFlow()

    private val _pos = MutableStateFlow(0.96f to 0.90f)
    val pos: StateFlow<Pair<Float, Float>> = _pos.asStateFlow()

    @Volatile private var prefsLoaded = false
    @Volatile private var heldMusic: CinemaMusic.Playing? = null
    @Volatile private var pendingAdopt: PipSession? = null

    fun init(context: Context) {
        if (prefsLoaded) return
        prefsLoaded = true
        val app = context.applicationContext
        _size.value = PipSize.fromId(AppSettings.getString(app, KEY_SIZE, PipSize.MEDIUM.id))
        val rawPos = AppSettings.getString(app, KEY_POS, "0.96,0.90").split(',')
        if (rawPos.size == 2) {
            val x = rawPos[0].toFloatOrNull()?.coerceIn(0f, 1f)
            val y = rawPos[1].toFloatOrNull()?.coerceIn(0f, 1f)
            if (x != null && y != null) _pos.value = x to y
        }
    }

    fun setPos(context: Context, x: Float, y: Float) {
        val clamped = x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f)
        _pos.value = clamped
        AppSettings.putString(context.applicationContext, KEY_POS, "${clamped.first},${clamped.second}")
    }

    fun toggleZoom(context: Context) {
        val next = _size.value.toggleZoom()
        _size.value = next
        AppSettings.putString(context.applicationContext, KEY_SIZE, next.id)
    }

    fun setHeldMusic(playing: CinemaMusic.Playing?) {
        if (playing != null) heldMusic = playing
    }

    fun consumeHeldMusic(): CinemaMusic.Playing? = heldMusic.also { heldMusic = null }

    fun ownsWebView(view: WebView): Boolean {
        val s = _session.value as? PipSession.Web
        val p = pendingAdopt as? PipSession.Web
        return s?.webView === view || p?.webView === view
    }

    fun ownsPlayback(playback: Playback): Boolean {
        val s = _session.value as? PipSession.Media
        val p = pendingAdopt as? PipSession.Media
        return s?.playback === playback || p?.playback === playback
    }

    private fun applyPipViewport(webView: WebView) {
        webView.settings.useWideViewPort = false
        webView.settings.loadWithOverviewMode = false
        webView.setInitialScale(0)
        runCatching { webView.evaluateJavascript(ENTER_PIP_VIDEO_JS, null) }
    }

    private fun destroyWebView(wv: WebView) {
        (wv.parent as? ViewGroup)?.removeView(wv)
        WebSelect.cancel(wv)
        removeCinemaWebBindings(wv)
        runCatching { wv.destroy() }
    }

    fun enterWeb(
        context: Context,
        site: CinemaSite,
        webView: WebView,
        shared: Boolean,
        customView: View? = null,
        customCallback: WebChromeClient.CustomViewCallback? = null,
        currentUrl: String? = null,
        music: CinemaMusic.Playing? = null,
    ) {
        init(context)
        val existingMusic = heldMusic
        close(resumeMusic = false)
        heldMusic = music ?: existingMusic
        if (customView == null) {
            applyPipViewport(webView)
        }
        val webSession = PipSession.Web(
            site = site,
            webView = webView,
            shared = shared,
            customView = customView,
            customCallback = customCallback,
            currentUrl = currentUrl,
            displayId = runCatching { webView.context.display?.displayId }.getOrNull(),
        )
        val pause = CinemaNow.pausePage(webView)
        CinemaNow.pause = pause
        _session.value = webSession
    }

    fun enterMedia(
        context: Context,
        media: CinemaMedia,
        playback: Playback,
        music: CinemaMusic.Playing? = null,
    ) {
        init(context)
        val existingMusic = heldMusic
        close(resumeMusic = false)
        heldMusic = music ?: existingMusic
        _session.value = PipSession.Media(media, playback)
    }

    /**
     * Releases a PiP WebView tied to a dying VirtualDisplay (e.g. exiting Car Preview) while
     * keeping the PiP session alive so the next display recreates it cleanly at the right density.
     */
    fun onDisplayDisposed() {
        val s = _session.value as? PipSession.Web ?: return
        val latest = runCatching { s.webView?.url }.getOrNull()?.takeIf { it.startsWith("http") }
            ?: s.currentUrl
            ?: s.site.url
        s.currentUrl = latest
        runCatching { s.customCallback?.onCustomViewHidden() }
        s.customView = null
        s.customCallback = null
        s.webView?.let(::destroyWebView)
        s.webView = null
        s.displayId = null
        CinemaNow.pause = null
    }

    /** Returns a WebView bound to [carContext]'s display, rebuilding if the display changed. */
    fun ensureWebViewForDisplay(session: PipSession.Web, carContext: Context, ring: String): WebView {
        val targetDisplayId = runCatching { carContext.display?.displayId }.getOrNull()
        val existing = session.webView
        if (existing != null && (targetDisplayId == null || session.displayId == targetDisplayId)) {
            return existing
        }
        if (existing != null) {
            runCatching { session.customCallback?.onCustomViewHidden() }
            destroyWebView(existing)
        }
        val fresh = createCinemaWebView(carContext, session.site, session.shared, ring)
        val bindings = getOrPutCinemaWebBindings(fresh, ring, session.shared && !BuildConfig.DEBUG)
        bindings.onLoading = { url -> if (url != null && url.startsWith("http")) session.currentUrl = url }
        bindings.onVisited = { url -> session.currentUrl = url }
        bindings.onPageFinishedExtra = { wv -> applyPipViewport(wv) }
        fresh.settings.useWideViewPort = false
        fresh.settings.loadWithOverviewMode = false
        fresh.setInitialScale(0)
        session.webView = fresh
        session.customView = null
        session.customCallback = null
        session.displayId = targetDisplayId
        CinemaNow.pause = CinemaNow.pausePage(fresh)
        fresh.loadUrl(session.currentUrl ?: session.site.url)
        return fresh
    }

    /** Moves the live session back to `CinemaScreen` without destroying its underlying player. */
    fun takeForFullScreen(): PipSession? {
        val current = _session.value ?: return null
        _session.value = null
        if (current is PipSession.Web) {
            current.webView?.let { wv ->
                wv.isFocusable = true
                wv.isFocusableInTouchMode = true
                wv.settings.useWideViewPort = true
                wv.settings.loadWithOverviewMode = true
                wv.setInitialScale(0)
                getOrPutCinemaWebBindings(wv, "#FFFFFF", false).onPageFinishedExtra = null
                if (current.customView == null) {
                    runCatching { wv.evaluateJavascript(EXIT_PIP_VIDEO_JS, null) }
                }
            }
        }
        pendingAdopt = current
        return current
    }

    fun clearPendingAdopt(session: PipSession) {
        if (pendingAdopt === session) pendingAdopt = null
    }

    fun togglePlayPause() {
        when (val s = _session.value) {
            is PipSession.Media -> s.playback.toggle()
            is PipSession.Web -> s.webView?.let { wv -> runCatching { wv.evaluateJavascript(TOGGLE_VIDEO_JS, null) } }
            null -> Unit
        }
    }

    fun close(resumeMusic: Boolean = true) {
        val s = _session.value
        _session.value = null
        when (s) {
            is PipSession.Media -> runCatching { s.playback.release() }
            is PipSession.Web -> {
                runCatching { s.customCallback?.onCustomViewHidden() }
                s.webView?.let(::destroyWebView)
                s.webView = null
                s.displayId = null
                CinemaNow.pause = null
            }
            null -> Unit
        }
        if (resumeMusic) {
            val music = consumeHeldMusic()
            if (music != null) CinemaMusic.closed(music)
        }
    }

    private const val ENTER_PIP_VIDEO_JS = """
        (function() {
            var vp = document.querySelector('meta[name="viewport"]');
            if (vp) {
                if (!vp.hasAttribute('data-mycar-orig-vp')) {
                    vp.setAttribute('data-mycar-orig-vp', vp.getAttribute('content') || '');
                }
                vp.setAttribute('content', 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no');
            } else if (document.head) {
                var added = document.createElement('meta');
                added.name = 'viewport';
                added.setAttribute('data-mycar-added-vp', '1');
                added.content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no';
                document.head.appendChild(added);
            }
            window.scrollTo(0, 0);

            function applyVideoPin() {
                var videos = document.querySelectorAll('video');
                if (!videos.length) return false;
                var best = videos[0];
                for (var i = 1; i < videos.length; i++) {
                    var score = (videos[i].videoWidth * videos[i].videoHeight) || (videos[i].clientWidth * videos[i].clientHeight);
                    var bestScore = (best.videoWidth * best.videoHeight) || (best.clientWidth * best.clientHeight);
                    if (score > bestScore) best = videos[i];
                }
                var old = document.getElementById('__mycar_pip_css');
                if (old) old.remove();
                var keep = document.querySelectorAll('[data-mycar-pip-keep]');
                for (var j = 0; j < keep.length; j++) keep[j].removeAttribute('data-mycar-pip-keep');
                var el = best;
                while (el && el !== document.body && el !== document.documentElement) {
                    el.setAttribute('data-mycar-pip-keep', '1');
                    el = el.parentElement;
                }
                var st = document.createElement('style');
                st.id = '__mycar_pip_css';
                st.textContent = 'html, body { margin: 0 !important; padding: 0 !important; width: 100% !important; height: 100% !important; overflow: hidden !important; background: #000 !important; transform: none !important; contain: none !important; } ' +
                    'body *:not([data-mycar-pip-keep]) { visibility: hidden !important; } ' +
                    '[data-mycar-pip-keep] { visibility: visible !important; position: fixed !important; inset: 0 !important; top: 0 !important; left: 0 !important; width: 100% !important; height: 100% !important; max-width: none !important; max-height: none !important; margin: 0 !important; padding: 0 !important; transform: none !important; filter: none !important; backdrop-filter: none !important; perspective: none !important; contain: none !important; will-change: auto !important; overflow: hidden !important; background: #000 !important; } ' +
                    'video[data-mycar-pip-keep] { z-index: 2147483647 !important; object-fit: contain !important; }';
                (document.head || document.documentElement).appendChild(st);
                if (best.paused && best.readyState >= 1) {
                    try { best.play().catch(function(){}); } catch (e) {}
                }
                return best.readyState >= 1;
            }

            if (window.__mycarPipObserver) {
                try { window.__mycarPipObserver.disconnect(); } catch (e) {}
                window.__mycarPipObserver = null;
            }
            var ready = applyVideoPin();
            if (!ready && typeof MutationObserver !== 'undefined') {
                var obs = new MutationObserver(function() {
                    if (applyVideoPin()) {
                        try { obs.disconnect(); } catch (e) {}
                        if (window.__mycarPipObserver === obs) window.__mycarPipObserver = null;
                    }
                });
                window.__mycarPipObserver = obs;
                obs.observe(document.documentElement, { childList: true, subtree: true });
                setTimeout(function() {
                    if (window.__mycarPipObserver === obs) {
                        try { obs.disconnect(); } catch (e) {}
                        window.__mycarPipObserver = null;
                    }
                }, 15000);
            }
        })();
    """

    private const val EXIT_PIP_VIDEO_JS = """
        (function() {
            if (window.__mycarPipObserver) {
                try { window.__mycarPipObserver.disconnect(); } catch (e) {}
                window.__mycarPipObserver = null;
            }
            var addedVp = document.querySelector('meta[data-mycar-added-vp]');
            if (addedVp) addedVp.remove();
            var origVp = document.querySelector('meta[data-mycar-orig-vp]');
            if (origVp) {
                origVp.setAttribute('content', origVp.getAttribute('data-mycar-orig-vp') || '');
                origVp.removeAttribute('data-mycar-orig-vp');
            }
            var old = document.getElementById('__mycar_pip_css');
            if (old) old.remove();
            var keep = document.querySelectorAll('[data-mycar-pip-keep]');
            for (var j = 0; j < keep.length; j++) keep[j].removeAttribute('data-mycar-pip-keep');
            if (window.__mycarResetField) window.__mycarResetField(false);
            window.dispatchEvent(new Event('resize'));
        })();
    """

    private const val TOGGLE_VIDEO_JS = """
        (function() {
            var v = document.querySelector('video');
            if (!v) return;
            if (v.paused) v.play(); else v.pause();
        })();
    """
}

/**
 * Draggable floating Picture-in-Picture window for Cinema (YouTube, IPTV, direct camera streams)
 * hovering above Google Maps / Shizuku / any car screen. Double-tap zooms between small and large;
 * single tap shows Play/Pause, Expand, and Close controls.
 */
@Composable
internal fun CinemaPipOverlay(
    visible: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val carContext = LocalContext.current
    val context = carContext.applicationContext
    val ring = String.format("#%06X", MaterialTheme.colorScheme.primary.toArgb() and 0xFFFFFF)
    LaunchedEffect(context) { CinemaPip.init(context) }
    val session by CinemaPip.session.collectAsState()
    val pipSize by CinemaPip.size.collectAsState()
    val savedPos by CinemaPip.pos.collectAsState()
    val parkedOnly by Cinema.parkedOnly.collectAsState()
    val allowed = !parkedOnly || rememberVideoAllowed()
    val current = session ?: return
    if (!visible) return

    val hostView = LocalView.current
    var showControls by remember { mutableStateOf(false) }
    var controlsTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(showControls, controlsTick) {
        if (showControls) {
            delay(3_500L)
            showControls = false
        }
    }

    if (current is PipSession.Media) {
        LaunchedEffect(current.playback) {
            while (true) {
                current.playback.tick()
                delay(250L)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val winW = min(pipSize.widthDp.dp, maxWidth * 0.62f)
        val winH = winW * 9f / 16f
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        var measuredSize by remember { mutableStateOf(IntSize.Zero) }
        val maxX = (containerW - measuredSize.width).coerceAtLeast(1f)
        val maxY = (containerH - measuredSize.height).coerceAtLeast(1f)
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
                .onSizeChanged { measuredSize = it }
                .width(winW)
                .height(winH),
            shape = RoundedCornerShape(16.dp),
            color = Color.Black,
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.30f)),
            shadowElevation = 10.dp,
        ) {
            Box(Modifier.fillMaxSize()) {
                when (current) {
                    is PipSession.Media -> {
                        key(current.playback) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    TextureView(ctx).apply {
                                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) =
                                                current.playback.attach(st)
                                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                                current.playback.detach()
                                                return true
                                            }
                                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                        }
                                    }
                                },
                            )
                        }
                        if (current.playback.buffering && current.playback.problem == null) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.align(Alignment.Center).size(28.dp),
                            )
                        }
                    }

                    is PipSession.Web -> {
                        val activeWeb = remember(current, carContext) {
                            CinemaPip.ensureWebViewForDisplay(current, carContext, ring)
                        }
                        val shownView: View = current.customView ?: activeWeb
                        DisposableEffect(shownView) {
                            onDispose { runCatching { hostView.dropInteropFocus() } }
                        }
                        key(shownView) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    FrameLayout(ctx).apply {
                                        shownView.isFocusable = false
                                        shownView.isFocusableInTouchMode = false
                                        shownView.clearFocus()
                                        (shownView.parent as? ViewGroup)?.removeView(shownView)
                                        addView(
                                            shownView,
                                            FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                            ),
                                        )
                                    }
                                },
                                onRelease = { it.removeAllViews() },
                            )
                        }
                    }
                }

                if (!allowed) {
                    Box(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                stringResource(R.string.cinema_pip_parked),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Transparent overlay intercepts drags & double-taps so WebView doesn't swallow gestures.
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { dragging = true },
                                onDragCancel = {
                                    dragging = false
                                    CinemaPip.setPos(context, offsetX / currentMaxX, offsetY / currentMaxY)
                                },
                                onDragEnd = {
                                    dragging = false
                                    CinemaPip.setPos(context, offsetX / currentMaxX, offsetY / currentMaxY)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    offsetX = (offsetX + dragAmount.x).coerceIn(0f, currentMaxX)
                                    offsetY = (offsetY + dragAmount.y).coerceIn(0f, currentMaxY)
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    showControls = !showControls
                                    controlsTick++
                                },
                                onDoubleTap = {
                                    CinemaPip.toggleZoom(context)
                                    controlsTick++
                                },
                            )
                        },
                )

                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                current.title,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 4.dp),
                            )
                            IconButton(
                                onClick = {
                                    hostView.dropInteropFocus()
                                    onExpand()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Text("⤢", color = Color.White, style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(
                                onClick = {
                                    hostView.dropInteropFocus()
                                    CinemaPip.close()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.common_close),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                CinemaPip.togglePlayPause()
                                controlsTick++
                            },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                        ) {
                            val isPlaying = (current as? PipSession.Media)?.playback?.playing
                            Icon(
                                painter = painterResource(
                                    if (isPlaying == true) R.drawable.sym_pause else R.drawable.sym_play_arrow,
                                ),
                                contentDescription = stringResource(R.string.cinema_pip_toggle),
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
