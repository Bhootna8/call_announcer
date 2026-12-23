package com.callannouncer.call_announcer.bridge

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import com.callannouncer.call_announcer.pigeons.DeviceEnvironment
import com.callannouncer.call_announcer.pigeons.SystemHostApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Baseline Pigeon host implementation for Phase 0 environment & Moto G16 discovery.
 */
class SystemHostApiImpl(
    private val appContext: Context,
) : SystemHostApi {

    override suspend fun getDeviceEnvironment(): DeviceEnvironment = withContext(Dispatchers.IO) {
        val telecomManager =
            appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        val defaultDialer = try {
            telecomManager?.defaultDialerPackage
        } catch (_: SecurityException) {
            null
        }

        val ttsIntent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.queryIntentServices(
                ttsIntent,
                PackageManager.ResolveInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.queryIntentServices(ttsIntent, 0)
        }
        val ttsEngines = resolveInfos
            .mapNotNull { info -> info.serviceInfo?.packageName }
            .distinct()
            .sorted()

        DeviceEnvironment(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT.toLong(),
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            packageName = appContext.packageName,
            defaultDialerPackage = defaultDialer,
            ttsEngines = ttsEngines,
        )
    }
}
