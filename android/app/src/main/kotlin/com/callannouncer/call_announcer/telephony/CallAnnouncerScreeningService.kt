package com.callannouncer.call_announcer.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.CallAnnouncerApplication

/**
 * Intercepts unknown incoming cellular calls (and saved contacts if READ_CONTACTS is granted).
 *
 * GUARDRAIL (D8): Always call respondToCall() immediately (<50ms) before doing
 * any database lookup or logging work. Zero READ_CALL_LOG required.
 */
class CallAnnouncerScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val startMs = SystemClock.elapsedRealtime()

        val allowResponse = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, allowResponse)
        val respondElapsedMs = SystemClock.elapsedRealtime() - startMs

        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            return
        }

        val app = application as? CallAnnouncerApplication ?: return
        val rawNumber = callDetails.handle?.schemeSpecificPart?.trim()?.takeIf { it.isNotEmpty() }
        val presentation = mapPresentation(callDetails.handlePresentation)
        val accountId = callDetails.accountHandle?.id
        val simSlotIndex = resolveSimSlotIndex(accountId)

        val event = IncomingCallEvent(
            source = CallSource.CALL_SCREENING,
            rawNumber = rawNumber,
            presentation = presentation,
            accountId = accountId,
            simSlotIndex = simSlotIndex,
        )

        app.container.callEventDispatcher.handleIncoming(
            event = event,
            extraContext = "cssRespond=${respondElapsedMs}ms pres=${presentation.name} sim=${simSlotIndex ?: "?"}",
        )
    }

    private fun mapPresentation(code: Int): CallPresentation {
        return when (code) {
            TelecomManager.PRESENTATION_ALLOWED -> CallPresentation.ALLOWED
            TelecomManager.PRESENTATION_RESTRICTED -> CallPresentation.RESTRICTED
            TelecomManager.PRESENTATION_UNKNOWN -> CallPresentation.UNKNOWN
            TelecomManager.PRESENTATION_PAYPHONE -> CallPresentation.PAYPHONE
            else -> CallPresentation.UNSPECIFIED
        }
    }

    private fun resolveSimSlotIndex(accountId: String?): Int? {
        if (accountId.isNullOrBlank()) return null
        val hasPhoneState = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return null

        return try {
            val subManager = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                ?: return null
            val activeSubs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                subManager.activeSubscriptionInfoList
            } else {
                @Suppress("DEPRECATION")
                subManager.activeSubscriptionInfoList
            } ?: return null

            val exactSub = activeSubs.firstOrNull { it.subscriptionId.toString() == accountId }
            if (exactSub != null) return exactSub.simSlotIndex

            val iccidMatch = activeSubs.firstOrNull { info ->
                val iccId = info.iccId
                !iccId.isNullOrBlank() && accountId.contains(iccId)
            }
            iccidMatch?.simSlotIndex
        } catch (_: SecurityException) {
            null
        }
    }
}
