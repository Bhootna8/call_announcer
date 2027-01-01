package com.callannouncer.call_announcer.messaging

import com.callannouncer.call_announcer.audio.DeviceRingerMode
import com.callannouncer.call_announcer.data.AliasEntity
import com.callannouncer.call_announcer.data.AppSettingsEntity

sealed class MessageAnnounceDecision {
    data object Speak : MessageAnnounceDecision()
    data class Skip(val reason: String) : MessageAnnounceDecision()
}

/**
 * Enforces all privacy & anti-spam guardrails for optional message announcements.
 */
object MessageAnnouncementPolicy {

    fun evaluate(
        settings: AppSettingsEntity,
        message: ParsedMessageNotification,
        matchedAlias: AliasEntity?,
        ringerMode: DeviceRingerMode,
        hasHeadset: Boolean,
        isCallActive: Boolean,
        lastSpokenAtMs: Long?,
        nowMs: Long,
    ): MessageAnnounceDecision {
        if (!settings.messageAnnounceEnabled) {
            return MessageAnnounceDecision.Skip("Message announcements disabled")
        }
        if (isCallActive) {
            return MessageAnnounceDecision.Skip("Call active")
        }

        val allowedPackages = MessageNotificationParser.parseAllowedPackages(settings.messageAllowedApps)
        if (message.packageName !in allowedPackages) {
            return MessageAnnounceDecision.Skip("App not allowed: ${message.packageName}")
        }

        if (settings.messageHeadsetOnly && !hasHeadset) {
            return MessageAnnounceDecision.Skip("Headset not connected (headset-only mode)")
        }

        if (settings.respectSilentMode && ringerMode != DeviceRingerMode.NORMAL) {
            val vipBypass = settings.allowVipInSilent && (matchedAlias?.isVip == true)
            if (!vipBypass) {
                return MessageAnnounceDecision.Skip("Phone is in ${ringerMode.wireValue} mode")
            }
        }

        if (settings.messageMuteGroups && message.isGroup) {
            return MessageAnnounceDecision.Skip("Group chats muted")
        }

        if (settings.messageVipOnly) {
            if (matchedAlias == null) {
                return MessageAnnounceDecision.Skip("Sender not in selected callers")
            }
            if (!matchedAlias.isEnabled) {
                return MessageAnnounceDecision.Skip("Caller rule disabled")
            }
            if (!matchedAlias.readMessages) {
                return MessageAnnounceDecision.Skip("Caller message reading disabled")
            }
        } else if (matchedAlias != null && !matchedAlias.isEnabled) {
            return MessageAnnounceDecision.Skip("Caller rule disabled")
        }

        if (settings.messageSkipOtp && message.isSensitiveOtpOrBank) {
            return MessageAnnounceDecision.Skip("Sensitive OTP or bank alert skipped")
        }

        val cooldownMs = settings.messageCooldownSeconds.coerceIn(0, 120) * 1_000L
        if (lastSpokenAtMs != null && cooldownMs > 0L && (nowMs - lastSpokenAtMs) < cooldownMs) {
            return MessageAnnounceDecision.Skip("Cooldown active for ${message.conversationKey}")
        }

        return MessageAnnounceDecision.Speak
    }
}
