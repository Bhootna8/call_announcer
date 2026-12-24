package com.callannouncer.call_announcer.speech

enum class VoiceCommand(val wireValue: String, val spokenLabel: String) {
    ANSWER("answer", "Pick up"),
    SILENCE("silence", "Silence"),
    REJECT("reject", "Reject"),
}

data class KwsSensitivityConfig(
    val key: String,
    val keywordsScore: Float,
    val keywordsThreshold: Float,
)

sealed interface KwsListenOutcome {
    data class Detected(
        val command: VoiceCommand,
        val rawKeyword: String,
        val latencyMs: Long,
        val peakRms: Double,
    ) : KwsListenOutcome

    data class Timeout(
        val latencyMs: Long,
        val peakRms: Double,
    ) : KwsListenOutcome

    data class MicUnavailable(val reason: String) : KwsListenOutcome
    data class Error(val reason: String) : KwsListenOutcome
    data object Cancelled : KwsListenOutcome
}

/**
 * Pure-Kotlin mapping from Sherpa-ONNX keyword labels to call commands,
 * tuned sensitivity presets for gigaspeech-3.3M, and safe software gain boost.
 */
object VoiceCommandMatcher {
    fun sensitivityFor(key: String?): KwsSensitivityConfig {
        return when (key?.trim()?.lowercase()) {
            "strict" -> KwsSensitivityConfig(
                key = "strict",
                keywordsScore = 1.4f,
                keywordsThreshold = 0.32f,
            )
            "sensitive" -> KwsSensitivityConfig(
                key = "sensitive",
                keywordsScore = 2.2f,
                keywordsThreshold = 0.14f,
            )
            else -> KwsSensitivityConfig(
                key = "balanced",
                keywordsScore = 1.7f,
                keywordsThreshold = 0.22f,
            )
        }
    }

    /**
     * Applies gentle, bounded software gain (up to 8x) to quiet mic chunks
     * (including quiet Bluetooth earbuds) while ignoring pure noise floor and clipping.
     */
    fun applyBoundedGain(samples: FloatArray, count: Int, maxGain: Float = 8.0f): FloatArray {
        var peak = 0f
        for (i in 0 until count) {
            val absVal = kotlin.math.abs(samples[i])
            if (absVal > peak) peak = absVal
        }
        // Leave ultra-quiet noise floor and already-loud speech untouched.
        if (peak < 0.015f || peak >= 0.45f) {
            return if (count == samples.size) samples else samples.copyOf(count)
        }
        val targetPeak = 0.65f
        val gain = (targetPeak / peak).coerceIn(1.0f, maxGain)
        val out = FloatArray(count)
        for (i in 0 until count) {
            out[i] = (samples[i] * gain).coerceIn(-0.98f, 0.98f)
        }
        return out
    }

    fun matchCommand(rawKeyword: String?): VoiceCommand? {
        val cleaned = rawKeyword
            ?.trim()
            ?.uppercase()
            ?.replace('_', ' ')
            ?.replace(Regex("\\s+"), " ")
            .orEmpty()
        if (cleaned.isEmpty()) return null

        return when {
            cleaned.contains("PICK UP") || cleaned == "ANSWER" || cleaned.contains("ANSWER") ->
                VoiceCommand.ANSWER
            cleaned.contains("SILENCE") || cleaned.contains("MUTE") ->
                VoiceCommand.SILENCE
            cleaned.contains("REJECT") || cleaned.contains("DECLINE") ->
                VoiceCommand.REJECT
            else -> null
        }
    }
}
