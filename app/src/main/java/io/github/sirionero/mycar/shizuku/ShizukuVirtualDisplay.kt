package io.github.sirionero.mycar.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.BuildConfig
import io.github.sirionero.mycar.MyCarLog
import java.util.concurrent.Executors
import kotlin.math.abs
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
 * Client-side manager for up to two concurrent Shizuku [ShizukuDisplayService] `VirtualDisplay`s
 * supporting both single-app projection and side-by-side Dual-App Split-Screen.
 *
 * Keeps virtual displays alive when switching to another car tab (only detaching each slot's
 * `Surface` in [detachSurface]) and releases them cleanly via [closeSlot] / [close].
 */
internal object ShizukuVirtualDisplay {

    enum class Slot { PRIMARY, SECONDARY }
    enum class PickerTarget { PRIMARY, SECONDARY }

    val SPLIT_RATIOS = listOf(0.5f, 0.6f, 0.7f, 0.4f)
    private const val DEFAULT_SPLIT_RATIO = 0.6f
    private const val KEY_SPLIT_RATIO = "shizuku_split_ratio"
    private const val BIND_TIMEOUT_MS = 15_000L

    /** Cycles through [SPLIT_RATIOS]: `0.5 -> 0.6 -> 0.7 -> 0.4 -> 0.5`. */
    fun nextSplitRatio(current: Float): Float {
        val idx = SPLIT_RATIOS.indices.minByOrNull { abs(SPLIT_RATIOS[it] - current) } ?: 0
        return SPLIT_RATIOS[(idx + 1) % SPLIT_RATIOS.size]
    }

    /** Formats a split ratio fraction as `"60:40"`. */
    fun formatSplitRatio(ratio: Float): String {
        val left = (ratio * 100f).roundToInt().coerceIn(10, 90)
        return "$left:${100 - left}"
    }

    private class SlotHolder {
        @Volatile var displayId: Int = -1
        @Volatile var launchedPackage: String? = null
        @Volatile var pendingUri: String? = null
        @Volatile var attachedTexture: SurfaceTexture? = null
        @Volatile var attachedSurface: Surface? = null
        @Volatile var downX: Float = 0f
        @Volatile var downY: Float = 0f
        @Volatile var downMs: Long = 0L
        val loading = MutableStateFlow(false)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bindMutex = Mutex()
    private val inputExecutor = Executors.newSingleThreadExecutor()

    private val primaryHolder = SlotHolder()
    private val secondaryHolder = SlotHolder()

    private val _primaryPackage = MutableStateFlow<String?>(null)
    val primaryPackage: StateFlow<String?> = _primaryPackage.asStateFlow()
    val activePackage: StateFlow<String?> get() = primaryPackage

    private val _secondaryPackage = MutableStateFlow<String?>(null)
    val secondaryPackage: StateFlow<String?> = _secondaryPackage.asStateFlow()

    private val _swapped = MutableStateFlow(false)
    val swapped: StateFlow<Boolean> = _swapped.asStateFlow()

    private val _splitRatio = MutableStateFlow(DEFAULT_SPLIT_RATIO)
    val splitRatio: StateFlow<Float> = _splitRatio.asStateFlow()

    private val _pickerTarget = MutableStateFlow<PickerTarget?>(null)
    val pickerTarget: StateFlow<PickerTarget?> = _pickerTarget.asStateFlow()

    private val _touchDenied = MutableStateFlow(false)
    val touchDenied: StateFlow<Boolean> = _touchDenied.asStateFlow()

    private var prefsLoaded = false

    @Volatile
    private var service: IShizukuDisplayService? = null

    @Volatile
    private var boundArgs: Shizuku.UserServiceArgs? = null

    @Volatile
    private var boundConn: ServiceConnection? = null

    init {
        runCatching {
            Shizuku.addBinderDeadListener {
                MyCarLog.w("shizuku: binder died - resetting virtual display state")
                service = null
                resetHolderIds(primaryHolder)
                resetHolderIds(secondaryHolder)
                boundConn = null
            }
        }
    }

    private fun holder(slot: Slot): SlotHolder =
        if (slot == Slot.PRIMARY) primaryHolder else secondaryHolder

    private fun packageFor(slot: Slot): String? =
        if (slot == Slot.PRIMARY) _primaryPackage.value else _secondaryPackage.value

    private fun setPackageFor(slot: Slot, pkg: String?) {
        if (slot == Slot.PRIMARY) _primaryPackage.value = pkg else _secondaryPackage.value = pkg
    }

    private fun resetHolderIds(h: SlotHolder) {
        h.displayId = -1
        h.launchedPackage = null
        h.pendingUri = null
        h.loading.value = false
    }

    fun loading(slot: Slot): StateFlow<Boolean> = holder(slot).loading.asStateFlow()

    fun loadPrefs(context: Context) {
        if (prefsLoaded) return
        prefsLoaded = true
        val saved = AppSettings.getString(
            context.applicationContext,
            KEY_SPLIT_RATIO,
            DEFAULT_SPLIT_RATIO.toString(),
        ).toFloatOrNull()
        if (saved != null && saved in 0.25f..0.75f) {
            _splitRatio.value = saved
        }
    }

    private suspend fun ensureService(context: Context): IShizukuDisplayService? = bindMutex.withLock {
        val existing = service
        if (existing != null && runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
            return existing
        }
        service = null
        resetHolderIds(primaryHolder)
        resetHolderIds(secondaryHolder)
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
                resetHolderIds(primaryHolder)
                resetHolderIds(secondaryHolder)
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

    /** Opens [packageName] in [slot]. Prevents launching the exact same package in both panes. */
    fun openInSlot(context: Context, slot: Slot, packageName: String, onFallbackMirror: () -> Unit) {
        loadPrefs(context)
        val other = if (slot == Slot.PRIMARY) Slot.SECONDARY else Slot.PRIMARY
        if (packageFor(other) == packageName) {
            if (_primaryPackage.value != null && _secondaryPackage.value != null) {
                swapPanes()
            }
            _pickerTarget.value = null
            return
        }

        val appContext = context.applicationContext
        val h = holder(slot)
        setPackageFor(slot, packageName)
        _pickerTarget.value = null
        _touchDenied.value = false
        h.loading.value = true

        val currentDisplay = h.displayId
        if (currentDisplay > 0 && h.attachedSurface != null) {
            scope.launch {
                val svc = ensureService(appContext)
                if (svc == null) {
                    if (slot == Slot.PRIMARY && _secondaryPackage.value == null) {
                        fallbackToMirror(onFallbackMirror)
                    } else {
                        h.loading.value = false
                    }
                    return@launch
                }
                val ok = runCatching { svc.launchPackage(packageName, currentDisplay) }.getOrDefault(false)
                if (ok) {
                    h.launchedPackage = packageName
                    h.loading.value = false
                } else {
                    MyCarLog.w("shizuku: launchPackage($packageName, $currentDisplay) failed: ${runCatching { svc.lastError() }.getOrNull()}")
                    if (slot == Slot.PRIMARY && _secondaryPackage.value == null) {
                        fallbackToMirror(onFallbackMirror)
                    } else {
                        h.loading.value = false
                    }
                }
            }
        }
    }

    /** Opens [uri] with [packageName] inside [slot]'s virtual display (reusing the slot if active). */
    fun openUriInSlot(
        context: Context,
        slot: Slot,
        packageName: String,
        uri: String,
        onFallback: () -> Unit,
    ) {
        loadPrefs(context)
        val appContext = context.applicationContext
        val other = if (slot == Slot.PRIMARY) Slot.SECONDARY else Slot.PRIMARY
        if (packageFor(other) == packageName) {
            val oh = holder(other)
            val otherDisplay = oh.displayId
            if (otherDisplay > 0) {
                oh.loading.value = true
                scope.launch {
                    val svc = ensureService(appContext)
                    val ok = svc != null && runCatching { svc.launchUri(packageName, uri, otherDisplay) }.getOrDefault(false)
                    oh.loading.value = false
                    if (!ok) {
                        withContext(Dispatchers.Main) { onFallback() }
                    }
                }
                _pickerTarget.value = null
                return
            }
        }

        val h = holder(slot)
        h.pendingUri = uri
        setPackageFor(slot, packageName)
        _pickerTarget.value = null
        _touchDenied.value = false
        h.loading.value = true

        val currentDisplay = h.displayId
        if (currentDisplay > 0 && h.attachedSurface != null) {
            scope.launch {
                val svc = ensureService(appContext)
                if (svc == null) {
                    h.pendingUri = null
                    h.loading.value = false
                    withContext(Dispatchers.Main) { onFallback() }
                    return@launch
                }
                val uriToLaunch = h.pendingUri ?: uri
                h.pendingUri = null
                val ok = runCatching { svc.launchUri(packageName, uriToLaunch, currentDisplay) }.getOrDefault(false)
                if (ok) {
                    h.launchedPackage = packageName
                    h.loading.value = false
                } else {
                    MyCarLog.w("shizuku: launchUri($packageName, $currentDisplay) failed: ${runCatching { svc.lastError() }.getOrNull()}")
                    h.loading.value = false
                    withContext(Dispatchers.Main) { onFallback() }
                }
            }
        }
    }

    /** Attaches a `TextureView`'s [SurfaceTexture] to [slot], creating its display if needed. */
    fun attachSurface(
        context: Context,
        slot: Slot,
        texture: SurfaceTexture,
        width: Int,
        height: Int,
        dpi: Int,
        onFallbackMirror: () -> Unit,
    ) {
        if (width <= 0 || height <= 0) return
        val appContext = context.applicationContext
        val targetPkg = packageFor(slot) ?: return
        val safeDpi = dpi.coerceAtLeast(120)
        val h = holder(slot)

        releaseLocalSurface(h)
        val surface = Surface(texture)
        h.attachedTexture = texture
        h.attachedSurface = surface
        h.loading.value = true

        scope.launch {
            val svc = ensureService(appContext)
            if (svc == null) {
                MyCarLog.w("shizuku: user service unavailable for $slot")
                if (slot == Slot.PRIMARY && _secondaryPackage.value == null) {
                    fallbackToMirror(onFallbackMirror)
                } else {
                    h.loading.value = false
                }
                return@launch
            }

            if (h.attachedSurface !== surface) {
                runCatching { surface.release() }
                return@launch
            }

            var currentDisplay = h.displayId
            if (currentDisplay <= 0) {
                currentDisplay = runCatching {
                    svc.createDisplay(surface, width, height, safeDpi)
                }.getOrDefault(-1)
                if (currentDisplay <= 0) {
                    val err = runCatching { svc.lastError() }.getOrNull()
                    MyCarLog.e("shizuku: createDisplay($slot ${width}x$height@$safeDpi) failed: $err")
                    if (slot == Slot.PRIMARY && _secondaryPackage.value == null) {
                        fallbackToMirror(onFallbackMirror)
                    } else {
                        closeSlot(slot)
                    }
                    return@launch
                }
                h.displayId = currentDisplay
                h.launchedPackage = null
                MyCarLog.i("shizuku: virtual display ready slot=$slot id=$currentDisplay (${width}x$height@$safeDpi)")
            } else {
                runCatching {
                    svc.setDisplaySurface(currentDisplay, surface)
                    svc.resizeDisplay(currentDisplay, width, height, safeDpi)
                }.onFailure {
                    MyCarLog.w("shizuku: reattach surface failed for $slot: ${it.message}")
                }
            }

            val latestPkg = packageFor(slot) ?: targetPkg
            val uriToLaunch = h.pendingUri
            if (uriToLaunch != null) {
                h.pendingUri = null
                val ok = runCatching { svc.launchUri(latestPkg, uriToLaunch, currentDisplay) }.getOrDefault(false)
                if (!ok) {
                    val err = runCatching { svc.lastError() }.getOrNull()
                    MyCarLog.w("shizuku: launchUri($latestPkg, $currentDisplay) failed: $err")
                    if (slot == Slot.PRIMARY && _secondaryPackage.value == null) {
                        fallbackToMirror(onFallbackMirror)
                        return@launch
                    }
                } else {
                    h.launchedPackage = latestPkg
                }
            } else if (h.launchedPackage != latestPkg) {
                val ok = runCatching { svc.launchPackage(latestPkg, currentDisplay) }.getOrDefault(false)
                if (!ok) {
                    val err = runCatching { svc.lastError() }.getOrNull()
                    MyCarLog.w("shizuku: launchPackage($latestPkg, $currentDisplay) failed: $err")
                    if (slot == Slot.PRIMARY && _secondaryPackage.value == null) {
                        fallbackToMirror(onFallbackMirror)
                        return@launch
                    }
                } else {
                    h.launchedPackage = latestPkg
                }
            }
            h.loading.value = false
        }
    }

    /** Resizes [slot]'s active virtual display to match its `TextureView` bounds. */
    fun resize(slot: Slot, width: Int, height: Int, dpi: Int) {
        val currentDisplay = holder(slot).displayId
        if (currentDisplay <= 0 || width <= 0 || height <= 0) return
        val safeDpi = dpi.coerceAtLeast(120)
        scope.launch {
            runCatching { service?.resizeDisplay(currentDisplay, width, height, safeDpi) }
        }
    }

    /**
     * Detaches [texture] only if it is still the active texture for [slot], preventing a departing
     * `TextureView` from clearing a newly attached or promoted surface.
     */
    fun detachSurface(slot: Slot, texture: SurfaceTexture) {
        val h = holder(slot)
        if (h.attachedTexture !== texture) return
        val currentDisplay = h.displayId
        if (currentDisplay > 0) {
            val svc = service
            scope.launch {
                runCatching { svc?.setDisplaySurface(currentDisplay, null) }
            }
        }
        releaseLocalSurface(h)
    }

    /** Rebuilds a `MotionEvent` using TextureView-local coordinates (`getX(i)`, `getY(i)`). */
    fun dispatchTouch(slot: Slot, event: MotionEvent) {
        val h = holder(slot)
        val currentDisplay = h.displayId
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
            h.downX = x0
            h.downY = y0
            h.downMs = event.eventTime
        }
        val downX = h.downX
        val downY = h.downY
        val downMs = h.downMs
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

    /** Sends Android BACK key to the app running on [slot]'s virtual display. */
    fun sendBack(slot: Slot) = sendKey(slot, KeyEvent.KEYCODE_BACK)

    /** Sends an Android [KeyEvent] keyCode to the app running on [slot]'s virtual display. */
    fun sendKey(slot: Slot, keyCode: Int) {
        val currentDisplay = holder(slot).displayId
        val svc = service
        if (currentDisplay <= 0 || svc == null) return
        inputExecutor.execute {
            val ok = runCatching { svc.injectKey(keyCode, currentDisplay) }.getOrDefault(false)
            if (!ok) {
                val err = runCatching { svc.lastError() }.getOrNull()
                if (err == ShizukuDisplayService.ERR_INJECT_EVENTS_DENIED) {
                    _touchDenied.value = true
                }
            }
        }
    }

    /**
     * Injects full Unicode text (including Vietnamese diacritics) into the focused field on [slot]'s
     * virtual display by setting the primary clipboard and sending `KEYCODE_PASTE`, optionally
     * followed by `KEYCODE_ENTER` when [submit] is true.
     */
    fun sendText(context: Context, slot: Slot, text: String, submit: Boolean = false) {
        val currentDisplay = holder(slot).displayId
        val svc = service
        if (currentDisplay <= 0 || svc == null) return
        val appContext = context.applicationContext
        val runPaste = {
            inputExecutor.execute {
                if (text.isNotEmpty()) {
                    val ok = runCatching { svc.injectKey(KeyEvent.KEYCODE_PASTE, currentDisplay) }.getOrDefault(false)
                    if (!ok) {
                        val err = runCatching { svc.lastError() }.getOrNull()
                        if (err == ShizukuDisplayService.ERR_INJECT_EVENTS_DENIED) {
                            _touchDenied.value = true
                            return@execute
                        }
                    }
                }
                if (submit) {
                    if (text.isNotEmpty()) runCatching { Thread.sleep(60L) }
                    runCatching { svc.injectKey(KeyEvent.KEYCODE_ENTER, currentDisplay) }
                }
            }
        }
        if (text.isEmpty()) {
            if (submit) runPaste()
            return
        }
        val setClip = {
            runCatching {
                val cm = appContext.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("myCar", text))
            }.onFailure {
                MyCarLog.w("shizuku: setPrimaryClip failed: ${it.message}")
            }
            runPaste()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            setClip()
        } else {
            mainHandler.post { setClip() }
        }
    }

    fun startSplitPicker() {
        _pickerTarget.value = PickerTarget.SECONDARY
    }

    fun openPickerFor(slot: Slot) {
        _pickerTarget.value = if (slot == Slot.PRIMARY) PickerTarget.PRIMARY else PickerTarget.SECONDARY
    }

    fun resumeStage() {
        if (_primaryPackage.value != null) _pickerTarget.value = null
    }

    fun swapPanes() {
        _swapped.value = !_swapped.value
    }

    fun cycleSplitRatio(context: Context) {
        val next = nextSplitRatio(_splitRatio.value)
        _splitRatio.value = next
        AppSettings.putString(context.applicationContext, KEY_SPLIT_RATIO, next.toString())
    }

    /**
     * Closes [slot]. When closing `PRIMARY` while `SECONDARY` is active, promotes `SECONDARY`'s
     * running `VirtualDisplay` directly into `PRIMARY` so the surviving app never restarts.
     */
    fun closeSlot(slot: Slot) {
        if (slot == Slot.SECONDARY) {
            releaseSlotDisplay(secondaryHolder)
            _secondaryPackage.value = null
            _swapped.value = false
            return
        }
        val survivingPkg = _secondaryPackage.value
        if (survivingPkg == null) {
            close()
            return
        }
        // Release old PRIMARY display and promote SECONDARY's live display into PRIMARY.
        releaseSlotDisplay(primaryHolder)
        primaryHolder.displayId = secondaryHolder.displayId
        primaryHolder.launchedPackage = secondaryHolder.launchedPackage
        primaryHolder.loading.value = false

        // Clear SECONDARY without releasing its VirtualDisplay (now owned by PRIMARY).
        secondaryHolder.displayId = -1
        secondaryHolder.launchedPackage = null
        secondaryHolder.attachedTexture = null
        secondaryHolder.attachedSurface = null
        secondaryHolder.loading.value = false

        _primaryPackage.value = survivingPkg
        _secondaryPackage.value = null
        _swapped.value = false
    }

    /** Releases both virtual displays and resets all active state. */
    fun close() {
        releaseSlotDisplay(primaryHolder)
        releaseSlotDisplay(secondaryHolder)
        _primaryPackage.value = null
        _secondaryPackage.value = null
        _swapped.value = false
        _pickerTarget.value = null
        _touchDenied.value = false
    }

    private fun releaseSlotDisplay(h: SlotHolder) {
        val idToRelease = h.displayId
        val svc = service
        h.displayId = -1
        h.launchedPackage = null
        h.loading.value = false
        releaseLocalSurface(h)
        if (idToRelease > 0 && svc != null) {
            scope.launch {
                runCatching { svc.releaseDisplay(idToRelease) }
            }
        }
    }

    private fun releaseLocalSurface(h: SlotHolder) {
        val old = h.attachedSurface
        h.attachedSurface = null
        h.attachedTexture = null
        if (old != null) runCatching { old.release() }
    }

    private suspend fun fallbackToMirror(onFallbackMirror: () -> Unit) {
        close()
        withContext(Dispatchers.Main) {
            onFallbackMirror()
        }
    }
}
