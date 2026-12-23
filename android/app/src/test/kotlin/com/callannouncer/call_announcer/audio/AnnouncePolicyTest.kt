package com.callannouncer.call_announcer.audio

import com.callannouncer.call_announcer.data.AppSettingsEntity
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncePolicyTest {
    private val defaultSettings = AppSettingsEntity(
        isMasterEnabled = true,
        respectSilentMode = true,
        allowVipInSilent = false,
        bluetoothOnly = false,
        voipEnabled = false,
    )

    @Test
    fun `allows normal call when settings permit`() {
        val result = AnnouncePolicy.evaluate(
            settings = defaultSettings,
            ringerMode = DeviceRingerMode.NORMAL,
            isCallerEnabled = true,
            isVip = false,
            isVoip = false,
            hasHeadset = false,
            isOffhook = false,
        )
        assertTrue(result is AnnounceDecision.Allow)
    }

    @Test
    fun `skips when master disabled or offhook`() {
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings.copy(isMasterEnabled = false),
                ringerMode = DeviceRingerMode.NORMAL,
                isCallerEnabled = true,
                isVip = true,
                isVoip = false,
                hasHeadset = true,
                isOffhook = false,
            ) is AnnounceDecision.Skip,
        )
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings,
                ringerMode = DeviceRingerMode.NORMAL,
                isCallerEnabled = true,
                isVip = true,
                isVoip = false,
                hasHeadset = true,
                isOffhook = true,
            ) is AnnounceDecision.Skip,
        )
    }

    @Test
    fun `respects vibrate mode unless VIP override or headset connected`() {
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings,
                ringerMode = DeviceRingerMode.VIBRATE,
                isCallerEnabled = true,
                isVip = true,
                isVoip = false,
                hasHeadset = false,
                isOffhook = false,
            ) is AnnounceDecision.Skip,
        )
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings.copy(allowVipInSilent = true),
                ringerMode = DeviceRingerMode.VIBRATE,
                isCallerEnabled = true,
                isVip = true,
                isVoip = false,
                hasHeadset = false,
                isOffhook = false,
            ) is AnnounceDecision.Allow,
        )
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings,
                ringerMode = DeviceRingerMode.SILENT,
                isCallerEnabled = true,
                isVip = false,
                isVoip = false,
                hasHeadset = true,
                isOffhook = false,
            ) is AnnounceDecision.Allow,
        )
    }

    @Test
    fun `enforces bluetooth-only and voip toggles`() {
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings.copy(bluetoothOnly = true),
                ringerMode = DeviceRingerMode.NORMAL,
                isCallerEnabled = true,
                isVip = false,
                isVoip = false,
                hasHeadset = false,
                isOffhook = false,
            ) is AnnounceDecision.Skip,
        )
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings.copy(voipEnabled = false),
                ringerMode = DeviceRingerMode.NORMAL,
                isCallerEnabled = true,
                isVip = false,
                isVoip = true,
                hasHeadset = false,
                isOffhook = false,
            ) is AnnounceDecision.Skip,
        )
        assertTrue(
            AnnouncePolicy.evaluate(
                settings = defaultSettings.copy(voipEnabled = true),
                ringerMode = DeviceRingerMode.NORMAL,
                isCallerEnabled = true,
                isVip = false,
                isVoip = true,
                hasHeadset = false,
                isOffhook = false,
            ) is AnnounceDecision.Allow,
        )
    }
}
