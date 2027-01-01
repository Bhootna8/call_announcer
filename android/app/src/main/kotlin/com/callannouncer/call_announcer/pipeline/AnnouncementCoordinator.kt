package com.callannouncer.call_announcer.pipeline

import com.callannouncer.call_announcer.actions.CallActionExecutor
import com.callannouncer.call_announcer.audio.AnnounceDecision
import com.callannouncer.call_announcer.audio.AnnouncePolicy
import com.callannouncer.call_announcer.audio.AudioController
import com.callannouncer.call_announcer.data.SettingsRepository
import com.callannouncer.call_announcer.data.SpokenTextSanitizer
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.speech.KwsListenOutcome
import com.callannouncer.call_announcer.speech.SherpaOnnxKwsEngine
import com.callannouncer.call_announcer.speech.TtsEngine
import com.callannouncer.call_announcer.telephony.NotificationCallActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Full half-duplex call pipeline:
 * snapshot -> duck -> settle -> BT route -> TTS -> 250ms echo cooldown -> KWS
 * -> CallActionExecutor (Answer / Silence / Reject) -> repeat up to maxLoops -> ALWAYS restore.
 */
class AnnouncementCoordinator(
    private val settingsRepository: SettingsRepository,
    private val audioController: AudioController,
    private val ttsEngine: TtsEngine,
    private val kwsEngine: SherpaOnnxKwsEngine,
    private val callActionExecutor: CallActionExecutor,
    private val logger: DiagnosticLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()

    @Volatile
    private var activeJob: Job? = null

    fun cancelActive(reason: String) {
        activeJob?.cancel()
        activeJob = null
        ttsEngine.stop()
        audioController.restoreAll(reason = reason)
    }

    fun announceForIncomingCall(
        sessionId: String,
        spokenText: String,
        isCallerEnabled: Boolean,
        isVip: Boolean,
        isVoip: Boolean,
        isOffhook: Boolean,
        isSimulated: Boolean,
        isMatchedAlias: Boolean = false,
        actionsProvider: () -> NotificationCallActions?,
    ) {
        activeJob?.cancel()
        activeJob = scope.launch {
            val settings = settingsRepository.get()
            val hasHeadset = audioController.bluetoothRouter.findConnectedHeadset() != null
            val ringerMode = audioController.getRingerMode()

            val decision = AnnouncePolicy.evaluate(
                settings = settings,
                ringerMode = ringerMode,
                isCallerEnabled = isCallerEnabled,
                isVip = isVip,
                isVoip = isVoip,
                hasHeadset = hasHeadset,
                isOffhook = isOffhook,
            )
            if (decision is AnnounceDecision.Skip) {
                logger.info("Pipeline", "ANNOUNCE_SKIPPED: ${decision.reason}", sessionId)
                return@launch
            }

            val effectiveSpokenText = if (!isMatchedAlias) {
                SpokenTextSanitizer.formatUnsavedNumber(spokenText, settings.unsavedNumberMode)
            } else {
                spokenText
            }
            val maxLoops = if (isSimulated) 1 else settings.maxAnnounceLoops.coerceIn(1, 3)
            runCallLoop(
                sessionId = sessionId,
                spokenText = effectiveSpokenText,
                languageTag = settings.ttsLanguageTag,
                speechRate = settings.ttsSpeechRate,
                duckRingtone = settings.duckRingtoneEnabled,
                useHeadsetIfAvailable = hasHeadset,
                listenWindowMs = settings.kwsListenWindowMs,
                kwsSensitivity = settings.kwsSensitivity,
                listenChimeEnabled = settings.listenChimeEnabled,
                maxLoops = maxLoops,
                isVoip = isVoip,
                isSimulated = isSimulated,
                actionsProvider = actionsProvider,
            )
        }
    }

    fun announceForMessage(
        sessionId: String,
        spokenText: String,
        languageTag: String,
        speechRate: Double,
        useHeadsetIfAvailable: Boolean,
    ) {
        scope.launch {
            runSinglePass(
                sessionId = sessionId,
                spokenText = spokenText,
                languageTag = languageTag,
                speechRate = speechRate,
                duckRingtone = false,
                useHeadsetIfAvailable = useHeadsetIfAvailable,
                listenWindowMs = 0,
                kwsSensitivity = "balanced",
                listenChimeEnabled = false,
                restoreAtEnd = true,
            )
        }
    }

    suspend fun previewVoice(spokenText: String, testRingtoneDuck: Boolean) {
        val settings = settingsRepository.get()
        val hasHeadset = audioController.bluetoothRouter.findConnectedHeadset() != null
        runSinglePass(
            sessionId = "preview",
            spokenText = spokenText,
            languageTag = settings.ttsLanguageTag,
            speechRate = settings.ttsSpeechRate,
            duckRingtone = testRingtoneDuck,
            useHeadsetIfAvailable = hasHeadset,
            listenWindowMs = 0,
            kwsSensitivity = settings.kwsSensitivity,
            listenChimeEnabled = false,
            restoreAtEnd = true,
        )
    }

    suspend fun testVoiceCommand(windowMs: Int, sensitivity: String): KwsListenOutcome {
        val settings = settingsRepository.get()
        val hasHeadset = audioController.bluetoothRouter.findConnectedHeadset() != null
        return sessionMutex.withLock {
            val routed = if (hasHeadset) {
                audioController.bluetoothRouter.routeToHeadsetIfConnected()
            } else {
                false
            }
            try {
                if (routed) delay(BT_SETTLE_DELAY_MS)
                if (settings.listenChimeEnabled) {
                    audioController.playListenStartChime()
                    delay(CHIME_SETTLE_DELAY_MS)
                }
                kwsEngine.listenOnce(
                    windowMs = windowMs,
                    sensitivityKey = sensitivity,
                    sessionId = "kws-test",
                    useHeadsetMic = routed,
                    enableEchoCanceler = false,
                    onFallbackToPhoneMic = { audioController.bluetoothRouter.clearRoute() },
                )
            } finally {
                withContext(NonCancellable) {
                    audioController.bluetoothRouter.clearRoute()
                }
            }
        }
    }

    suspend fun runEchoLoopTest(): KwsListenOutcome {
        val settings = settingsRepository.get()
        val hasHeadset = audioController.bluetoothRouter.findConnectedHeadset() != null
        return runSinglePass(
            sessionId = "echo-test",
            spokenText = "Pick up, answer, silence, reject",
            languageTag = settings.ttsLanguageTag,
            speechRate = settings.ttsSpeechRate,
            duckRingtone = false,
            useHeadsetIfAvailable = hasHeadset,
            listenWindowMs = 4_000,
            kwsSensitivity = settings.kwsSensitivity,
            listenChimeEnabled = settings.listenChimeEnabled,
            restoreAtEnd = true,
        ) ?: KwsListenOutcome.Cancelled
    }

    private suspend fun runCallLoop(
        sessionId: String,
        spokenText: String,
        languageTag: String,
        speechRate: Double,
        duckRingtone: Boolean,
        useHeadsetIfAvailable: Boolean,
        listenWindowMs: Int,
        kwsSensitivity: String,
        listenChimeEnabled: Boolean,
        maxLoops: Int,
        isVoip: Boolean,
        isSimulated: Boolean,
        actionsProvider: () -> NotificationCallActions?,
    ) {
        var keepRingMuted = false
        try {
            for (loopIndex in 1..maxLoops) {
                coroutineContext.ensureActive()
                val outcome = runSinglePass(
                    sessionId = sessionId,
                    spokenText = spokenText,
                    languageTag = languageTag,
                    speechRate = speechRate,
                    duckRingtone = duckRingtone,
                    useHeadsetIfAvailable = useHeadsetIfAvailable,
                    listenWindowMs = listenWindowMs,
                    kwsSensitivity = kwsSensitivity,
                    listenChimeEnabled = listenChimeEnabled,
                    restoreAtEnd = false,
                )

                if (outcome is KwsListenOutcome.Detected) {
                    val result = callActionExecutor.execute(
                        command = outcome.command,
                        isVoip = isVoip,
                        notificationActions = actionsProvider(),
                        sessionId = sessionId,
                        isSimulated = isSimulated,
                    )
                    keepRingMuted = result.keepRingMutedUntilIdle
                    return
                }

                if (outcome is KwsListenOutcome.Cancelled) {
                    return
                }

                if (loopIndex < maxLoops) {
                    // Release SCO/focus and un-duck ringtone so Loop 2 TTS can use A2DP cleanly.
                    audioController.restoreAll(reason = "between_loops", sessionId = sessionId)
                    delay(BETWEEN_LOOPS_RING_MS)
                }
            }
        } finally {
            withContext(NonCancellable) {
                if (keepRingMuted) {
                    // Clear headset/focus only; IDLE will restore ringtone volume.
                    audioController.releaseFocusAndRouteOnly()
                } else {
                    audioController.restoreAll(reason = "call_loop_complete", sessionId = sessionId)
                }
            }
        }
    }

    private suspend fun runSinglePass(
        sessionId: String,
        spokenText: String,
        languageTag: String,
        speechRate: Double,
        duckRingtone: Boolean,
        useHeadsetIfAvailable: Boolean,
        listenWindowMs: Int,
        kwsSensitivity: String,
        listenChimeEnabled: Boolean,
        restoreAtEnd: Boolean,
    ): KwsListenOutcome? = sessionMutex.withLock {
        var didDuck = false
        try {
            if (duckRingtone) {
                didDuck = audioController.duckRingtoneIfPermitted(sessionId)
            }
            // Play TTS over USAGE_MEDIA (Bluetooth A2DP / wired / speaker) WITHOUT
            // forcing Bluetooth SCO beforehand, so MODE_RINGTONE won't redirect it to speaker.
            val attrs = audioController.buildTtsAudioAttributes(useHeadsetRoute = useHeadsetIfAvailable)
            audioController.requestAnnouncementFocus(attrs)
            logger.info("Audio", "TTS_ROUTE ${audioController.diagnosticRouteSummary(attrs.usage)}", sessionId)

            delay(SPEAKER_SETTLE_DELAY_MS)

            ttsEngine.speakAndAwait(
                rawText = spokenText,
                languageTag = languageTag,
                speechRate = speechRate,
                audioAttributes = attrs,
                sessionId = sessionId,
                formatAsCallAnnouncement = sessionId != "preview" &&
                    sessionId != "echo-test" &&
                    !sessionId.startsWith("msg-"),
            )

            if (listenWindowMs > 0) {
                val routedHeadset = if (useHeadsetIfAvailable) {
                    audioController.bluetoothRouter.routeToHeadsetIfConnected()
                } else {
                    false
                }
                delay(if (routedHeadset) BT_SETTLE_DELAY_MS else ECHO_COOLDOWN_DELAY_MS)
                if (listenChimeEnabled) {
                    audioController.playListenStartChime()
                    delay(CHIME_SETTLE_DELAY_MS)
                }
                return@withLock kwsEngine.listenOnce(
                    windowMs = listenWindowMs,
                    sensitivityKey = kwsSensitivity,
                    sessionId = sessionId,
                    useHeadsetMic = routedHeadset,
                    enableEchoCanceler = !routedHeadset,
                    onFallbackToPhoneMic = { audioController.bluetoothRouter.clearRoute() },
                )
            }
            return@withLock null
        } finally {
            if (restoreAtEnd) {
                withContext(NonCancellable) {
                    if (didDuck) delay(RESTORE_TAIL_DELAY_MS)
                    audioController.restoreAll(reason = "announce_complete", sessionId = sessionId)
                }
            }
        }
    }

    companion object {
        private const val SPEAKER_SETTLE_DELAY_MS = 150L
        private const val BT_SETTLE_DELAY_MS = 450L
        private const val ECHO_COOLDOWN_DELAY_MS = 250L
        private const val CHIME_SETTLE_DELAY_MS = 100L
        private const val BETWEEN_LOOPS_RING_MS = 1_500L
        private const val RESTORE_TAIL_DELAY_MS = 120L
    }
}
