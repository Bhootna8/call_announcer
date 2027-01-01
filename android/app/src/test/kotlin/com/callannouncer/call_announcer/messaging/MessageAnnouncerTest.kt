package com.callannouncer.call_announcer.messaging

import com.callannouncer.call_announcer.audio.DeviceRingerMode
import com.callannouncer.call_announcer.data.AliasEntity
import com.callannouncer.call_announcer.data.AppSettingsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageAnnouncerTest {

    private val momAlias = AliasEntity(
        id = 1L,
        displayName = "Mom",
        spokenAlias = "Mom",
        rawPhoneNumber = "+919876543210",
        normalizedE164 = "+919876543210",
        lastTenDigits = "9876543210",
        voipDisplayName = "mom",
        isEnabled = true,
        isVip = true,
        readMessages = true,
        createdAtMs = 0L,
        updatedAtMs = 0L,
    )

    private val baseSettings = AppSettingsEntity(
        messageAnnounceEnabled = true,
        messageReadBody = true,
        messageHeadsetOnly = true,
        messageVipOnly = true,
        messageSkipOtp = true,
        messageMuteGroups = true,
        messageCooldownSeconds = 20,
        messageAllowedApps = "com.whatsapp,org.telegram.messenger",
    )

    private val baseMessage = ParsedMessageNotification(
        packageName = "com.whatsapp",
        conversationKey = "wa:mom",
        senderName = "Mom",
        groupTitle = null,
        isGroup = false,
        body = "Reach home safely",
        extractedPhone = null,
        isSensitiveOtpOrBank = false,
    )

    @Test
    fun detectsOtpAndBankAlerts() {
        assertTrue(MessageNotificationParser.isSensitiveOtpOrBankAlert("Your OTP is 482910"))
        assertTrue(MessageNotificationParser.isSensitiveOtpOrBankAlert("Your verification code is 123456"))
        assertTrue(MessageNotificationParser.isSensitiveOtpOrBankAlert("Rs. 500 debited from A/C XX1234"))
        assertTrue(MessageNotificationParser.isSensitiveOtpOrBankAlert("Use code 9921 to sign in"))
        assertFalse(MessageNotificationParser.isSensitiveOtpOrBankAlert("Call me when you are free"))
    }

    @Test
    fun skipsSummaryOnlyText() {
        assertTrue(MessageNotificationParser.isSummaryOnlyText("3 new messages"))
        assertTrue(MessageNotificationParser.isSummaryOnlyText("2 messages from 2 chats"))
        assertFalse(MessageNotificationParser.isSummaryOnlyText("Are you coming?"))
    }

    @Test
    fun speaksWhenAllGuardrailsPass() {
        val decision = MessageAnnouncementPolicy.evaluate(
            settings = baseSettings,
            message = baseMessage,
            matchedAlias = momAlias,
            ringerMode = DeviceRingerMode.NORMAL,
            hasHeadset = true,
            isCallActive = false,
            lastSpokenAtMs = null,
            nowMs = 100_000L,
        )
        assertEquals(MessageAnnounceDecision.Speak, decision)
    }

    @Test
    fun skipsWhenHeadsetRequiredAndDisconnected() {
        val decision = MessageAnnouncementPolicy.evaluate(
            settings = baseSettings,
            message = baseMessage,
            matchedAlias = momAlias,
            ringerMode = DeviceRingerMode.NORMAL,
            hasHeadset = false,
            isCallActive = false,
            lastSpokenAtMs = null,
            nowMs = 100_000L,
        )
        assertTrue(decision is MessageAnnounceDecision.Skip)
    }

    @Test
    fun skipsWhenGroupMutedOrVipOnlyUnmatchedOrCooldownActive() {
        val groupMsg = baseMessage.copy(isGroup = true, groupTitle = "Family")
        assertTrue(
            MessageAnnouncementPolicy.evaluate(
                baseSettings, groupMsg, momAlias, DeviceRingerMode.NORMAL, true, false, null, 100_000L,
            ) is MessageAnnounceDecision.Skip,
        )

        val nonReader = momAlias.copy(readMessages = false)
        assertTrue(
            MessageAnnouncementPolicy.evaluate(
                baseSettings, baseMessage, nonReader, DeviceRingerMode.NORMAL, true, false, null, 100_000L,
            ) is MessageAnnounceDecision.Skip,
        )

        assertTrue(
            MessageAnnouncementPolicy.evaluate(
                baseSettings, baseMessage, momAlias, DeviceRingerMode.NORMAL, true, false, 90_000L, 100_000L,
            ) is MessageAnnounceDecision.Skip,
        )
    }

    @Test
    fun formatsEnglishAndHindiSpokenMessages() {
        assertEquals(
            "Message from Mom: Reach home safely",
            MessageNotificationParser.buildSpokenText("Mom", null, false, "Reach home safely", true, "en-IN"),
        )
        assertEquals(
            "Message from Mom",
            MessageNotificationParser.buildSpokenText("Mom", null, false, "Reach home safely", false, "en-IN"),
        )
        assertEquals(
            "Mom का मैसेज आया है",
            MessageNotificationParser.buildSpokenText("Mom", null, false, "Hello", false, "hi-IN"),
        )
    }
}
