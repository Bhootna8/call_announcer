package com.callannouncer.call_announcer.telephony

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.callannouncer.call_announcer.CallAnnouncerApplication
import com.callannouncer.call_announcer.messaging.MessageNotificationParser
import com.callannouncer.call_announcer.messaging.ParsedMessageNotification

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
        val isCategoryMessage = notification.category == Notification.CATEGORY_MESSAGE

        if (!isCategoryCall && !CallNotificationParser.isRelevantPackage(pkg)) {
            maybeDispatchMessage(sbn, pkg, notification, isCategoryMessage, app)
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
            } else {
                maybeDispatchMessage(sbn, pkg, notification, isCategoryMessage, app)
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

    private fun maybeDispatchMessage(
        sbn: StatusBarNotification,
        pkg: String,
        notification: Notification,
        isCategoryMessage: Boolean,
        app: CallAnnouncerApplication,
    ) {
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        if (!MessageNotificationParser.isRelevantMessageNotification(
                packageName = pkg,
                isCategoryMessage = isCategoryMessage,
                isGroupSummary = isGroupSummary,
                isOngoing = isOngoing,
            )
        ) {
            return
        }

        val extras = notification.extras ?: return
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val rawBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) ||
            (!conversationTitle.isNullOrEmpty() && !conversationTitle.equals(rawTitle, ignoreCase = true))

        val body = rawBigText?.takeIf { it.isNotEmpty() } ?: rawText
        if (rawTitle.isEmpty() || MessageNotificationParser.isSummaryOnlyText(body)) {
            return
        }

        val person = extractPrimaryPerson(extras)
        val personName = person?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val senderName = if (isGroup && !personName.isNullOrEmpty()) {
            personName
        } else if (isGroup && rawTitle.contains(":")) {
            rawTitle.substringAfter(":").trim().ifEmpty { rawTitle }
        } else {
            personName ?: rawTitle
        }
        val groupTitle = conversationTitle?.takeIf { it.isNotEmpty() }
            ?: if (isGroup && rawTitle.contains(":")) rawTitle.substringBefore(":").trim() else null

        val extractedPhone = CallNotificationParser.decodeTelUri(person?.uri)
            ?: CallNotificationParser.extractPhoneNumber(senderName, rawTitle, rawText)
        val sensitive = MessageNotificationParser.isSensitiveOtpOrBankAlert(body) ||
            MessageNotificationParser.isSensitiveOtpOrBankAlert(rawTitle)

        app.container.messageEventDispatcher.handleIncomingMessage(
            ParsedMessageNotification(
                packageName = pkg,
                conversationKey = sbn.key ?: "$pkg:$rawTitle",
                senderName = senderName,
                groupTitle = groupTitle,
                isGroup = isGroup,
                body = body,
                extractedPhone = extractedPhone,
                isSensitiveOtpOrBank = sensitive,
            ),
        )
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
