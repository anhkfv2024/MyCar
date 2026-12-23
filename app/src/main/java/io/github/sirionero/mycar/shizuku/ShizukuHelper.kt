package io.github.sirionero.mycar.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.view.MotionEvent
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/** An installed Android app listed through Shizuku (or PackageManager fallback). */
internal data class ShizukuAppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

/**
 * Optional Shizuku integration for myCar:
 * 1. Check whether Shizuku is installed, running, and authorized.
 * 2. Grant adb-level permissions (`PROJECT_MEDIA`, `WRITE_SECURE_SETTINGS`) in one tap.
 * 3. List, select (for the car Screen sharing grid), and launch Android apps via Shizuku.
 */
internal object ShizukuHelper {
    const val PACKAGE_NAME = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 1001
    private const val SHIZUKU_GITHUB_URL = "https://github.com/RikkaApps/Shizuku/releases"
    private const val KEY_SELECTED_APPS = "shizuku_selected_apps"

    private val selectedFlow = MutableStateFlow<Set<String>>(emptySet())
    private var loaded = false

    val selectedApps: StateFlow<Set<String>> = selectedFlow.asStateFlow()

    fun loadSelected(context: Context): Set<String> {
        if (!loaded) {
            val raw = AppSettings.getString(context.applicationContext, KEY_SELECTED_APPS, "")
            selectedFlow.value = raw.split(',').mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet()
            loaded = true
        }
        return selectedFlow.value
    }

    fun setSelected(context: Context, packageName: String, selected: Boolean) {
        val current = loadSelected(context).toMutableSet()
        if (selected) current.add(packageName) else current.remove(packageName)
        selectedFlow.value = current
        AppSettings.putString(context.applicationContext, KEY_SELECTED_APPS, current.joinToString(","))
    }

    fun clearSelected(context: Context) {
        selectedFlow.value = emptySet()
        loaded = true
        AppSettings.putString(context.applicationContext, KEY_SELECTED_APPS, "")
    }

    enum class Status {
        NOT_INSTALLED,
        NOT_RUNNING,
        NEEDS_PERMISSION,
        READY,
    }

    fun status(context: Context): Status {
        val installed = runCatching {
            context.packageManager.getApplicationInfo(PACKAGE_NAME, 0)
        }.isSuccess
        if (!installed) return Status.NOT_INSTALLED
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return Status.NOT_RUNNING
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) Status.READY else Status.NEEDS_PERMISSION
    }

    fun requestPermission() {
        runCatching {
            if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        }.onFailure {
            MyCarLog.w("shizuku: requestPermission failed: ${it.message}")
        }
    }

    fun openShizukuApp(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_GITHUB_URL))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Executes a shell command through Shizuku (`uid=2000` shell or `uid=0` root). */
    fun runShell(command: String): Pair<Int, String> = runCatching {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        method.isAccessible = true
        val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()
        val code = process.waitFor()
        code to (output + error).trim()
    }.getOrElse { e ->
        MyCarLog.w("shizuku: shell failed for '$command': ${e.message}")
        -1 to (e.message ?: "error")
    }

    /** Grants `PROJECT_MEDIA` and `WRITE_SECURE_SETTINGS` to myCar in one tap via Shizuku. */
    fun grantCarAudioPermissions(context: Context): Pair<Boolean, String> {
        val pkg = context.packageName
        val (c1, o1) = runShell("appops set $pkg PROJECT_MEDIA allow")
        val (c2, o2) = runShell("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
        val ok = c1 == 0 && c2 == 0
        val detail = listOfNotNull(
            o1.takeIf { it.isNotBlank() },
            o2.takeIf { it.isNotBlank() },
        ).joinToString("\n")
        MyCarLog.i("shizuku: grant permissions ok=$ok (c1=$c1, c2=$c2)")
        return ok to detail
    }

    /**
     * Lists Android apps. When Shizuku is ready, uses `cmd package list packages` through Shizuku
     * so even packages hidden from normal `<queries>` appear.
     */
    fun listApps(context: Context, includeSystem: Boolean): List<ShizukuAppEntry> {
        val pm = context.packageManager
        val systemSet = runCatching {
            val (code, out) = runShell("cmd package list packages -s")
            if (code == 0) {
                out.lineSequence()
                    .mapNotNull { it.removePrefix("package:").trim().takeIf(String::isNotEmpty) }
                    .toSet()
            } else {
                emptySet()
            }
        }.getOrDefault(emptySet())

        val packages = if (status(context) == Status.READY) {
            val flag = if (includeSystem) "" else "-3"
            val (code, out) = runShell("cmd package list packages $flag".trim())
            if (code == 0 && out.isNotBlank()) {
                out.lineSequence()
                    .mapNotNull { it.removePrefix("package:").trim().takeIf(String::isNotEmpty) }
                    .distinct()
                    .toList()
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        val fallback = if (packages.isEmpty()) {
            pm.getInstalledApplications(0)
                .filter { info ->
                    val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    includeSystem || !isSys
                }
                .map { it.packageName }
                .distinct()
        } else {
            packages
        }

        return fallback.map { pkg ->
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            val label = appInfo?.let {
                runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
            }?.takeIf { it.isNotBlank() } ?: pkg
            val isSys = if (systemSet.isNotEmpty()) {
                pkg in systemSet
            } else {
                appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            }
            ShizukuAppEntry(packageName = pkg, label = label, isSystem = isSys)
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    /** Launches [packageName], preferring Shizuku shell and falling back to PackageManager. */
    fun launchApp(context: Context, packageName: String): Boolean {
        if (status(context) == Status.READY) {
            val (code, _) = runShell("monkey -p $packageName -c android.intent.category.LAUNCHER 1")
            if (code == 0) return true
        }
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    // ---- Shizuku touch & rotation fallback (replaces Accessibility when Shizuku is READY) ----

    private val shellExecutor = Executors.newSingleThreadExecutor()

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownMs = 0L
    private var touchActive = false

    @Volatile
    private var rotationLocked = false
    private var prevAccelRotation = "1"
    private var prevUserRotation = "0"

    @Volatile
    private var autoCheckedPerms = false

    /**
     * Automatically grants `PROJECT_MEDIA` and `WRITE_SECURE_SETTINGS` once per session when
     * Shizuku is authorized, so `CarAudio` (and any mirror fallback) never shows a consent dialog.
     */
    suspend fun ensurePermissionsIfReady(context: Context) {
        if (autoCheckedPerms) return
        if (!isReady()) return
        autoCheckedPerms = true
        if (!io.github.sirionero.mycar.audio.LockedAudioAsk.answeredWithoutWindow(context)) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                grantCarAudioPermissions(context.applicationContext)
            }
        }
    }

    /** Lightweight check whether Shizuku binder is alive and permission is granted. */
    fun isReady(): Boolean = runCatching {
        Shizuku.pingBinder() &&
            !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /**
     * Dispatches a head-unit touch stream via Shizuku shell (`input tap` / `input swipe`).
     * Events run sequentially on a single background thread so the UI thread never blocks.
     */
    fun dispatchTouch(action: Int, x: Float, y: Float) {
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = x
                touchDownY = y
                touchDownMs = System.currentTimeMillis()
                touchActive = true
            }
            MotionEvent.ACTION_CANCEL -> {
                touchActive = false
            }
            MotionEvent.ACTION_UP -> {
                if (!touchActive) return
                touchActive = false
                val x1 = touchDownX.roundToInt()
                val y1 = touchDownY.roundToInt()
                val x2 = x.roundToInt()
                val y2 = y.roundToInt()
                val dist = hypot((x2 - x1).toDouble(), (y2 - y1).toDouble())
                val elapsed = (System.currentTimeMillis() - touchDownMs).coerceIn(60L, 600L)
                val cmd = if (dist < 18.0) {
                    "input tap $x2 $y2"
                } else {
                    "input swipe $x1 $y1 $x2 $y2 $elapsed"
                }
                shellExecutor.execute {
                    if (isReady()) runShell(cmd)
                }
            }
        }
    }

    /** Locks the phone orientation via Shizuku shell while mirroring to match the car frame. */
    fun holdTurned(upright: Boolean) {
        if (rotationLocked || !isReady()) return
        rotationLocked = true
        val target = if (upright) "0" else "1"
        shellExecutor.execute {
            val (c1, o1) = runShell("settings get system accelerometer_rotation")
            val (c2, o2) = runShell("settings get system user_rotation")
            if (c1 == 0 && o1.isNotBlank() && o1 != "null") prevAccelRotation = o1.trim()
            if (c2 == 0 && o2.isNotBlank() && o2 != "null") prevUserRotation = o2.trim()
            runShell("settings put system accelerometer_rotation 0 && settings put system user_rotation $target")
            MyCarLog.i("mirror: phone held ${if (upright) "upright" else "landscape"} via Shizuku")
        }
    }

    /** Restores the phone orientation settings saved by [holdTurned]. */
    fun letTurn() {
        if (!rotationLocked) return
        rotationLocked = false
        val accel = prevAccelRotation
        val user = prevUserRotation
        shellExecutor.execute {
            if (isReady()) {
                runShell("settings put system user_rotation $user && settings put system accelerometer_rotation $accel")
                MyCarLog.i("mirror: phone rotation restored via Shizuku")
            }
        }
    }
}
