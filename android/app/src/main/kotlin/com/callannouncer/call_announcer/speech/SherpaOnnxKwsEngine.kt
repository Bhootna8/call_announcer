package com.callannouncer.call_announcer.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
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
    ): KwsListenOutcome = withContext(Dispatchers.Default) {
        listenMutex.withLock {
            val hasMicPerm = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPerm) {
                logger.warn("KWS", "ERR_MIC_PERMISSION_DENIED", sessionId)
                return@withLock KwsListenOutcome.MicUnavailable("Microphone permission not granted")
            }

            val kws = ensureSpotter(sensitivityKey)
                ?: return@withLock KwsListenOutcome.Error("Voice command model failed to load")

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) {
                return@withLock KwsListenOutcome.MicUnavailable("AudioRecord buffer unavailable")
            }

            val bufferSize = maxOf(minBuf * 2, CHUNK_SAMPLES * 4)
            var audioRecord: AudioRecord? = null
            var echoCanceler: AcousticEchoCanceler? = null
            var gainControl: AutomaticGainControl? = null
            val stream = kws.createStream()
            val startMs = SystemClock.elapsedRealtime()
            val safeWindowMs = windowMs.coerceIn(2_000, 8_000)
            var peakRms = 0.0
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
                    return@withLock KwsListenOutcome.MicUnavailable("Could not open microphone")
                }

                if (enableEchoCanceler && AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = runCatching {
                        AcousticEchoCanceler.create(audioRecord.audioSessionId)?.apply {
                            enabled = true
                        }
                    }.getOrNull()
                }
                if (AutomaticGainControl.isAvailable()) {
                    gainControl = runCatching {
                        AutomaticGainControl.create(audioRecord.audioSessionId)?.apply {
                            enabled = true
                        }
                    }.getOrNull()
                }

                audioRecord.startRecording()
                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    logger.warn("KWS", "AudioRecord did not enter RECORDING state", sessionId)
                    return@withLock KwsListenOutcome.MicUnavailable("Microphone blocked by system")
                }

                logger.info(
                    "KWS",
                    "KWS_START src=${if (useHeadsetMic) "HEADSET" else "MIC"} window=${safeWindowMs}ms sens=$sensitivityKey aec=${echoCanceler?.enabled ?: false} agc=${gainControl?.enabled ?: false}",
                    sessionId,
                )

                val pcmShorts = ShortArray(CHUNK_SAMPLES)
                val pcmFloats = FloatArray(CHUNK_SAMPLES)

                while (SystemClock.elapsedRealtime() - startMs < safeWindowMs) {
                    coroutineContext.ensureActive()
                    val read = audioRecord.read(pcmShorts, 0, pcmShorts.size)
                    if (read <= 0) continue

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val f = pcmShorts[i] / 32768.0f
                        pcmFloats[i] = f
                        sumSq += (f * f)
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
                            return@withLock KwsListenOutcome.MicUnavailable(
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
                        val keyword = kws.getResult(stream).keyword
                        if (keyword.isNotBlank()) {
                            val elapsed = SystemClock.elapsedRealtime() - startMs
                            kws.reset(stream)
                            val matched = VoiceCommandMatcher.matchCommand(keyword)
                            if (matched != null) {
                                logger.info(
                                    "KWS",
                                    "KWS_HIT cmd=${matched.wireValue} raw=\"$keyword\" lat=${elapsed}ms rms=${"%.3f".format(peakRms)}",
                                    sessionId,
                                )
                                return@withLock KwsListenOutcome.Detected(
                                    command = matched,
                                    rawKeyword = keyword,
                                    latencyMs = elapsed,
                                    peakRms = peakRms,
                                )
                            }
                        }
                    }
                }

                val elapsed = SystemClock.elapsedRealtime() - startMs
                logger.info(
                    "KWS",
                    "KWS_TIMEOUT lat=${elapsed}ms rms=${"%.3f".format(peakRms)}",
                    sessionId,
                )
                KwsListenOutcome.Timeout(latencyMs = elapsed, peakRms = peakRms)
            } catch (_: kotlinx.coroutines.CancellationException) {
                logger.info("KWS", "KWS_CANCELLED", sessionId)
                KwsListenOutcome.Cancelled
            } catch (e: SecurityException) {
                logger.warn("KWS", "ERR_BG_MIC_BLOCKED: ${e.message}", sessionId)
                KwsListenOutcome.MicUnavailable("Microphone blocked: ${e.message}")
            } catch (e: Throwable) {
                logger.error("KWS", "KWS_ERROR: ${e.message}", sessionId)
                KwsListenOutcome.Error(e.message ?: "Voice recognition error")
            } finally {
                // Guardrail C4: Always release hardware immediately so mic dot turns off.
                runCatching { audioRecord?.stop() }
                runCatching { gainControl?.release() }
                runCatching { echoCanceler?.release() }
                runCatching { audioRecord?.release() }
                runCatching { stream.release() }
            }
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
