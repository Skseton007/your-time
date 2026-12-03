package com.yourtime.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yourtime.app.data.Repo

/**
 * Android re-binds an enabled accessibility service by itself after a reboot.
 * This only double-checks: if the service is switched off while protection is on, tell the user.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Repo.applyDue()
        SelfCheck.run(ctx, intent.action ?: "boot")
        if (Repo.data.value.settings.master && !GuardService.armed(ctx)) Notifier.protectionOff(ctx)
    }
}
