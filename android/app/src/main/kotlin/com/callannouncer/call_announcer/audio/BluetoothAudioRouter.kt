package com.callannouncer.call_announcer.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.callannouncer.call_announcer.logging.DiagnosticLogger

/**
 * Modern Bluetooth / headset routing using setCommunicationDevice() (API 31+).
 * Never calls deprecated startBluetoothSco()/stopBluetoothSco()/setBluetoothScoOn().
 */
class BluetoothAudioRouter(
    context: Context,
    private val logger: DiagnosticLogger,
) {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var activeCommDeviceId: Int? = null

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val activeId = activeCommDeviceId ?: return
            if (removedDevices.any { it.id == activeId }) {
                logger.warn("Audio", "Connected headset disconnected mid-session; clearing route")
                clearRoute()
            }
        }
    }

    init {
        audioManager?.registerAudioDeviceCallback(
            deviceCallback,
            Handler(Looper.getMainLooper()),
        )
    }

    /**
     * Returns the preferred external headset/earbud device if connected.
     */
    fun findConnectedHeadset(): AudioDeviceInfo? {
        val am = audioManager ?: return null
        val devices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.availableCommunicationDevices
        } else {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }

        val preferredTypes = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
                add(AudioDeviceInfo.TYPE_HEARING_AID)
            }
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            add(AudioDeviceInfo.TYPE_USB_HEADSET)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }

        for (type in preferredTypes) {
            val match = devices.firstOrNull { it.type == type }
            if (match != null) return match
        }
        return null
    }

    fun getConnectedHeadsetName(): String? {
        val device = findConnectedHeadset() ?: return null
        val productName = device.productName?.toString()?.trim().orEmpty()
        if (productName.isNotEmpty()) return productName
        return when (device.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            -> "Wired headset"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
            else -> "Bluetooth headset"
        }
    }

    /**
     * Routes communication audio to a connected headset/earbud if available.
     * Returns true if an external communication route was requested AND allowed
     * (note: during MODE_RINGTONE, Android 12-15 ignores unprivileged SCO requests).
     */
    fun routeToHeadsetIfConnected(): Boolean {
        val am = audioManager ?: return false
        val device = findConnectedHeadset() ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }
        // Wired/USB headsets do not need SCO negotiation.
        val isBluetoothSco = device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        if (isBluetoothSco && am.mode != AudioManager.MODE_NORMAL) {
            // If the OS/Dialer already has SCO active on this headset, reuse it so
            // SherpaOnnxKwsEngine uses HEADSET mode (with automatic phone-MIC fallback on all-zero PCM).
            val alreadyOnHeadset = am.communicationDevice?.id == device.id
            if (alreadyOnHeadset) {
                logger.info(
                    "Audio",
                    "BT SCO already active on ${getConnectedHeadsetName()} (mode=${am.mode}); reusing headset route",
                )
                return true
            }
            logger.info(
                "Audio",
                "BT SCO unavailable while another app owns audio mode=${am.mode} -> using phone MIC",
            )
            return false
        }
        if (activeCommDeviceId == device.id) {
            return true
        }
        return try {
            val ok = am.setCommunicationDevice(device)
            if (ok) {
                activeCommDeviceId = device.id
                logger.info("Audio", "Routed to headset: ${getConnectedHeadsetName()} (type=${device.type})")
            } else {
                logger.warn("Audio", "setCommunicationDevice returned false for ${getConnectedHeadsetName()}")
            }
            ok
        } catch (e: SecurityException) {
            logger.warn("Audio", "Headset route denied: ${e.message}")
            false
        }
    }

    fun clearRoute() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activeCommDeviceId != null) {
            try {
                am.clearCommunicationDevice()
            } catch (_: Throwable) {
                // Best-effort restore.
            }
        }
        activeCommDeviceId = null
    }
}
