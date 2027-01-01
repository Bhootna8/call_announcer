package com.callannouncer.call_announcer.messaging

/**
 * Parsed incoming message payload extracted from a messenger notification.
 */
data class ParsedMessageNotification(
    val packageName: String,
    val conversationKey: String,
    val senderName: String,
    val groupTitle: String?,
    val isGroup: Boolean,
    val body: String?,
    val extractedPhone: String?,
    val isSensitiveOtpOrBank: Boolean,
)

/**
 * Pure, unit-testable parser and safety filter for incoming message notifications.
 */
object MessageNotificationParser {

    val SUPPORTED_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "com.google.android.apps.messaging",
    )

    private val OTP_OR_BANK_REGEX = Regex(
        pattern = "\\b(otp|one[\\s-]?time\\s*password|verification\\s*code|verify\\s*code|security\\s*code|login\\s*code|passcode|pin|cvv|upi\\s*pin|mpin|debited|credited|a/c|acct|account\\s*ending|avl\\s*bal|available\\s*balance|transaction\\s*of|inr\\s*[0-9]|rs\\.?\\s*[0-9])\\b",
        option = RegexOption.IGNORE_CASE,
    )

    private val STANDALONE_CODE_REGEX = Regex("\\b\\d{4,8}\\b")

    private val SUMMARY_ONLY_REGEX = Regex(
        pattern = "^\\d+\\s+(new\\s+)?messages?(\\s+from\\s+\\d+\\s+chats?)?$",
        option = RegexOption.IGNORE_CASE,
    )

    private val MEDIA_PLACEHOLDER_PREFIXES = listOf(
        "photo",
        "video",
        "voice message",
        "audio",
        "sticker",
        "gif",
        "document",
    )

    fun parseAllowedPackages(csv: String): Set<String> {
        return csv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun isRelevantMessageNotification(
        packageName: String,
        isCategoryMessage: Boolean,
        isGroupSummary: Boolean,
        isOngoing: Boolean,
    ): Boolean {
        if (isOngoing || isGroupSummary) return false
        return isCategoryMessage || packageName in SUPPORTED_PACKAGES
    }

    fun isSummaryOnlyText(text: String?): Boolean {
        val clean = text?.trim().orEmpty()
        if (clean.isEmpty()) return true
        return SUMMARY_ONLY_REGEX.matches(clean)
    }

    fun isSensitiveOtpOrBankAlert(text: String?): Boolean {
        val clean = text?.trim().orEmpty()
        if (clean.isEmpty()) return false
        if (OTP_OR_BANK_REGEX.containsMatchIn(clean)) return true
        // If message mentions "code" + a 4-8 digit number anywhere, treat as sensitive.
        if (clean.contains("code", ignoreCase = true) && STANDALONE_CODE_REGEX.containsMatchIn(clean)) {
            return true
        }
        return false
    }

    fun sanitizeBody(raw: String?, maxChars: Int = 180): String? {
        val clean = raw
            ?.replace(Regex("https?://\\S+"), "link")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        if (clean.isEmpty() || isSummaryOnlyText(clean)) return null
        val lower = clean.lowercase()
        val mediaHit = MEDIA_PLACEHOLDER_PREFIXES.firstOrNull { lower == it || lower.endsWith(" $it") }
        if (mediaHit != null) return "sent a $mediaHit"
        return if (clean.length > maxChars) {
            clean.take(maxChars).substringBeforeLast(' ').ifBlank { clean.take(maxChars) }
        } else {
            clean
        }
    }

    fun buildSpokenText(
        senderLabel: String,
        groupTitle: String?,
        isGroup: Boolean,
        body: String?,
        readBody: Boolean,
        languageTag: String,
    ): String {
        val isHindi = languageTag.lowercase().startsWith("hi")
        val safeSender = senderLabel.trim().ifEmpty { if (isHindi) "किसी ने" else "Someone" }
        val cleanBody = if (readBody) sanitizeBody(body) else null

        return if (isGroup) {
            val group = groupTitle?.trim().takeUnless { it.isNullOrEmpty() }
                ?: if (isHindi) "ग्रुप" else "group chat"
            if (cleanBody != null) {
                if (isHindi) "$group में $safeSender का मैसेज: $cleanBody"
                else "Message in $group from $safeSender: $cleanBody"
            } else {
                if (isHindi) "$group में $safeSender का मैसेज आया है"
                else "Message in $group from $safeSender"
            }
        } else {
            if (cleanBody != null) {
                if (isHindi) "$safeSender का मैसेज: $cleanBody"
                else "Message from $safeSender: $cleanBody"
            } else {
                if (isHindi) "$safeSender का मैसेज आया है"
                else "Message from $safeSender"
            }
        }
    }
}
