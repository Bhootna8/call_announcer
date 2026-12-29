package com.callannouncer.call_announcer.audio

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import com.callannouncer.call_announcer.data.AudioSnapshot
import com.callannouncer.call_announcer.data.AudioSnapshotStore
import com.callannouncer.call_announcer.logging.DiagnosticLogger

/**
 * Manages ringtone ducking/muting, audio focus, Bluetooth routing, and
 * crash-safe volume restoration (ADR-007).
 */
class AudioController(
    context: Context,
    private val snapshotStore: AudioSnapshotStore,
    val bluetoothRouter: BluetoothAudioRouter,
    private val logger: DiagnosticLogger,
) {
    private val appContext = context.applicationContext
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    @Volatile
    private var activeFocusRequest: AudioFocusRequest? = null

    fun getRingerMode(): DeviceRingerMode {
        return when (audioManager?.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> DeviceRingerMode.VIBRATE
            AudioManager.RINGER_MODE_SILENT -> DeviceRingerMode.SILENT
            else -> DeviceRingerMode.NORMAL
        }
    }

    fun hasDndAccess(): Boolean {
        return notificationManager?.isNotificationPolicyAccessGranted == true
    }

    fun hasPendingRestore(): Boolean = snapshotStore.load() != null

    /**
     * Builds TTS AudioAttributes decoupled from STREAM_RING (B2).
     * Uses USAGE_ALARM so announcements cut through MODE_RINGTONE / WhatsApp calls,
     * work even when STREAM_MUSIC speaker volume is 0 or ringer is VIBRATE, and
     * route to connected Bluetooth A2DP / wired headsets as well as speaker.
     */
    fun buildTtsAudioAttributes(@Suppress("UNUSED_PARAMETER") useHeadsetRoute: Boolean): AudioAttributes {
        return AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    /** Compact audio routing snapshot for diagnosing speaker-vs-headset issues. */
    @Suppress("DEPRECATION")
    fun diagnosticRouteSummary(ttsUsage: Int): String {
        val am = audioManager ?: return "am=null"
        val commType = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            am.communicationDevice?.type
        } else {
            null
        }
        val musicVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val musicMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val alarmVol = am.getStreamVolume(AudioManager.STREAM_ALARM)
        val alarmMax = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        return "mode=${am.mode} comm=${commType ?: "none"} a2dp=${am.isBluetoothA2dpOn} sco=${am.isBluetoothScoOn} usage=$ttsUsage mediaVol=$musicVol/$musicMax alarmVol=$alarmVol/$alarmMax"
    }

    /**
     * Requests transient ducking focus so background music lowers cleanly.
     * Logs failure explicitly (Android 17+ silent audio hardening check).
     */
    fun requestAnnouncementFocus(attributes: AudioAttributes): Boolean {
        val am = audioManager ?: return false
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { /* short transient announcement */ }
            .build()
        val result = am.requestAudioFocus(request)
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            activeFocusRequest = request
            return true
        }
        logger.info("Audio", "requestAudioFocus returned $result (normal while Telecom holds ring focus)")
        return false
    }

    /**
     * Persists the current STREAM_RING level synchronously before lowering it.
     * Returns true if the ringtone was ducked/muted.
     */
    fun duckRingtoneIfPermitted(sessionId: String): Boolean {
        val am = audioManager ?: return false
        if (getRingerMode() != DeviceRingerMode.NORMAL) {
            return false
        }

        val currentVol = am.getStreamVolume(AudioManager.STREAM_RING)
        val wasMuted = am.isStreamMute(AudioManager.STREAM_RING)
        if (currentVol <= 0 || wasMuted) {
            return false
        }

        // Guardrail B3: API 24+ throws SecurityException if muting STREAM_RING without DND access.
        if (!hasDndAccess()) {
            logger.warn(
                "Audio",
                "ERR_DND_DENIED: Cannot mute ringtone without DND access; speaking over ringtone",
                sessionId,
            )
            return false
        }

        // Guardrail B1 / ADR-007: Persist synchronously BEFORE changing volume.
        val snapshotSaved = snapshotStore.save(
            AudioSnapshot(
                originalRingVolume = currentVol,
                duckedRingVolume = 0,
                wasMuted = false,
                capturedAtMs = System.currentTimeMillis(),
            ),
        )
        if (!snapshotSaved) {
            logger.warn("Audio", "Failed to persist AudioSnapshot; skipping ringtone mute", sessionId)
            return false
        }

        return try {
            am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
            val afterVol = am.getStreamVolume(AudioManager.STREAM_RING)
            val snapshot = snapshotStore.load()
            if (snapshot != null) {
                snapshotStore.save(snapshot.copy(duckedRingVolume = afterVol))
            }
            logger.info("Audio", "Ducked STREAM_RING $currentVol -> $afterVol", sessionId)
            true
        } catch (e: SecurityException) {
            snapshotStore.clear()
            logger.warn("Audio", "ERR_DND_DENIED: adjustStreamVolume blocked (${e.message})", sessionId)
            false
        }
    }

    /**
     * Silences the ringer for the remainder of the current ringing call.
     * Persists snapshot first so IDLE/OFFHOOK/startup recovery always restores volume.
     */
    fun silenceRingerForCurrentCall(sessionId: String): Boolean {
        val am = audioManager ?: return false
        val ringerMode = getRingerMode()
        if (ringerMode != DeviceRingerMode.NORMAL) {
            logger.info("Audio", "Ringer already ${ringerMode.wireValue}; silencing loops only", sessionId)
            return true
        }
        val currentVol = am.getStreamVolume(AudioManager.STREAM_RING)
        if (currentVol <= 0 || am.isStreamMute(AudioManager.STREAM_RING)) {
            logger.info("Audio", "STREAM_RING already muted/0; silencing loops only", sessionId)
            return true
        }
        // Re-uses existing snapshot if already ducked by TTS so original volume is never lost!
        if (snapshotStore.load() != null) {
            return try {
                am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
                true
            } catch (e: SecurityException) {
                logger.warn("Audio", "ERR_DND_DENIED during silence: ${e.message}", sessionId)
                false
            }
        }
        return duckRingtoneIfPermitted(sessionId)
    }

    /**
     * Restores STREAM_RING between retry loops without tearing down the active
     * Bluetooth SCO communication route (avoids SCO stall on Loop 2).
     */
    fun restoreRingtoneOnly(reason: String, sessionId: String? = null, force: Boolean = false) {
        val am = audioManager
        val snapshot = snapshotStore.load()
        if (snapshot != null && am != null) {
            try {
                val currentVol = am.getStreamVolume(AudioManager.STREAM_RING)
                val currentlyMuted = am.isStreamMute(AudioManager.STREAM_RING)
                val userChangedManually =
                    !force && !currentlyMuted && currentVol != snapshot.duckedRingVolume && currentVol > 0

                if (userChangedManually) {
                    logger.info(
                        "Audio",
                        "Skipped ring restore ($reason): user moved volume to $currentVol",
                        sessionId,
                    )
                } else if (hasDndAccess() || !currentlyMuted) {
                    if (currentlyMuted && !snapshot.wasMuted) {
                        am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0)
                    }
                    if (snapshot.originalRingVolume > 0) {
                        am.setStreamVolume(AudioManager.STREAM_RING, snapshot.originalRingVolume, 0)
                    }
                    logger.info(
                        "Audio",
                        "AUDIO_RESTORED ($reason) STREAM_RING -> ${snapshot.originalRingVolume}",
                        sessionId,
                    )
                } else {
                    logger.warn(
                        "Audio",
                        "Cannot restore muted STREAM_RING ($reason): DND access missing",
                        sessionId,
                    )
                }
            } catch (e: SecurityException) {
                logger.warn("Audio", "Restore blocked ($reason): ${e.message}", sessionId)
            } finally {
                snapshotStore.clear()
            }
        } else if (snapshot != null) {
            snapshotStore.clear()
        }
    }

    /**
     * Always safe to call multiple times (finally, IDLE, app startup, manual restore).
     * Respects user override if they adjusted ring volume after ducking (B12).
     */
    fun restoreAll(reason: String, sessionId: String? = null, force: Boolean = false) {
        restoreRingtoneOnly(reason = reason, sessionId = sessionId, force = force)
        releaseFocusAndRouteOnly()
    }

    /** Clears headset routing and abandons audio focus without un-muting ringtone. */
    fun releaseFocusAndRouteOnly() {
        bluetoothRouter.clearRoute()
        val am = audioManager
        val focus = activeFocusRequest
        activeFocusRequest = null
        if (focus != null && am != null) {
            try {
                am.abandonAudioFocusRequest(focus)
            } catch (_: Throwable) {
                // Best effort.
            }
        }
    }

    /**
     * Plays a brief, crisp cue right before opening the voice-command mic window
     * so the user knows the exact moment to speak (zero extra audio assets).
     */
    fun playListenStartChime() {
        var tg: ToneGenerator? = null
        try {
            tg = ToneGenerator(AudioManager.STREAM_ALARM, 60)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
            Thread.sleep(100L)
        } catch (_: Throwable) {
            // Best-effort audio cue; never block KWS.
        } finally {
            runCatching { tg?.release() }
        }
    }

    /**
     * Called on Application.onCreate() to recover if a previous process kill left
     * the phone muted (ADR-007).
     */
    fun recoverIfStaleOnStartup() {
        if (snapshotStore.load() != null) {
            logger.warn("Audio", "Detected leftover AudioSnapshot on startup -> recovering volume")
            restoreAll(reason = "startup_crash_recovery", force = true)
        }
    }
}
