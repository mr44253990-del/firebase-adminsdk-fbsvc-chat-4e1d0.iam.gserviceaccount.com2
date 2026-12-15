package com.example

import android.app.Application
import com.example.call.CallFloatingBubble

/** Process entry point: installs the app-wide visibility tracker used by the floating call bubble. */
class ConvoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CallFloatingBubble.install(this)
        // Scheduled-message alarms are lost on reboot / force-stop; re-arm them.
        runCatching { com.example.service.ScheduledMessageManager.rescheduleAll(this) }
    }
}
