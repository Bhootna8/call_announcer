package com.callannouncer.call_announcer.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "aliases",
    indices = [
        Index(value = ["normalizedE164"], unique = false),
        Index(value = ["lastTenDigits"], unique = false),
        Index(value = ["voipDisplayName"], unique = false),
    ],
)
data class AliasEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val displayName: String,
    val spokenAlias: String,
    val rawPhoneNumber: String,
    val normalizedE164: String?,
    val lastTenDigits: String?,
    val voipDisplayName: String?,
    val isEnabled: Boolean = true,
    val isVip: Boolean = false,
    val readMessages: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    val isMasterEnabled: Boolean = true,
    val defaultRegionCode: String = "IN",
    val ttsLanguageTag: String = "en-IN",
    val ttsSpeechRate: Double = 1.0,
    val respectSilentMode: Boolean = true,
    val kwsListenWindowMs: Int = 4000,
    val kwsSensitivity: String = "balanced",
    val maxAnnounceLoops: Int = 2,
    val voipEnabled: Boolean = false,
    val allowVipInSilent: Boolean = false,
    val duckRingtoneEnabled: Boolean = true,
    val bluetoothOnly: Boolean = false,
    val listenChimeEnabled: Boolean = true,
    val unsavedNumberMode: String = "last_4",
    val messageAnnounceEnabled: Boolean = false,
    val messageReadBody: Boolean = false,
    val messageHeadsetOnly: Boolean = true,
    val messageVipOnly: Boolean = true,
    val messageSkipOtp: Boolean = true,
    val messageMuteGroups: Boolean = true,
    val messageCooldownSeconds: Int = 20,
    val messageAllowedApps: String = DEFAULT_MESSAGE_APPS,
) {
    companion object {
        const val SINGLETON_ID = 1
        const val DEFAULT_MESSAGE_APPS =
            "com.whatsapp,com.whatsapp.w4b,org.telegram.messenger,com.google.android.apps.messaging"
    }
}

@Entity(
    tableName = "diagnostic_logs",
    indices = [Index(value = ["timestampMs"])],
)
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMs: Long,
    val sessionId: String?,
    val tag: String,
    val level: String,
    val message: String,
)
