package com.callannouncer.call_announcer.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

/**
 * On-device streaming English keyword spotter powered by Sherpa-ONNX (Apache 2.0)
 * and the INT8 Zipformer Gigaspeech 3.3M model (~5.47 MB total assets).
 *
 * Strictly opens AudioRecord only for a bounded 3-5s window and ALWAYS releases
 * AudioRecord + AcousticEchoCanceler + OnlineStream in finally (Guardrail C4).
 */
class SherpaOnnxKwsEngine(
    context: Context,
    private val logger: DiagnosticLogger,
) {
    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val listenMutex = Mutex()

    @Volatile
    private var spotter: KeywordSpotter? = null

    @Volatile
    private var loadedSensitivityKey: String? = null

    private suspend fun ensureSpotter(sensitivityKey: String): KeywordSpotter? =
        initMutex.withLock {
            val preset = VoiceCommandMatcher.sensitivityFor(sensitivityKey)
            val existing = spotter
            if (existing != null && loadedSensitivityKey == preset.key) {
                return existing
            }
            existing?.release()
            spotter = null

            return try {
                val transducer = OnlineTransducerModelConfig(
                    encoder = ENCODER_ASSET,
                    decoder = DECODER_ASSET,
                    joiner = JOINER_ASSET,
                )
                val modelConfig = OnlineModelConfig(
                    transducer = transducer,
                    tokens = TOKENS_ASSET,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                    modelType = "zipformer2",
                )
                val config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(
                        sampleRate = SAMPLE_RATE,
                        featureDim = 80,
                    ),
                    modelConfig = modelConfig,
                    maxActivePaths = 4,
                    keywordsFile = KEYWORDS_ASSET,
                    keywordsScore = preset.keywordsScore,
                    keywordsThreshold = preset.keywordsThreshold,
                    numTrailingBlanks = 1,
                )
                val created = KeywordSpotter(appContext.assets, config)
                spotter = created
                loadedSensitivityKey = preset.key
                logger.info(
                    "KWS",
                    "Loaded Sherpa-ONNX INT8 KWS (sens=${preset.key} score=${preset.keywordsScore} thr=${preset.keywordsThreshold})",
                )
                created
            } catch (e: Throwable) {
                logger.error("KWS", "Failed to load KWS model: ${e.message}")
                null
            }
        }

    @SuppressLint("MissingPermission")
    suspend fun listenOnce(
        windowMs: Int,
        sensitivityKey: String,
        sessionId: String?,
        useHeadsetMic: Boolean = false,
        enableEchoCanceler: Boolean = false,
        onFallbackToPhoneMic: (() -> Unit)? = null,
    ): KwsListenOutcome = withContext(Dispatchers.Default) {
        listenMutex.withLock {
            val primary = listenOnceInternal(
                windowMs = windowMs,
                sensitivityKey = sensitivityKey,
                sessionId = sessionId,
                useHeadsetMic = useHeadsetMic,
                enableEchoCanceler = enableEchoCanceler,
            )
            // If Bluetooth SCO delivered only all-zero PCM, clear the comm route first
            // so Android actually switches to the built-in phone MIC on retry.
            if (useHeadsetMic && primary is KwsListenOutcome.MicUnavailable &&
                primary.reason.contains("silence", ignoreCase = true)
            ) {
                logger.warn("KWS", "HEADSET_MIC_ALL_ZERO -> clearing route and retrying with phone MIC", sessionId)
                onFallbackToPhoneMic?.invoke()
                kotlinx.coroutines.delay(150L)
                return@withLock listenOnceInternal(
                    windowMs = windowMs.coerceAtLeast(2_500),
                    sensitivityKey = sensitivityKey,
                    sessionId = sessionId,
                    useHeadsetMic = false,
                    enableEchoCanceler = true,
                )
            }
            primary
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun listenOnceInternal(
        windowMs: Int,
        sensitivityKey: String,
        sessionId: String?,
        useHeadsetMic: Boolean,
        enableEchoCanceler: Boolean,
    ): KwsListenOutcome {
            val hasMicPerm = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPerm) {
                logger.warn("KWS", "ERR_MIC_PERMISSION_DENIED", sessionId)
                return KwsListenOutcome.MicUnavailable("Microphone permission not granted")
            }

            val kws = ensureSpotter(sensitivityKey)
                ?: return KwsListenOutcome.Error("Voice command model failed to load")

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) {
                return KwsListenOutcome.MicUnavailable("AudioRecord buffer unavailable")
            }

            val bufferSize = maxOf(minBuf * 2, CHUNK_SAMPLES * 4)
            var audioRecord: AudioRecord? = null
            var echoCanceler: AcousticEchoCanceler? = null
            var gainControl: AutomaticGainControl? = null
            val stream = kws.createStream()
            val safeWindowMs = windowMs.coerceIn(2_000, 8_000)
            var peakRms = 0.0
            var maxPeak = 0.0f
            var decodedCount = 0
            var zeroStartMs = 0L

            try {
                // Prioritize headset mic (VOICE_COMMUNICATION) when earbuds are connected;
                // otherwise use MIC (avoids near-field suppression of VOICE_RECOGNITION on Moto/MTK).
                val audioSource = if (useHeadsetMic) {
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION
                } else {
                    MediaRecorder.AudioSource.MIC
                }
                audioRecord = AudioRecord(
                    audioSource,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    logger.warn("KWS", "AudioRecord failed to initialize (src=$audioSource)", sessionId)
                    return KwsListenOutcome.MicUnavailable("Could not open microphone")
                }

                if (enableEchoCanceler && AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = runCatching {
                        AcousticEchoCanceler.create(audioRecord.audioSessionId)?.apply {
                            enabled = true
                        }
                    }.getOrNull()
                }
                // Enable AGC on phone MIC only; Bluetooth earbuds already apply DSP/gain
                // and stacking Android AGC with software gain can clip SCO speech.
                if (!useHeadsetMic && AutomaticGainControl.isAvailable()) {
                    gainControl = runCatching {
                        AutomaticGainControl.create(audioRecord.audioSessionId)?.apply {
                            enabled = true
                        }
                    }.getOrNull()
                }

                audioRecord.startRecording()
                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    logger.warn("KWS", "AudioRecord did not enter RECORDING state", sessionId)
                    return KwsListenOutcome.MicUnavailable("Microphone blocked by system")
                }

                val routed = audioRecord.routedDevice
                val routedLabel = if (routed != null) "${routed.type}:${routed.productName}" else "unknown"
                logger.info(
                    "KWS",
                    "KWS_START src=${if (useHeadsetMic) "HEADSET" else "MIC"} actualIn=\"$routedLabel\" sr=${audioRecord.sampleRate} window=${safeWindowMs}ms sens=$sensitivityKey aec=${echoCanceler?.enabled ?: false} agc=${gainControl?.enabled ?: false}",
                    sessionId,
                )

                val isDebug = (appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                val debugPcm = if (isDebug) ByteArrayOutputStream(SAMPLE_RATE * 2 * (safeWindowMs / 1000 + 1)) else null

                // Start the countdown AFTER AudioRecord is actively recording so setup overhead
                // (~300ms) never cuts into the user's configured listen window.
                val startMs = SystemClock.elapsedRealtime()

                val pcmShorts = ShortArray(CHUNK_SAMPLES)
                val pcmFloats = FloatArray(CHUNK_SAMPLES)

                while (SystemClock.elapsedRealtime() - startMs < safeWindowMs) {
                    coroutineContext.ensureActive()
                    val read = audioRecord.read(pcmShorts, 0, pcmShorts.size)
                    if (read <= 0) continue

                    if (debugPcm != null) {
                        val bb = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until read) bb.putShort(pcmShorts[i])
                        debugPcm.write(bb.array())
                    }

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val f = pcmShorts[i] / 32768.0f
                        pcmFloats[i] = f
                        sumSq += (f * f)
                        val absF = kotlin.math.abs(f)
                        if (absF > maxPeak) maxPeak = absF
                    }
                    val rms = sqrt(sumSq / read)
                    if (rms > peakRms) peakRms = rms

                    // Guardrail C3: Detect privacy-blocked / all-zero mic streams cleanly.
                    // Bluetooth HFP/SCO earbuds can take ~700-1200ms to deliver first non-zero audio.
                    val abortMs = if (useHeadsetMic) HEADSET_SILENCE_ABORT_MS else SILENCE_BLOCK_ABORT_MS
                    if (rms == 0.0) {
                        val now = SystemClock.elapsedRealtime()
                        if (zeroStartMs == 0L) zeroStartMs = now
                        if (now - zeroStartMs >= abortMs) {
                            logger.warn("KWS", "MIC_SILENCE_OR_BLOCKED (all-zero PCM)", sessionId)
                            return KwsListenOutcome.MicUnavailable(
                                "Microphone returned silence (blocked or in use)",
                            )
                        }
                    } else {
                        zeroStartMs = 0L
                    }

                    val chunk = VoiceCommandMatcher.applyBoundedGain(pcmFloats, read)
                    stream.acceptWaveform(chunk, SAMPLE_RATE)

                    while (kws.isReady(stream)) {
                        kws.decode(stream)
                        decodedCount++
                        val keyword = kws.getResult(stream).keyword
                        if (keyword.isNotBlank()) {
                            if (debugPcm != null && debugPcm.size() > 0) {
                    saveDebugWav(debugPcm.toByteArray(), sessionId ?: "last")
                }
                val elapsed = SystemClock.elapsedRealtime() - startMs
                            kws.reset(stream)
                            val matched = VoiceCommandMatcher.matchCommand(keyword)
                            if (matched != null) {
                                logger.info(
                                    "KWS",
                                    "KWS_HIT cmd=${matched.wireValue} raw=\"$keyword\" lat=${elapsed}ms rms=${"%.3f".format(peakRms)} peak=${"%.3f".format(maxPeak)}",
                                    sessionId,
                                )
                                return KwsListenOutcome.Detected(
                                    command = matched,
                                    rawKeyword = keyword,
                                    latencyMs = elapsed,
                                    peakRms = peakRms,
                                )
                            } else {
                                logger.info("KWS", "KWS_RAW_UNMATCHED raw=\"$keyword\"", sessionId)
                            }
                        }
                    }
                }

                if (debugPcm != null && debugPcm.size() > 0) {
                    saveDebugWav(debugPcm.toByteArray(), sessionId ?: "last")
                }
                val elapsed = SystemClock.elapsedRealtime() - startMs
                logger.info(
                    "KWS",
                    "KWS_TIMEOUT lat=${elapsed}ms rms=${"%.3f".format(peakRms)} peak=${"%.3f".format(maxPeak)} dec=$decodedCount",
                    sessionId,
                )
                return KwsListenOutcome.Timeout(latencyMs = elapsed, peakRms = peakRms)
            } catch (_: kotlinx.coroutines.CancellationException) {
                logger.info("KWS", "KWS_CANCELLED", sessionId)
                return KwsListenOutcome.Cancelled
            } catch (e: SecurityException) {
                logger.warn("KWS", "ERR_BG_MIC_BLOCKED: ${e.message}", sessionId)
                return KwsListenOutcome.MicUnavailable("Microphone blocked: ${e.message}")
            } catch (e: Throwable) {
                logger.error("KWS", "KWS_ERROR: ${e.message}", sessionId)
                return KwsListenOutcome.Error(e.message ?: "Voice recognition error")
            } finally {
                // Guardrail C4: Always release hardware immediately so mic dot turns off.
                runCatching { audioRecord?.stop() }
                runCatching { gainControl?.release() }
                runCatching { echoCanceler?.release() }
                runCatching { audioRecord?.release() }
                runCatching { stream.release() }
            }
    }

    private fun saveDebugWav(pcmBytes: ByteArray, sessionId: String) {
        try {
            val outFile = File(appContext.cacheDir, "kws_debug_last.wav")
            val dataLen = pcmBytes.size
            val totalLen = 36 + dataLen
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(totalLen)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16) // PCM chunk size
                putShort(1) // PCM format
                putShort(1) // Mono
                putInt(SAMPLE_RATE)
                putInt(SAMPLE_RATE * 2) // byte rate
                putShort(2) // block align
                putShort(16) // bits per sample
                put("data".toByteArray())
                putInt(dataLen)
            }.array()
            FileOutputStream(outFile).use { fos ->
                fos.write(header)
                fos.write(pcmBytes)
            }
            logger.info("KWS", "DEBUG_WAV saved=${outFile.name} bytes=${dataLen} sess=$sessionId", sessionId)
        } catch (e: Throwable) {
            logger.warn("KWS", "DEBUG_WAV failed: ${e.message}", sessionId)
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 1_600 // 100ms chunks
        private const val SILENCE_BLOCK_ABORT_MS = 700L
        private const val HEADSET_SILENCE_ABORT_MS = 1_500L
        private const val ENCODER_ASSET = "kws/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
        private const val DECODER_ASSET = "kws/decoder-epoch-12-avg-2-chunk-16-left-64.onnx"
        private const val JOINER_ASSET = "kws/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
        private const val TOKENS_ASSET = "kws/tokens.txt"
        private const val KEYWORDS_ASSET = "kws/keywords.txt"
    }
}
