package com.yourtime.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import com.yourtime.app.ui.MainActivity
import com.yourtime.app.util.LocaleUtil

/**
 * Layer 3: runs at every app start, phone boot and app update (each starts the process) and when the app is opened.
 * Checks the two one-time permissions and whether Android lets the service run at all, repairs what it can
 * (component state, left-over pause, keeper) and never fails quietly: an in-app card on Home for every problem, and one
 * notification when something that worked before is lost (or Android blocks the service).
 */
object SelfCheck {
    enum class Issue { GRANT_MISSING, USAGE_MISSING, BLOCKED, BATTERY }

    private const val PREFS = "self_check"
    private const val CHANNEL = "attention"
    private const val NOTIF = 4612
    private const val BLOCK_AFTER = 3            // switched on 3 times in a row without the service ever starting

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Problems right now (none while protection is off: nothing needs to run then). */
    fun issues(c: Context): List<Issue> {
        if (!Repo.data.value.settings.master) return emptyList()
        val out = ArrayList<Issue>()
        if (!PaymentGuard.canToggle(c)) out += Issue.GRANT_MISSING
        if (!PaymentGuard.canSeeFront(c)) out += Issue.USAGE_MISSING
        if (blocked(c)) out += Issue.BLOCKED
        if (!batteryFree(c)) out += Issue.BATTERY
        return out
    }

    /** Not battery-optimised. Otherwise Android puts us in its "restricted" group and the restart after a kill waits for hours. */
    fun batteryFree(c: Context) = c.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    /** How often the phone killed the app in the last 24 h, and when last (null = never / unknown). */
    fun kills(c: Context): Pair<Int, Long?> {
        if (Build.VERSION.SDK_INT < 30) return 0 to null
        val since = System.currentTimeMillis() - 24 * 60 * 60_000L
        val l = runCatching {
            c.getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, 0, 0)
                .filter { it.timestamp >= since && it.reason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY }
        }.getOrDefault(emptyList())
        return l.size to l.maxOfOrNull { it.timestamp }
    }

    fun run(c: Context, why: String) {
        val app = c.applicationContext
        runCatching {
            ComponentGuard.sync(app)
            PaymentGuard.recover(app)
            KeeperService.startKeepOn(app)
            WatchdogJob.schedule(app)
            if (PaymentGuard.switcher(app)) prefs(app).edit().putBoolean("had_switcher", true).apply()
            val iss = issues(app)
            Log.i("YT-Check", "$why: ${if (iss.isEmpty()) "ok" else iss.joinToString()}")
            // Notify only about what worked before and is now lost, or a block by Android. A fresh setup has the guide.
            val notifyFor = iss.filter { it != Issue.BATTERY }.filter { it == Issue.BLOCKED || prefs(app).getBoolean("had_switcher", false) }
            val key = notifyFor.joinToString()
            if (notifyFor.isEmpty()) {
                app.getSystemService(NotificationManager::class.java)?.cancel(NOTIF)
                prefs(app).edit().remove("notified").apply()
            } else if (Repo.data.value.settings.guideDone && prefs(app).getString("notified", "") != key) {
                notify(app, notifyFor)
                prefs(app).edit().putString("notified", key).apply()
            }
        }
    }

    // ------------------------------------------------------------------ Android blocks the service

    /** KeeperService switched us on and the service never started (Advanced Protection or a phone maker's limit). */
    fun onSwitchOnResult(c: Context, started: Boolean) {
        val p = prefs(c)
        val n = if (started) 0 else p.getInt("no_start", 0) + 1
        if (n == p.getInt("no_start", -1)) return
        p.edit().putInt("no_start", n).apply()
        if (n == BLOCK_AFTER || (started && p.getString("notified", "")?.contains("BLOCKED") == true)) run(c, "switch-on check")
    }

    fun blocked(c: Context): Boolean = prefs(c).getInt("no_start", 0) >= BLOCK_AFTER || advancedProtectionBlocks(c)

    /**
     * Android's Advanced Protection mode. Android 17 removes accessibility access from apps that are not verified
     * accessibility tools while it is on. Read through reflection (the API is newer than this app's SDK); null = unknown.
     */
    fun advancedProtection(c: Context): Boolean? {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching {
            val m = c.getSystemService("advanced_protection") ?: return null
            m.javaClass.getMethod("isAdvancedProtectionEnabled").invoke(m) as? Boolean
        }.getOrNull()
    }

    private fun advancedProtectionBlocks(c: Context) = Build.VERSION.SDK_INT >= 37 && advancedProtection(c) == true

    private fun notify(c: Context, iss: List<Issue>) {
        val lc = LocaleUtil.wrap(c)
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, lc.getString(R.string.notif_attn_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(c, 23, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = lc.getString(if (Issue.BLOCKED in iss) R.string.notif_attn_blocked else R.string.notif_attn_lost)
        runCatching {
            nm.notify(NOTIF, NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(lc.getString(R.string.attn_title)).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true).setContentIntent(pi).build())
        }
    }
}
