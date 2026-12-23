package com.callannouncer.call_announcer

import android.app.Application

class CallAnnouncerApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // ADR-007: Recover ring volume immediately if a prior crash left it ducked/muted.
        container.audioController.recoverIfStaleOnStartup()
        // Registers TelephonyCallback immediately if READ_PHONE_STATE is already granted.
        container.callStateMonitor.ensureRegistered()
    }
}
