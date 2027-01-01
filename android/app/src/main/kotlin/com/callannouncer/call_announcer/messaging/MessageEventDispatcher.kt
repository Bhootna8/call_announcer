package com.callannouncer.call_announcer.messaging

import com.callannouncer.call_announcer.audio.AudioController
import com.callannouncer.call_announcer.data.AliasEntity
import com.callannouncer.call_announcer.data.AliasRepository
import com.callannouncer.call_announcer.data.MatchStrategy
import com.callannouncer.call_announcer.data.SettingsRepository
import com.callannouncer.call_announcer.data.SpokenTextSanitizer
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.pipeline.AnnouncementCoordinator
import com.callannouncer.call_announcer.telephony.CallLifecycleState
import com.callannouncer.call_announcer.telephony.CallSessionTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Matches incoming message notifications against saved callers, enforces
 * MessageAnnouncementPolicy guardrails + cooldown, and speaks through TTS.
 */
class MessageEventDispatcher(
    private val aliasRepository: AliasRepository,
    private val settingsRepository: SettingsRepository,
    private val audioController: AudioController,
    private val sessionTracker: CallSessionTracker,
    private val announcementCoordinator: AnnouncementCoordinator,
    private val logger: DiagnosticLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastSpokenByConversation = ConcurrentHashMap<String, Long>()

    fun handleIncomingMessage(message: ParsedMessageNotification) {
        scope.launch {
            val sessionId = "msg-${UUID.randomUUID().toString().take(8)}"
            val settings = settingsRepository.get()
            if (!settings.messageAnnounceEnabled) {
                return@launch
            }

            val matchedAlias = findMatchingAlias(message)
            val hasHeadset = audioController.bluetoothRouter.findConnectedHeadset() != null
            val ringerMode = audioController.getRingerMode()
            val isCallActive = sessionTracker.currentSession() != null ||
                sessionTracker.currentState() != CallLifecycleState.IDLE
            val nowMs = System.currentTimeMillis()
            val lastSpokenAt = lastSpokenByConversation[message.conversationKey]

            val decision = MessageAnnouncementPolicy.evaluate(
                settings = settings,
                message = message,
                matchedAlias = matchedAlias,
                ringerMode = ringerMode,
                hasHeadset = hasHeadset,
                isCallActive = isCallActive,
                lastSpokenAtMs = lastSpokenAt,
                nowMs = nowMs,
            )

            if (decision is MessageAnnounceDecision.Skip) {
                logger.info("MSG", "MSG_SKIPPED pkg=${message.packageName}: ${decision.reason}", sessionId)
                return@launch
            }

            lastSpokenByConversation[message.conversationKey] = nowMs
            val senderLabel = matchedAlias?.spokenAlias?.takeIf { it.isNotBlank() }
                ?: SpokenTextSanitizer.sanitize(message.senderName, fallback = message.senderName)
            val spokenText = MessageNotificationParser.buildSpokenText(
                senderLabel = senderLabel,
                groupTitle = message.groupTitle,
                isGroup = message.isGroup,
                body = message.body,
                readBody = settings.messageReadBody,
                languageTag = settings.ttsLanguageTag,
            )

            logger.info(
                "MSG",
                "MSG_SPEAK pkg=${message.packageName} group=${message.isGroup} readBody=${settings.messageReadBody} matched=${matchedAlias != null}",
                sessionId,
            )
            announcementCoordinator.announceForMessage(
                sessionId = sessionId,
                spokenText = spokenText,
                languageTag = settings.ttsLanguageTag,
                speechRate = settings.ttsSpeechRate,
                useHeadsetIfAvailable = hasHeadset,
            )
        }
    }

    private suspend fun findMatchingAlias(message: ParsedMessageNotification): AliasEntity? {
        if (!message.extractedPhone.isNullOrBlank()) {
            val byPhone = aliasRepository.lookupByNumber(message.extractedPhone)
            if (byPhone.strategy != MatchStrategy.NONE && byPhone.match != null) {
                return byPhone.match
            }
        }
        val byName = aliasRepository.lookupByVoipName(message.senderName)
        return if (byName.strategy != MatchStrategy.NONE) byName.match else null
    }
}
