package com.callannouncer.call_announcer.bridge

import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.pigeons.DiagnosticLogEntry
import com.callannouncer.call_announcer.pigeons.DiagnosticsHostApi
import com.callannouncer.call_announcer.telephony.CallEventDispatcher
import com.callannouncer.call_announcer.telephony.CallPresentation
import com.callannouncer.call_announcer.telephony.CallSource
import com.callannouncer.call_announcer.telephony.IncomingCallEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DiagnosticsHostApiImpl(
    private val logger: DiagnosticLogger,
    private val callEventDispatcher: CallEventDispatcher,
) : DiagnosticsHostApi {

    override suspend fun getRecentLogs(limit: Long): List<DiagnosticLogEntry> =
        withContext(Dispatchers.IO) {
            logger.getRecent(limit.toInt()).map { entity ->
                DiagnosticLogEntry(
                    id = entity.id,
                    timestampMs = entity.timestampMs,
                    sessionId = entity.sessionId,
                    tag = entity.tag,
                    level = entity.level,
                    message = entity.message,
                )
            }
        }

    override suspend fun clearLogs() = withContext(Dispatchers.IO) {
        logger.clearAll()
    }

    override suspend fun simulateIncomingCall(
        rawNumber: String,
        displayTitle: String?,
        isVoip: Boolean,
    ) {
        val cleanNumber = rawNumber.trim().takeIf { it.isNotEmpty() }
        val event = IncomingCallEvent(
            source = CallSource.SIMULATOR,
            rawNumber = cleanNumber,
            displayTitle = displayTitle?.trim()?.takeIf { it.isNotEmpty() },
            voipPackage = if (isVoip) "com.whatsapp" else null,
            isVoip = isVoip,
            presentation = if (cleanNumber == null) CallPresentation.UNKNOWN else CallPresentation.ALLOWED,
            actionTitles = if (isVoip) listOf("Decline", "Answer") else listOf("Decline", "Answer"),
        )
        callEventDispatcher.handleIncoming(event, extraContext = "simulated=true")
    }
}
