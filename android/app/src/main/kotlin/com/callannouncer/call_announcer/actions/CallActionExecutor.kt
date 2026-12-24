package com.callannouncer.call_announcer.actions

import android.Manifest
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.callannouncer.call_announcer.audio.AudioController
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.speech.VoiceCommand
import com.callannouncer.call_announcer.telephony.NotificationCallActions

enum class ActionStep {
    TELECOM_ACCEPT,
    NOTIFICATION_ANSWER,
    TELECOM_END,
    NOTIFICATION_DECLINE,
    AUDIO_MUTE_RING,
}

data class ActionExecutionResult(
    val succeeded: Boolean,
    val via: String,
    val keepRingMutedUntilIdle: Boolean = false,
)

/**
 * Pure-Kotlin action routing planner (unit-tested on JVM).
 *
 * Guardrail D1: Never uses TelecomManager.silenceRinger() for non-dialer apps
 * (requires MODIFY_PHONE_STATE). Always uses AudioManager + DND access instead.
 */
object CallActionPlanner {
    fun plan(
        command: VoiceCommand,
        isVoip: Boolean,
        hasAnswerPhoneCallsPermission: Boolean,
        hasNotificationAnswerIntent: Boolean,
        hasNotificationDeclineIntent: Boolean,
    ): List<ActionStep> {
        return when (command) {
            VoiceCommand.ANSWER -> buildList {
                if (!isVoip && hasAnswerPhoneCallsPermission) add(ActionStep.TELECOM_ACCEPT)
                if (hasNotificationAnswerIntent) add(ActionStep.NOTIFICATION_ANSWER)
            }

            VoiceCommand.REJECT -> buildList {
                if (!isVoip && hasAnswerPhoneCallsPermission) add(ActionStep.TELECOM_END)
                if (hasNotificationDeclineIntent) add(ActionStep.NOTIFICATION_DECLINE)
            }

            VoiceCommand.SILENCE -> listOf(ActionStep.AUDIO_MUTE_RING)
        }
    }
}

class CallActionExecutor(
    context: Context,
    private val audioController: AudioController,
    private val logger: DiagnosticLogger,
) {
    private val appContext = context.applicationContext
    private val telecomManager =
        appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

    fun execute(
        command: VoiceCommand,
        isVoip: Boolean,
        notificationActions: NotificationCallActions?,
        sessionId: String,
        isSimulated: Boolean,
    ): ActionExecutionResult {
        if (isSimulated) {
            logger.info("Action", "SIMULATED cmd=${command.wireValue} (no real call modified)", sessionId)
            return ActionExecutionResult(succeeded = true, via = "simulated")
        }

        val hasAnswerPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ANSWER_PHONE_CALLS,
        ) == PackageManager.PERMISSION_GRANTED

        val steps = CallActionPlanner.plan(
            command = command,
            isVoip = isVoip,
            hasAnswerPhoneCallsPermission = hasAnswerPerm,
            hasNotificationAnswerIntent = notificationActions?.answerIntent != null,
            hasNotificationDeclineIntent = notificationActions?.declineIntent != null,
        )

        if (steps.isEmpty()) {
            logger.warn(
                "Action",
                "ACTION_UNAVAILABLE cmd=${command.wireValue} voip=$isVoip hasPerm=$hasAnswerPerm hasNotif=${notificationActions != null}",
                sessionId,
            )
            return ActionExecutionResult(succeeded = false, via = "none")
        }

        for (step in steps) {
            when (step) {
                ActionStep.TELECOM_ACCEPT -> {
                    if (tryTelecomAccept(sessionId)) {
                        return ActionExecutionResult(succeeded = true, via = "telecom_accept")
                    }
                }

                ActionStep.NOTIFICATION_ANSWER -> {
                    if (trySendIntent(notificationActions?.answerIntent, "notif_answer", sessionId)) {
                        return ActionExecutionResult(succeeded = true, via = "notif_answer")
                    }
                }

                ActionStep.TELECOM_END -> {
                    if (tryTelecomEnd(sessionId)) {
                        return ActionExecutionResult(succeeded = true, via = "telecom_end")
                    }
                }

                ActionStep.NOTIFICATION_DECLINE -> {
                    if (trySendIntent(notificationActions?.declineIntent, "notif_decline", sessionId)) {
                        return ActionExecutionResult(succeeded = true, via = "notif_decline")
                    }
                }

                ActionStep.AUDIO_MUTE_RING -> {
                    val muted = audioController.silenceRingerForCurrentCall(sessionId)
                    if (muted) {
                        logger.info("Action", "ACTION_SILENCE ok=true (muted until call ends)", sessionId)
                        return ActionExecutionResult(
                            succeeded = true,
                            via = "audio_mute_ring",
                            keepRingMutedUntilIdle = true,
                        )
                    }
                }
            }
        }

        logger.warn("Action", "ACTION_FAILED cmd=${command.wireValue} after trying $steps", sessionId)
        return ActionExecutionResult(succeeded = false, via = "exhausted")
    }

    @Suppress("DEPRECATION")
    private fun tryTelecomAccept(sessionId: String): Boolean {
        val tm = telecomManager ?: return false
        return try {
            tm.acceptRingingCall()
            logger.info("Action", "ACTION_ANSWER via=telecom_accept ok=true", sessionId)
            true
        } catch (e: SecurityException) {
            logger.warn("Action", "telecom_accept denied: ${e.message}", sessionId)
            false
        } catch (e: Throwable) {
            logger.warn("Action", "telecom_accept failed: ${e.message}", sessionId)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun tryTelecomEnd(sessionId: String): Boolean {
        val tm = telecomManager ?: return false
        return try {
            val ended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                tm.endCall()
            } else {
                false
            }
            logger.info("Action", "ACTION_REJECT via=telecom_end ok=$ended", sessionId)
            ended
        } catch (e: SecurityException) {
            logger.warn("Action", "telecom_end denied: ${e.message}", sessionId)
            false
        } catch (e: Throwable) {
            logger.warn("Action", "telecom_end failed: ${e.message}", sessionId)
            false
        }
    }

    private fun trySendIntent(intent: PendingIntent?, label: String, sessionId: String): Boolean {
        if (intent == null) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    )
                    .toBundle()
                intent.send(appContext, 0, null, null, null, null, opts)
            } else {
                intent.send()
            }
            logger.info("Action", "ACTION via=$label ok=true", sessionId)
            true
        } catch (e: PendingIntent.CanceledException) {
            logger.warn("Action", "$label canceled: ${e.message}", sessionId)
            false
        } catch (e: Throwable) {
            logger.warn("Action", "$label failed (${e.javaClass.simpleName}): ${e.message}", sessionId)
            false
        }
    }
}
