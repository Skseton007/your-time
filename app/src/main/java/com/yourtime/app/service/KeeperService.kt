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
import android.os.SystemClock
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import com.yourtime.app.ui.MainActivity
import com.yourtime.app.util.LocaleUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The switcher (only when both one-time permissions are granted, see [PaymentGuard.switcher]).
 *
 * Your Time's accessibility service is OFF by default. This small foreground service watches which app is in front
 * with Android's usage events (no accessibility needed) and puts our own entry into Android's list ONLY while one of
 * the chosen apps is in front. Everywhere else - Home, Recents, app lock, notification shade, every payment app - it
 * is out of the list, so payment apps never see it. GuardService takes itself out the moment the chosen app is left.
 *
 * Battery (0.6.0): it looks ONLY while the phone is unlocked with the screen on AND protection is on with at least one
 * chosen app; otherwise it is fully asleep (no timer at all, woken only by unlock / protection / app-list changes).
 * While looking, one tick = one in-memory usage query; the heavier on/off decision runs only when something changed
 * (new front app, hold ending, list changed) or every few seconds as a safety net. Fast ticks (400 ms) only for a
 * short while after unlock or an app change, then 1 s. No wake locks, no alarms.
 */
class KeeperService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var front: String? = null      // last app that came to the front (usage events)
    private var frontAt = 0L               // when it did (wall clock)
    private var lastTs = 0L                // newest event already handled
    private var cursor = 0L
    private var ime: Set<String> = emptySet()
    private var polling = false
    private var hotUntil = 0L              // uptime: fast ticks until then
    private var lastEval = 0L              // uptime of the last full decision
    private var um: UsageStatsManager? = null
    private var dataJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) { evaluate("list changed") }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { stopPolling(); front = null; evaluate("screen off"); Repo.flush() }
                // Screen on behind the lock screen: nothing can be opened yet, wait for the unlock.
                Intent.ACTION_SCREEN_ON -> if (unlocked()) startPolling()
                else -> startPolling()          // unlocked
            }
        }
    }

    private fun unlocked(): Boolean = getSystemService(PowerManager::class.java).isInteractive &&
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true

    /** Something to switch on for at all? (protection on and at least one chosen app) */
    private fun needed(): Boolean { val d = Repo.data.value; return d.settings.master && d.apps.isNotEmpty() }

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
            // Protection switched on/off or apps added/removed: wake up or go fully to sleep (no idle timer).
            dataJob = scope.launch {
                Repo.data.map { it.settings.master && it.apps.isNotEmpty() }.distinctUntilChanged().collect { on ->
                    if (on) { if (unlocked()) startPolling() }
                    else { stopPolling(); evaluate("nothing to guard") }
                }
            }
        }
        if (unlocked()) startPolling() else evaluate("start, locked or screen off")
        return START_STICKY
    }

    private fun startPolling() {
        hotUntil = SystemClock.uptimeMillis() + HOT_MS
        if (polling || !needed()) return
        polling = true
        lastEval = 0
        main.removeCallbacks(tick); main.post(tick)
    }

    private fun stopPolling() {
        polling = false
        main.removeCallbacks(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!polling) return
            if (!needed()) { stopPolling(); evaluate("nothing to guard"); return }
            val now = SystemClock.uptimeMillis()
            val changed = readEvents()
            if (changed) hotUntil = now + HOT_MS
            // Full decision only when needed: new front app, a hold that is about to end, or a periodic safety check.
            val wall = System.currentTimeMillis()
            if (changed || wall < PaymentGuard.heldUntil + POLL_MS * 2 || now - lastEval >= EVAL_MS) evaluate(null)
            main.postDelayed(this, if (now < hotUntil) POLL_MS else CALM_POLL_MS)
        }
    }

    /** New "app came to the front" events since the last look. Returns true if the front app changed. */
    private fun readEvents(): Boolean {
        val um = um ?: getSystemService(UsageStatsManager::class.java)?.also { um = it } ?: return false
        val now = System.currentTimeMillis()
        val from = if (cursor == 0L) now - 60 * 60_000L else cursor - 2_000   // overlap: events can arrive a bit late
        val events = runCatching { um.queryEvents(from, now) }.getOrNull() ?: return false
        val e = UsageEvents.Event()
        var changed = false
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            if (e.timeStamp < lastTs || (e.timeStamp == lastTs && e.packageName == front)) continue
            lastTs = e.timeStamp
            changed = true                 // also a newer resume of the same app (matters after a hold)
            front = e.packageName; frontAt = e.timeStamp; currentFront = front
            GuardService.sawFront(front, ime)
        }
        cursor = now
        return changed
    }

    /** Decide: should our entry be in Android's list right now? */
    private fun evaluate(why: String?) {
        lastEval = SystemClock.uptimeMillis()
        if (!PaymentGuard.switcher(this)) return
        val d = Repo.data.value
        val f = front
        val unlocked = unlocked()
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
        dataJob?.cancel()
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        runCatching { contentResolver.unregisterContentObserver(observer) }
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "keeper"
        private const val POLL_MS = 400L          // fast ticks: right after unlock or an app change
        private const val CALM_POLL_MS = 1_000L   // after HOT_MS without an app change
        private const val HOT_MS = 10_000L
        private const val EVAL_MS = 5_000L        // full on/off decision at least this often while looking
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
