package com.callannouncer.call_announcer

import android.content.Context
import android.media.AudioManager
import com.callannouncer.call_announcer.actions.CallActionExecutor
import com.callannouncer.call_announcer.audio.AudioController
import com.callannouncer.call_announcer.audio.BluetoothAudioRouter
import com.callannouncer.call_announcer.data.AliasRepository
import com.callannouncer.call_announcer.data.AppDatabase
import com.callannouncer.call_announcer.data.AudioSnapshotStore
import com.callannouncer.call_announcer.data.PhoneNormalizer
import com.callannouncer.call_announcer.data.SettingsRepository
import com.callannouncer.call_announcer.logging.DiagnosticLogger
import com.callannouncer.call_announcer.messaging.MessageEventDispatcher
import com.callannouncer.call_announcer.pipeline.AnnouncementCoordinator
import com.callannouncer.call_announcer.speech.SherpaOnnxKwsEngine
import com.callannouncer.call_announcer.speech.TtsEngine
import com.callannouncer.call_announcer.telephony.CallEventDispatcher
import com.callannouncer.call_announcer.telephony.CallSessionTracker
import com.callannouncer.call_announcer.telephony.CallStateMonitor

/**
 * Lightweight manual service container shared across MainActivity,
 * CallScreeningService, and NotificationListenerService (even when Flutter UI is dead).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val phoneNormalizer: PhoneNormalizer by lazy { PhoneNormalizer() }
    val audioSnapshotStore: AudioSnapshotStore by lazy { AudioSnapshotStore(appContext) }
    val logger: DiagnosticLogger by lazy { DiagnosticLogger(database.diagnosticLogDao()) }
    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(database.appSettingsDao())
    }
    val aliasRepository: AliasRepository by lazy {
        AliasRepository(
            aliasDao = database.aliasDao(),
            settingsDao = database.appSettingsDao(),
            phoneNormalizer = phoneNormalizer,
        )
    }
    val bluetoothRouter: BluetoothAudioRouter by lazy {
        BluetoothAudioRouter(appContext, logger)
    }
    val audioController: AudioController by lazy {
        AudioController(appContext, audioSnapshotStore, bluetoothRouter, logger)
    }
    val ttsEngine: TtsEngine by lazy { TtsEngine(appContext, logger) }
    val kwsEngine: SherpaOnnxKwsEngine by lazy { SherpaOnnxKwsEngine(appContext, logger) }
    val callActionExecutor: CallActionExecutor by lazy {
        CallActionExecutor(appContext, audioController, logger)
    }
    val announcementCoordinator: AnnouncementCoordinator by lazy {
        AnnouncementCoordinator(
            settingsRepository = settingsRepository,
            audioController = audioController,
            ttsEngine = ttsEngine,
            kwsEngine = kwsEngine,
            callActionExecutor = callActionExecutor,
            logger = logger,
        )
    }
    val sessionTracker: CallSessionTracker by lazy { CallSessionTracker() }
    private val audioManager: AudioManager? by lazy {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    val callEventDispatcher: CallEventDispatcher by lazy {
        CallEventDispatcher(
            aliasRepository = aliasRepository,
            phoneNormalizer = phoneNormalizer,
            sessionTracker = sessionTracker,
            announcementCoordinator = announcementCoordinator,
            logger = logger,
            audioModeProvider = { audioManager?.mode ?: AudioManager.MODE_NORMAL },
        )
    }
    val messageEventDispatcher: MessageEventDispatcher by lazy {
        MessageEventDispatcher(
            aliasRepository = aliasRepository,
            settingsRepository = settingsRepository,
            audioController = audioController,
            sessionTracker = sessionTracker,
            announcementCoordinator = announcementCoordinator,
            logger = logger,
        )
    }
    val callStateMonitor: CallStateMonitor by lazy {
        CallStateMonitor(
            context = appContext,
            logger = logger,
            onStateChanged = { state -> callEventDispatcher.onLifecycleStateChanged(state) },
        )
    }
}
