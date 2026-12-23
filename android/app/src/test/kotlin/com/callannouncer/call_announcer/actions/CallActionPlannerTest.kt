package com.callannouncer.call_announcer.actions

import com.callannouncer.call_announcer.speech.VoiceCommand
import org.junit.Assert.assertEquals
import org.junit.Test

class CallActionPlannerTest {
    @Test
    fun `prefers telecom before notification fallback for cellular ANSWER`() {
        val steps = CallActionPlanner.plan(
            command = VoiceCommand.ANSWER,
            isVoip = false,
            hasAnswerPhoneCallsPermission = true,
            hasNotificationAnswerIntent = true,
            hasNotificationDeclineIntent = true,
        )
        assertEquals(listOf(ActionStep.TELECOM_ACCEPT, ActionStep.NOTIFICATION_ANSWER), steps)
    }

    @Test
    fun `uses only notification intent for VoIP calls`() {
        val answerSteps = CallActionPlanner.plan(
            command = VoiceCommand.ANSWER,
            isVoip = true,
            hasAnswerPhoneCallsPermission = true,
            hasNotificationAnswerIntent = true,
            hasNotificationDeclineIntent = true,
        )
        assertEquals(listOf(ActionStep.NOTIFICATION_ANSWER), answerSteps)

        val rejectSteps = CallActionPlanner.plan(
            command = VoiceCommand.REJECT,
            isVoip = true,
            hasAnswerPhoneCallsPermission = true,
            hasNotificationAnswerIntent = true,
            hasNotificationDeclineIntent = true,
        )
        assertEquals(listOf(ActionStep.NOTIFICATION_DECLINE), rejectSteps)
    }

    @Test
    fun `falls back to notification intent when ANSWER_PHONE_CALLS denied`() {
        val steps = CallActionPlanner.plan(
            command = VoiceCommand.REJECT,
            isVoip = false,
            hasAnswerPhoneCallsPermission = false,
            hasNotificationAnswerIntent = false,
            hasNotificationDeclineIntent = true,
        )
        assertEquals(listOf(ActionStep.NOTIFICATION_DECLINE), steps)
    }

    @Test
    fun `SILENCE always uses AudioManager mute instead of TelecomManager silenceRinger`() {
        val steps = CallActionPlanner.plan(
            command = VoiceCommand.SILENCE,
            isVoip = false,
            hasAnswerPhoneCallsPermission = true,
            hasNotificationAnswerIntent = true,
            hasNotificationDeclineIntent = true,
        )
        assertEquals(listOf(ActionStep.AUDIO_MUTE_RING), steps)
    }
}
