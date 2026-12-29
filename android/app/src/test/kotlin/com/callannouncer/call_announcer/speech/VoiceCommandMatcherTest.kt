package com.callannouncer.call_announcer.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandMatcherTest {
    @Test
    fun `maps English command keywords accurately`() {
        assertEquals(VoiceCommand.ANSWER, VoiceCommandMatcher.matchCommand("PICK UP"))
        assertEquals(VoiceCommand.ANSWER, VoiceCommandMatcher.matchCommand("PICK_UP"))
        assertEquals(VoiceCommand.ANSWER, VoiceCommandMatcher.matchCommand("answer"))
        assertEquals(VoiceCommand.SILENCE, VoiceCommandMatcher.matchCommand("SILENCE"))
        assertEquals(VoiceCommand.SILENCE, VoiceCommandMatcher.matchCommand("mute"))
        assertEquals(VoiceCommand.REJECT, VoiceCommandMatcher.matchCommand("REJECT"))
        assertEquals(VoiceCommand.REJECT, VoiceCommandMatcher.matchCommand("decline"))
    }

    @Test
    fun `returns null for blank or unknown keywords`() {
        assertNull(VoiceCommandMatcher.matchCommand(""))
        assertNull(VoiceCommandMatcher.matchCommand(null))
        assertNull(VoiceCommandMatcher.matchCommand("HELLO WORLD"))
    }

    @Test
    fun `sensitivity thresholds order strictly from strict to sensitive`() {
        val strict = VoiceCommandMatcher.sensitivityFor("strict")
        val balanced = VoiceCommandMatcher.sensitivityFor("balanced")
        val sensitive = VoiceCommandMatcher.sensitivityFor("sensitive")

        assertTrue(strict.keywordsThreshold > balanced.keywordsThreshold)
        assertTrue(balanced.keywordsThreshold > sensitive.keywordsThreshold)
        assertEquals("balanced", VoiceCommandMatcher.sensitivityFor("unknown").key)
    }

    @Test
    fun `bounded gain boosts quiet speech without amplifying silence or clipping`() {
        val quiet = floatArrayOf(0.05f, -0.05f, 0.1f, -0.1f)
        val boosted = VoiceCommandMatcher.applyBoundedGain(quiet, quiet.size)
        assertTrue(boosted[2] > quiet[2])
        assertTrue(boosted[2] <= 0.98f)

        val distantQuiet = floatArrayOf(0.01f, -0.01f, 0.008f)
        val distantBoosted = VoiceCommandMatcher.applyBoundedGain(distantQuiet, distantQuiet.size)
        assertTrue(distantBoosted[0] > distantQuiet[0])

        val silenceFloor = floatArrayOf(0.001f, -0.001f, 0.0f)
        val unchanged = VoiceCommandMatcher.applyBoundedGain(silenceFloor, silenceFloor.size)
        assertEquals(0.001f, unchanged[0], 0.0001f)
    }
}
