package io.github.sirionero.mycar.webmusic

import android.webkit.CookieManager
import io.github.sirionero.mycar.MyCarLog

/** Writes cookies parsed by [CookieImport] into myCar's shared WebView [CookieManager]. */
internal object CookieImporter {

    /**
     * Imports [raw] cookies for [service] into myCar's WebView cookie jar and notifies any running
     * car page to reload signed in. Returns the number of cookies imported.
     */
    fun importForService(raw: String, service: WebMusicService): Int {
        val parsed = CookieImport.parse(raw, service.domains, service.host)
        if (parsed.isEmpty()) return 0
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        var count = 0
        for (cookie in parsed) {
            manager.setCookie(cookie.url, cookie.header)
            count++
        }
        manager.flush()
        MyCarLog.i("music: imported $count cookies for ${service.id}")
        WebMusicPlayer.signedIn(service.id)
        return count
    }
}
