package io.github.sirionero.mycar.car

import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.host.CarAppCatalog
import io.github.sirionero.mycar.host.KnownApps
import io.github.sirionero.mycar.notify.ExtractedLocation
import io.github.sirionero.mycar.notify.LocationLinkExtractor
import io.github.sirionero.mycar.shizuku.ShizukuHelper
import io.github.sirionero.mycar.shizuku.ShizukuVirtualDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opens an extracted location link or search query in the best available navigation app:
 * 1. Shizuku VirtualDisplay (Google Maps, Vietmap Live, or Waze) when Shizuku is ready.
 * 2. Installed Android Auto template navigation app (`CarServices.connectNav`).
 * 3. Direct `ACTION_VIEW` fallback on the phone.
 */
object LocationNavigator {

    private val SHIZUKU_NAV_PACKAGES = listOf(
        "com.google.android.apps.maps",
        "vn.vietmap.live",
        "com.waze",
    )

    fun preferredShizukuNavPackage(context: Context): String? {
        if (ShizukuHelper.status(context) != ShizukuHelper.Status.READY) return null
        val pm = context.packageManager
        return SHIZUKU_NAV_PACKAGES.firstOrNull { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess
        }
    }

    suspend fun navigateToQuery(
        context: Context,
        navigator: CarNavigator,
        frame: CarEnvironment.Frame,
        query: String,
    ): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false
        val parsed = LocationLinkExtractor.extract(trimmed)
            ?: ExtractedLocation(rawMatch = trimmed, summary = trimmed, isWebUrl = false, query = trimmed)
        return navigateToLocation(context, navigator, frame, parsed)
    }

    suspend fun navigateToLocation(
        context: Context,
        navigator: CarNavigator,
        frame: CarEnvironment.Frame,
        location: ExtractedLocation,
    ): Boolean {
        val appContext = context.applicationContext
        val shizukuPkg = preferredShizukuNavPackage(appContext)
        if (shizukuPkg != null) {
            val resolved = if (
                location.isWebUrl &&
                (shizukuPkg != "com.google.android.apps.maps" || !LocationLinkExtractor.isGoogleMapsHost(location.rawMatch))
            ) {
                withContext(Dispatchers.IO) { LocationLinkExtractor.resolveRedirectIfNeeded(location) }
            } else {
                location
            }
            val uri = if (shizukuPkg == "com.google.android.apps.maps") {
                LocationLinkExtractor.toGoogleMapsUri(resolved)
            } else {
                val dest = LocationLinkExtractor.toTemplateDestination(resolved)
                "geo:0,0?q=" + Uri.encode(dest)
            }
            MyCarLog.i("location-nav: opening in Shizuku $shizukuPkg")
            withContext(Dispatchers.Main) {
                BuiltInApps.ScreenSharing.open(navigator)
                ShizukuVirtualDisplay.openUriInSlot(
                    appContext,
                    ShizukuVirtualDisplay.Slot.PRIMARY,
                    shizukuPkg,
                    uri,
                ) {
                    openOnPhoneFallback(appContext, uri, shizukuPkg)
                }
            }
            return true
        }

        val resolved = withContext(Dispatchers.IO) { LocationLinkExtractor.resolveRedirectIfNeeded(location) }
        val navApps = withContext(Dispatchers.IO) {
            CarAppCatalog.installed(appContext).filter {
                it.isNavigation && !KnownApps.wontStart(appContext, it.component.packageName)
            }
        }
        val lastNav = CarSettings.lastNav.value
        val templateApp = navApps.firstOrNull { it.component.flattenToString() == lastNav } ?: navApps.firstOrNull()
        if (templateApp != null) {
            val dest = LocationLinkExtractor.toTemplateDestination(resolved)
            MyCarLog.i("location-nav: opening in template nav ${templateApp.label}")
            withContext(Dispatchers.Main) {
                CarServices.connectNav(templateApp, frame, dest)
                navigator.home()
            }
            return true
        }

        val mapsWebUrl = if (resolved.isWebUrl) {
            resolved.rawMatch
        } else {
            "https://www.google.com/maps/search/?api=1&query=" + Uri.encode(LocationLinkExtractor.toTemplateDestination(resolved))
        }
        MyCarLog.i("location-nav: opening web maps in car browser")
        withContext(Dispatchers.Main) {
            BrowserRequests.open(navigator, mapsWebUrl)
        }
        return true
    }

    private fun openOnPhoneFallback(context: Context, uriString: String, packageName: String?): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            if (!packageName.isNullOrBlank()) setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.onFailure {
        MyCarLog.w("location-nav: fallback open failed: ${it.message}")
    }.getOrDefault(false)
}
