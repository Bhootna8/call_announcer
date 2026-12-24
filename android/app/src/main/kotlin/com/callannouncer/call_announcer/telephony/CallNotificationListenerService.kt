package com.callannouncer.call_announcer.telephony

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.callannouncer.call_announcer.CallAnnouncerApplication

/**
 * Captures incoming call notifications for:
 * 1. Saved contacts (since CallScreeningService skips saved contacts without READ_CONTACTS).
 * 2. VoIP calls (WhatsApp, Telegram).
 * 3. Live Answer / Decline PendingIntents for Phase 5 fallback execution.
 */
class CallNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        val app = application as? CallAnnouncerApplication ?: return
        app.container.logger.info("NLS", "NotificationListenerService connected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName.orEmpty()
        val notification = sbn.notification ?: return
        val app = application as? CallAnnouncerApplication ?: return

        // Option B: Ignore conflicting Truecaller caller-ID overlays so Google Phone drives matching.
        if (CallNotificationParser.isIgnoredOverlayPackage(pkg)) {
            app.container.logger.info("NLS", "Ignored conflicting overlay notif pkg=$pkg")
            return
        }

        val isCategoryCall = notification.category == Notification.CATEGORY_CALL

        if (!isCategoryCall && !CallNotificationParser.isRelevantPackage(pkg)) {
            return
        }

        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val person = extractPrimaryPerson(extras)
        val personName = person?.name?.toString()
        val personTel = CallNotificationParser.decodeTelUri(person?.uri)
        val extractedTel = personTel ?: CallNotificationParser.extractPhoneNumber(
            text,
            subText,
            bigText,
            title,
        )

        val actions = notification.actions ?: emptyArray()
        val actionTitles = actions.mapNotNull { it.title?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }

        val callType: Int
        val extraAnswerIntent: PendingIntent?
        val extraDeclineIntent: PendingIntent?
        val extraHangUpIntent: PendingIntent?
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            callType = extras?.getInt(Notification.EXTRA_CALL_TYPE, -1) ?: -1
            extraAnswerIntent = extractPendingIntent(extras, Notification.EXTRA_ANSWER_INTENT)
            extraDeclineIntent = extractPendingIntent(extras, Notification.EXTRA_DECLINE_INTENT)
            extraHangUpIntent = extractPendingIntent(extras, Notification.EXTRA_HANG_UP_INTENT)
        } else {
            callType = -1
            extraAnswerIntent = null
            extraDeclineIntent = null
            extraHangUpIntent = null
        }

        val actionAnswerIntent: PendingIntent? = actions
            .firstOrNull { CallNotificationParser.isAnswerAction(it.title?.toString()) }
            ?.actionIntent
        val actionDeclineIntent: PendingIntent? = actions
            .firstOrNull { CallNotificationParser.isDeclineAction(it.title?.toString()) }
            ?.actionIntent

        val answerIntent: PendingIntent? = extraAnswerIntent ?: actionAnswerIntent
        val declineIntent: PendingIntent? = extraDeclineIntent ?: actionDeclineIntent
        val notifKey = sbn.key ?: "$pkg:${sbn.id}"

        val isIncoming = CallNotificationParser.isLikelyIncomingCall(
            packageName = pkg,
            isCategoryCall = isCategoryCall,
            title = title,
            text = text ?: bigText,
            actionTitles = actionTitles,
            subText = subText,
            callType = callType,
            hasAnswerIntent = answerIntent != null,
            hasDeclineIntent = declineIntent != null,
            hasHangUpIntent = extraHangUpIntent != null,
        )

        if (!isIncoming) {
            // If an active VoIP call notification flipped to ongoing/ended without removal, stop announcing.
            app.container.callEventDispatcher.onNotificationNonRinging(notifKey)
            if (isCategoryCall) {
                app.container.logger.info(
                    "NLS",
                    "Skipped non-ringing call notif pkg=$pkg type=$callType hang=${extraHangUpIntent != null} actions=$actionTitles",
                )
            }
            return
        }

        app.container.callEventDispatcher.storeNotificationActions(
            NotificationCallActions(
                notificationKey = notifKey,
                sourcePackage = pkg,
                answerIntent = answerIntent,
                declineIntent = declineIntent,
                actionTitles = actionTitles,
            ),
        )

        val callerTitle = CallNotificationParser.extractCallerTitle(
            title = title,
            text = text ?: bigText,
            personName = personName,
        )

        val isVoip = CallNotificationParser.isVoipPackage(pkg)
        val hasAnyIntent = answerIntent != null || declineIntent != null
        val event = IncomingCallEvent(
            source = CallSource.NOTIFICATION,
            rawNumber = extractedTel,
            displayTitle = callerTitle,
            voipPackage = if (isVoip) pkg else null,
            isVoip = isVoip,
            notificationKey = notifKey,
            actionTitles = actionTitles,
            hasCallActions = hasAnyIntent || actionTitles.isNotEmpty(),
        )

        val ansSrc = when {
            extraAnswerIntent != null -> "extra"
            actionAnswerIntent != null -> "action"
            else -> "none"
        }
        val decSrc = when {
            extraDeclineIntent != null -> "extra"
            actionDeclineIntent != null -> "action"
            else -> "none"
        }

        app.container.callEventDispatcher.handleIncoming(
            event = event,
            extraContext = "pkg=$pkg cat=${notification.category ?: "none"} type=$callType ans=$ansSrc dec=$decSrc telSrc=${if (personTel != null) "person" else if (extractedTel != null) "text" else "none"} hasSub=${!subText.isNullOrBlank()} actions=$actionTitles",
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        val app = application as? CallAnnouncerApplication ?: return
        app.container.callEventDispatcher.onNotificationRemoved(key)
    }

    private fun extractPendingIntent(extras: android.os.Bundle?, key: String): PendingIntent? {
        if (extras == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(key, PendingIntent::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(key)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractPrimaryPerson(extras: android.os.Bundle?): Person? {
        if (extras == null) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java)
                    ?.firstOrNull()
                    ?: extras.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)
            } else {
                @Suppress("DEPRECATION")
                val people = extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
                people?.firstOrNull()
                    ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        @Suppress("DEPRECATION")
                        extras.getParcelable(Notification.EXTRA_CALL_PERSON)
                    } else {
                        null
                    }
            }
        } catch (_: Throwable) {
            null
        }
    }
}
