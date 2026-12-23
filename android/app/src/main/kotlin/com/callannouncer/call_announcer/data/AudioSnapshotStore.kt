package com.callannouncer.call_announcer.data

import android.content.Context

/**
 * Persisted snapshot of ringer audio state before ducking/muting.
 *
 * Uses synchronous commit() intentionally so a sudden process kill cannot lose
 * the user's original ring volume (see ENGINEERING_GUARDRAILS.md ADR-007).
 */
data class AudioSnapshot(
    val originalRingVolume: Int,
    val duckedRingVolume: Int,
    val wasMuted: Boolean,
    val capturedAtMs: Long,
)

class AudioSnapshotStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun save(snapshot: AudioSnapshot): Boolean {
        return prefs.edit()
            .putBoolean(KEY_ACTIVE, true)
            .putInt(KEY_ORIGINAL_RING_VOL, snapshot.originalRingVolume)
            .putInt(KEY_DUCKED_RING_VOL, snapshot.duckedRingVolume)
            .putBoolean(KEY_WAS_MUTED, snapshot.wasMuted)
            .putLong(KEY_CAPTURED_AT_MS, snapshot.capturedAtMs)
            .commit()
    }

    fun load(): AudioSnapshot? {
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return null
        return AudioSnapshot(
            originalRingVolume = prefs.getInt(KEY_ORIGINAL_RING_VOL, -1),
            duckedRingVolume = prefs.getInt(KEY_DUCKED_RING_VOL, -1),
            wasMuted = prefs.getBoolean(KEY_WAS_MUTED, false),
            capturedAtMs = prefs.getLong(KEY_CAPTURED_AT_MS, 0L),
        )
    }

    fun clear(): Boolean {
        return prefs.edit()
            .putBoolean(KEY_ACTIVE, false)
            .remove(KEY_ORIGINAL_RING_VOL)
            .remove(KEY_DUCKED_RING_VOL)
            .remove(KEY_WAS_MUTED)
            .remove(KEY_CAPTURED_AT_MS)
            .commit()
    }

    companion object {
        private const val PREFS_NAME = "call_announcer_audio_snapshot"
        private const val KEY_ACTIVE = "active"
        private const val KEY_ORIGINAL_RING_VOL = "original_ring_vol"
        private const val KEY_DUCKED_RING_VOL = "ducked_ring_vol"
        private const val KEY_WAS_MUTED = "was_muted"
        private const val KEY_CAPTURED_AT_MS = "captured_at_ms"
    }
}
