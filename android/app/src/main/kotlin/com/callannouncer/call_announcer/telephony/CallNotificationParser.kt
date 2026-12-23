package com.callannouncer.call_announcer.telephony

/**
 * Pure-Kotlin classifier & parser for dialer and VoIP call notifications.
 * Filters out missed calls, ongoing calls, and conflicting Truecaller overlays.
 */
object CallNotificationParser {
    val DIALER_PACKAGES = setOf(
        "com.google.android.dialer",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.samsung.android.incallui",
        "com.coloros.incallui",
    )

    val VOIP_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
    )

    /** Keep empty unless a package breaks call tracking; Truecaller helps identify unknown callers. */
    val IGNORED_OVERLAY_PACKAGES = emptySet<String>()

    private val NON_RINGING_KEYWORDS = listOf(
        "missed call",
        "missed voice",
        "missed video",
        "ongoing",
        "call in progress",
        "in progress",
        "active call",
        "on hold",
        "returning call",
        "dialing",
        "calling…",
        "calling...",
        "call ended",
        "voicemail",
    )

    private val INCOMING_HINT_KEYWORDS = listOf(
        "incoming",
        "ringing",
        "answer",
        "decline",
        "voice call",
        "video call",
    )

    private val ANSWER_ACTION_TOKENS = listOf("answer", "accept", "pick up")
    private val DECLINE_ACTION_TOKENS = listOf("decline", "reject", "dismiss")

    private val GENERIC_TITLES = setOf(
        "incoming call",
        "incoming voice call",
        "incoming video call",
        "call",
        "phone",
        "whatsapp",
        "telegram",
    )

    private val PHONE_NUMBER_REGEX = Regex("""(?<!\w)\+?\d[\d\s\-()]{6,18}\d(?!\w)""")

    fun isIgnoredOverlayPackage(packageName: String): Boolean =
        packageName in IGNORED_OVERLAY_PACKAGES

    fun isRelevantPackage(packageName: String): Boolean {
        return packageName in DIALER_PACKAGES || packageName in VOIP_PACKAGES
    }

    fun isVoipPackage(packageName: String): Boolean = packageName in VOIP_PACKAGES

    fun isLikelyIncomingCall(
        packageName: String,
        isCategoryCall: Boolean,
        title: String?,
        text: String?,
        actionTitles: List<String>,
    ): Boolean {
        if (isIgnoredOverlayPackage(packageName)) return false
        if (!isCategoryCall && !isRelevantPackage(packageName)) return false

        val combined = listOfNotNull(title, text).joinToString(" ").lowercase()
        val actionsJoined = actionTitles.joinToString(" ").lowercase()

        if (NON_RINGING_KEYWORDS.any { combined.contains(it) }) {
            return false
        }

        val hasAnswerAction = ANSWER_ACTION_TOKENS.any { actionsJoined.contains(it) }
        val hasDeclineAction = DECLINE_ACTION_TOKENS.any { actionsJoined.contains(it) }
        if (hasAnswerAction || hasDeclineAction) {
            return true
        }

        if (isCategoryCall && INCOMING_HINT_KEYWORDS.any { combined.contains(it) }) {
            return true
        }

        return false
    }

    fun isAnswerAction(title: String?): Boolean {
        val lower = title?.trim()?.lowercase().orEmpty()
        return lower.isNotEmpty() && ANSWER_ACTION_TOKENS.any { lower.contains(it) }
    }

    fun isDeclineAction(title: String?): Boolean {
        val lower = title?.trim()?.lowercase().orEmpty()
        return lower.isNotEmpty() && DECLINE_ACTION_TOKENS.any { lower.contains(it) }
    }

    /**
     * Extracts and URL-decodes a phone number from a `tel:` URI
     * (e.g. "tel:%2B917979930638" -> "+917979930638").
     */
    fun decodeTelUri(rawUri: String?): String? {
        if (rawUri.isNullOrBlank()) return null
        if (!rawUri.startsWith("tel:", ignoreCase = true)) return null
        val encodedPart = rawUri.substringAfter(":", missingDelimiterValue = "").trim()
        if (encodedPart.isEmpty()) return null
        return decodePercentEncoding(encodedPart).trim().takeIf { it.isNotEmpty() }
    }

    private fun decodePercentEncoding(value: String): String {
        if (!value.contains('%')) return value
        return value
            .replace("%2B", "+", ignoreCase = true)
            .replace("%20", " ", ignoreCase = true)
            .replace("%2D", "-", ignoreCase = true)
            .replace("%28", "(", ignoreCase = true)
            .replace("%29", ")", ignoreCase = true)
            .replace("%23", "#", ignoreCase = true)
            .replace("%2A", "*", ignoreCase = true)
    }

    /**
     * Attempts to extract a phone number embedded in notification text fields
     * (e.g. Google Phone's EXTRA_TEXT or EXTRA_SUB_TEXT) without READ_CONTACTS.
     */
    fun extractPhoneNumber(vararg candidates: String?): String? {
        for (raw in candidates) {
            if (raw.isNullOrBlank()) continue
            val match = PHONE_NUMBER_REGEX.find(raw) ?: continue
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 7..15) {
                return match.value.trim()
            }
        }
        return null
    }

    /**
     * Picks the most informative caller label from notification title/text/person extras.
     */
    fun extractCallerTitle(
        title: String?,
        text: String?,
        personName: String?,
    ): String? {
        val candidates = listOf(personName, title, text)
        for (raw in candidates) {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) continue
            val lower = cleaned.lowercase()
            if (lower in GENERIC_TITLES) continue
            if (NON_RINGING_KEYWORDS.any { lower.contains(it) }) continue
            return cleaned
        }
        return null
    }
}
