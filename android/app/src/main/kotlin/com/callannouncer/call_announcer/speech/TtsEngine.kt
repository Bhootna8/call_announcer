package com.callannouncer.call_announcer.speech

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.callannouncer.call_announcer.data.SpokenTextSanitizer
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class TtsStatusSnapshot(
    val ready: Boolean,
    val enginePackage: String?,
    val availableLanguages: List<String>,
    val missingSelectedLanguage: Boolean,
)

/**
 * Safe wrapper around Android TextToSpeech with:
 * - Lazy initialization + 2.5s timeout
 * - UtteranceProgressListener + 6s hard hang timeout (B6)
 * - Language fallback chain: requested -> en-IN -> en-US -> engine default (B5)
 * - Explicit AudioAttributes decoupled from STREAM_RING (B2)
 */
class TtsEngine(
    context: Context,
    private val logger: DiagnosticLogger,
) {
    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var initialized: Boolean = false

    suspend fun ensureReady(): Boolean = initMutex.withLock {
        if (initialized && tts != null) return true

        val deferred = CompletableDeferred<Boolean>()
        val created = withContext(Dispatchers.Main) {
            try {
                TextToSpeech(appContext) { status ->
                    val ok = status == TextToSpeech.SUCCESS
                    deferred.complete(ok)
                }
            } catch (e: Throwable) {
                logger.error("TTS", "Failed to create TextToSpeech: ${e.message}")
                deferred.complete(false)
                null
            }
        } ?: return false

        val ok = withTimeoutOrNull(INIT_TIMEOUT_MS) { deferred.await() } == true
        if (!ok) {
            logger.warn("TTS", "TTS init failed or timed out (${INIT_TIMEOUT_MS}ms)")
            withContext(Dispatchers.Main) {
                runCatching { created.shutdown() }
            }
            return false
        }

        created.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    // Tracked by coordinator logs.
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null) {
                        pendingUtterances.remove(utteranceId)?.complete(true)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId != null) {
                        pendingUtterances.remove(utteranceId)?.complete(false)
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    logger.warn("TTS", "Utterance error code=$errorCode id=$utteranceId")
                    if (utteranceId != null) {
                        pendingUtterances.remove(utteranceId)?.complete(false)
                    }
                }
            },
        )

        tts = created
        initialized = true
        logger.info("TTS", "Initialized engine=${created.defaultEngine ?: "default"}")
        return true
    }

    suspend fun getStatus(selectedLanguageTag: String): TtsStatusSnapshot {
        val ok = ensureReady()
        val engine = tts
        if (!ok || engine == null) {
            return TtsStatusSnapshot(
                ready = false,
                enginePackage = null,
                availableLanguages = emptyList(),
                missingSelectedLanguage = true,
            )
        }

        val commonLocales = listOf("en-IN", "en-US", "en-GB", "hi-IN")
        val available = commonLocales.filter { tag ->
            val locale = Locale.forLanguageTag(tag)
            val result = engine.isLanguageAvailable(locale)
            result >= TextToSpeech.LANG_AVAILABLE
        }
        val selectedResult = engine.isLanguageAvailable(Locale.forLanguageTag(selectedLanguageTag))
        val missing = selectedResult == TextToSpeech.LANG_MISSING_DATA ||
            selectedResult == TextToSpeech.LANG_NOT_SUPPORTED

        return TtsStatusSnapshot(
            ready = true,
            enginePackage = engine.defaultEngine,
            availableLanguages = available,
            missingSelectedLanguage = missing,
        )
    }

    suspend fun speakAndAwait(
        rawText: String,
        languageTag: String,
        speechRate: Double,
        audioAttributes: AudioAttributes,
        sessionId: String? = null,
        formatAsCallAnnouncement: Boolean = false,
    ): Boolean {
        if (!ensureReady()) return false
        val engine = tts ?: return false
        val sanitized = SpokenTextSanitizer.sanitize(rawText)

        val resolvedTag = applyBestLocale(engine, languageTag, sessionId)
        val text = if (formatAsCallAnnouncement) {
            SpokenTextSanitizer.formatForLocale(sanitized, resolvedTag)
        } else {
            sanitized
        }
        engine.setSpeechRate(speechRate.toFloat().coerceIn(0.6f, 1.8f))
        engine.setAudioAttributes(audioAttributes)

        val utteranceId = UUID.randomUUID().toString()
        val doneDeferred = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = doneDeferred

        val queued = withContext(Dispatchers.Main) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
        if (queued != TextToSpeech.SUCCESS) {
            pendingUtterances.remove(utteranceId)
            logger.warn("TTS", "tts.speak() failed with code=$queued", sessionId)
            return false
        }

        logger.info("TTS", "TTS_START text=\"$text\"", sessionId)
        val completed = withTimeoutOrNull(UTTERANCE_TIMEOUT_MS) {
            doneDeferred.await()
        }
        pendingUtterances.remove(utteranceId)

        return if (completed == null) {
            logger.warn("TTS", "TTS_TIMEOUT after ${UTTERANCE_TIMEOUT_MS}ms -> stopping", sessionId)
            stop()
            false
        } else {
            logger.info("TTS", "TTS_DONE ok=$completed", sessionId)
            completed
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        for ((key, deferred) in pendingUtterances) {
            if (pendingUtterances.remove(key) != null) {
                deferred.complete(false)
            }
        }
    }

    private fun applyBestLocale(engine: TextToSpeech, requestedTag: String, sessionId: String?): String {
        val candidates = listOf(requestedTag, "en-IN", "en-US").distinct()
        for (tag in candidates) {
            val locale = Locale.forLanguageTag(tag)
            val avail = engine.isLanguageAvailable(locale)
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = locale
                if (tag != requestedTag) {
                    logger.warn("TTS", "Language $requestedTag unavailable -> fell back to $tag", sessionId)
                }
                return tag
            }
        }
        return "en-US"
    }

    companion object {
        private const val INIT_TIMEOUT_MS = 2_500L
        private const val UTTERANCE_TIMEOUT_MS = 6_000L
    }
}
