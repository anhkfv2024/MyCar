package io.github.sirionero.mycar.car

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import io.github.sirionero.mycar.car.design.squareAppIcon
import io.github.sirionero.mycar.mirror.PhoneMirror
import io.github.sirionero.mycar.shizuku.ShizukuHelper
import io.github.sirionero.mycar.shizuku.ShizukuVirtualDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** What a pin remembers a phone app picked in the Shizuku settings as: the package after this. */
internal const val SHIZUKU_PREFIX = "shizuku:"

private const val SHIZUKU_ICON_PX = 192

/** The phone apps picked for Shizuku, loaded once and kept so a pin or the voice assistant can find them without composing. */
private object ShizukuEntryCache {
    @Volatile var appContext: Context? = null
    val entries = ConcurrentHashMap<String, Entry>()
}

private fun shizukuEntry(context: Context, pkg: String): Entry? {
    if (pkg == context.packageName) return null
    ShizukuEntryCache.appContext = context.applicationContext
    ShizukuEntryCache.entries[pkg]?.let { return it }
    val pm = context.packageManager
    return try {
        val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        val icon = runCatching { squareAppIcon(pm.getApplicationIcon(pkg), SHIZUKU_ICON_PX).asImageBitmap() }.getOrNull()
        Entry(label, icon, shizukuPackage = pkg).also { ShizukuEntryCache.entries[pkg] = it }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}

/** The apps ticked under Settings, Shizuku, as tiles of the car's launcher (installed ones only). */
internal fun shizukuEntries(context: Context): List<Entry> =
    ShizukuHelper.loadSelected(context).sorted().mapNotNull { shizukuEntry(context, it) }

@Composable
internal fun rememberShizukuEntries(): List<Entry> {
    val context = LocalContext.current
    remember(context) { ShizukuEntryCache.appContext = context.applicationContext }
    val selected by ShizukuHelper.selectedApps.collectAsState()
    val entries by produceState(emptyList<Entry>(), selected) {
        value = withContext(Dispatchers.IO) { shizukuEntries(context) }
    }
    return entries
}

/** The Shizuku app a pin's [id] stands for, as long as it's still ticked. */
internal fun shizukuEntryFor(id: String): Entry? {
    val pkg = id.removePrefix(SHIZUKU_PREFIX).takeIf { id.startsWith(SHIZUKU_PREFIX) } ?: return null
    if (pkg !in ShizukuHelper.selectedApps.value) return null
    return ShizukuEntryCache.entries[pkg] ?: Entry(pkg, null, shizukuPackage = pkg)
}

/** Opens a Shizuku app on the car's screen: in its own display when Shizuku is ready, mirrored otherwise. */
internal fun launchShizukuApp(pkg: String, navigator: CarNavigator) {
    BuiltInApps.ScreenSharing.open(navigator)
    val context = ShizukuEntryCache.appContext ?: return
    if (ShizukuHelper.status(context) == ShizukuHelper.Status.READY) {
        ShizukuVirtualDisplay.openInSlot(context, ShizukuVirtualDisplay.Slot.PRIMARY, pkg) {
            PhoneMirror.open(context, pkg)
        }
    } else {
        PhoneMirror.open(context, pkg)
    }
}
