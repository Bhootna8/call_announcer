package com.callannouncer.call_announcer.telephony

import android.app.PendingIntent

enum class CallSource {
    CALL_SCREENING,
    NOTIFICATION,
    TELEPHONY,
    SIMULATOR,
}

enum class CallLifecycleState {
    IDLE,
    RINGING,
    OFFHOOK,
}

enum class CallPresentation {
    ALLOWED,
    RESTRICTED,
    UNKNOWN,
    PAYPHONE,
    UNSPECIFIED,
}

data class IncomingCallEvent(
    val source: CallSource,
    val rawNumber: String? = null,
    val displayTitle: String? = null,
    val voipPackage: String? = null,
    val isVoip: Boolean = false,
    val presentation: CallPresentation = CallPresentation.UNSPECIFIED,
    val accountId: String? = null,
    val simSlotIndex: Int? = null,
    val notificationKey: String? = null,
    val actionTitles: List<String> = emptyList(),
    val hasCallActions: Boolean = actionTitles.isNotEmpty(),
    val receivedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Live PendingIntent references captured from an incoming call notification.
 * Used as fallback Answer/Decline execution in Phase 5 (especially for VoIP).
 * Always cleared when the notification is removed or the call returns to IDLE.
 */
data class NotificationCallActions(
    val notificationKey: String,
    val sourcePackage: String,
    val answerIntent: PendingIntent?,
    val declineIntent: PendingIntent?,
    val actionTitles: List<String>,
)

sealed interface TrackerDecision {
    data class NewSession(val session: ActiveCallSession) : TrackerDecision
    data class Enriched(val session: ActiveCallSession) : TrackerDecision
    data class IgnoredDuplicate(val sessionId: String, val reason: String) : TrackerDecision
    data class IgnoredCallWaiting(val activeSessionId: String) : TrackerDecision
}

data class ActiveCallSession(
    val sessionId: String,
    val startedAtMs: Long,
    val sourcesSeen: Set<CallSource>,
    val rawNumber: String?,
    val displayTitle: String?,
    val voipPackage: String?,
    val isVoip: Boolean,
    val presentation: CallPresentation,
    val accountId: String?,
    val simSlotIndex: Int?,
    val notificationKey: String?,
    val actionTitles: List<String>,
    val hasCallActions: Boolean = actionTitles.isNotEmpty(),
)
