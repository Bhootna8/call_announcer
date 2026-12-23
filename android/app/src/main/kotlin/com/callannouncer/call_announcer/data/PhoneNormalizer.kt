package com.callannouncer.call_announcer.data

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale

data class NormalizedPhone(
    val raw: String,
    val e164: String?,
    val lastTenDigits: String?,
)

/**
 * Normalizes incoming and saved phone numbers using Google's libphonenumber.
 *
 * Strategy:
 * 1. Primary key: strict E.164 format (e.g. "+919876543210").
 * 2. Fallback key: last 10 digits, ONLY when the stripped input has >= 10 digits
 *    (prevents short codes like "198" or malformed fragments from colliding).
 */
class PhoneNormalizer(
    private val phoneUtil: PhoneNumberUtil = PhoneNumberUtil.getInstance(),
) {
    fun normalize(rawInput: String, defaultRegion: String = "IN"): NormalizedPhone {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return NormalizedPhone(raw = rawInput, e164 = null, lastTenDigits = null)
        }

        // Reject alphanumeric sender IDs (e.g. "AD-HDFCBK-1234567890") before calling
        // libphonenumber, which otherwise strips letters or converts keypad chars.
        if (trimmed.any { it.isLetter() }) {
            return NormalizedPhone(raw = trimmed, e164 = null, lastTenDigits = null)
        }

        val region = defaultRegion.trim().uppercase(Locale.US).ifEmpty { "IN" }
        val e164 = try {
            val parsed = phoneUtil.parse(trimmed, region)
            if (phoneUtil.isValidNumber(parsed)) {
                phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
            } else {
                null
            }
        } catch (_: NumberParseException) {
            null
        }

        // Only derive a 10-digit fallback for full phone-like digit sequences.
        val digitsOnly = trimmed.filter { it.isDigit() }
        val lastTen = if (digitsOnly.length >= MIN_FALLBACK_DIGITS) {
            digitsOnly.takeLast(FALLBACK_LENGTH)
        } else {
            null
        }

        return NormalizedPhone(
            raw = trimmed,
            e164 = e164,
            lastTenDigits = lastTen,
        )
    }

    /**
     * Masks raw phone numbers for privacy-safe diagnostic exports.
     * Example: "+919876543210" -> "+91******3210".
     */
    fun maskForLog(rawNumber: String?): String {
        if (rawNumber.isNullOrBlank()) return "<empty>"
        val clean = rawNumber.trim()
        if (clean.length <= 4) return "****"
        val visiblePrefix = if (clean.startsWith("+") && clean.length >= 7) {
            clean.substring(0, 3)
        } else {
            ""
        }
        val visibleSuffix = clean.takeLast(4)
        val maskedCount = (clean.length - visiblePrefix.length - visibleSuffix.length).coerceAtLeast(2)
        return visiblePrefix + "*".repeat(maskedCount) + visibleSuffix
    }

    companion object {
        private const val MIN_FALLBACK_DIGITS = 10
        private const val FALLBACK_LENGTH = 10
    }
}

/**
 * Cleans user-entered or contact-derived names before speaking them via TTS.
 * Strips URLs, control chars, emojis/symbols, collapses whitespace, and caps length.
 */
object SpokenTextSanitizer {
    private const val MAX_LENGTH = 40
    private val URL_REGEX = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun sanitize(input: String, fallback: String = "Unknown caller"): String {
        val withoutUrls = URL_REGEX.replace(input, " ")
        val filtered = buildString(withoutUrls.length) {
            var i = 0
            while (i < withoutUrls.length) {
                val cp = withoutUrls.codePointAt(i)
                val charCount = Character.charCount(cp)
                val type = Character.getType(cp)
                val isAllowedPunct = cp == ' '.code || cp == '\''.code || cp == '-'.code || cp == '.'.code
                val isLetterOrDigit = Character.isLetterOrDigit(cp)
                val isEmojiVariationOrJoiner = cp in 0xFE00..0xFE0F || cp == 0x200D
                val isCombiningMark =
                    !isEmojiVariationOrJoiner &&
                        (type == Character.NON_SPACING_MARK.toInt() ||
                            type == Character.COMBINING_SPACING_MARK.toInt())
                if (isLetterOrDigit || isCombiningMark || isAllowedPunct) {
                    appendCodePoint(cp)
                } else {
                    append(' ')
                }
                i += charCount
            }
        }

        val collapsed = WHITESPACE_REGEX.replace(filtered, " ").trim()
        if (collapsed.isEmpty()) return fallback
        return if (collapsed.length <= MAX_LENGTH) {
            collapsed
        } else {
            collapsed.substring(0, MAX_LENGTH).trimEnd()
        }
    }

    fun normalizeVoipName(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val cleaned = sanitize(input, fallback = "").lowercase(Locale.ROOT)
        return cleaned.ifEmpty { null }
    }
}
