package com.callannouncer.call_announcer.audio

import com.callannouncer.call_announcer.data.AppSettingsEntity

enum class DeviceRingerMode(val wireValue: String) {
    NORMAL("normal"),
    VIBRATE("vibrate"),
    SILENT("silent"),
}

sealed interface AnnounceDecision {
    data object Allow : AnnounceDecision
    data class Skip(val reason: String) : AnnounceDecision
}

/**
 * Pure-Kotlin announcement policy engine (unit-tested on JVM).
 */
object AnnouncePolicy {
    fun evaluate(
        settings: AppSettingsEntity,
        ringerMode: DeviceRingerMode,
        isCallerEnabled: Boolean,
        isVip: Boolean,
        isVoip: Boolean,
        hasHeadset: Boolean,
        isOffhook: Boolean,
    ): AnnounceDecision {
        if (!settings.isMasterEnabled) {
            return AnnounceDecision.Skip("Master switch is off")
        }
        if (isOffhook) {
            return AnnounceDecision.Skip("Call already in progress")
        }
        if (!isCallerEnabled) {
            return AnnounceDecision.Skip("Caller announcements turned off")
        }
        if (isVoip && !settings.voipEnabled) {
            return AnnounceDecision.Skip("App calls (WhatsApp/Telegram) disabled")
        }
        if (settings.bluetoothOnly && !hasHeadset) {
            return AnnounceDecision.Skip("Headset-only mode active and no headset connected")
        }
        if (ringerMode != DeviceRingerMode.NORMAL && settings.respectSilentMode) {
            val vipOverride = isVip && settings.allowVipInSilent
            if (!vipOverride && !hasHeadset) {
                return AnnounceDecision.Skip("Phone is on ${ringerMode.wireValue}")
            }
        }
        return AnnounceDecision.Allow
    }
}
