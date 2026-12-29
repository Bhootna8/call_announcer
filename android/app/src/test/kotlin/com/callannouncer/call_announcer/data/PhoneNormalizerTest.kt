package com.callannouncer.call_announcer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNormalizerTest {
    private val normalizer = PhoneNormalizer()

    @Test
    fun `normalizes Indian formats to identical E164`() {
        val inputs = listOf(
            "+91 98765 43210",
            "+91-98765-43210",
            "09876543210",
            "9876543210",
            "98765 43210",
        )
        for (raw in inputs) {
            val result = normalizer.normalize(raw, "IN")
            assertEquals("Failed E164 for '$raw'", "+919876543210", result.e164)
            assertEquals("Failed lastTen for '$raw'", "9876543210", result.lastTenDigits)
        }
    }

    @Test
    fun `normalizes international numbers cleanly`() {
        val us = normalizer.normalize("+1 (415) 555-2671", "IN")
        assertEquals("+14155552671", us.e164)
        assertEquals("4155552671", us.lastTenDigits)

        val uk = normalizer.normalize("+44 20 7946 0958", "IN")
        assertEquals("+442079460958", uk.e164)
    }

    @Test
    fun `short codes never produce lastTenDigits fallback`() {
        val shortCode = normalizer.normalize("198", "IN")
        assertNull(shortCode.lastTenDigits)

        val blank = normalizer.normalize("   ", "IN")
        assertNull(blank.e164)
        assertNull(blank.lastTenDigits)
    }

    @Test
    fun `alphanumeric sender IDs do not produce numeric fallback`() {
        val sender = normalizer.normalize("AD-HDFCBK-1234567890", "IN")
        assertNull(sender.e164)
        assertNull(sender.lastTenDigits)
    }

    @Test
    fun `masks numbers for privacy-safe logs`() {
        assertEquals("+91******3210", normalizer.maskForLog("+919876543210"))
        assertEquals("****", normalizer.maskForLog("198"))
        assertEquals("<empty>", normalizer.maskForLog(null))
    }
}

class SpokenTextSanitizerTest {
    @Test
    fun `strips emojis and urls from spoken alias`() {
        val result = SpokenTextSanitizer.sanitize("Mom ❤️ https://example.com Call")
        assertEquals("Mom Call", result)
    }

    @Test
    fun `preserves Hindi Devanagari characters and combining marks`() {
        val result = SpokenTextSanitizer.sanitize("पापा जी ❤️")
        assertEquals("पापा जी", result)
    }

    @Test
    fun `caps overly long aliases to 40 chars`() {
        val longText = "A".repeat(80)
        assertEquals(40, SpokenTextSanitizer.sanitize(longText).length)
    }

    @Test
    fun `falls back when input has only symbols`() {
        assertEquals("Unknown caller", SpokenTextSanitizer.sanitize("😀🔥!!!"))
    }

    @Test
    fun `converts long ALL-CAPS words to title case while preserving short initials`() {
        assertEquals("Bittu Kumar", SpokenTextSanitizer.sanitize("BITTU KUMAR"))
        assertEquals("Mom", SpokenTextSanitizer.sanitize("MOM"))
        assertEquals("Aashish DS", SpokenTextSanitizer.sanitize("Aashish DS"))
        assertEquals("DR Sharma", SpokenTextSanitizer.sanitize("DR SHARMA"))
        assertEquals("DR Rahul", SpokenTextSanitizer.sanitize("DR Rahul"))
    }

    @Test
    fun `formats call announcements naturally for Hindi and keeps English crisp`() {
        assertEquals("Bittu Kumar का कॉल आ रहा है", SpokenTextSanitizer.formatForLocale("Bittu Kumar", "hi-IN"))
        assertEquals("अनजान नंबर से कॉल आ रहा है", SpokenTextSanitizer.formatForLocale("Unknown caller", "hi-IN"))
        assertEquals("प्राइवेट नंबर से कॉल आ रहा है", SpokenTextSanitizer.formatForLocale("Private caller", "hi-IN"))
        assertEquals("Bittu Kumar", SpokenTextSanitizer.formatForLocale("Bittu Kumar", "en-IN"))
    }

    @Test
    fun `formats unsaved raw phone numbers by mode while preserving contact names`() {
        assertEquals("Unknown caller", SpokenTextSanitizer.formatUnsavedNumber("91 91353 39651", "unknown"))
        assertEquals("Caller ending 9 6 5 1", SpokenTextSanitizer.formatUnsavedNumber("91 91353 39651", "last_4"))
        assertEquals("91 91353 39651", SpokenTextSanitizer.formatUnsavedNumber("91 91353 39651", "full"))
        assertEquals("Amit", SpokenTextSanitizer.formatUnsavedNumber("Amit", "unknown"))
        assertEquals(
            "अंतिम 9 6 5 1 से कॉल आ रहा है",
            SpokenTextSanitizer.formatForLocale("Caller ending 9 6 5 1", "hi-IN"),
        )
    }
}
