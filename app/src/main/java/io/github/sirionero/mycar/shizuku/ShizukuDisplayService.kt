package io.github.sirionero.mycar.shizuku

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import androidx.annotation.Keep
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Privileged Shizuku `UserService` running under `com.android.shell` (UID 2000) or root (UID 0).
 *
 * Creates non-private/trusted [VirtualDisplay] instances backed by the app's TextureView
 * [Surface], launches or moves third-party apps onto them, and injects touch/key events directly
 * targeting that `displayId` — without needing Android's `MediaProjection` consent dialog.
 */
@Keep
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "WrongConstant")
class ShizukuDisplayService() : IShizukuDisplayService.Stub() {

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val displays = ConcurrentHashMap<Int, VirtualDisplay>()

    @Volatile
    private var lastErr: String? = null

    @Volatile
    private var skipTrusted = false

    @Volatile
    private var cachedShellContext: ShellContext? = null

    init {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
            .onFailure { Log.w(TAG, "HiddenApiBypass failed: ${it.message}") }
    }

    private fun <T> onMainSync(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: T? = null
        var failure: Throwable? = null
        mainHandler.post {
            try {
                result = block()
            } catch (t: Throwable) {
                failure = t
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(MAIN_WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw IllegalStateException("Main thread timed out in ShizukuDisplayService")
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    /**
     * Context presenting package `"com.android.shell"` so `DisplayManagerService` accepts
     * `createVirtualDisplay` from Shizuku's UID 2000 (`validatePackageName`).
     */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName(): String = SHELL_PACKAGE
        override fun getOpPackageName(): String = SHELL_PACKAGE
        override fun getAttributionTag(): String? = null
        override fun getApplicationContext(): Context = this
        override fun createPackageContext(packageName: String?, flags: Int): Context = this

        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(Process.myUid())
                .setPackageName(SHELL_PACKAGE)
                .setAttributionTag(null)
                .build()

        private val displayManager: DisplayManager? by lazy {
            runCatching {
                DisplayManager::class.java
                    .getDeclaredConstructor(Context::class.java)
                    .apply { isAccessible = true }
                    .newInstance(this)
            }.onFailure {
                Log.w(TAG, "DisplayManager(ShellContext) failed: ${it.message}")
            }.getOrNull()
        }

        override fun getSystemService(name: String): Any? = when (name) {
            Context.DISPLAY_SERVICE -> displayManager ?: super.getSystemService(name)
            else -> super.getSystemService(name)
        }
    }

    private fun shellContext(): ShellContext {
        cachedShellContext?.let { return it }
        return onMainSync {
            cachedShellContext ?: run {
                val at = Class.forName("android.app.ActivityThread")
                val thread = at.getMethod("currentActivityThread").invoke(null)
                    ?: at.getMethod("systemMain").invoke(null)
                val base = at.getMethod("getSystemContext").invoke(thread) as Context
                ShellContext(base).also { cachedShellContext = it }
            }
        }
    }

    private val displaySeq = java.util.concurrent.atomic.AtomicInteger(1)

    override fun createDisplay(surface: Surface?, width: Int, height: Int, dpi: Int): Int {
        if (width <= 0 || height <= 0 || dpi <= 0) {
            lastErr = "Invalid display dimensions: ${width}x$height@$dpi"
            return -1
        }
        val errors = mutableListOf<String>()
        val created = runCatching {
            onMainSync {
                val dm = shellContext().getSystemService(DisplayManager::class.java)
                    ?: error("DisplayManager unavailable")
                var chosen: VirtualDisplay? = null
                val name = "$DISPLAY_NAME-${displaySeq.getAndIncrement()}"
                for (flags in ShizukuDisplayFlags.tiers(Build.VERSION.SDK_INT, skipTrusted)) {
                    if (skipTrusted && (flags and ShizukuDisplayFlags.TRUSTED) != 0) continue
                    val vd = try {
                        dm.createVirtualDisplay(name, width, height, dpi, surface, flags)
                    } catch (t: Throwable) {
                        val cause = ShizukuDisplayFlags.unwrapCause(t)
                        val msg = "${cause.javaClass.simpleName}: ${cause.message}"
                        Log.w(TAG, "createVirtualDisplay flags=0x${flags.toString(16)} failed: $msg")
                        errors += "0x${flags.toString(16)}: $msg"
                        if (ShizukuDisplayFlags.isTrustedDenied(flags, t)) {
                            skipTrusted = true
                        }
                        null
                    }
                    if (vd != null) {
                        val id = vd.display.displayId
                        displays[id] = vd
                        Log.i(TAG, "Created virtual display id=$id flags=0x${flags.toString(16)} ${width}x$height@$dpi")
                        chosen = vd
                        break
                    }
                }
                chosen
            }
        }.onFailure { t ->
            val cause = ShizukuDisplayFlags.unwrapCause(t)
            errors += "${cause.javaClass.simpleName}: ${cause.message}"
        }.getOrNull()

        return if (created != null) {
            lastErr = null
            created.display.displayId
        } else {
            lastErr = errors.joinToString("; ").ifBlank { "createVirtualDisplay returned null" }
            -1
        }
    }

    override fun setDisplaySurface(displayId: Int, surface: Surface?) {
        val vd = displays[displayId] ?: return
        runCatching {
            onMainSync { vd.surface = surface }
        }.onFailure {
            Log.w(TAG, "setDisplaySurface($displayId) failed: ${it.message}")
        }
    }

    override fun resizeDisplay(displayId: Int, width: Int, height: Int, dpi: Int) {
        if (width <= 0 || height <= 0 || dpi <= 0) return
        val vd = displays[displayId] ?: return
        runCatching {
            onMainSync { vd.resize(width, height, dpi) }
        }.onFailure {
            Log.w(TAG, "resizeDisplay($displayId) failed: ${it.message}")
        }
    }

    override fun releaseDisplay(displayId: Int) {
        val vd = displays.remove(displayId) ?: return
        runCatching {
            onMainSync { vd.release() }
        }.onFailure {
            Log.w(TAG, "releaseDisplay($displayId) failed: ${it.message}")
        }
    }

    override fun launchPackage(packageName: String?, displayId: Int): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty() || displayId <= 0) return false
        val safePkg = pkg.replace("'", "")
        val component = resolveLaunchComponent(safePkg)

        // Move any existing live task first so singleTask apps (Maps, Vietmap) keep state.
        moveExistingTaskToDisplay(safePkg, displayId)

        val launched = if (component != null) {
            val compStr = component.flattenToShortString().replace("'", "")
            val (c1, o1) = execShell(
                "cmd activity start-activity --user 0 --display $displayId " +
                    "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                    "-f 0x10200000 -n '$compStr'",
            )
            if (c1 == 0) {
                true
            } else {
                Log.w(TAG, "cmd activity start-activity failed ($c1): $o1")
                val (c2, o2) = execShell("am start --user 0 --display $displayId -n '$compStr'")
                if (c2 != 0) Log.w(TAG, "am start failed ($c2): $o2")
                c2 == 0
            }
        } else {
            val (c, o) = execShell("monkey -p '$safePkg' -c android.intent.category.LAUNCHER 1")
            if (c != 0) Log.w(TAG, "monkey launch failed ($c): $o")
            c == 0
        }

        // Some ROMs deliver singleTask intents to an existing task on display 0; move it if so.
        val movedAfter = moveExistingTaskToDisplay(safePkg, displayId)
        if (!launched && !movedAfter) {
            lastErr = "Failed to launch $safePkg on display $displayId"
        }
        return launched || movedAfter
    }

    override fun launchUri(packageName: String?, uri: String?, displayId: Int): Boolean {
        val rawUri = uri?.trim().orEmpty()
        if (rawUri.isEmpty() || displayId <= 0) return false
        val safePkg = packageName?.trim().orEmpty().replace("'", "")
        if (safePkg.isNotEmpty()) {
            moveExistingTaskToDisplay(safePkg, displayId)
        }
        val pkgArg = if (safePkg.isNotEmpty()) " -p '$safePkg'" else ""
        val quotedUri = shellQuote(rawUri)
        val (c1, o1) = execShell(
            "cmd activity start-activity --user 0 --display $displayId " +
                "-a android.intent.action.VIEW -d $quotedUri -f 0x10200000$pkgArg",
        )
        val launched = if (c1 == 0) {
            true
        } else {
            Log.w(TAG, "cmd activity start-activity URI failed ($c1): $o1")
            val (c2, o2) = execShell(
                "am start --user 0 --display $displayId " +
                    "-a android.intent.action.VIEW -d $quotedUri -f 0x10200000$pkgArg",
            )
            if (c2 != 0) Log.w(TAG, "am start URI failed ($c2): $o2")
            c2 == 0
        }
        val movedAfter = if (safePkg.isNotEmpty()) moveExistingTaskToDisplay(safePkg, displayId) else false
        if (!launched && !movedAfter) {
            lastErr = "Failed to launch URI on display $displayId"
        }
        return launched || movedAfter
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    private fun resolveLaunchComponent(packageName: String): ComponentName? {
        runCatching {
            val pm = shellContext().packageManager
            pm.getLaunchIntentForPackage(packageName)?.component?.let { return it }
            pm.getLeanbackLaunchIntentForPackage(packageName)?.component?.let { return it }
        }
        val (code, out) = execShell(
            "cmd package resolve-activity --brief -c android.intent.category.LAUNCHER '$packageName'",
        )
        if (code == 0) {
            val line = out.lineSequence().map(String::trim).lastOrNull { it.contains('/') }
            if (line != null) {
                ComponentName.unflattenFromString(line)?.let { return it }
            }
        }
        return null
    }

    private fun moveExistingTaskToDisplay(packageName: String, targetDisplayId: Int): Boolean = runCatching {
        val taskManager = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
            ?: return false
        val getTasks = taskManager.javaClass.methods
            .filter { it.name == "getTasks" }
            .maxByOrNull { it.parameterTypes.size }
            ?: return false

        var intIndex = 0
        val args: Array<Any?> = getTasks.parameterTypes.map<Class<*>, Any?> { type ->
            when (type) {
                Int::class.javaPrimitiveType -> if (intIndex++ == 0) MAX_TASKS else -1
                Boolean::class.javaPrimitiveType -> false
                else -> null
            }
        }.toTypedArray()

        @Suppress("UNCHECKED_CAST")
        val tasks = (getTasks.invoke(taskManager, *args) as? List<Any>).orEmpty()
        val taskInfoClass = Class.forName("android.app.TaskInfo")
        val taskIdField = taskInfoClass.getField("taskId")
        val displayIdField = taskInfoClass.getField("displayId")
        val topActivityField = runCatching { taskInfoClass.getField("topActivity") }.getOrNull()
        val baseActivityField = runCatching { taskInfoClass.getField("baseActivity") }.getOrNull()

        var moved = false
        for (task in tasks) {
            val topPkg = (topActivityField?.get(task) as? ComponentName)?.packageName
            val basePkg = (baseActivityField?.get(task) as? ComponentName)?.packageName
            if (topPkg == packageName || basePkg == packageName) {
                val taskId = taskIdField.getInt(task)
                val currentDisplay = displayIdField.getInt(task)
                if (currentDisplay == targetDisplayId) {
                    moved = true
                } else {
                    val ok = runCatching {
                        taskManager.javaClass
                            .getMethod("moveRootTaskToDisplay", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                            .invoke(taskManager, taskId, targetDisplayId)
                        true
                    }.getOrElse {
                        execShell("am display move-stack $taskId $targetDisplayId").first == 0
                    }
                    if (ok) {
                        Log.i(TAG, "Moved task $taskId ($packageName) from display $currentDisplay to $targetDisplayId")
                        moved = true
                    }
                }
                break
            }
        }
        moved
    }.onFailure {
        Log.w(TAG, "moveExistingTaskToDisplay($packageName, $targetDisplayId) failed: ${it.message}")
    }.getOrDefault(false)

    override fun injectMotion(event: MotionEvent?, displayId: Int): Boolean {
        if (event == null || displayId <= 0) return false
        return injectInputEvent(event, displayId)
    }

    override fun injectKey(keyCode: Int, displayId: Int): Boolean {
        if (displayId <= 0) return false
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(
            now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
        )
        val up = KeyEvent(
            now, now, KeyEvent.ACTION_UP, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
        )
        val ok = injectInputEvent(down, displayId) && injectInputEvent(up, displayId)
        if (ok) return true
        return execShell("input -d $displayId keyevent $keyCode").first == 0
    }

    private fun injectInputEvent(event: InputEvent, displayId: Int): Boolean {
        val setDisplayId = runCatching {
            InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
                .invoke(event, displayId)
        }
        if (setDisplayId.isFailure) {
            lastErr = "setDisplayId failed: ${setDisplayId.exceptionOrNull()?.message}"
            return false
        }

        val viaManager = runCatching {
            val im = shellContext().getSystemService(Context.INPUT_SERVICE)
                ?: error("InputManager unavailable")
            val method = im.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            method.invoke(im, event, INJECT_MODE_ASYNC) as? Boolean ?: false
        }
        if (viaManager.isSuccess && viaManager.getOrDefault(false)) return true

        viaManager.exceptionOrNull()?.let { err ->
            val cause = ShizukuDisplayFlags.unwrapCause(err)
            if (cause is SecurityException && cause.message.orEmpty().contains("INJECT_EVENTS")) {
                lastErr = ERR_INJECT_EVENTS_DENIED
                return false
            }
        }

        val viaBinder = runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "input") as? IBinder
                ?: error("input binder unavailable")
            val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
            val iim = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
                ?: error("IInputManager unavailable")
            val method = iim.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            method.invoke(iim, event, INJECT_MODE_ASYNC) as? Boolean ?: false
        }
        if (viaBinder.isSuccess) return viaBinder.getOrDefault(false)

        val cause = ShizukuDisplayFlags.unwrapCause(viaBinder.exceptionOrNull() ?: return false)
        lastErr = if (cause is SecurityException && cause.message.orEmpty().contains("INJECT_EVENTS")) {
            ERR_INJECT_EVENTS_DENIED
        } else {
            "${cause.javaClass.simpleName}: ${cause.message}"
        }
        return false
    }

    override fun lastError(): String? = lastErr

    override fun destroy() {
        runCatching {
            onMainSync {
                displays.values.forEach { vd -> runCatching { vd.release() } }
                displays.clear()
            }
        }
        mainHandler.post { exitProcess(0) }
    }

    private fun execShell(cmd: String): Pair<Int, String> = runCatching {
        val process = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val output = StringBuilder()
        val reader = Thread {
            process.inputStream.bufferedReader().use { r ->
                val buf = CharArray(1024)
                while (true) {
                    val n = r.read(buf)
                    if (n < 0) break
                    if (output.length < 16_000) output.append(buf, 0, minOf(n, 16_000 - output.length))
                }
            }
        }.apply { isDaemon = true; start() }
        val finished = process.waitFor(SHELL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()
        reader.join(1_000)
        (if (finished) process.exitValue() else 124) to output.toString().trim()
    }.getOrElse { e ->
        -1 to (e.message ?: "shell error")
    }

    companion object {
        private const val TAG = "MyCarShizukuDisplay"
        private const val SHELL_PACKAGE = "com.android.shell"
        private const val DISPLAY_NAME = "mycar-shizuku"
        private const val INJECT_MODE_ASYNC = 0
        private const val MAX_TASKS = 32
        private const val MAIN_WAIT_SECONDS = 5L
        private const val SHELL_TIMEOUT_SECONDS = 10L
        const val ERR_INJECT_EVENTS_DENIED = "INJECT_EVENTS_DENIED"
    }
}
