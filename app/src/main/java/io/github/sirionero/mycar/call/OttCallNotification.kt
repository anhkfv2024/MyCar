package io.github.sirionero.mycar.call

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.graphics.Bitmap
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import java.text.Normalizer
import java.util.Locale

/** Active or incoming VoIP/OTT call extracted from a notification. */
data class OttCallEntry(
    val key: String,
    val postTime: Long,
    val packageName: String,
    val appLabel: String,
    val callerName: String,
    val avatar: Bitmap?,
    val phase: OttCallClassifier.Phase,
    val answerIntent: PendingIntent?,
    val declineIntent: PendingIntent?,
    val contentIntent: PendingIntent?,
)

/**
 * Pure-JVM classifier for incoming and active OTT calls (Zalo, Messenger, Telegram, Viber,
 * WhatsApp, etc.). Zero Android imports so JVM unit tests verify all rules directly.
 */
object OttCallClassifier {

    const val SEMANTIC_ACTION_CALL = 10
    const val CALL_TYPE_INCOMING = 1
    const val CALL_TYPE_ONGOING = 2

    val KNOWN_OTT_PACKAGES = setOf(
        "com.zing.zalo",
        "com.facebook.orca",
        "com.facebook.mlite",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "com.viber.voip",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "jp.naver.line.android",
        "com.discord",
        "com.skype.raider",
        "com.google.android.apps.tachyon",
        "org.thoughtcrime.securesms",
    )

    private val ANSWER_KEYWORDS = listOf(
        "tra loi", "nghe", "nhac may", "bat may", "chap nhan", "dong y",
        "answer", "accept", "pick up", "pickup", "join",
    )

    private val DECLINE_KEYWORDS = listOf(
        "tu choi", "ket thuc", "cup may", "gac may", "tat", "huy", "bo qua",
        "decline", "reject", "hang up", "hangup", "end call", "end", "leave", "dismiss",
    )

    private val CALL_TEXT_KEYWORDS = listOf(
        "cuoc goi den", "dang goi", "goi video", "goi thoai", "incoming call",
        "calling", "video call", "voice call", "audio call", "ongoing call", "active call",
    )

    private val MARKS = Regex("\\p{Mn}+")

    data class ActionInfo(
        val index: Int,
        val label: String,
        val semanticAction: Int,
        val hasRemoteInput: Boolean,
    )

    enum class Phase { RINGING, ACTIVE }

    data class Match(
        val phase: Phase,
        val answerActionIndex: Int?,
        val declineActionIndex: Int?,
        val useCallStyleAnswer: Boolean,
        val useCallStyleDecline: Boolean,
        val useCallStyleHangUp: Boolean,
    )

    fun classify(
        packageName: String,
        isPhoneDialer: Boolean,
        category: String?,
        template: String?,
        title: String,
        text: String,
        isOngoing: Boolean,
        hasFullScreenIntent: Boolean,
        callType: Int,
        hasAnswerIntentExtra: Boolean,
        hasDeclineIntentExtra: Boolean,
        hasHangUpIntentExtra: Boolean,
        actions: List<ActionInfo>,
    ): Match? {
        if (isPhoneDialer) return null
        val nonReplyActions = actions.filter { !it.hasRemoteInput }
        val isCallCategory = category == "call" || template == "android.app.Notification\$CallStyle"
        val foldedSummary = fold("$title $text")
        val hasCallText = CALL_TEXT_KEYWORDS.any { foldedSummary.contains(it) }

        var answerIdx = nonReplyActions.firstOrNull { a ->
            a.semanticAction == SEMANTIC_ACTION_CALL || ANSWER_KEYWORDS.any { fold(a.label).contains(it) }
        }?.index
        var declineIdx = nonReplyActions.firstOrNull { a ->
            a.index != answerIdx && DECLINE_KEYWORDS.any { fold(a.label).contains(it) }
        }?.index

        val looksLikeKnownOttCall = packageName in KNOWN_OTT_PACKAGES &&
            (isOngoing || hasFullScreenIntent) &&
            (hasCallText || answerIdx != null || declineIdx != null) &&
            actions.none { it.hasRemoteInput }

        if (!isCallCategory && !looksLikeKnownOttCall) return null

        // Fallback pair inference: incoming call with exactly two non-reply buttons.
        if (isCallCategory && (callType == CALL_TYPE_INCOMING || hasFullScreenIntent) && nonReplyActions.size == 2) {
            if (answerIdx == null && declineIdx != null) {
                answerIdx = nonReplyActions.firstOrNull { it.index != declineIdx }?.index
            } else if (declineIdx == null && answerIdx != null) {
                declineIdx = nonReplyActions.firstOrNull { it.index != answerIdx }?.index
            }
        }

        val hasAnyAnswer = hasAnswerIntentExtra || answerIdx != null
        val hasAnyDeclineOrHangUp = hasDeclineIntentExtra || hasHangUpIntentExtra || declineIdx != null

        val phase = when {
            callType == CALL_TYPE_INCOMING -> Phase.RINGING
            callType == CALL_TYPE_ONGOING -> Phase.ACTIVE
            hasAnyAnswer -> Phase.RINGING
            isCallCategory && hasAnyDeclineOrHangUp -> Phase.ACTIVE
            looksLikeKnownOttCall && hasAnyDeclineOrHangUp -> Phase.ACTIVE
            else -> return null
        }

        return Match(
            phase = phase,
            answerActionIndex = answerIdx,
            declineActionIndex = declineIdx,
            useCallStyleAnswer = hasAnswerIntentExtra,
            useCallStyleDecline = hasDeclineIntentExtra,
            useCallStyleHangUp = hasHangUpIntentExtra,
        )
    }

    private fun fold(raw: String): String =
        Normalizer.normalize(raw.lowercase(Locale.US).trim(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace('đ', 'd')
}

object OttCallNotification {

    private const val EXTRA_CALL_TYPE = "android.callType"
    private const val EXTRA_ANSWER_INTENT = "android.answerIntent"
    private const val EXTRA_DECLINE_INTENT = "android.declineIntent"
    private const val EXTRA_HANG_UP_INTENT = "android.hangUpIntent"
    private const val EXTRA_CALL_PERSON = "android.callPerson"
    private const val AVATAR_PX = 144

    @Suppress("DEPRECATION")
    fun tryIngest(
        service: NotificationListenerService,
        sbn: StatusBarNotification,
        isPhoneDialer: Boolean,
    ): Boolean {
        val n = sbn.notification
        val extras = n.extras ?: return false
        val rawActions = n.actions.orEmpty().toList() + Notification.WearableExtender(n).actions
        val actionInfos = rawActions.mapIndexed { idx, action ->
            OttCallClassifier.ActionInfo(
                index = idx,
                label = action.title?.toString().orEmpty(),
                semanticAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) action.semanticAction else 0,
                hasRemoteInput = action.remoteInputs?.any { it.allowFreeFormInput } == true,
            )
        }

        val answerExtra = extras.getParcelable(EXTRA_ANSWER_INTENT) as? PendingIntent
        val declineExtra = extras.getParcelable(EXTRA_DECLINE_INTENT) as? PendingIntent
        val hangUpExtra = extras.getParcelable(EXTRA_HANG_UP_INTENT) as? PendingIntent
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()

        val match = OttCallClassifier.classify(
            packageName = sbn.packageName,
            isPhoneDialer = isPhoneDialer,
            category = n.category,
            template = extras.getString(Notification.EXTRA_TEMPLATE),
            title = title,
            text = text,
            isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0,
            hasFullScreenIntent = n.fullScreenIntent != null,
            callType = extras.getInt(EXTRA_CALL_TYPE, 0),
            hasAnswerIntentExtra = answerExtra != null,
            hasDeclineIntentExtra = declineExtra != null,
            hasHangUpIntentExtra = hangUpExtra != null,
            actions = actionInfos,
        ) ?: return false

        val callPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            extras.getParcelable(EXTRA_CALL_PERSON) as? Person
        } else {
            null
        }
        val appLabel = runCatching {
            val pm = service.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName.substringAfterLast('.'))
        val callerName = callPerson?.name?.toString()?.takeIf { it.isNotBlank() }
            ?: title.takeIf { it.isNotBlank() }
            ?: appLabel
        val avatar = runCatching {
            n.getLargeIcon()?.loadDrawable(service)?.toBitmap(AVATAR_PX, AVATAR_PX)
        }.getOrNull()

        val answerPi = when {
            match.useCallStyleAnswer -> answerExtra
            match.answerActionIndex != null -> rawActions.getOrNull(match.answerActionIndex)?.actionIntent
            else -> null
        }
        val declinePi = when {
            match.phase == OttCallClassifier.Phase.ACTIVE && match.useCallStyleHangUp -> hangUpExtra
            match.useCallStyleDecline -> declineExtra
            match.useCallStyleHangUp -> hangUpExtra
            match.declineActionIndex != null -> rawActions.getOrNull(match.declineActionIndex)?.actionIntent
            else -> null
        }

        CarCalls.onOttCallPosted(
            OttCallEntry(
                key = sbn.key,
                postTime = sbn.postTime,
                packageName = sbn.packageName,
                appLabel = appLabel,
                callerName = callerName,
                avatar = avatar,
                phase = match.phase,
                answerIntent = answerPi,
                declineIntent = declinePi,
                contentIntent = n.contentIntent,
            ),
        )
        return true
    }
}
