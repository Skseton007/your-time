package com.yourtime.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.yourtime.app.R
import com.yourtime.app.data.AppData
import com.yourtime.app.data.AppRule
import com.yourtime.app.data.AppRules
import com.yourtime.app.data.Keyword
import com.yourtime.app.data.KwAction
import com.yourtime.app.data.LimitAction
import com.yourtime.app.data.ReelMode
import com.yourtime.app.data.Repo
import com.yourtime.app.data.Rules
import com.yourtime.app.data.RulesConfig
import com.yourtime.app.engine.KeywordMatcher
import com.yourtime.app.engine.SNode
import com.yourtime.app.engine.Snapshot
import com.yourtime.app.util.LocaleUtil
import kotlin.math.ceil
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Idle by default (window-state events only). While a user-selected app is in the foreground it
 * widens its event mask, reads the visible screen at a throttled rate, and applies the rules.
 * The moment that app leaves the foreground it goes back to idle and removes every overlay.
 */
class GuardService : AccessibilityService() {

    companion object {
        @Volatile var instance: GuardService? = null

        fun enabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val cn = ComponentName(ctx, GuardService::class.java)
            return s.split(':').any { it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true) }
        }

        /** Protection is working: switched on now, or switched on automatically when a chosen app opens (switcher mode). */
        fun armed(ctx: Context): Boolean = enabled(ctx) || PaymentGuard.switcher(ctx)

        // ---- state that must survive the service being switched off and on (switcher mode re-binds it often).
        // Kept per process, so session counts, "today" de-duplication and link-opened detection carry over.
        private var lastFg: String? = null
        private var prevFg: String? = null
        private var fgSeq = 0                 // +1 every time another app comes to the front
        private var leftSeq = -1              // fgSeq when the chosen app was last left
        private val leftInReels = HashSet<String>()   // apps that were on their reels screen when we left them
        private var leftAt = 0L
        private var sessPkg: String? = null
        private var sessCount = 0
        private val sessSeen = HashSet<String>()
        private var dailyDay = ""
        private val dailySeen = HashSet<String>()
        private var streak = 0
        private var pauseUntil = 0L
        private var lastSwipe = 0L
        private val loggedCards = HashSet<Int>()
        private val allowedTitles = HashSet<String>()
        private val matchedPosts = HashMap<String, Keyword>()
        private var lastKeywords: Any? = null

        /** Another app came to the front (from our own window events, or from KeeperService's usage events while we are off). */
        fun sawFront(p: String?, ime: Set<String>) {
            if (p == null || p == "com.android.systemui" || p == "android" || p in ime || p.contains("inputmethod", true)) return
            if (PaymentGuard.isPayment(p) || p == lastFg) return
            prevFg = lastFg; lastFg = p; fgSeq++
        }

        private val DIGITS = Regex("[0-9][0-9,.]*")
        private val SPACES = Regex("\\s+")
        private const val GRACE_MS = 8_000L       // leaving the app for longer than this ends the session
        private const val COUNT_STABLE_MS = 700L   // a reel must stay on screen this long to count
        private const val SWIPE_GAP_MS = 1_500L    // minimum gap between automatic swipes
        private const val STREAK_LIMIT = 10        // matching reels in a row before auto-swipe pauses
        private const val PAUSE_MS = 30_000L
        private const val IDLE_INTERVAL = 300L
        private const val COVER_INTERVAL = 60L
        private const val WATCHDOG_MS = 1_000L     // while a chosen app is open: re-check once a second even without events
        private const val CALM_INTERVAL = 2_500L   // the same reel just plays; a scroll or tap ends the calm at once
        private const val HOLD_MS = 2_500L         // after switching ourselves off: KeeperService waits for a newer front app
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var ov: Overlays
    private var rules = RulesConfig(emptyMap())
    private var imePkgs: Set<String> = emptySet()
    private var screenOff: BroadcastReceiver? = null

    private var linkEligible = false
    private var launcherPkgs: Set<String> = emptySet()

    // foreground state
    private var active = false
    private var pkg: String? = null
    private var enteredAt = 0L
    private var clicked = false
    private var lastScan = 0L
    private var interval = IDLE_INTERVAL
    private var scanPending = false
    private val scanRun = Runnable { scanPending = false; scan() }
    private val watchdog = object : Runnable {
        override fun run() {
            if (!active) return
            scheduleScan()
            h.postDelayed(this, WATCHDOG_MS)
        }
    }
    private val uiScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var settingsJob: kotlinx.coroutines.Job? = null

    // reels state
    private var inReelsPrev = false
    private var linkMode = 0            // 0 none, 1 link-opened (one reel allowed), 2 opened from the feed
    private var linkKey: String? = null
    private var backCooldownUntil = 0L
    private var pendKey: String? = null
    private var pendSince = 0L
    private var countedKey: String? = null

    // keyword state
    private var matchedKey: String? = null
    private var swipeTries = 0
    private var dialogFor: String? = null
    private var lastClickText: String? = null
    private var lastClickAt = 0L

    // ------------------------------------------------------------------ lifecycle

    override fun onServiceConnected() {
        instance = this; up = true
        rules = Rules.load(this)
        ov = Overlays(this)
        imePkgs = runCatching {
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        launcherPkgs = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet()) + setOf("com.android.launcher", "com.android.launcher3", "com.bbk.launcher2", "com.vivo.launcher")
        setInfo(false)
        Notifier.clear(this)
        screenOff = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (active) deactivate(); switchOff("screen off") }
        }
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        Repo.applyDue()
        // Any settings change (mode, keywords, master switch, focus...) is applied at once: nothing stays hidden by mistake.
        settingsJob?.cancel()
        settingsJob = uiScope.launch {
            // Reel counts and match logs also change the data: they must not tear down and rebuild the popup every reel.
            Repo.data.distinctUntilChanged { a, b ->
                a.settings == b.settings && a.apps == b.apps && a.keywords == b.keywords && a.schedules == b.schedules
            }.collect {
                if (it.keywords != lastKeywords) { matchedPosts.clear(); lastKeywords = it.keywords }   // keywords changed
                if (!active) return@collect
                if (!it.settings.master) deactivate()
                else { ov.hideAll(); lastScan = 0; scheduleScan() }
            }
        }
        PaymentGuard.onConnected(this)
        rootInActiveWindow?.packageName?.toString()?.let { onWindow(it, null) }
        startProbe()
    }

    private fun startProbe() { probes = 0; h.removeCallbacks(connectProbe); h.postDelayed(connectProbe, 600) }

    /**
     * Switched on, but not working on the chosen app yet: the shade / a dialog covered it, or a pop-up of another app was
     * in front for a moment. No window event may follow, so look again (quickly at first, then every 2 s for a while).
     */
    private var probes = 0
    private val connectProbe = object : Runnable {
        override fun run() {
            if (active || instance !== this@GuardService || ++probes > (if (PaymentGuard.switcher(this@GuardService)) 60 else 8)) return
            val rp = rootInActiveWindow?.packageName?.toString()
            if (rp != null && Repo.data.value.apps.any { it.pkg == rp }) onWindow(rp, null)
            else if (rp != "com.android.systemui") coveredApp()?.let { enter(it) }
            if (!active) h.postDelayed(this, if (probes < 8) 700 else 2_000)
        }
    }

    /**
     * Switcher mode (permissions granted): Your Time stays in Android's list ONLY while a chosen app is in front.
     * The service takes itself out the moment the chosen app is left: the fastest possible signal, before any
     * payment app can be reached through Home, Recents, the notification shade or a share sheet.
     * Always with a hold: the app just left can still look "in front" in the usage events for a moment, and without it
     * KeeperService switched us on and off again several times within 0.1 s.
     */
    private fun switchOff(why: String) {
        if (!PaymentGuard.switcher(this)) return
        PaymentGuard.turnOff(this, why, HOLD_MS)
    }

    override fun onInterrupt() {}

    /** Developer mode: re-read rules.json without restarting the service. */
    fun reloadRules() { rules = Rules.load(this) }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private var up = false

    private fun shutdown() {
        val wasUp = up
        up = false
        if (instance === this) instance = null     // a newer instance may already be running after a quick off/on
        h.removeCallbacksAndMessages(null)
        settingsJob?.cancel()
        runCatching { screenOff?.let { unregisterReceiver(it) } }
        screenOff = null
        if (::ov.isInitialized) runCatching { ov.hideAll() }
        if (active) {     // switched off while a chosen app was open: remember it like a normal leave (grace, reels, link)
            pkg?.let { if (inReelsPrev) leftInReels.add(it) else leftInReels.remove(it) }
            leftAt = SystemClock.uptimeMillis(); leftSeq = fgSeq
        }
        active = false
        Repo.flush()
        // Switcher mode: being switched off is normal. Paused for a payment app on purpose: not an error either.
        if (wasUp && Repo.data.value.settings.master && !PaymentGuard.switcher(this) && PaymentGuard.pausedFor(this).isEmpty())
            Notifier.protectionOff(this)
    }

    /** Idle: only window-state events (a handful per minute). Active: also content/scroll/click. */
    private fun setInfo(activeNow: Boolean) {
        val i = serviceInfo ?: return
        i.notificationTimeout = if (activeNow) 0 else 100     // no event delay while a chosen app is open: smooth covers
        i.eventTypes = if (activeNow)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or AccessibilityEvent.TYPE_VIEW_CLICKED
        else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_VIEW_CLICKED   // clicks: only to spot a tap on a payment app's icon
        serviceInfo = i
    }

    // ------------------------------------------------------------------ which window is the chosen app's?

    /**
     * The chosen app's own window. The "active window" is not enough: vivo's security centre puts a floating window over
     * the next app after a payment app was open, and then that one is the active window although the app is in front.
     */
    private fun appRoot(p: String): AccessibilityNodeInfo? {
        rootInActiveWindow?.let { if (it.packageName?.toString() == p) return it }
        return runCatching {
            windows.firstNotNullOfOrNull { w ->
                if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) null
                else w.root?.takeIf { it.packageName?.toString() == p }
            }
        }.getOrNull()
    }

    /** Only covered by a floating window: the app is still in front (usage events) and its window is still on screen. */
    private fun stillFront(p: String): Boolean {
        val f = KeeperService.freshFront()
        return f == p && appRoot(p) != null
    }

    /** A chosen app that is in front although another window is the active one. */
    private fun coveredApp(): String? =
        KeeperService.freshFront()?.takeIf { f -> Repo.data.value.apps.any { it.pkg == f } && appRoot(f) != null }

    // ------------------------------------------------------------------ events

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val p = e.packageName?.toString() ?: return
        // A tap on a payment app's icon in the launcher: step out of its way BEFORE it starts its accessibility check.
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && !active && p in launcherPkgs) {
            val s = e.source
            if (s != null) {
                val b = StringBuilder()
                runCatching { collect(s, 0, b) }
                PaymentGuard.paymentPackageForLabel(this, b.toString())?.let { PaymentGuard.pause(this, it); return }
            }
            return
        }
        // Something else (quick settings, notification shade, another app) came to the front: take every overlay away.
        if (active && p != pkg && p !in imePkgs && e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val front = rootInActiveWindow?.packageName?.toString()
            if (front != pkg && (front == "com.android.systemui" || !stillFront(pkg!!))) ov.hideAll()
        }
        if (active && e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && p == "com.android.systemui") {
            deactivate(); switchOff("tap in notification shade"); return
        }
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onWindow(p, e.className?.toString())
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (active && p == pkg) {
                val dy = e.scrollDeltaY
                // Only the main vertical feed moves the covers (not the story tray or a photo carousel).
                if (dy != 0 && dy != -1 && ov.coverCount > 0) {
                    val b = Rect()
                    runCatching { e.source?.getBoundsInScreen(b) }
                    if (b.height() >= resources.displayMetrics.heightPixels * 0.4f) ov.shiftCovers(-dy)
                }
                lastMove = SystemClock.uptimeMillis()
                // Covers must follow from the first moment; without covers a scroll only ends the calm (next reel).
                hurry(if (ov.movingCount > 0) COVER_INTERVAL else IDLE_INTERVAL)
                scheduleScan()
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> if (active && p == pkg) {
                clicked = true
                hurry(IDLE_INTERVAL); scheduleScan()
                markClickGuard(e)
                runCatching {
                    e.source?.let { s ->
                        val b = StringBuilder()
                        collect(s, 0, b)
                        lastClickText = b.toString().take(300); lastClickAt = SystemClock.uptimeMillis()
                    }
                }
            }
            else -> if (active && p == pkg) scheduleScan()
        }
    }

    private var breakHomeAt = 0L
    private var lastMove = 0L            // last scroll in the chosen app
    private var clickGuardUntil = 0L
    private var lastActivityCls: String? = null

    /** A tap on something we cover: if it opens a new screen, go straight back. */
    private fun markClickGuard(e: AccessibilityEvent) {
        val b = Rect()
        runCatching { e.source?.getBoundsInScreen(b) }
        if (!b.isEmpty && ov.hitsCover(b)) clickGuardUntil = SystemClock.uptimeMillis() + 1500
    }

    private fun collect(n: AccessibilityNodeInfo, depth: Int, b: StringBuilder) {
        if (depth > 4 || b.length > 300 || n.isPassword) return
        n.text?.let { if (it.isNotBlank()) b.append(it).append(' ') }
        n.contentDescription?.let { if (it.isNotBlank()) b.append(it).append(' ') }
        for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, depth + 1, b) }
    }

    private fun onWindow(p: String, cls: String?) {
        // Payment / banking app opened: Your Time pauses itself so the app does not demand "turn off accessibility".
        if (PaymentGuard.isPayment(p) && PaymentGuard.pause(this, p)) return
        val d = Repo.data.value
        if (!d.settings.master) { if (active) deactivate(); switchOff("protection off"); return }
        // Click guard: a tap on a hidden post opened a new screen of the same app -> back out at once.
        if (cls != null && !cls.startsWith("android.") && !cls.startsWith("androidx.")) {
            if (active && p == pkg && SystemClock.uptimeMillis() < clickGuardUntil && lastActivityCls != null && cls != lastActivityCls) {
                clickGuardUntil = 0
                performGlobalAction(GLOBAL_ACTION_BACK)
            } else if (p == pkg || !active) lastActivityCls = cls
        }
        // Remember which app was in front before this one (decides if a reel was opened from a shared link).
        sawFront(p, imePkgs)
        val ap0 = rootInActiveWindow?.packageName?.toString()
        if (p == packageName) {
            // Own windows are ignored (Your Time's own screens: not a chosen app, so switch off).
            if (ap0 == packageName) { if (active) deactivate(); switchOff("Your Time opened") }
            return
        }
        // System share sheet / app chooser / system dialog really in front: it can open a payment app next.
        if ((p == "android" || p == "com.android.intentresolver") && ap0 == p) {
            if (active) deactivate(); switchOff("chooser / system screen"); return
        }
        if (p == "com.android.systemui" || p == "android" || p in imePkgs ||
            p.contains("inputmethod", true) || p.contains("keyboard", true)) return
        // Home / Recents (the launcher is never a floating bubble): out of Android's list at once, before a card is tapped.
        if (p in launcherPkgs && p != pkg && PaymentGuard.switcher(this)) {
            if (active) deactivate(); switchOff("left to $p"); return
        }
        if (p != pkg && cls != null && (cls.startsWith("android.widget.") || cls.startsWith("android.view.") ||
                cls.startsWith("android.app.Dialog"))) return
        // Floating windows of other apps (overlays, bubbles) also send window events. They are not "leaving
        // the app": only react if the other package really became the active window.
        if (active && pkg != null && p != pkg) {
            val ap = rootInActiveWindow?.packageName?.toString()
            if (ap == null || ap == pkg) return
            if (d.apps.none { it.pkg == p } && stillFront(pkg!!)) return
        }
        if (d.apps.any { it.pkg == p }) { enter(p); return }
        if (!active) coveredApp()?.let { enter(it); return }     // switched on underneath a floating window
        if (active) deactivate()
        // Left the chosen app (Home, Recents, another app): out of Android's list now. Only when that app is
        // really the active window, so a floating bubble never switches us off.
        if (rootInActiveWindow?.packageName?.toString() == p) switchOff("left to $p")
        else if (PaymentGuard.switcher(this)) h.postDelayed({      // window still changing: look once more
            if (!active && rootInActiveWindow?.packageName?.toString() == p) switchOff("left to $p")
        }, 200)
    }

    private fun enter(p: String) {
        val now = SystemClock.uptimeMillis()
        if (active && pkg == p) { scheduleScan(); return }
        if (active) deactivate()
        val d = Repo.data.value
        val until = d.breaks[p] ?: 0L
        val wall = System.currentTimeMillis()
        if (until > wall) {
            val mins = ceil((until - wall) / 60000.0).toInt()
            // Home switches this service off and with it the banner, so let the message be read first (app covered).
            if (now < breakHomeAt) return
            breakHomeAt = now + 1_800
            val lc = LocaleUtil.wrap(this)
            val m = resources.displayMetrics
            ov.setCovers(listOf(CoverSpec("full", Rect(0, 0, m.widthPixels, m.heightPixels), lc.getString(R.string.cover_blocked))))
            ov.banner(lc.getString(R.string.banner_break, mins))
            h.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 1_600)
            return
        }
        active = true; pkg = p; enteredAt = now; clicked = false
        // Link-opened only if you came here from ANOTHER app (messages, browser...). Opening the app from the
        // home screen / launcher / recents is a normal start, even when the app resumes on its Reels tab.
        val prev = prevFg
        // Not a link either: coming back to an app that was already on its reels screen when you left it
        // (quick app-switch gesture / recents), or arriving straight from another guarded app.
        // Switched off and on again with no other app in between (notification shade): the same visit, never a link.
        val sameVisit = sessPkg == p && fgSeq == leftSeq && now - leftAt <= GRACE_MS
        linkEligible = !sameVisit && prev != null && prev != packageName && prev != p && prev !in launcherPkgs &&
            p !in leftInReels && Repo.data.value.apps.none { it.pkg == prev }
        if (sessPkg != p || now - leftAt > GRACE_MS) {
            sessPkg = p; sessCount = 0; sessSeen.clear()
            streak = 0; matchedKey = null; allowedTitles.clear(); loggedCards.clear()
        }
        inReelsPrev = false; linkMode = 0; linkKey = null; pendKey = null; countedKey = null
        interval = IDLE_INTERVAL
        setInfo(true)
        h.removeCallbacks(watchdog); h.postDelayed(watchdog, WATCHDOG_MS)
        scheduleScan(100)
    }

    private fun deactivate() {
        pkg?.let { if (inReelsPrev) leftInReels.add(it) else leftInReels.remove(it) }
        leftAt = SystemClock.uptimeMillis(); leftSeq = fgSeq
        active = false; pkg = null
        h.removeCallbacks(scanRun); h.removeCallbacks(watchdog); scanPending = false
        setInfo(false)
        ov.hideAll()
        Repo.devInfo.value = ""
        Repo.flush()          // left the app: save this visit's batched counts now
        inReelsPrev = false; pendKey = null; countedKey = null; dialogFor = null
        if (instance === this) startProbe()      // only a pop-up in between? then carry on as soon as the app is back
    }

    // ------------------------------------------------------------------ scanning

    private fun scheduleScan(minDelay: Long = 0) {
        if (scanPending) return
        scanPending = true
        val wait = maxOf(minDelay, lastScan + interval - SystemClock.uptimeMillis(), 0L)
        h.postDelayed(scanRun, wait)
    }

    /** Look sooner than planned: drops a waiting scan that was scheduled at a slower pace. */
    private fun hurry(max: Long) {
        if (interval <= max) return
        interval = max
        h.removeCallbacks(scanRun); scanPending = false
    }

    private fun scan() {
        if (!active) return
        val p = pkg ?: return
        val d = Repo.data.value
        if (!d.settings.master) { deactivate(); return }
        val rule = d.apps.firstOrNull { it.pkg == p } ?: run { deactivate(); return }
        val top = rootInActiveWindow
        val rp = top?.packageName?.toString()
        val root = if (rp == p) top else if (rp != "com.android.systemui" && stillFront(p)) appRoot(p) else null
        if (root == null) {
            if (rp == null) return
            // The chosen app is not in front: nothing of ours may stay on screen.
            ov.hideAll()
            // Quick settings / keyboard only cover it for a moment, anything else means we left the app.
            if (rp != null && rp != "com.android.systemui" && rp !in imePkgs) {
                deactivate()
                if (rp in launcherPkgs) switchOff("left to $rp")
            }
            return
        }
        val now = SystemClock.uptimeMillis()
        lastScan = now

        // Apps without their own rules still get every feature through the generic rules.
        val rc = rules.apps[p] ?: AppRules.generic(p)
        // Only the keywords chosen for this app (a keyword with no apps chosen works in every app).
        val kws = d.keywords.filter { it.appliesTo(p) }
        val mode = Repo.effectiveMode(rule, d)
        val dm = resources.displayMetrics
        val snap = Snapshot.take(root, dm.widthPixels, dm.heightPixels)
        val lc = LocaleUtil.wrap(this)
        val fired = ArrayList<String>()
        val covers = ArrayList<CoverSpec>()

        // ---- where are we?
        val screen = snap.find(rc.reelsScreen).firstOrNull() ?: if (rc.generic) snap.verticalPager() else null
        val inReels = screen != null
        if (inReels && !inReelsPrev) {
            val firstLook = now - enteredAt < rc.launchWindowMs && !clicked
            linkMode = if (firstLook && rc.linkOpenEnabled && linkEligible) 1 else 2
            linkKey = null
            fired += "reels entered, linkMode=$linkMode"
        }
        if (!inReels && inReelsPrev) { linkMode = 0; linkKey = null; pendKey = null; countedKey = null }
        inReelsPrev = inReels

        var key: String? = null
        var reelText = ""
        if (screen != null) {
            val cap = snap.find(rc.reelCaption).joinToString(" ") { snap.textOf(it, 200) }
            val cre = snap.find(rc.reelCreator).joinToString(" ") { snap.textOf(it, 120) }
            // Everything visible on the reel is used for keyword matching and for identifying the reel.
            reelText = "$cap $cre ${snap.textOf(screen, 500)}".trim()
            // Identify a reel by its words only: like counts, times and other changing numbers are ignored,
            // so the same reel is never counted twice just because a counter moved.
            val idText = if (rc.keyByRulesOnly && "$cap $cre".isNotBlank()) "$cap $cre" else reelText
            if (idText.isNotBlank()) key = idText.lowercase().replace(DIGITS, "").replace(SPACES, " ").trim().hashCode().toString()
        }

        // ---- reels / shorts handling by mode
        if (mode == ReelMode.BLOCKED) {
            snap.find(rc.reelsTab).forEachIndexed { i, n ->
                covers += CoverSpec("tab$i", n.rect, lc.getString(R.string.cover_blocked)); fired += "cover: reels tab"
            }
            shelfCovers(snap, rc, covers, lc, fired)
            if (inReels) {
                when {
                    snap.has(rc.allowedScreens) -> { fired += "allowed screen (saved/liked)"; countStable(key, false) }
                    linkMode == 1 -> if (key != null) {
                        if (linkKey == null) { linkKey = key; fired += "link-opened reel allowed" }
                        else if (key != linkKey) { goBack("link-opened: next reel"); fired += "BACK (scrolled past linked reel)" }
                        countStable(linkKey, false)
                    }
                    else -> {
                        // Nothing of the reel may be seen, even for a moment: cover the whole screen, then go back.
                        covers += CoverSpec("full", Rect(0, 0, snap.w, snap.h), lc.getString(R.string.cover_blocked))
                        goBack("blocked"); fired += "BACK (reels blocked)"
                    }
                }
            }
        } else if (inReels) {
            val kw = if (rule.keywordFilter) KeywordMatcher.match(reelText, kws) else null
            if (kw != null) onReelKeyword(kw, key, screen!!.rect, covers, lc, fired)
            else if (key != null) streak = 0
            // Every watched reel is counted in every mode, so "Today's total" is always the real number.
            // Only Counter mode shows the popup (and the session limit).
            if (kw == null) countStable(key, mode == ReelMode.COUNTER)
            if (mode == ReelMode.COUNTER) showCounter()
        }
        if (!inReels || mode != ReelMode.COUNTER) ov.hideCounter()

        // ---- feed cards + long-video popup
        if (!inReels && rule.keywordFilter && kws.isNotEmpty()) {
            for (n in feedCards(snap, rc)) {
                val t = n.text
                // Hide ONLY when this post's own words match. Remembered posts stay hidden only while their caption
                // is off screen; if the caption is visible and does not match, the post is shown.
                val direct = KeywordMatcher.match(t, kws)
                val captionOffScreen = n.body.length < 12
                val kw = direct ?: (if (captionOffScreen) n.id?.let { matchedPosts[it] } else null) ?: continue
                if (direct != null) n.id?.let { if (matchedPosts.size < 300) matchedPosts[it] = direct }
                val tl = t.lowercase()
                if (allowedTitles.any { tl.contains(it) || it.contains(tl) }) continue
                val ck = tl.hashCode()
                // stable name per post (its creator), so the cover is not re-created while the post scrolls
                covers += CoverSpec("card" + (n.id ?: "t$ck"), n.rect, lc.getString(R.string.cover_kw, kw.text), n.clip)
                if (loggedCards.add(ck)) Repo.logMatch(p, kw.text)
                fired += "cover: card '${kw.text}'"
            }
            if (snap.has(rc.watchScreen)) {
                var title = snap.find(rc.watchTitle).firstOrNull()?.label() ?: ""
                if (title.isBlank() && now - lastClickAt < 10_000) title = lastClickText ?: ""
                val kw = KeywordMatcher.match(title, kws)
                val tl = title.lowercase()
                if (kw != null && allowedTitles.none { tl.contains(it) || it.contains(tl) } && dialogFor != tl) {
                    dialogFor = tl
                    fired += "popup: long video '${kw.text}'"
                    ov.choice(title, onBack = { performGlobalAction(GLOBAL_ACTION_BACK) },
                        onContinue = { allowedTitles.add(tl) })
                }
            } else { dialogFor = null; if (ov.dialogShown) ov.hideDialog() }
        } else if (ov.dialogShown) { dialogFor = null; ov.hideDialog() }

        // Android cuts reported bounds at the bottom of the app window, but apps draw on under the navigation
        // buttons too. A cover that reaches the window bottom is stretched to the bottom of the screen.
        val appBottom = snap.all.firstOrNull()?.rect?.bottom ?: snap.h
        val fixed = covers.map { c ->
            if (c.rect.bottom >= appBottom - 4 && appBottom < snap.h && !c.key.startsWith("tab"))
                CoverSpec(c.key, Rect(c.rect.left, c.rect.top, c.rect.right, snap.h), c.label, c.clip)
            else c
        }
        ov.setCovers(fixed)
        interval = when {
            inReels && key != null && key == countedKey && covers.isEmpty() -> CALM_INTERVAL
            // Covers on posts must follow scrolling closely. Standing still, or only the fixed tab cover: no hurry.
            covers.any { !it.key.startsWith("tab") } -> if (inReels || now - lastMove < 1_200) COVER_INTERVAL else 200L
            else -> IDLE_INTERVAL
        }

        // ---- developer mode read-out: shown only inside the app (Settings > Developer), never on top of other apps
        if (d.settings.devMode) {
            val summary = "pkg=$p mode=$mode inReels=$inReels link=$linkMode key=$key\n" +
                "text=\"${reelText.take(70)}\"\nsession=$sessCount streak=$streak covers=${covers.size}\n" +
                "fired=${fired.joinToString(" | ").ifEmpty { "-" }}"
            val nodes = snap.all.filter { it.id != null || it.label().isNotEmpty() }.take(60).joinToString("\n") {
                "${it.id?.substringAfter('/') ?: "-"} | ${it.label().take(60)} | ${it.rect.flattenToString()}"
            }
            Repo.devInfo.value = "$summary\n\n--- nodes (${snap.all.size}) ---\n$nodes"
        }
    }

    // ------------------------------------------------------------------ helpers: feed

    /**
     * id   = creator name of the post (when its header is on screen), used to remember matched posts.
     * body = the post's text without the header (caption etc.); empty when the caption is not on screen yet.
     */
    private class FeedCard(val rect: Rect, val text: String, val id: String? = null, val body: String = "") {
        var clip: Rect? = null
    }

    private fun isInside(outer: SNode, inner: SNode): Boolean {
        var p = inner.parent
        while (p != null) { if (p === outer) return true; p = p.parent }
        return false
    }

    private fun creatorOf(snap: Snapshot, row: SNode, rc: AppRules): String? {
        fun find(n: SNode): SNode? = if (snap.matches(n, rc.postStart)) n else n.kids.firstNotNullOfOrNull { find(it) }
        val h = find(row) ?: return null
        return (h.desc?.takeIf { it.isNotBlank() } ?: snap.textOf(h, 60)).take(60).takeIf { it.isNotBlank() }
    }

    /**
     * Feed items. When the rules define a post start (Instagram), all rows of one post - creator, picture,
     * buttons, caption - form ONE card, so a keyword anywhere in the post covers the whole post.
     */
    private fun feedCards(snap: Snapshot, rc: AppRules): List<FeedCard> {
        val screen = Rect(0, 0, snap.w, snap.h)
        fun card(rect: Rect, text: String): FeedCard? {
            val r = Rect(rect)
            return if (r.intersect(screen) && r.height() > 60) FeedCard(r, text) else null
        }
        val explicit = snap.find(rc.feedCards)
        if (explicit.isNotEmpty()) return explicit.mapNotNull { card(it.rect, snap.textOf(it, 300)) }
        val out = ArrayList<FeedCard>()
        val lists = snap.find(rc.feedLists).filter { it.rect.height() >= snap.h * 0.3f }
        // Only the innermost feed list: an outer wrapper list has one screen-sized child that is NOT a post.
        // keep a list only if no other feed list sits inside it
        val innermost = lists.filter { l -> lists.none { o -> o !== l && isInside(outer = l, inner = o) } }
        for (list in innermost) {
            val rows = list.kids.filter { !snap.anyIn(it, rc.postIgnore) }
            if (rc.postStart.isEmpty) {
                rows.filter { it.rect.height() < snap.h * 0.8f }.forEach { r -> card(r.rect, snap.textOf(r, 300))?.let { out += it } }
                continue
            }
            var cur = ArrayList<SNode>()
            fun flush() {
                if (cur.isNotEmpty()) {
                    val u = Rect(cur[0].rect); cur.forEach { u.union(it.rect) }
                    val headRow = cur.firstOrNull { snap.anyIn(it, rc.postStart) }
                    // creator name = the header's description (stable), not its rotating song line
                    val head = headRow?.let { creatorOf(snap, it, rc) }
                    val body = cur.filter { it !== headRow }.joinToString(" ") { snap.textOf(it, 300) }.trim()
                    // a "post" can never be the whole screen: that would be a wrapper, not a post
                    if (u.height() < snap.h * 0.92f)
                        card(u, cur.joinToString(" ") { snap.textOf(it, 300) })?.let {
                            // the cover stays inside the feed list: never over the top bar, status bar or tabs
                            val inList = Rect(it.rect)
                            if (inList.intersect(list.rect)) out += FeedCard(inList, it.text, head, body).also { c -> c.clip = Rect(list.rect) }
                        }
                }
                cur = ArrayList()
            }
            for (r in rows) { if (snap.anyIn(r, rc.postStart)) flush(); cur.add(r) }
            flush()
        }
        return out
    }

    private fun shelfCovers(snap: Snapshot, rc: AppRules, out: MutableList<CoverSpec>, lc: Context, fired: MutableList<String>) {
        var i = 0
        val screen = Rect(0, 0, snap.w, snap.h)
        // The app's own tab bar (Shorts / Reels button) is handled by the tab rule, never by shelf covers.
        val tabs = snap.find(rc.reelsTab).map { it.rect }
        for (n in snap.find(rc.shelves)) {
            if (tabs.any { Rect.intersects(it, n.rect) }) continue
            val r = Rect(n.rect)
            if (r.height() < snap.h * 0.12f) { // a header label such as "Shorts": cover that row only, full width
                r.left = 0; r.right = snap.w
                r.top -= 24; r.bottom += 24      // also covers the Shorts logo next to the label
            }
            if (!r.intersect(screen)) continue    // keep inside the visible screen
            out += CoverSpec("shelf${i++}", r, lc.getString(R.string.cover_blocked)); fired += "cover: shorts shelf"
        }
    }

    // ------------------------------------------------------------------ helpers: reels

    private fun onReelKeyword(kw: Keyword, key: String?, rect: Rect, covers: MutableList<CoverSpec>, lc: Context, fired: MutableList<String>) {
        val now = SystemClock.uptimeMillis()
        fired += "keyword '${kw.text}' in reel"
        if (key != matchedKey) {
            matchedKey = key; swipeTries = 0; streak++
            pkg?.let { Repo.logMatch(it, kw.text) }
        }
        if (kw.action == KwAction.COVER) {
            covers += CoverSpec("reel", rect, lc.getString(R.string.cover_kw, kw.text))
            return
        }
        if (kw.action == KwAction.BLOCK) {
            // Block: nothing of the reel may be seen. Cover it at once, then leave the reels screen.
            covers += CoverSpec("reel", rect, lc.getString(R.string.cover_kw, kw.text))
            goBack("keyword block"); fired += "BACK (keyword block)"
            return
        }
        if (now < pauseUntil) {
            fired += "auto-swipe paused"
            scheduleScan(pauseUntil - now + 200) // wake up again exactly when the pause ends
            return
        }
        if (now - lastSwipe >= SWIPE_GAP_MS && swipeTries < 4) {
            swipeNext(); lastSwipe = now; swipeTries++
            fired += "auto-swipe"
            scheduleScan(SWIPE_GAP_MS + 100)
        }
        if (streak >= STREAK_LIMIT) {
            pauseUntil = now + PAUSE_MS; streak = 0
            ov.banner(lc.getString(R.string.banner_pause))
            scheduleScan(PAUSE_MS + 200)
        }
    }

    private fun swipeNext() {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val path = Path().apply { moveTo(x, m.heightPixels * 0.75f); lineTo(x, m.heightPixels * 0.25f) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 260)).build(), null, null)
    }

    private fun goBack(why: String) {
        val now = SystemClock.uptimeMillis()
        if (now < backCooldownUntil) return
        backCooldownUntil = now + 1200
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    /** Counts a reel only after it has stayed on screen for a moment. */
    private fun countStable(key: String?, popup: Boolean) {
        if (key == null) return
        val now = SystemClock.uptimeMillis()
        if (key != pendKey) { pendKey = key; pendSince = now; scheduleScan(COUNT_STABLE_MS + 60); return }
        if (key == countedKey) return
        if (now - pendSince >= COUNT_STABLE_MS) { countedKey = key; registerReel(key, popup) }
        else scheduleScan(COUNT_STABLE_MS - (now - pendSince) + 60)
    }

    private fun registerReel(key: String, popup: Boolean) {
        val p = pkg ?: return
        val day = Repo.dayKey()
        if (day != dailyDay) { dailyDay = day; dailySeen.clear() }
        val newInSession = sessSeen.add(key)           // same reel again in a session counts once
        if (newInSession) sessCount++
        if (dailySeen.add("$p:$key")) Repo.addReel(p)  // and once for the day total
        if (newInSession && popup) { showCounter(); checkLimit(Repo.data.value) }
    }

    /** Counter popup: reels in this session, plus today's total for this app. */
    private fun showCounter() {
        val p = pkg ?: return
        val today = Repo.data.value.stats[Repo.dayKey()]?.get(p) ?: 0
        ov.counter(sessCount, today, LocaleUtil.wrap(this).getString(R.string.counter_today_fmt, today))
    }

    private fun checkLimit(d: AppData) {
        val lim = d.settings.sessionLimit
        if (sessCount < lim) return
        val close = d.settings.limitAction == LimitAction.CLOSE
        if (!close && sessCount != lim && (sessCount - lim) % 10 != 0) return
        val lc = LocaleUtil.wrap(this)
        ov.celebrate()
        if (!close) { ov.banner(lc.getString(R.string.banner_limit, sessCount)); return }
        ov.banner(lc.getString(R.string.banner_limit_close, sessCount))
        val pk = pkg
        h.postDelayed({
            if (active && pkg == pk && pk != null) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                val mins = Repo.data.value.settings.breakMinutes
                if (mins > 0) Repo.setBreak(pk, System.currentTimeMillis() + mins * 60_000L)
            }
        }, 2600)
    }
}
