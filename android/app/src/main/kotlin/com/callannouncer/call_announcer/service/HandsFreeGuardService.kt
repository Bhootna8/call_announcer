package com.callannouncer.call_announcer.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.CallAnnouncerApplication
import com.callannouncer.call_announcer.MainActivity

/**
 * User-activated foreground service holding foregroundServiceType="microphone"
 * so incoming calls can legally run a 3-5s offline voice command window on
 * Android 14-17 without hitting background while-in-use microphone blocks.
 *
 * NOTE: It does NOT record continuously — AudioRecord only opens during an
 * active incoming call's 3-5s command window!
 */
class HandsFreeGuardService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? CallAnnouncerApplication
        if (intent?.action == ACTION_STOP) {
            setWanted(this, false)
            app?.container?.logger?.info("FGS", "HandsFreeGuardService stopped by user")
            stopSelf()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            app?.container?.logger?.warn("FGS", "Cannot start HandsFreeGuardService: RECORD_AUDIO missing")
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        val notification = buildNotification()
        try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            isRunning = true
            setWanted(this, true)
            app?.container?.logger?.info("FGS", "HandsFreeGuardService active (WIU mic ready)")
        } catch (e: Throwable) {
            isRunning = false
            app?.container?.logger?.error("FGS", "ERR_BG_FGS_BLOCKED: ${e.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hands-Free Call Mode",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps offline voice commands ready for incoming calls."
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, HandsFreeGuardService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hands-free mode is on")
            .setContentText("Voice commands ready when a call arrives.")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Turn off", stopPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "hands_free_guard_channel"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_STOP = "com.callannouncer.action.STOP_HANDS_FREE"
        private const val PREFS_NAME = "hands_free_prefs"
        private const val KEY_WANTED = "hands_free_wanted"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun isWanted(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_WANTED, false)
        }

        private fun setWanted(context: Context, wanted: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_WANTED, wanted)
                .commit()
        }

        /**
         * Safely restarts the microphone FGS from a visible Activity (legal WIU state
         * on Android 14-17) if the user previously turned Hands-free mode on and the OS
         * stopped it during sleep or reboot.
         */
        fun resumeIfWanted(context: Context) {
            if (!isWanted(context) || isRunning) return
            val started = start(context)
            if (started) {
                (context.applicationContext as? CallAnnouncerApplication)
                    ?.container?.logger?.info("FGS", "Auto-resumed Hands-free mode on app open")
            }
        }

        fun start(context: Context): Boolean {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                return false
            }
            val intent = Intent(context, HandsFreeGuardService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                setWanted(context, true)
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun stop(context: Context) {
            setWanted(context, false)
            val intent = Intent(context, HandsFreeGuardService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            isRunning = false
        }
    }
}
