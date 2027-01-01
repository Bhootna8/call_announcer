package com.callannouncer.call_announcer.telephony

import com.callannouncer.call_announcer.data.AliasRepository
import com.callannouncer.call_announcer.data.PhoneNormalizer
import com.callannouncer.call_announcer.data.SpokenTextSanitizer
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.pipeline.AnnouncementCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Central coordinator for incoming call events.
 * Deduplicates signals, resolves aliases from Room DB, caches notification
 * PendingIntents for Phase 5 fallback actions, logs structured events, and
 * triggers AnnouncementCoordinator (Phase 3).
 */
class CallEventDispatcher(
    private val aliasRepository: AliasRepository,
    private val phoneNormalizer: PhoneNormalizer,
    private val sessionTracker: CallSessionTracker,
    private val announcementCoordinator: AnnouncementCoordinator,
    private val logger: DiagnosticLogger,
    private val audioModeProvider: (() -> Int)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeActions = ConcurrentHashMap<String, NotificationCallActions>()

    fun storeNotificationActions(actions: NotificationCallActions) {
        val existing = activeActions[actions.notificationKey]
        if (existing == null) {
            activeActions[actions.notificationKey] = actions
            return
        }
        activeActions[actions.notificationKey] = actions.copy(
            answerIntent = actions.answerIntent ?: existing.answerIntent,
            declineIntent = actions.declineIntent ?: existing.declineIntent,
            actionTitles = actions.actionTitles.ifEmpty { existing.actionTitles },
        )
    }

    fun getNotificationActions(
        notificationKey: String?,
        voipPackage: String? = null,
    ): NotificationCallActions? {
        val direct = notificationKey?.let { activeActions[it] }
        if (direct != null && (direct.answerIntent != null || direct.declineIntent != null)) {
            return direct
        }
        if (voipPackage != null) {
            val fallback = activeActions.values.lastOrNull {
                it.sourcePackage == voipPackage &&
                    (it.answerIntent != null || it.declineIntent != null)
            }
            if (fallback != null) return fallback
        }
        return direct
    }

    fun onLifecycleStateChanged(newState: CallLifecycleState) {
        val (prev, sessionId) = sessionTracker.onLifecycleStateChanged(newState)
        if (prev != newState) {
            logger.info("Telephony", "State $prev -> $newState", sessionId)
        }
        if (newState == CallLifecycleState.OFFHOOK) {
            announcementCoordinator.cancelActive("call_answered_offhook")
        } else if (newState == CallLifecycleState.IDLE) {
            announcementCoordinator.cancelActive("call_ended_idle")
            activeActions.clear()
        }
    }

    fun onNotificationRemoved(notificationKey: String) {
        activeActions.remove(notificationKey)
        val endedSessionId = sessionTracker.onNotificationRemoved(notificationKey)
        if (endedSessionId != null) {
            logger.info("NLS", "VoIP call notification removed -> session ended", endedSessionId)
            announcementCoordinator.cancelActive("voip_notification_removed")
        }
    }

    fun onNotificationNonRinging(notificationKey: String) {
        activeActions.remove(notificationKey)
        val endedSessionId = sessionTracker.onNotificationNonRinging(notificationKey)
        if (endedSessionId != null) {
            logger.info("NLS", "Call notification became non-ringing -> session ended", endedSessionId)
            announcementCoordinator.cancelActive("notification_non_ringing")
        }
    }

    fun handleIncoming(event: IncomingCallEvent, extraContext: String = "") {
        reconcileStaleOffhookIfIdle(event)
        val decision = sessionTracker.onIncomingEvent(event)
        val maskedNum = phoneNormalizer.maskForLog(event.rawNumber)
        val safeTitle = event.displayTitle
            ?.let { SpokenTextSanitizer.sanitize(it, "") }
            ?.takeIf { it.isNotEmpty() }

        when (decision) {
            is TrackerDecision.IgnoredCallWaiting -> {
                logger.info(
                    "Pipeline",
                    "Ignored call-waiting event from ${event.source.name} (active call in progress)",
                    decision.activeSessionId,
                )
            }

            is TrackerDecision.IgnoredDuplicate -> {
                logger.info(
                    "Pipeline",
                    "Deduped ${event.source.name}: ${decision.reason}",
                    decision.sessionId,
                )
            }

            is TrackerDecision.Enriched -> {
                val s = decision.session
                logger.info(
                    "Pipeline",
                    "Enriched session from ${event.source.name} num=$maskedNum title=${safeTitle ?: "-"} $extraContext",
                    s.sessionId,
                )
                resolveAndAnnounce(s, isSimulated = event.source == CallSource.SIMULATOR)
            }

            is TrackerDecision.NewSession -> {
                val s = decision.session
                logger.info(
                    "Pipeline",
                    "CALL_DETECTED src=${event.source.name} voip=${event.isVoip} num=$maskedNum title=${safeTitle ?: "-"} $extraContext",
                    s.sessionId,
                )
                resolveAndAnnounce(s, isSimulated = event.source == CallSource.SIMULATOR)
            }
        }
    }

    /**
     * Self-heals missed CALL_STATE_IDLE callbacks (known OEM quirk on Motorola Android 15/16)
     * by checking live AudioManager.mode before dropping an incoming call as call-waiting.
     */
    private fun reconcileStaleOffhookIfIdle(event: IncomingCallEvent) {
        if (event.source == CallSource.SIMULATOR) return
        if (sessionTracker.currentState() != CallLifecycleState.OFFHOOK) return
        val mode = audioModeProvider?.invoke() ?: return
        val isActuallyInCall = mode == android.media.AudioManager.MODE_IN_CALL ||
            mode == android.media.AudioManager.MODE_IN_COMMUNICATION
        if (!isActuallyInCall) {
            val (_, endedId) = sessionTracker.onLifecycleStateChanged(CallLifecycleState.IDLE)
            logger.warn(
                "Telephony",
                "Reconciled stale OFFHOOK -> IDLE (audioMode=$mode)",
                endedId,
            )
            activeActions.clear()
        }
    }

    private fun resolveAndAnnounce(session: ActiveCallSession, isSimulated: Boolean) {
        scope.launch {
            try {
                val numberOutcome = session.rawNumber?.let { aliasRepository.lookupByNumber(it) }
                val outcome = if (numberOutcome?.match != null) {
                    numberOutcome
                } else {
                    aliasRepository.lookupByVoipName(session.displayTitle)
                }

                val matched = outcome.match
                val callerEnabled = matched?.isEnabled ?: true
                val spokenText = when {
                    matched != null && matched.isEnabled -> matched.spokenAlias
                    matched != null && !matched.isEnabled -> "<muted alias: ${matched.displayName}>"
                    session.presentation == CallPresentation.RESTRICTED -> "Private caller"
                    session.presentation == CallPresentation.UNKNOWN -> "Unknown number"
                    !session.displayTitle.isNullOrBlank() -> SpokenTextSanitizer.sanitize(session.displayTitle)
                    else -> "Unknown caller"
                }

                logger.info(
                    "Alias",
                    "MATCH strategy=${outcome.strategy.wireValue} vip=${matched?.isVip ?: false} enabled=$callerEnabled -> \"$spokenText\"",
                    session.sessionId,
                )

                if (callerEnabled) {
                    val isOffhook = !isSimulated &&
                        sessionTracker.currentState() == CallLifecycleState.OFFHOOK
                    announcementCoordinator.announceForIncomingCall(
                        sessionId = session.sessionId,
                        spokenText = spokenText,
                        isCallerEnabled = true,
                        isVip = matched?.isVip ?: false,
                        isVoip = session.isVoip,
                        isOffhook = isOffhook,
                        isSimulated = isSimulated,
                        isMatchedAlias = matched != null,
                        actionsProvider = {
                            getNotificationActions(
                                notificationKey = session.notificationKey,
                                voipPackage = session.voipPackage,
                            )
                        },
                    )
                }
            } catch (e: Throwable) {
                logger.error("Alias", "Lookup/announce failed: ${e.message}", session.sessionId)
            }
        }
    }
}
