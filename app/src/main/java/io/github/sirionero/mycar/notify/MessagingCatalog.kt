package io.github.sirionero.mycar.notify

import android.content.Context
import android.content.Intent
import io.github.sirionero.mycar.host.AndroidAuto
import io.github.sirionero.mycar.host.CarDescriptor
import io.github.sirionero.mycar.host.KnownApps

/** A messaging app that has told the system it belongs in a car. */
class MessagingApp(val packageName: String, val label: String)

/**
 * Finds messaging apps that opted in to Android Auto: those whose car descriptor lists
 * `notification` (Signal, Molly, WhatsApp, Telegram, Google Messages). Android Auto has no
 * screen of their own to open; it shows their conversations from the notifications they post,
 * and so does myCar.
 */
object MessagingCatalog {

    private val KNOWN_MESSENGERS = setOf(
        "com.zing.zalo",
        "com.facebook.orca",
        "com.facebook.mlite",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "com.viber.voip",
        "com.whatsapp",
        "com.whatsapp.w4b",
    )

    fun installed(context: Context): List<MessagingApp> {
        val manager = context.packageManager
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return manager.queryIntentActivities(launchable, 0)
            .asSequence()
            .map { it.activityInfo.packageName to it.loadLabel(manager).toString() }
            .distinctBy { it.first }
            .filter { (pkg, _) -> pkg != context.packageName }
            .filterNot { (pkg, label) -> AndroidAuto.matches(pkg, label) || KnownApps.isHidden(pkg) }
            .filter { (pkg, _) -> pkg in KNOWN_MESSENGERS || CarDescriptor.uses(manager, pkg)?.contains("notification") == true }
            .map { (pkg, _) ->
                val label = runCatching {
                    manager.getApplicationLabel(manager.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
                MessagingApp(pkg, label)
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
}
