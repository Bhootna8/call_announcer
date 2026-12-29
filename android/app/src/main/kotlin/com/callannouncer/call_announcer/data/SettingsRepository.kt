package com.callannouncer.call_announcer.data

class SettingsRepository(
    private val settingsDao: AppSettingsDao,
) {
    suspend fun get(): AppSettingsEntity {
        return settingsDao.getSettings() ?: AppSettingsEntity()
    }

    suspend fun save(
        isMasterEnabled: Boolean,
        ttsLanguageTag: String,
        ttsSpeechRate: Double,
        respectSilentMode: Boolean,
        allowVipInSilent: Boolean,
        duckRingtoneEnabled: Boolean,
        bluetoothOnly: Boolean,
        maxAnnounceLoops: Int,
        voipEnabled: Boolean,
        kwsListenWindowMs: Int,
        kwsSensitivity: String,
        listenChimeEnabled: Boolean = true,
        unsavedNumberMode: String = "last_4",
    ): AppSettingsEntity {
        val current = get()
        val safeSensitivity = when (kwsSensitivity.trim().lowercase()) {
            "strict", "sensitive" -> kwsSensitivity.trim().lowercase()
            else -> "balanced"
        }
        val safeUnsavedMode = when (unsavedNumberMode.trim().lowercase()) {
            "full", "unknown" -> unsavedNumberMode.trim().lowercase()
            else -> "last_4"
        }
        val updated = current.copy(
            id = AppSettingsEntity.SINGLETON_ID,
            isMasterEnabled = isMasterEnabled,
            ttsLanguageTag = ttsLanguageTag.trim().ifEmpty { "en-IN" },
            ttsSpeechRate = ttsSpeechRate.coerceIn(0.6, 1.8),
            respectSilentMode = respectSilentMode,
            allowVipInSilent = allowVipInSilent,
            duckRingtoneEnabled = duckRingtoneEnabled,
            bluetoothOnly = bluetoothOnly,
            maxAnnounceLoops = maxAnnounceLoops.coerceIn(1, 3),
            voipEnabled = voipEnabled,
            kwsListenWindowMs = kwsListenWindowMs.coerceIn(2_000, 8_000),
            kwsSensitivity = safeSensitivity,
            listenChimeEnabled = listenChimeEnabled,
            unsavedNumberMode = safeUnsavedMode,
        )
        settingsDao.upsert(updated)
        return updated
    }

    suspend fun setMasterEnabled(enabled: Boolean): AppSettingsEntity {
        val updated = get().copy(
            id = AppSettingsEntity.SINGLETON_ID,
            isMasterEnabled = enabled,
        )
        settingsDao.upsert(updated)
        return updated
    }
}
