package com.callannouncer.call_announcer.telephony

import java.util.UUID

/**
 * Thread-safe deduplication & enrichment engine for incoming call signals.
 *
 * Pure Kotlin (no Android framework dependencies) so it can be thoroughly unit-tested on JVM.
 */
class CallSessionTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sessionIdFactory: () -> String = { UUID.randomUUID().toString().take(8) },
) {
    private val lock = Any()
    private var lifecycleState: CallLifecycleState = CallLifecycleState.IDLE
    private var activeSession: ActiveCallSession? = null

    fun currentState(): CallLifecycleState = synchronized(lock) { lifecycleState }

    fun currentSession(): ActiveCallSession? = synchronized(lock) { activeSession }

    /**
     * Processes a telephony lifecycle change (from TelephonyCallback).
     * Returns the session ID that ended if transitioning back to IDLE/OFFHOOK.
     */
    fun onLifecycleStateChanged(newState: CallLifecycleState): Pair<CallLifecycleState, String?> {
        synchronized(lock) {
            val prev = lifecycleState
            lifecycleState = newState
            return when (newState) {
                CallLifecycleState.IDLE -> {
                    val endedId = activeSession?.sessionId
                    activeSession = null
                    prev to endedId
                }

                CallLifecycleState.OFFHOOK -> {
                    val activeId = activeSession?.sessionId
                    prev to activeId
                }

                CallLifecycleState.RINGING -> {
                    prev to activeSession?.sessionId
                }
            }
        }
    }

    /**
     * Registers or enriches an incoming call event while preventing duplicate announcements.
     */
    fun onIncomingEvent(event: IncomingCallEvent): TrackerDecision {
        synchronized(lock) {
            val now = event.receivedAtMs.takeIf { it > 0L } ?: clockMs()

            // Guardrail A7: Never hijack an active OFFHOOK call (Call Waiting).
            if (lifecycleState == CallLifecycleState.OFFHOOK && event.source != CallSource.SIMULATOR) {
                return TrackerDecision.IgnoredCallWaiting(activeSession?.sessionId ?: "offhook")
            }

            val existing = activeSession
            val withinDedupeWindow = existing != null && (now - existing.startedAtMs) < SESSION_MAX_AGE_MS

            if (existing != null && withinDedupeWindow && event.source != CallSource.SIMULATOR) {
                val mergedNumber = existing.rawNumber ?: event.rawNumber
                val mergedTitle = existing.displayTitle ?: event.displayTitle
                val mergedVoipPkg = existing.voipPackage ?: event.voipPackage
                val mergedAccountId = existing.accountId ?: event.accountId
                val mergedSimSlot = existing.simSlotIndex ?: event.simSlotIndex
                val mergedActions = if (existing.actionTitles.isNotEmpty()) {
                    existing.actionTitles
                } else {
                    event.actionTitles
                }
                val mergedHasCallActions = existing.hasCallActions || event.hasCallActions
                // Prefer the notification key that actually carries CallStyle/button actions.
                val mergedNotifKey = when {
                    existing.notificationKey == null -> event.notificationKey
                    !existing.hasCallActions && event.hasCallActions && event.notificationKey != null -> event.notificationKey
                    else -> existing.notificationKey
                }
                val mergedPresentation = if (existing.presentation != CallPresentation.UNSPECIFIED) {
                    existing.presentation
                } else {
                    event.presentation
                }

                val gainedNewData =
                    (existing.rawNumber == null && mergedNumber != null) ||
                        (existing.displayTitle == null && mergedTitle != null) ||
                        (existing.accountId == null && mergedAccountId != null) ||
                        (existing.actionTitles.isEmpty() && mergedActions.isNotEmpty()) ||
                        (!existing.hasCallActions && mergedHasCallActions) ||
                        (existing.presentation == CallPresentation.UNSPECIFIED && mergedPresentation != CallPresentation.UNSPECIFIED)

                val updated = existing.copy(
                    sourcesSeen = existing.sourcesSeen + event.source,
                    rawNumber = mergedNumber,
                    displayTitle = mergedTitle,
                    voipPackage = mergedVoipPkg,
                    isVoip = existing.isVoip || event.isVoip,
                    presentation = mergedPresentation,
                    accountId = mergedAccountId,
                    simSlotIndex = mergedSimSlot,
                    notificationKey = mergedNotifKey,
                    actionTitles = mergedActions,
                    hasCallActions = mergedHasCallActions,
                )
                activeSession = updated
                lifecycleState = CallLifecycleState.RINGING

                return if (gainedNewData) {
                    TrackerDecision.Enriched(updated)
                } else {
                    TrackerDecision.IgnoredDuplicate(
                        sessionId = existing.sessionId,
                        reason = "Duplicate from ${event.source.name} with no new metadata",
                    )
                }
            }

            val created = ActiveCallSession(
                sessionId = sessionIdFactory(),
                startedAtMs = now,
                sourcesSeen = setOf(event.source),
                rawNumber = event.rawNumber?.trim()?.takeIf { it.isNotEmpty() },
                displayTitle = event.displayTitle?.trim()?.takeIf { it.isNotEmpty() },
                voipPackage = event.voipPackage,
                isVoip = event.isVoip,
                presentation = event.presentation,
                accountId = event.accountId,
                simSlotIndex = event.simSlotIndex,
                notificationKey = event.notificationKey,
                actionTitles = event.actionTitles,
                hasCallActions = event.hasCallActions,
            )
            // Keep simulator calls separate from real cellular lifecycle if idle.
            if (event.source != CallSource.SIMULATOR) {
                activeSession = created
                lifecycleState = CallLifecycleState.RINGING
            }
            return TrackerDecision.NewSession(created)
        }
    }

    fun onNotificationRemoved(notificationKey: String): String? {
        synchronized(lock) {
            val current = activeSession ?: return null
            if (current.notificationKey == notificationKey && current.isVoip) {
                activeSession = null
                lifecycleState = CallLifecycleState.IDLE
                return current.sessionId
            }
            return null
        }
    }

    /** Ends an active session (cellular or VoIP) when its notification flips to ongoing/ended. */
    fun onNotificationNonRinging(notificationKey: String): String? {
        synchronized(lock) {
            val current = activeSession ?: return null
            if (current.notificationKey == notificationKey) {
                activeSession = null
                lifecycleState = CallLifecycleState.IDLE
                return current.sessionId
            }
            return null
        }
    }

    companion object {
        // Long enough to cover a full ring cycle (~45s) while preventing stale lockouts.
        private const val SESSION_MAX_AGE_MS = 60_000L
    }
}
