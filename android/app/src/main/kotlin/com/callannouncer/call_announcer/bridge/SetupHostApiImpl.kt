package com.callannouncer.call_announcer.bridge

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.pigeons.PermissionHealth
import com.callannouncer.call_announcer.pigeons.SetupHostApi
import com.callannouncer.call_announcer.telephony.CallNotificationListenerService
import com.callannouncer.call_announcer.telephony.CallStateMonitor

interface SetupActivityBridge {
    suspend fun requestCallScreeningRole(): Boolean
    suspend fun requestPhase2Permissions()
    suspend fun requestMicrophonePermission()
    suspend fun requestAnswerPhoneCallsPermission()
    fun launchSettingsIntent(intent: Intent)
}

class SetupHostApiImpl(
    private val appContext: Context,
    private val callStateMonitor: CallStateMonitor,
    private val logger: DiagnosticLogger,
    private val activityBridge: SetupActivityBridge,
) : SetupHostApi {

    override suspend fun getPermissionHealth(): PermissionHealth {
        callStateMonitor.ensureRegistered()
        return buildHealthSnapshot()
    }

    override suspend fun requestCallScreeningRole(): Boolean {
        return activityBridge.requestCallScreeningRole()
    }

    override suspend fun requestPhase2Permissions(): PermissionHealth {
        activityBridge.requestPhase2Permissions()
        callStateMonitor.ensureRegistered()
        return buildHealthSnapshot()
    }

    override suspend fun requestMicrophonePermission(): PermissionHealth {
        activityBridge.requestMicrophonePermission()
        return buildHealthSnapshot()
    }

    override suspend fun requestAnswerPhoneCallsPermission(): PermissionHealth {
        activityBridge.requestAnswerPhoneCallsPermission()
        return buildHealthSnapshot()
    }

    override suspend fun openNotificationListenerSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activityBridge.launchSettingsIntent(intent)
    }

    override suspend fun openDndPolicySettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activityBridge.launchSettingsIntent(intent)
    }

    override suspend fun openBatteryOptimizationSettings() {
        val hasDirectPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        ) == PackageManager.PERMISSION_GRANTED

        if (hasDirectPerm) {
            val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                activityBridge.launchSettingsIntent(directIntent)
                return
            } catch (_: Throwable) {
                // Fall through to generic battery settings list.
            }
        }

        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            activityBridge.launchSettingsIntent(listIntent)
        } catch (_: Throwable) {
            openAppInfoSettings()
        }
    }

    override suspend fun openAppInfoSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${appContext.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activityBridge.launchSettingsIntent(intent)
    }

    override suspend fun requestNotificationListenerRebind() {
        try {
            val component = ComponentName(appContext, CallNotificationListenerService::class.java)
            NotificationListenerService.requestRebind(component)
            logger.info("NLS", "Reconnect check requested (Android keeps it bound if already active)")
        } catch (e: Throwable) {
            logger.warn("NLS", "Reconnect request failed: ${e.message}")
        }
    }

    private fun buildHealthSnapshot(): PermissionHealth {
        val roleManager = appContext.getSystemService(RoleManager::class.java)
        val roleHeld = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true

        val enabledNlsPackages = NotificationManagerCompat.getEnabledListenerPackages(appContext)
        val nlsEnabled = enabledNlsPackages.contains(appContext.packageName)

        val phoneStateGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        val postNotifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val recordAudioGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        val answerCallsGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ANSWER_PHONE_CALLS,
        ) == PackageManager.PERMISSION_GRANTED

        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) == true

        val notifManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndGranted = notifManager?.isNotificationPolicyAccessGranted == true

        return PermissionHealth(
            callScreeningRoleHeld = roleHeld,
            notificationListenerEnabled = nlsEnabled,
            readPhoneStateGranted = phoneStateGranted,
            postNotificationsGranted = postNotifGranted,
            recordAudioGranted = recordAudioGranted,
            answerPhoneCallsGranted = answerCallsGranted,
            ignoringBatteryOptimizations = ignoringBattery,
            dndPolicyGranted = dndGranted,
            telephonyMonitorActive = callStateMonitor.isRegistered,
            sdkInt = Build.VERSION.SDK_INT.toLong(),
        )
    }
}
