package io.github.sirionero.mycar.host

import android.content.Context
import android.content.pm.PackageManager

/**
 * Google's own Android Auto, in whatever guise it appears. myCar replaces it, so its entries
 * (there are many: one per screen it registers) are noise in every list of apps to open.
 */
object AndroidAuto {

    /** Kept in sync with the `<queries><package>` entries in the manifest: package visibility
     * hides an app's presence entirely unless one names it (or a broader query matches it), and
     * this one has no launcher icon on current builds for a launcher-category query to find. */
    private val KNOWN_PACKAGES = listOf("com.google.android.projection.gearhead")

    fun matches(packageName: String, label: String): Boolean =
        packageName in KNOWN_PACKAGES

    /** The package name of Google's Android Auto, if it is installed. */
    fun installedPackage(context: Context): String? {
        val manager = context.packageManager
        return KNOWN_PACKAGES.firstOrNull { pkg ->
            runCatching { manager.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    /**
     * Whether [packageName] can still fight myCar for the USB connection: installed, and not
     * already disabled for this user. `ApplicationInfo.enabled` only reflects the manifest's
     * static default, not a driver's own Settings toggle, so this reads the actual runtime
     * setting instead - a driver who disabled it instead of uninstalling it (the app info screen
     * offers both) has already done what this step asks.
     */
    fun isActive(context: Context, packageName: String): Boolean {
        val setting = runCatching { context.packageManager.getApplicationEnabledSetting(packageName) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return setting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
            setting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }
}
