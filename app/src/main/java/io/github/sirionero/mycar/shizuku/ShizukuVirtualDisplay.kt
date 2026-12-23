package io.github.sirionero.mycar.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.graphics.SurfaceTexture
import android.os.IBinder
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import io.github.sirionero.mycar.BuildConfig
import io.github.sirionero.mycar.MyCarLog
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Client-side manager for a privileged Shizuku [ShizukuDisplayService] `VirtualDisplay`.
 *
 * Keeps the virtual display alive when the user switches away to another car tab (e.g. Music or
 * Dashboard) by only detaching the `TextureView`'s [Surface] in [detachSurface], and releases it
 * when the user taps Close or when the car session / preview ends ([close]).
 */
internal object ShizukuVirtualDisplay {

    private const val BIND_TIMEOUT_MS = 15_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bindMutex = Mutex()
    private val inputExecutor = Executors.newSingleThreadExecutor()

    private val _activePackage = MutableStateFlow<String?>(null)
    val activePackage: StateFlow<String?> = _activePackage.asStateFlow()

    private val _showingGrid = MutableStateFlow(false)
    val showingGrid: StateFlow<Boolean> = _showingGrid.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _touchDenied = MutableStateFlow(false)
    val touchDenied: StateFlow<Boolean> = _touchDenied.asStateFlow()

    @Volatile
    private var service: IShizukuDisplayService? = null

    @Volatile
    private var displayId: Int = -1

    @Volatile
    private var launchedPackage: String? = null

    @Volatile
    private var attachedSurface: Surface? = null

    @Volatile
    private var boundArgs: Shizuku.UserServiceArgs? = null

    @Volatile
    private var boundConn: ServiceConnection? = null

    @Volatile
    private var lastTouchDownX = 0f

    @Volatile
    private var lastTouchDownY = 0f

    @Volatile
    private var lastTouchDownMs = 0L

    init {
        runCatching {
            Shizuku.addBinderDeadListener {
                MyCarLog.w("shizuku: binder died - resetting virtual display state")
                service = null
                displayId = -1
                launchedPackage = null
                boundConn = null
                _loading.value = false
            }
        }
    }

    private suspend fun ensureService(context: Context): IShizukuDisplayService? = bindMutex.withLock {
        val existing = service
        if (existing != null && runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
            return existing
        }
        service = null
        displayId = -1
        launchedPackage = null
        if (!ShizukuHelper.isReady()) return null

        val appPkg = context.applicationContext.packageName
        val args = Shizuku.UserServiceArgs(
            ComponentName(appPkg, ShizukuDisplayService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("mycar_display")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val deferred = CompletableDeferred<IShizukuDisplayService?>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) {
                    val stub = IShizukuDisplayService.Stub.asInterface(binder)
                    service = stub
                    if (!deferred.isCompleted) deferred.complete(stub)
                } else if (!deferred.isCompleted) {
                    deferred.complete(null)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                MyCarLog.w("shizuku: display user service disconnected")
                service = null
                displayId = -1
                launchedPackage = null
            }
        }

        boundArgs = args
        boundConn = conn
        val bindStarted = withContext(Dispatchers.Main) {
            runCatching {
                Shizuku.bindUserService(args, conn)
                true
            }.onFailure {
                MyCarLog.e("shizuku: bindUserService failed", it)
            }.getOrDefault(false)
        }
        if (!bindStarted) return null

        val connected = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
        if (connected == null) {
            MyCarLog.w("shizuku: display user service timed out after ${BIND_TIMEOUT_MS}ms")
            withContext(Dispatchers.Main) {
                runCatching { Shizuku.unbindUserService(args, conn, true) }
            }
            boundConn = null
        }
        return connected
    }

    /**
     * Switches the stage to show [packageName] on the Shizuku virtual display. If the display is
     * already attached with a live surface, launches immediately; otherwise [attachSurface] will
     * create the display and launch once the `TextureView` reports its surface.
     */
    fun open(context: Context, packageName: String, onFallbackMirror: () -> Unit) {
        val appContext = context.applicationContext
        _activePackage.value = packageName
        _showingGrid.value = false
        _touchDenied.value = false
        _loading.value = true

        val currentDisplay = displayId
        if (currentDisplay > 0 && attachedSurface != null) {
            scope.launch {
                val svc = ensureService(appContext)
                if (svc == null) {
                    fallbackToMirror(onFallbackMirror)
                    return@launch
                }
                val ok = runCatching { svc.launchPackage(packageName, currentDisplay) }.getOrDefault(false)
                if (ok) {
                    launchedPackage = packageName
                    _loading.value = false
                } else {
                    MyCarLog.w("shizuku: launchPackage($packageName, $currentDisplay) failed: ${runCatching { svc.lastError() }.getOrNull()}")
                    fallbackToMirror(onFallbackMirror)
                }
            }
        }
    }

    /** Attaches the `TextureView`'s [SurfaceTexture], creating the virtual display if needed. */
    fun attachSurface(
        context: Context,
        texture: SurfaceTexture,
        width: Int,
        height: Int,
        dpi: Int,
        onFallbackMirror: () -> Unit,
    ) {
        if (width <= 0 || height <= 0) return
        val appContext = context.applicationContext
        val targetPkg = _activePackage.value ?: return
        val safeDpi = dpi.coerceAtLeast(120)

        releaseLocalSurface()
        val surface = Surface(texture)
        attachedSurface = surface
        _loading.value = true

        scope.launch {
            val svc = ensureService(appContext)
            if (svc == null) {
                MyCarLog.w("shizuku: user service unavailable - falling back to mirror")
                fallbackToMirror(onFallbackMirror)
                return@launch
            }

            if (attachedSurface !== surface) {
                runCatching { surface.release() }
                return@launch
            }

            var currentDisplay = displayId
            if (currentDisplay <= 0) {
                currentDisplay = runCatching {
                    svc.createDisplay(surface, width, height, safeDpi)
                }.getOrDefault(-1)
                if (currentDisplay <= 0) {
                    val err = runCatching { svc.lastError() }.getOrNull()
                    MyCarLog.e("shizuku: createDisplay(${width}x$height@$safeDpi) failed: $err")
                    fallbackToMirror(onFallbackMirror)
                    return@launch
                }
                displayId = currentDisplay
                launchedPackage = null
                MyCarLog.i("shizuku: virtual display ready id=$currentDisplay (${width}x$height@$safeDpi)")
            } else {
                runCatching {
                    svc.setDisplaySurface(currentDisplay, surface)
                    svc.resizeDisplay(currentDisplay, width, height, safeDpi)
                }.onFailure {
                    MyCarLog.w("shizuku: reattach surface failed: ${it.message}")
                }
            }

            if (launchedPackage != targetPkg) {
                val ok = runCatching { svc.launchPackage(targetPkg, currentDisplay) }.getOrDefault(false)
                if (!ok) {
                    val err = runCatching { svc.lastError() }.getOrNull()
                    MyCarLog.w("shizuku: launchPackage($targetPkg, $currentDisplay) failed: $err")
                    fallbackToMirror(onFallbackMirror)
                    return@launch
                }
                launchedPackage = targetPkg
            }
            _loading.value = false
        }
    }

    /** Resizes the active virtual display to match the `TextureView` dimensions. */
    fun resize(width: Int, height: Int, dpi: Int) {
        val currentDisplay = displayId
        if (currentDisplay <= 0 || width <= 0 || height <= 0) return
        val safeDpi = dpi.coerceAtLeast(120)
        scope.launch {
            runCatching { service?.resizeDisplay(currentDisplay, width, height, safeDpi) }
        }
    }

    /** Detaches only the local [Surface] so switching car tabs keeps the app running. */
    fun detachSurface() {
        val currentDisplay = displayId
        if (currentDisplay > 0) {
            val svc = service
            scope.launch {
                runCatching { svc?.setDisplaySurface(currentDisplay, null) }
            }
        }
        releaseLocalSurface()
    }

    /**
     * Rebuilds a fresh `MotionEvent` using TextureView-local coordinates (`getX(i)`, `getY(i)`).
     * Cloning directly with `MotionEvent.obtain(event)` would preserve window-shifted `rawX/rawY`
     * (including the left `CarDock` width) and land touches in the wrong place.
     */
    fun dispatchTouch(event: MotionEvent) {
        val currentDisplay = displayId
        val svc = service
        if (currentDisplay <= 0 || svc == null) return

        val count = event.pointerCount
        if (count <= 0) return
        val properties = Array(count) { i ->
            MotionEvent.PointerProperties().also { event.getPointerProperties(i, it) }
        }
        val coords = Array(count) { i ->
            MotionEvent.PointerCoords().also {
                event.getPointerCoords(i, it)
                it.x = event.getX(i)
                it.y = event.getY(i)
            }
        }
        val action = event.action
        val x0 = coords[0].x
        val y0 = coords[0].y
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            lastTouchDownX = x0
            lastTouchDownY = y0
            lastTouchDownMs = event.eventTime
        }
        val downX = lastTouchDownX
        val downY = lastTouchDownY
        val downMs = lastTouchDownMs
        val elapsed = (event.eventTime - downMs).coerceIn(60L, 600L)
        val isUp = event.actionMasked == MotionEvent.ACTION_UP

        val localEvent = MotionEvent.obtain(
            event.downTime,
            event.eventTime,
            action,
            count,
            properties,
            coords,
            event.metaState,
            event.buttonState,
            1f,
            1f,
            event.deviceId,
            event.edgeFlags,
            InputDevice.SOURCE_TOUCHSCREEN,
            0,
        )

        inputExecutor.execute {
            try {
                val ok = runCatching { svc.injectMotion(localEvent, currentDisplay) }.getOrDefault(false)
                if (!ok) {
                    val err = runCatching { svc.lastError() }.getOrNull()
                    if (err == ShizukuDisplayService.ERR_INJECT_EVENTS_DENIED) {
                        _touchDenied.value = true
                    } else if (isUp && !_touchDenied.value && ShizukuHelper.isReady()) {
                        val x1 = downX.roundToInt()
                        val y1 = downY.roundToInt()
                        val x2 = x0.roundToInt()
                        val y2 = y0.roundToInt()
                        val dist = hypot((x2 - x1).toDouble(), (y2 - y1).toDouble())
                        val cmd = if (dist < 18.0) {
                            "input -d $currentDisplay tap $x2 $y2"
                        } else {
                            "input -d $currentDisplay swipe $x1 $y1 $x2 $y2 $elapsed"
                        }
                        ShizukuHelper.runShell(cmd)
                    }
                }
            } finally {
                localEvent.recycle()
            }
        }
    }

    /** Sends Android BACK key to the app running on the virtual display. */
    fun sendBack() {
        val currentDisplay = displayId
        val svc = service
        if (currentDisplay <= 0 || svc == null) return
        inputExecutor.execute {
            val ok = runCatching { svc.injectKey(KeyEvent.KEYCODE_BACK, currentDisplay) }.getOrDefault(false)
            if (!ok) {
                val err = runCatching { svc.lastError() }.getOrNull()
                if (err == ShizukuDisplayService.ERR_INJECT_EVENTS_DENIED) {
                    _touchDenied.value = true
                }
            }
        }
    }

    /** Shows the app picker grid while keeping the current app live on the virtual display. */
    fun showAppPicker() {
        _showingGrid.value = true
    }

    /** Returns from the app picker grid back to the running app on the virtual display. */
    fun resumeActive() {
        if (_activePackage.value != null) _showingGrid.value = false
    }

    /** Releases the virtual display and resets all active state. */
    fun close() {
        val idToRelease = displayId
        val svc = service
        displayId = -1
        launchedPackage = null
        _activePackage.value = null
        _showingGrid.value = false
        _touchDenied.value = false
        _loading.value = false
        releaseLocalSurface()
        if (idToRelease > 0 && svc != null) {
            scope.launch {
                runCatching { svc.releaseDisplay(idToRelease) }
            }
        }
    }

    private fun releaseLocalSurface() {
        val old = attachedSurface
        attachedSurface = null
        if (old != null) runCatching { old.release() }
    }

    private suspend fun fallbackToMirror(onFallbackMirror: () -> Unit) {
        close()
        withContext(Dispatchers.Main) {
            onFallbackMirror()
        }
    }
}
