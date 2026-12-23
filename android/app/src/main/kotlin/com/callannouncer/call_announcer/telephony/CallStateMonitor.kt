package com.callannouncer.call_announcer.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import java.util.concurrent.Executors

/**
 * Monitors cellular call lifecycle (IDLE / RINGING / OFFHOOK) without requesting READ_CALL_LOG.
 * Uses TelephonyCallback on API 31+ (Android 12+) with a clean API 29-30 fallback.
 */
class CallStateMonitor(
    private val context: Context,
    private val logger: DiagnosticLogger,
    private val onStateChanged: (CallLifecycleState) -> Unit,
) {
    private val telephonyManager =
        context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val executor = Executors.newSingleThreadExecutor()

    private var telephonyCallback: TelephonyCallback? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null

    @Volatile
    var isRegistered: Boolean = false
        private set

    fun ensureRegistered() {
        if (isRegistered) return
        val tm = telephonyManager ?: return

        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registerApi31(tm)
            } else {
                registerLegacy(tm)
            }
            isRegistered = true
            logger.info("Telephony", "CallStateMonitor registered (api=${Build.VERSION.SDK_INT})")
        } catch (e: SecurityException) {
            logger.warn("Telephony", "Failed to register CallStateMonitor: ${e.message}")
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerApi31(tm: TelephonyManager) {
        val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                onStateChanged(mapState(state))
            }
        }
        tm.registerTelephonyCallback(executor, cb)
        telephonyCallback = cb
    }

    @Suppress("DEPRECATION")
    private fun registerLegacy(tm: TelephonyManager) {
        val listener = object : PhoneStateListener() {
            @Deprecated("Legacy fallback for API 29-30")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                // Intentionally ignore legacy phoneNumber parameter; we never rely on READ_CALL_LOG.
                onStateChanged(mapState(state))
            }
        }
        tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
        legacyListener = listener
    }

    private fun mapState(state: Int): CallLifecycleState {
        return when (state) {
            TelephonyManager.CALL_STATE_RINGING -> CallLifecycleState.RINGING
            TelephonyManager.CALL_STATE_OFFHOOK -> CallLifecycleState.OFFHOOK
            else -> CallLifecycleState.IDLE
        }
    }
}
