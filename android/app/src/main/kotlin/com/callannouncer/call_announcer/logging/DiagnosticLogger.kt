package com.callannouncer.call_announcer.logging

import android.util.Log
import com.callannouncer.call_announcer.data.DiagnosticLogDao
import com.callannouncer.call_announcer.data.DiagnosticLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Structured logger that mirrors events to both Logcat ("CallAnnouncer/<tag>")
 * and a Room ring buffer (capped at 500 entries) for post-hoc debugging.
 */
class DiagnosticLogger(
    private val dao: DiagnosticLogDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeCounter = AtomicInteger(0)

    fun info(tag: String, message: String, sessionId: String? = null) {
        log(LEVEL_INFO, tag, message, sessionId)
    }

    fun warn(tag: String, message: String, sessionId: String? = null) {
        log(LEVEL_WARN, tag, message, sessionId)
    }

    fun error(tag: String, message: String, sessionId: String? = null) {
        log(LEVEL_ERROR, tag, message, sessionId)
    }

    suspend fun getRecent(limit: Int = 200): List<DiagnosticLogEntity> {
        return dao.getRecent(limit.coerceIn(1, MAX_KEEP_ROWS))
    }

    suspend fun clearAll() {
        dao.clearAll()
    }

    private fun log(level: String, tag: String, message: String, sessionId: String?) {
        val logcatTag = "CallAnnouncer/$tag"
        val line = if (sessionId != null) "[$sessionId] $message" else message
        when (level) {
            LEVEL_ERROR -> Log.e(logcatTag, line)
            LEVEL_WARN -> Log.w(logcatTag, line)
            else -> Log.i(logcatTag, line)
        }

        val now = System.currentTimeMillis()
        scope.launch {
            try {
                dao.insert(
                    DiagnosticLogEntity(
                        timestampMs = now,
                        sessionId = sessionId,
                        tag = tag,
                        level = level,
                        message = message,
                    ),
                )
                if (writeCounter.incrementAndGet() % TRIM_EVERY_N_WRITES == 0) {
                    dao.trimTo(MAX_KEEP_ROWS)
                }
            } catch (_: Throwable) {
                // Never crash caller pipeline because of diagnostic persistence.
            }
        }
    }

    companion object {
        const val LEVEL_INFO = "INFO"
        const val LEVEL_WARN = "WARN"
        const val LEVEL_ERROR = "ERROR"
        private const val MAX_KEEP_ROWS = 500
        private const val TRIM_EVERY_N_WRITES = 25
    }
}
