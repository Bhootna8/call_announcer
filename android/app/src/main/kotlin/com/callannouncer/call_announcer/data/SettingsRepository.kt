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
    ): AppSettingsEntity {
        val current = get()
        val safeSensitivity = when (kwsSensitivity.trim().lowercase()) {
            "strict", "sensitive" -> kwsSensitivity.trim().lowercase()
            else -> "balanced"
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
        )
        settingsDao.upsert(updated)
        return updated
    }
}
