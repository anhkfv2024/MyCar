package io.github.sirionero.mycar.notify

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import io.github.sirionero.mycar.MyCarLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** How a notification can be answered: the action the app attached, and the field it fills. */
class ReplyTarget(val action: Notification.Action, val input: android.app.RemoteInput)

/** One message of a conversation. [sender] is null for the phone's owner ("You"). */
data class ChatLine(val sender: String?, val text: String, val at: Long)

/**
 * One notification as the car shows it. Only what the car UI needs is kept - the phone's
 * Notification object stays with the listener, apart from the reply action.
 */
data class CarNotification(
    /** Stable per conversation: an app re-posting an update reuses the key. */
    val key: String,
    /** Unique per post, so an update to an already-shown notification still counts as new. */
    val id: Long,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val icon: Bitmap?,
    /** Null when the app offered no reply, or once the notification has left the phone. */
    val reply: ReplyTarget?,
    val replied: Boolean = false,
    /** The thread's recent messages, oldest first, when the app posts it as a conversation. */
    val lines: List<ChatLine> = emptyList(),
    val isGroup: Boolean = false,
    /** The app's own "mark as read" action, fired once the driver has opened the thread. */
    val markRead: Notification.Action? = null,
    val read: Boolean = false,
    /** How many posts this popup stands for: new messages in one chat update it, not queue. */
    val burst: Int = 1,
    /** Uptime when it popped up, which sets when the popup goes. 0 until it's shown. */
    val shownAt: Long = 0L,
    /** The phone's "missed call": the popup offers to call back, and it's read as one. */
    val missedCall: Boolean = false,
    /** Posted by the phone's own dialer (or Telecom): its call is in the call log, unlike a VoIP app's. */
    val fromPhone: Boolean = false,
    /** Extracted map link or GPS coordinate pair, if present in the message text. */
    val location: ExtractedLocation? = LocationLinkExtractor.extractFromTexts(
        lines.asReversed().map { it.text } + listOf(text, title),
    ),
)

/**
 * The car's notification centre: a short history, the one popup on screen, and an unread count.
 *
 * Held in memory only. Message contents are never written to disk, so a process restart clears
 * the history - which is the safer failure for something shown on a car screen.
 */
object CarNotifications {

    private const val MAX_HISTORY = 50

    /** A reply's own echo (apps re-post the thread with "You: ...") shouldn't pop up again. */
    private const val ECHO_WINDOW_MS = 10_000L

    private val _history = MutableStateFlow<List<CarNotification>>(emptyList())
    val history: StateFlow<List<CarNotification>> = _history.asStateFlow()

    private val _popup = MutableStateFlow<CarNotification?>(null)
    val popup: StateFlow<CarNotification?> = _popup.asStateFlow()

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    /**
     * The chats behind the dot, with how many new posts each: something the driver hasn't looked
     * at, heard or answered. The count is what "read my messages" reads out (up to a few).
     */
    private val unreadKeys = java.util.Collections.synchronizedMap(mutableMapOf<String, Int>())

    /** True while the system has bound the listener - i.e. the user has granted access. */
    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    private var nextId = 0L
    private var lastReplyKey: String? = null
    private var lastReplyAt = 0L

    fun setListening(on: Boolean) { _listening.value = on }

    fun nextId(): Long = nextId++

    /**
     * [quiet] adds to the history without a popup or unread badge: used to seed on connect, and
     * for anything that isn't worth interrupting a drive for (see the listener's filter).
     */
    fun post(notification: CarNotification, quiet: Boolean) {
        // The same chat posted again with nothing new (a message edited or deleted, a sending
        // status): it updates the history, but pops nothing up - each one used to.
        // Only while it's still on the phone: the same words posted again after it was dismissed
        // ("Ok" from the same person, hours later) are a new message.
        val before = _history.value.firstOrNull { it.key == notification.key }
        val nothingNew = before != null && notification.key !in dismissed && before.title == notification.title &&
            before.text == notification.text && before.lines == notification.lines
        dismissed.remove(notification.key)
        _history.update { list ->
            (listOf(notification) + list.filterNot { it.key == notification.key }).take(MAX_HISTORY)
        }
        val echo = notification.key == lastReplyKey &&
            System.currentTimeMillis() - lastReplyAt < ECHO_WINDOW_MS
        if (quiet || echo || nothingNew) return
        // The dot on the dock's clock, until it's seen: the notifications screen, read aloud,
        // answered, or its app's messages screen (see seen). It used to stay after all but the first.
        unreadKeys.merge(notification.key, 1) { a, b -> a + b }
        // A chat gone from the history (it only keeps the latest) can't be seen any more.
        val kept = _history.value.map { it.key }.toSet()
        unreadKeys.keys.retainAll(kept)
        _unread.value = unreadKeys.size
        val now = android.os.SystemClock.uptimeMillis()
        _popup.update { shown ->
            if (shown?.key == notification.key) {
                notification.copy(burst = shown.burst + 1, shownAt = now)
            } else {
                notification.copy(shownAt = now)
            }
        }
    }

    /** Keys the phone has taken away since they were last posted. */
    private val dismissed = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** The phone dismissed it. It stays in history, but its reply intent is no longer trustworthy. */
    fun gone(key: String) {
        val history = _history.value
        // Only what the car has seen: every notification taken off the phone, all day long, kept
        // filling the set. Keys gone from the history go too.
        if (history.none { it.key == key }) return
        dismissed.add(key)
        if (dismissed.size > MAX_HISTORY) dismissed.retainAll(history.map { it.key }.toSet())
        // Taken off the phone (read there, most often): not new in the car either.
        seen(key)
        _history.update { list -> list.map { if (it.key == key) it.copy(reply = null, markRead = null) else it } }
    }

    fun dismissPopup(id: Long) {
        _popup.update { if (it?.id == id) null else it }
    }

    /** While an app's own messages screen is up, its new messages land there, not in a popup. */
    fun dismissPopupFrom(packageName: String) {
        _popup.update { if (it?.packageName == packageName) null else it }
    }

    /** Called while the notification screen is showing: nothing is unread there. */
    fun markRead() {
        unreadKeys.clear()
        _unread.value = 0
        _popup.value = null
    }

    /** Something new in [key]'s chat that the driver hasn't looked at, heard or answered. */
    fun isUnread(key: String): Boolean = unreadKeys.containsKey(key)

    /** How many posts came in [key]'s chat since it was last seen: 0 when it's all been seen. */
    fun unreadCount(key: String): Int = unreadKeys[key] ?: 0

    /** [key] read aloud, answered or marked read: it no longer keeps the dot on. */
    fun seen(key: String) {
        unreadKeys.remove(key)
        _unread.value = unreadKeys.size
    }

    /** An app's messages screen is up: its chats are being looked at. */
    fun seenFrom(packageName: String) {
        val keys = _history.value.filter { it.packageName == packageName }.map { it.key }.toSet()
        unreadKeys.keys.removeAll(keys)
        _unread.value = unreadKeys.size
    }

    fun clear() {
        _history.value = emptyList()
        _popup.value = null
        unreadKeys.clear()
        _unread.value = 0
        dismissed.clear()
    }

    /**
     * Fires the app's own "mark as read", which also clears it from the phone - and with it the
     * reply action, so this is the driver's call, not something done on opening the thread.
     */
    fun markThreadRead(context: Context, notification: CarNotification): Boolean {
        val action = notification.markRead ?: return false
        return try {
            action.actionIntent.send(context, 0, Intent())
            _history.update { list -> list.map { if (it.key == notification.key) it.copy(read = true, markRead = null) else it } }
            seen(notification.key)
            true
        } catch (e: PendingIntent.CanceledException) {
            MyCarLog.w("notify: ${notification.appLabel} withdrew its mark-as-read")
            false
        }
    }

    /** Fills the app's reply field and fires its action. Returns false if the app has withdrawn it. */
    fun reply(context: Context, notification: CarNotification, text: String): Boolean {
        val target = notification.reply ?: return false
        val fill = Intent()
        val results = Bundle().apply { putCharSequence(target.input.resultKey, text) }
        android.app.RemoteInput.addResultsToIntent(arrayOf(target.input), fill, results)
        return try {
            target.action.actionIntent.send(context, 0, fill)
            lastReplyKey = notification.key
            lastReplyAt = System.currentTimeMillis()
            _history.update { list ->
                list.map { if (it.key == notification.key) it.copy(replied = true) else it }
            }
            true
        } catch (e: PendingIntent.CanceledException) {
            MyCarLog.w("notify: the reply to ${notification.appLabel} was withdrawn by the app")
            false
        }
    }
}
