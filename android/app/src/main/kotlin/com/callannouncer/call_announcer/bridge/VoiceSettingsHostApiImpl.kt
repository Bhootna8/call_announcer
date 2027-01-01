package com.callannouncer.call_announcer.bridge

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import com.callannouncer.call_announcer.audio.AudioController
import com.callannouncer.call_announcer.data.AppSettingsEntity
import com.callannouncer.call_announcer.data.SettingsRepository
import com.callannouncer.call_announcer.pigeons.FlutterError
import com.callannouncer.call_announcer.pigeons.VoiceCommandTestResult
import com.callannouncer.call_announcer.pigeons.VoiceEngineStatus
import com.callannouncer.call_announcer.pigeons.VoiceSettings
import com.callannouncer.call_announcer.pigeons.VoiceSettingsHostApi
import com.callannouncer.call_announcer.pipeline.AnnouncementCoordinator
import com.callannouncer.call_announcer.service.HandsFreeGuardService
import com.callannouncer.call_announcer.speech.KwsListenOutcome
import com.callannouncer.call_announcer.speech.TtsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VoiceSettingsHostApiImpl(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository,
    private val audioController: AudioController,
    private val ttsEngine: TtsEngine,
    private val announcementCoordinator: AnnouncementCoordinator,
    private val activityBridge: SetupActivityBridge,
) : VoiceSettingsHostApi {

    override suspend fun getSettings(): VoiceSettings = withContext(Dispatchers.IO) {
        settingsRepository.get().toPigeon()
    }

    override suspend fun saveSettings(settings: VoiceSettings): VoiceSettings =
        withContext(Dispatchers.IO) {
            settingsRepository.save(
                isMasterEnabled = settings.isMasterEnabled,
                ttsLanguageTag = settings.ttsLanguageTag,
                ttsSpeechRate = settings.ttsSpeechRate,
                respectSilentMode = settings.respectSilentMode,
                allowVipInSilent = settings.allowVipInSilent,
                duckRingtoneEnabled = settings.duckRingtoneEnabled,
                bluetoothOnly = settings.bluetoothOnly,
                maxAnnounceLoops = settings.maxAnnounceLoops.toInt(),
                voipEnabled = settings.voipEnabled,
                kwsListenWindowMs = settings.kwsListenWindowMs.toInt(),
                kwsSensitivity = settings.kwsSensitivity,
                listenChimeEnabled = settings.listenChimeEnabled,
                unsavedNumberMode = settings.unsavedNumberMode,
                messageAnnounceEnabled = settings.messageAnnounceEnabled,
                messageReadBody = settings.messageReadBody,
                messageHeadsetOnly = settings.messageHeadsetOnly,
                messageVipOnly = settings.messageVipOnly,
                messageSkipOtp = settings.messageSkipOtp,
                messageMuteGroups = settings.messageMuteGroups,
                messageCooldownSeconds = settings.messageCooldownSeconds.toInt(),
                messageAllowedApps = settings.messageAllowedApps,
            ).toPigeon()
        }

    override suspend fun getVoiceEngineStatus(): VoiceEngineStatus = withContext(Dispatchers.IO) {
        val settings = settingsRepository.get()
        val ttsStatus = ttsEngine.getStatus(settings.ttsLanguageTag)
        VoiceEngineStatus(
            ready = ttsStatus.ready,
            enginePackage = ttsStatus.enginePackage,
            availableLanguages = ttsStatus.availableLanguages,
            missingSelectedLanguage = ttsStatus.missingSelectedLanguage,
            connectedHeadsetName = audioController.bluetoothRouter.getConnectedHeadsetName(),
            ringerMode = audioController.getRingerMode().wireValue,
            pendingAudioRestore = audioController.hasPendingRestore(),
            handsFreeModeRunning = HandsFreeGuardService.isRunning,
        )
    }

    override suspend fun previewVoice(text: String, testRingtoneDuck: Boolean) {
        announcementCoordinator.previewVoice(
            spokenText = text.ifBlank { "Incoming call from Mom" },
            testRingtoneDuck = testRingtoneDuck,
        )
    }

    override suspend fun testVoiceCommand(
        windowMs: Long,
        sensitivity: String,
    ): VoiceCommandTestResult {
        val outcome = announcementCoordinator.testVoiceCommand(
            windowMs = windowMs.toInt(),
            sensitivity = sensitivity,
        )
        return outcome.toPigeon()
    }

    override suspend fun runEchoLoopTest(): VoiceCommandTestResult {
        return announcementCoordinator.runEchoLoopTest().toPigeon()
    }

    override suspend fun setHandsFreeModeEnabled(enabled: Boolean): Boolean {
        return if (enabled) {
            val started = HandsFreeGuardService.start(appContext)
            if (!started) {
                throw FlutterError(
                    "MIC_PERM_REQUIRED",
                    "Allow Microphone in Setup before turning on hands-free mode.",
                    null,
                )
            }
            true
        } else {
            HandsFreeGuardService.stop(appContext)
            false
        }
    }

    override suspend fun restoreAudioNow() {
        audioController.restoreAll(reason = "manual_user_restore", force = true)
    }

    override suspend fun openTtsInstallSettings() {
        val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            activityBridge.launchSettingsIntent(intent)
        } catch (_: Throwable) {
            val fallback = Intent("com.android.settings.TTS_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activityBridge.launchSettingsIntent(fallback)
        }
    }

    private fun AppSettingsEntity.toPigeon(): VoiceSettings = VoiceSettings(
        isMasterEnabled = isMasterEnabled,
        ttsLanguageTag = ttsLanguageTag,
        ttsSpeechRate = ttsSpeechRate,
        respectSilentMode = respectSilentMode,
        allowVipInSilent = allowVipInSilent,
        duckRingtoneEnabled = duckRingtoneEnabled,
        bluetoothOnly = bluetoothOnly,
        maxAnnounceLoops = maxAnnounceLoops.toLong(),
        voipEnabled = voipEnabled,
        kwsListenWindowMs = kwsListenWindowMs.toLong(),
        kwsSensitivity = kwsSensitivity,
        listenChimeEnabled = listenChimeEnabled,
        unsavedNumberMode = unsavedNumberMode,
        messageAnnounceEnabled = messageAnnounceEnabled,
        messageReadBody = messageReadBody,
        messageHeadsetOnly = messageHeadsetOnly,
        messageVipOnly = messageVipOnly,
        messageSkipOtp = messageSkipOtp,
        messageMuteGroups = messageMuteGroups,
        messageCooldownSeconds = messageCooldownSeconds.toLong(),
        messageAllowedApps = messageAllowedApps,
    )

    private fun KwsListenOutcome.toPigeon(): VoiceCommandTestResult = when (this) {
        is KwsListenOutcome.Detected -> VoiceCommandTestResult(
            status = "detected",
            command = command.spokenLabel,
            rawKeyword = rawKeyword,
            latencyMs = latencyMs,
            peakRms = peakRms,
            detail = "Heard \"${command.spokenLabel}\" in ${latencyMs}ms",
        )

        is KwsListenOutcome.Timeout -> VoiceCommandTestResult(
            status = "timeout",
            command = null,
            rawKeyword = null,
            latencyMs = latencyMs,
            peakRms = peakRms,
            detail = "No command heard during listen window",
        )

        is KwsListenOutcome.MicUnavailable -> VoiceCommandTestResult(
            status = "mic_unavailable",
            command = null,
            rawKeyword = null,
            latencyMs = 0L,
            peakRms = 0.0,
            detail = reason,
        )

        is KwsListenOutcome.Error -> VoiceCommandTestResult(
            status = "error",
            command = null,
            rawKeyword = null,
            latencyMs = 0L,
            peakRms = 0.0,
            detail = reason,
        )

        KwsListenOutcome.Cancelled -> VoiceCommandTestResult(
            status = "cancelled",
            command = null,
            rawKeyword = null,
            latencyMs = 0L,
            peakRms = 0.0,
            detail = "Listening cancelled",
        )
    }
}
