package com.yourtime.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * Brings the switcher back when the phone killed the app (0.7.0). vivo kills it many times a day, often without the
 * restart Android normally does; the 15-min [WatchdogJob] alone left gaps of up to 3 hours.
 *
 * The alarm never wakes the phone (ELAPSED_REALTIME, inexact): with the screen off it simply waits, and is delivered
 * when the phone is awake again. Only works on time when battery use is unrestricted (SelfCheck.Issue.BATTERY).
 */
class ReviveAlarm : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        KeeperService.startKeepOn(c)
        schedule(c)
    }

    companion object {
        private const val PERIOD_MS = 10 * 60_000L
        private const val SOON_MS = 60_000L

        /** Normal pace. */
        fun schedule(c: Context) = set(c, PERIOD_MS)

        /** The screen just went on or off, when kills happen: be back about a minute later. */
        fun soon(c: Context) = set(c, SOON_MS)

        private fun set(c: Context, inMs: Long) {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            val pi = PendingIntent.getBroadcast(c, 4614, Intent(c, ReviveAlarm::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching { am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + inMs, pi) }
        }

        fun cancel(c: Context) {
            val pi = PendingIntent.getBroadcast(c, 4614, Intent(c, ReviveAlarm::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE) ?: return
            c.getSystemService(AlarmManager::class.java)?.cancel(pi)
        }
    }
}
