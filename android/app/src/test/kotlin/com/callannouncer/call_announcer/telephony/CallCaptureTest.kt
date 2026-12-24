package com.callannouncer.call_announcer.telephony

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallSessionTrackerTest {
    @Test
    fun `deduplicates repeated notification updates with same metadata`() {
        var now = 1_000L
        val tracker = CallSessionTracker(clockMs = { now }, sessionIdFactory = { "sess0001" })

        val first = tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.NOTIFICATION,
                rawNumber = "+919876543210",
                displayTitle = "Mom",
                actionTitles = listOf("Decline", "Answer"),
                receivedAtMs = now,
            ),
        )
        assertTrue(first is TrackerDecision.NewSession)

        now = 1_500L
        val second = tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.NOTIFICATION,
                rawNumber = "+919876543210",
                displayTitle = "Mom",
                actionTitles = listOf("Decline", "Answer"),
                receivedAtMs = now,
            ),
        )
        assertTrue(second is TrackerDecision.IgnoredDuplicate)
    }

    @Test
    fun `enriches session when CallScreeningService arrives after Notification`() {
        val tracker = CallSessionTracker(clockMs = { 1_000L }, sessionIdFactory = { "sess0002" })

        val first = tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.NOTIFICATION,
                displayTitle = "Unknown",
                receivedAtMs = 1_000L,
            ),
        )
        assertTrue(first is TrackerDecision.NewSession)

        val enriched = tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.CALL_SCREENING,
                rawNumber = "+919876543210",
                presentation = CallPresentation.ALLOWED,
                accountId = "sub1",
                simSlotIndex = 0,
                receivedAtMs = 1_120L,
            ),
        )
        assertTrue(enriched is TrackerDecision.Enriched)
        val session = (enriched as TrackerDecision.Enriched).session
        assertEquals("sess0002", session.sessionId)
        assertEquals("+919876543210", session.rawNumber)
        assertEquals(0, session.simSlotIndex)
    }

    @Test
    fun `ignores call waiting while already OFFHOOK`() {
        val tracker = CallSessionTracker(clockMs = { 1_000L }, sessionIdFactory = { "sess0003" })
        tracker.onLifecycleStateChanged(CallLifecycleState.OFFHOOK)

        val decision = tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.CALL_SCREENING,
                rawNumber = "+919876543210",
                receivedAtMs = 2_000L,
            ),
        )
        assertTrue(decision is TrackerDecision.IgnoredCallWaiting)
    }

    @Test
    fun `clears active session on IDLE so next call starts fresh`() {
        var counter = 0
        val tracker = CallSessionTracker(sessionIdFactory = { "s${++counter}" })

        val first = tracker.onIncomingEvent(
            IncomingCallEvent(source = CallSource.CALL_SCREENING, rawNumber = "1", receivedAtMs = 1_000L),
        )
        assertEquals("s1", (first as TrackerDecision.NewSession).session.sessionId)

        val (_, ended) = tracker.onLifecycleStateChanged(CallLifecycleState.IDLE)
        assertEquals("s1", ended)
        assertNull(tracker.currentSession())

        val second = tracker.onIncomingEvent(
            IncomingCallEvent(source = CallSource.CALL_SCREENING, rawNumber = "1", receivedAtMs = 2_000L),
        )
        assertEquals("s2", (second as TrackerDecision.NewSession).session.sessionId)
    }
}

class CallNotificationParserTest {
    @Test
    fun `accepts incoming call notification with Answer and Decline actions`() {
        assertTrue(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.google.android.dialer",
                isCategoryCall = true,
                title = "Mom",
                text = "Incoming call",
                actionTitles = listOf("Decline", "Answer"),
            ),
        )
    }

    @Test
    fun `rejects missed and ongoing calls`() {
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.google.android.dialer",
                isCategoryCall = true,
                title = "Missed call",
                text = "Mom",
                actionTitles = listOf("Call back", "Message"),
            ),
        )
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.whatsapp",
                isCategoryCall = true,
                title = "Rajesh",
                text = "Ongoing voice call",
                actionTitles = listOf("Hang up"),
            ),
        )
    }

    @Test
    fun `detects answer and decline action titles`() {
        assertTrue(CallNotificationParser.isAnswerAction("Answer"))
        assertTrue(CallNotificationParser.isAnswerAction("Accept"))
        assertTrue(CallNotificationParser.isDeclineAction("Decline"))
        assertTrue(CallNotificationParser.isDeclineAction("Reject"))
        assertFalse(CallNotificationParser.isAnswerAction("Message"))
    }

    @Test
    fun `extracts meaningful caller name skipping generic titles`() {
        assertEquals(
            "Mom",
            CallNotificationParser.extractCallerTitle(
                title = "Incoming voice call",
                text = "Mom",
                personName = null,
            ),
        )
        assertEquals(
            "Rajesh Sharma",
            CallNotificationParser.extractCallerTitle(
                title = "WhatsApp",
                text = "Incoming call",
                personName = "Rajesh Sharma",
            ),
        )
    }

    @Test
    fun `allows Truecaller notifications for unknown caller identification`() {
        assertFalse(CallNotificationParser.isIgnoredOverlayPackage("com.truecaller"))
    }

    @Test
    fun `decodes URL-encoded tel URIs from Google Phone notifications`() {
        assertEquals(
            "+917979930638",
            CallNotificationParser.decodeTelUri("tel:%2B917979930638"),
        )
        assertEquals(
            "+91 98765 43210",
            CallNotificationParser.decodeTelUri("tel:%2b91%2098765%2043210"),
        )
        assertNull(CallNotificationParser.decodeTelUri("mailto:test@example.com"))
    }

    @Test
    fun `extracts embedded phone numbers from notification text`() {
        assertEquals(
            "+91 98765 43210",
            CallNotificationParser.extractPhoneNumber("Mobile", "Incoming +91 98765 43210"),
        )
        assertNull(CallNotificationParser.extractPhoneNumber("Mom", "Incoming voice call"))
    }

    @Test
    fun `rejects outgoing cellular and VoIP calls`() {
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.whatsapp",
                isCategoryCall = true,
                title = "Mom",
                text = "Calling",
                actionTitles = listOf("Hang up"),
            ),
        )
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.whatsapp",
                isCategoryCall = true,
                title = "Mom",
                text = "Ringing",
                actionTitles = listOf("Hang up"),
            ),
        )
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "org.telegram.messenger",
                isCategoryCall = true,
                title = "Rajesh",
                text = "Voice call",
                actionTitles = emptyList(),
            ),
        )
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.google.android.dialer",
                isCategoryCall = true,
                title = "Mom",
                text = "Outgoing call",
                actionTitles = listOf("Speaker", "Mute", "Hang up"),
            ),
        )
        assertFalse(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.whatsapp",
                isCategoryCall = true,
                title = "Mom",
                text = "Incoming voice call",
                actionTitles = listOf("Decline", "Answer"),
                callType = CallNotificationParser.CALL_TYPE_ONGOING,
            ),
        )
    }

    @Test
    fun `accepts CallStyle incoming VoIP call using PendingIntent extras even without action titles`() {
        assertTrue(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "org.telegram.messenger",
                isCategoryCall = true,
                title = "Mom",
                text = "Voice call",
                actionTitles = emptyList(),
                callType = CallNotificationParser.CALL_TYPE_INCOMING,
                hasAnswerIntent = true,
                hasDeclineIntent = true,
            ),
        )
    }

    @Test
    fun `does not reject incoming call when contact name contains calling`() {
        assertTrue(
            CallNotificationParser.isLikelyIncomingCall(
                packageName = "com.google.android.dialer",
                isCategoryCall = true,
                title = "Calling Home",
                text = "Incoming call",
                actionTitles = listOf("Decline", "Answer"),
            ),
        )
    }

    @Test
    fun `switches notificationKey when later VoIP notification carries actions`() {
        val tracker = CallSessionTracker(clockMs = { 1_000L }, sessionIdFactory = { "voip1" })
        tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.NOTIFICATION,
                displayTitle = "Mom",
                voipPackage = "com.whatsapp",
                isVoip = true,
                notificationKey = "summary_key",
                actionTitles = emptyList(),
                hasCallActions = false,
                receivedAtMs = 1_000L,
            ),
        )
        val enriched = tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.NOTIFICATION,
                displayTitle = "Mom",
                voipPackage = "com.whatsapp",
                isVoip = true,
                notificationKey = "action_key",
                actionTitles = emptyList(),
                hasCallActions = true,
                receivedAtMs = 1_200L,
            ),
        )
        assertTrue(enriched is TrackerDecision.Enriched)
        assertEquals("action_key", (enriched as TrackerDecision.Enriched).session.notificationKey)
        assertEquals("voip1", tracker.onNotificationNonRinging("action_key"))
    }

    @Test
    fun `ends active cellular session when its notification flips to non-ringing`() {
        val tracker = CallSessionTracker(clockMs = { 1_000L }, sessionIdFactory = { "cell1" })
        tracker.onIncomingEvent(
            IncomingCallEvent(
                source = CallSource.NOTIFICATION,
                displayTitle = "Amit",
                isVoip = false,
                notificationKey = "dialer_key",
                actionTitles = listOf("Decline", "Answer"),
                receivedAtMs = 1_000L,
            ),
        )
        assertEquals("cell1", tracker.onNotificationNonRinging("dialer_key"))
        assertNull(tracker.currentSession())
    }
}
