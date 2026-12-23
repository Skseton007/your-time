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
 * Battery (0.7.0): no more constant looking. Android calls us when a chosen (or payment) app comes to the front or
 * leaves it ([FrontWatch]); only then a short burst of usage queries confirms it. Between those moments there is one
 * safety look every [SAFETY_MS] while the phone is unlocked, and nothing at all when it is locked, protection is off or
 * no app is chosen. If the phone does not offer the callback, the 0.6.0 polling is used. No wake locks.
 */
class KeeperService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var front: String? = null      // last app that came to the front (usage events)
    private var frontAt = 0L               // when it did (wall clock)
    private var lastTs = 0L                // newest event already handled
    private var cursor = 0L
    private var ime: Set<String> = emptySet()
    private var launchers: Set<String> = emptySet()   // Home / Recents apps
    private var polling = false
    private var hotUntil = 0L              // uptime: fast ticks until then
    private var lastEval = 0L              // uptime of the last full decision
    private var burstUntil = 0L            // uptime: confirm a front change with quick looks until then
    private var lastOn = 0L                // uptime of the last switch-on
    private var rebinds = 0                // repairs tried for the current visit
    @Volatile private var targetUids: Set<Int> = emptySet()    // chosen apps
    @Volatile private var paymentUids: Set<Int> = emptySet()   // installed payment apps
    private val watch by lazy { FrontWatch(this, ::onFrontCallback) }
    private var um: UsageStatsManager? = null
    private var dataJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) { evaluate("list changed") }
    }

    /** From Android (binder thread): an app's process came to the top or left it. */
    private fun onFrontCallback(uid: Int, front: Boolean) {
        if (uid in paymentUids) {
            // Step aside at once and stay away while it starts (a slow start or app lock can take seconds), also when we
            // were just about to switch on. A chosen app that really comes to the front later ends the hold by itself.
            if (front) PaymentGuard.turnOff(this, "payment app opening", holdMs = 15_000)
            else PaymentGuard.releaseHold()
            // Looking around is only needed when a chosen app was in front a moment ago. Using payment apps from Home
            // costs nothing more: the next chosen app reports itself.
            main.post { if (Repo.data.value.apps.any { it.pkg == this.front }) burst() }
        } else if (uid in targetUids) main.post { burst() }
    }

    private fun refreshUids() {
        val d = Repo.data.value
        fun uid(p: String) = runCatching { packageManager.getPackageUid(p, 0) }.getOrNull()
        targetUids = d.apps.mapNotNull { uid(it.pkg) }.toSet()
        paymentUids = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName }.distinct().filter { PaymentGuard.isPayment(it) }.mapNotNull { uid(it) }.toSet()
        }.getOrDefault(emptySet()) - targetUids
    }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = refreshUids()
    }

    /** Something changed: look quickly for a moment, until the usage events confirm which app is in front. */
    private fun burst() {
        if (!polling) { kick(); return }
        burstUntil = SystemClock.uptimeMillis() + BURST_MS
        main.removeCallbacks(tick); main.post(tick)
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { ReviveAlarm.soon(c); stopPolling(); front = null; evaluate("screen off"); Repo.flush() }
                // Screen on behind the lock screen: nothing can be opened yet, wait for the unlock. vivo freezes the
                // app while locked and can drop ACTION_USER_PRESENT, so a light 1 s check runs ONLY while the lock
                // screen is showing (no usage query) and starts the real look the moment the phone is unlocked.
                Intent.ACTION_SCREEN_ON -> { ReviveAlarm.soon(c); main.removeCallbacks(alive); main.postDelayed(alive, ALIVE_MS); kick() }
                else -> startPolling()          // unlocked
            }
        }
    }

    /** Wake up if there is something to do: look now when unlocked, else wait for the unlock (screen on only). */
    fun kick() {
        if (!needed()) return
        if (unlocked()) { if (polling) { main.removeCallbacks(tick); main.post(tick) } else startPolling() }
        else if (getSystemService(PowerManager::class.java).isInteractive) { main.removeCallbacks(unlockWatch); main.post(unlockWatch) }
    }

    private val unlockWatch = object : Runnable {
        override fun run() {
            if (polling || !needed() || !getSystemService(PowerManager::class.java).isInteractive) return
            if (unlocked()) startPolling() else main.postDelayed(this, UNLOCK_CHECK_MS)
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
            launchers = runCatching {
                packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    .map { it.activityInfo.packageName }.toSet()
            }.getOrDefault(emptySet()) + setOf("com.android.launcher3", "com.bbk.launcher2", "com.vivo.launcher",
                "com.android.systemui", "com.vivo.privacylauncher", "com.vivo.xspace")
            runCatching {
                contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer)
            }
            ContextCompat.registerReceiver(this, screen, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            ContextCompat.registerReceiver(this, packages, IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package")
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            watch.start()
            scope.launch {
                Repo.data.map { Triple(it.apps.map { a -> a.pkg }, it.settings.payExtra, it.settings.payRemoved) }
                    .distinctUntilChanged().collect { refreshUids() }
            }
            // Protection switched on/off or apps added/removed: wake up or go fully to sleep (no idle timer).
            dataJob = scope.launch {
                Repo.data.map { it.settings.master && it.apps.isNotEmpty() }.distinctUntilChanged().collect { on ->
                    if (on) { ReviveAlarm.schedule(this@KeeperService); kick() }
                    else { ReviveAlarm.cancel(this@KeeperService); stopPolling(); evaluate("nothing to guard") }
                }
            }
        }
        instance = this
        if (unlocked()) startPolling() else { evaluate("start, locked or screen off"); kick() }
        return START_STICKY
    }

    private fun startPolling() {
        hotUntil = SystemClock.uptimeMillis() + HOT_MS
        burstUntil = SystemClock.uptimeMillis() + BURST_MS
        if (!needed()) return
        if (polling) { main.removeCallbacks(tick); main.post(tick); return }     // awake already: look now
        main.removeCallbacks(unlockWatch)
        polling = true
        lastEval = 0
        main.removeCallbacks(tick); main.post(tick)
    }

    private fun stopPolling() {
        polling = false
        main.removeCallbacks(tick)
        main.removeCallbacks(unlockWatch)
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
            if (watch.active) {
                // Confirmed: a last look shortly after is enough. Otherwise keep looking until the burst is over.
                if (changed) burstUntil = minOf(burstUntil, now + SETTLE_MS)
                main.postDelayed(this, if (now < burstUntil) BURST_POLL_MS else SAFETY_MS)
                return
            }
            // Fast where a chosen app is usually opened from (Home / Recents) and right after a change; slow while
            // you stay in another app (a direct jump from there into a chosen app is seen within CALM_POLL_MS).
            val fast = now < hotUntil || front == null || front in launchers
            main.postDelayed(this, if (fast) POLL_MS else CALM_POLL_MS)
        }
    }

    /** New "app came to the front" events since the last look. Returns true if the front app changed. */
    private fun readEvents(): Boolean {
        val um = um ?: getSystemService(UsageStatsManager::class.java)?.also { um = it } ?: return false
        val now = System.currentTimeMillis()
        // First look after a (re)start: far enough back to find an app that has been open for hours.
        val from = if (cursor == 0L) now - 12 * 60 * 60_000L else cursor - 2_000   // overlap: events can arrive a bit late
        val events = runCatching { um.queryEvents(from, now) }.getOrNull() ?: return false
        val e = UsageEvents.Event()
        var changed = false
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            if (e.timeStamp < lastTs || (e.timeStamp == lastTs && e.packageName == front)) continue
            lastTs = e.timeStamp
            if (e.packageName != front) rebinds = 0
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
        val left = PaymentGuard.heldUntil - System.currentTimeMillis()
        if (want && frontAt <= PaymentGuard.heldAt && left > 0) {
            want = false
            main.removeCallbacks(recheck); main.postDelayed(recheck, left + 50)    // still the same app then? back on
        }
        val listed = PaymentGuard.isListed(this)
        // The last word before switching on: is the chosen app STILL in front? (never act on an old look)
        if (want && !listed && readEvents() && front != f) { evaluate(why); return }
        if (want && !listed) {
            if (PaymentGuard.turnOn(this, "front: $f")) { lastOn = SystemClock.uptimeMillis(); main.removeCallbacks(startCheck); main.postDelayed(startCheck, 3_000) }
        }
        else if (want && GuardService.instance == null && SystemClock.uptimeMillis() - lastOn > 4_000 && rebinds < 2) {
            main.removeCallbacks(startCheck); main.postDelayed(startCheck, 1_500)      // listed but dead
        }
        else if (!want && listed) PaymentGuard.turnOff(this, why ?: "front: ${f ?: "none"}")
    }

    /** Survived the first minute after screen-on (vivo's favourite moment to kill): the alarm can go back to its slow pace. */
    private val alive = Runnable { if (needed()) ReviveAlarm.schedule(this) }

    private val recheck = Runnable { if (polling) { readEvents(); evaluate(null) } }

    /**
     * 3 s after switching on in a chosen app: did Android really start the service? If not (it can stay "in the list but
     * not running" after a crash or kill), take our entry out and put it back, twice at most per visit.
     */
    private val startCheck: Runnable = Runnable {
        readEvents()
        val f = front
        if (f == null || Repo.data.value.apps.none { it.pkg == f } || !PaymentGuard.isListed(this)) return@Runnable
        val up = GuardService.instance != null
        if (!up && rebinds < 2) {
            rebinds++
            PaymentGuard.turnOff(this, "not running, trying again")
            evaluate(null)
        } else SelfCheck.onSwitchOnResult(this, up)
    }

    override fun onDestroy() {
        running = false
        if (instance === this) instance = null
        stopPolling()
        watch.stop()
        runCatching { unregisterReceiver(packages) }
        dataJob?.cancel()
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        runCatching { contentResolver.unregisterContentObserver(observer) }
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "keeper"
        private const val BURST_MS = 3_000L       // after a callback / unlock: how long to look for the confirming event
        private const val BURST_POLL_MS = 150L
        private const val SETTLE_MS = 400L
        private const val SAFETY_MS = 60_000L     // unlocked, nothing happening: one look in case a callback was lost
        private const val ALIVE_MS = 40_000L
        private const val POLL_MS = 400L          // fast ticks: right after unlock or an app change
        private const val CALM_POLL_MS = 2_000L   // staying in another (not chosen) app after HOT_MS
        private const val HOT_MS = 10_000L
        private const val EVAL_MS = 5_000L        // full on/off decision at least this often while looking
        private const val UNLOCK_CHECK_MS = 1_000L // lock screen showing: is the phone unlocked yet? (no usage query)
        @Volatile var running = false
        @Volatile private var instance: KeeperService? = null
        /**
         * The app really in front right now, from the usage events (main thread only). Floating windows (vivo's payment
         * check, bubbles) never show up here, so it tells "covered for a moment" from "left". Null = not known.
         */
        fun freshFront(): String? {
            val k = instance ?: return null
            if (k.readEvents()) k.main.post { k.evaluate(null) }
            return k.front
        }

        /** Android tells us about front apps (true) or we have to poll (false). */
        val eventDriven get() = instance?.watch?.active == true
        /** Last app that came to the front, as the switcher sees it (debug panel). */
        @Volatile var currentFront: String? = null

        /** Switcher: only when the permissions are there. Safe to call any time. */
        fun startKeepOn(c: Context) {
            val app = c.applicationContext
            // Already running: make sure it is awake (an unlock broadcast can be lost while vivo froze the app).
            if (running) { instance?.let { k -> k.main.post { k.kick() } }; return }
            if (!PaymentGuard.switcher(app)) return
            runCatching { app.startForegroundService(Intent(app, KeeperService::class.java)) }
        }
    }
}
