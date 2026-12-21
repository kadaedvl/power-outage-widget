package com.example.poewidget

import android.app.Application
import android.content.Intent
import android.content.IntentFilter

/** Registers dynamic receivers for screen and time change events. */
class PoeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OutageAlerts.ensureChannels(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        try {
            registerReceiver(TickReceiver(), filter)
        } catch (_: Exception) {
        }
    }
}
