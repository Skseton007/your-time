package com.yourtime.app.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import com.yourtime.app.ui.MainActivity
import com.yourtime.app.util.LocaleUtil

/**
 * The switcher (only when both one-time permissions are granted, see [PaymentGuard.switcher]).
 *
 * Your Time's accessibility service is OFF by default. This small foreground service watches which app is in front
 * with Android's usage events (no accessibility needed) and puts our own entry into Android's list ONLY while one of
 * the chosen apps is in front. Everywhere else - Home, Recents, app lock, notification shade, every payment app - it
 * is out of the list, so payment apps never see it. GuardService takes itself out the moment the chosen app is left.
 *
 * Battery: it only polls while the screen is on and unlocked (a cheap in-memory query), and does nothing with the
 * screen off. No wake locks, no alarms.
 */
class KeeperService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var front: String? = null      // last app that came to the front (usage events)
    private var frontAt = 0L               // when it did (wall clock)
    private var lastTs = 0L                // newest event already handled
    private var cursor = 0L
    private var ime: Set<String> = emptySet()
    private var polling = false

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) { evaluate("list changed") }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { stopPolling(); front = null; evaluate("screen off") }
                else -> startPolling()          // screen on / unlocked
            }
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val lc = LocaleUtil.wrap(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, lc.getString(R.string.notif_keeper_channel), NotificationManager.IMPORTANCE_MIN)
            .apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 22, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat)
            .setPriority(NotificationCompat.PRIORITY_MIN).setOngoing(true).setSilent(true).setContentIntent(open)
            .setContentTitle(lc.getString(R.string.notif_keeper_title)).build()
        val ok = runCatching {
            ServiceCompat.startForeground(this, 4611, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        }.isSuccess
        if (!ok) { running = false; stopSelf(); return START_NOT_STICKY }
        if (!PaymentGuard.switcher(this)) { running = false; stopSelf(); return START_NOT_STICKY }
        if (!running) {
            running = true
            ime = runCatching { getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet() }
                .getOrDefault(emptySet())
            runCatching {
                contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer)
            }
            ContextCompat.registerReceiver(this, screen, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        if (getSystemService(PowerManager::class.java).isInteractive) startPolling() else evaluate("start, screen off")
        return START_STICKY
    }

    private fun startPolling() {
        if (polling) return
        polling = true
        main.removeCallbacks(tick); main.post(tick)
    }

    private fun stopPolling() {
        polling = false
        main.removeCallbacks(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!polling) return
            readEvents()
            evaluate(null)
            val d = Repo.data.value
            // Nothing to switch on for (protection off / no apps chosen): look rarely.
            main.postDelayed(this, if (d.settings.master && d.apps.isNotEmpty()) POLL_MS else IDLE_POLL_MS)
        }
    }

    /** New "app came to the front" events since the last look. */
    private fun readEvents() {
        val um = getSystemService(UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val from = if (cursor == 0L) now - 60 * 60_000L else cursor - 2_000   // overlap: events can arrive a bit late
        val events = runCatching { um.queryEvents(from, now) }.getOrNull() ?: return
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            if (e.timeStamp < lastTs || (e.timeStamp == lastTs && e.packageName == front)) continue
            lastTs = e.timeStamp
            front = e.packageName; frontAt = e.timeStamp; currentFront = front
            GuardService.sawFront(front, ime)
        }
        cursor = now
    }

    /** Decide: should our entry be in Android's list right now? */
    private fun evaluate(why: String?) {
        if (!PaymentGuard.switcher(this)) return
        val d = Repo.data.value
        val f = front
        val unlocked = getSystemService(PowerManager::class.java).isInteractive &&
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true
        var want = d.settings.master && unlocked && f != null && f != packageName &&
            !PaymentGuard.isPayment(f) && d.apps.any { it.pkg == f }
        // GuardService just switched itself off (payment app opening, tap in the notification shade...) while the usage
        // events may still show the old app in front: wait for a newer "came to the front" event.
        if (want && frontAt <= PaymentGuard.heldAt && System.currentTimeMillis() < PaymentGuard.heldUntil) want = false
        val listed = PaymentGuard.isListed(this)
        if (want && !listed) {
            if (PaymentGuard.turnOn(this, "front: $f")) { main.removeCallbacks(startCheck); main.postDelayed(startCheck, 3_000) }
        }
        else if (!want && listed) PaymentGuard.turnOff(this, why ?: "front: ${f ?: "none"}")
    }

    /** 3 s after switching on in a chosen app: did Android really start the service? (Advanced Protection etc.) */
    private val startCheck = Runnable {
        val f = front
        if (f != null && Repo.data.value.apps.any { it.pkg == f } && PaymentGuard.isListed(this))
            SelfCheck.onSwitchOnResult(this, GuardService.instance != null)
    }

    override fun onDestroy() {
        running = false
        stopPolling()
        main.removeCallbacksAndMessages(null)
        runCatching { contentResolver.unregisterContentObserver(observer) }
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "keeper"
        private const val POLL_MS = 400L
        private const val IDLE_POLL_MS = 3_000L
        @Volatile var running = false
        /** Last app that came to the front, as the switcher sees it (debug panel). */
        @Volatile var currentFront: String? = null

        /** Switcher: only when the permissions are there. Safe to call any time. */
        fun startKeepOn(c: Context) {
            val app = c.applicationContext
            if (running || !PaymentGuard.switcher(app)) return
            runCatching { app.startForegroundService(Intent(app, KeeperService::class.java)) }
        }
    }
}
