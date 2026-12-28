package io.github.sirionero.mycar.car

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.webkit.GeolocationPermissions
import io.github.sirionero.mycar.BuildConfig
import io.github.sirionero.mycar.MyCarLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The phone's location for the pages in the car (issue #26: ABRP's site, added to Cinema, said it
 * wasn't allowed). A page that asks (Cinema's sites, the browser) gets the card on the car's screen
 * (WebLocationCard): "Allow" lets that site have it from then on, "Not now" answers no for half an
 * hour (WebLocationRule). The sites allowed are kept here, not in the web engine, so the phone's
 * Cinema settings list them and take them back (WebLocationSettings). Without myCar's own location
 * permission no page gets it, and nothing is asked. Everything on the main thread, as the web
 * engine calls.
 */
object WebLocation {

    class Ask internal constructor(
        val origin: String,
        val host: String,
        internal val callback: GeolocationPermissions.Callback,
        val at: Long,
    )

    private const val PREFS = "mycar_web_location"
    private const val KEY = "allowed"

    private val _asked = MutableStateFlow<Ask?>(null)
    /** The question on the car's screen, or null. */
    val asked: StateFlow<Ask?> = _asked.asStateFlow()

    private val _allowed = MutableStateFlow<Set<String>?>(null)
    /** The sites (origins) allowed, once [load] has read them. */
    val allowed: StateFlow<Set<String>?> = _allowed.asStateFlow()

    private val deniedAt = HashMap<String, Long>()

    fun load(context: Context): Set<String> = _allowed.value ?: context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().toSet()
        .also { _allowed.value = it }

    /** A page at [origin] asks for the location (WebChromeClient.onGeolocationPermissionsShowPrompt). */
    fun ask(context: Context, origin: String, callback: GeolocationPermissions.Callback) {
        val app = context.applicationContext
        val host = WebLocationRule.hostOf(origin)
        val named = if (BuildConfig.DEBUG) host else "a page"
        if (!WebLocationRule.askable(origin) || !permitted(app)) {
            MyCarLog.i("web location: $named asked - ${if (permitted(app)) "not a web page" else "myCar has no location permission"}, no")
            callback.invoke(origin, false, false)
            return
        }
        if (origin in load(app)) {
            MyCarLog.i("web location: $named has it (allowed before)")
            callback.invoke(origin, true, false)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (WebLocationRule.stillDenied(deniedAt[origin], now)) {
            callback.invoke(origin, false, false)
            return
        }
        // Another site's question still up: that one's a no, this one takes its place.
        _asked.value?.let { if (it.origin != origin) it.callback.invoke(it.origin, false, false) }
        MyCarLog.i("web location: $named asks - on the car's screen")
        _asked.value = Ask(origin, host, callback, now)
    }

    /** The driver's answer on the card; "Not now" also for Back, a tap beside it, or no answer. */
    fun answer(context: Context, ask: Ask, allow: Boolean) {
        if (_asked.value !== ask) return
        _asked.value = null
        if (allow) {
            save(context, load(context) + ask.origin)
        } else {
            deniedAt[ask.origin] = SystemClock.elapsedRealtime()
        }
        MyCarLog.i("web location: ${if (BuildConfig.DEBUG) ask.host else "the page"} - ${if (allow) "allowed" else "not now"}")
        ask.callback.invoke(ask.origin, allow, false)
    }

    /** The page took its question back (onGeolocationPermissionsHidePrompt): the card goes, unanswered. */
    fun withdraw() {
        _asked.value = null
    }

    /** From the phone's settings: [origin] no longer gets the location. */
    fun forget(context: Context, origin: String) {
        save(context, load(context) - origin)
        // A page open now keeps what it has; the web engine asks again on its next load.
        runCatching { GeolocationPermissions.getInstance().clear(origin) }
    }

    private fun save(context: Context, origins: Set<String>) {
        _allowed.value = origins
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, origins).apply()
    }

    private fun permitted(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}

/**
 * The browser's chrome client (WebApp): only the location question, as Cinema's has it (CinemaChrome).
 * Every other call does what the web engine does with a chrome client that doesn't take it.
 */
internal class WebLocationChrome(
    private val context: Context,
    private val onShowCustom: ((android.view.View, CustomViewCallback) -> Unit)? = null,
    private val onHideCustom: (() -> Unit)? = null,
) : android.webkit.WebChromeClient() {
    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
        WebLocation.ask(context, origin, callback)

    override fun onGeolocationPermissionsHidePrompt() = WebLocation.withdraw()

    override fun onShowCustomView(view: android.view.View, callback: CustomViewCallback) {
        onShowCustom?.invoke(view, callback) ?: super.onShowCustomView(view, callback)
    }

    override fun onHideCustomView() {
        onHideCustom?.invoke() ?: super.onHideCustomView()
    }
}
