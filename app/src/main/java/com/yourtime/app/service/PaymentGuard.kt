package com.yourtime.app.service

import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import com.yourtime.app.util.LocaleUtil

/**
 * Payment / banking apps (super.money, PhonePe...) refuse to work while an accessibility service is on.
 * Your Time pauses ITSELF for them (it only ever touches its own entry in Android's list, never other apps')
 * and switches itself back on when the payment app is left. No other app is involved.
 *
 * Fully automatic needs two one-time permissions (owner grants them, see [GRANT_COMMAND] + Usage access):
 *  - WRITE_SECURE_SETTINGS: to put our own entry back in Android's list;
 *  - Usage access: to see when the payment app is left.
 * Without them: Your Time still switches itself off (disableSelf) and shows a one-tap "turn back on" notice.
 */
object PaymentGuard {
    const val GRANT_COMMAND = "adb shell pm grant com.yourtime.app android.permission.WRITE_SECURE_SETTINGS"
    private const val PREFS = "payment_guard"
    private const val CHANNEL = "paused_for_payment"
    private const val NOTIF = 4610

    /** Refuses to open while any accessibility app is on (tested on the owner's phone). */
    private val MUST_PAUSE = setOf("money.super.payments")
    private val BUILT_IN = setOf(
        "com.phonepe.app", "net.one97.paytm", "com.paytm.business", "com.google.android.apps.nbu.paisa.user",
        "in.org.npci.upiapp", "com.mobikwik_new", "com.freecharge.android", "com.dreamplug.androidapp",
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.sbi.upi", "com.sbi.yono", "com.csam.icici.bank.imobile",
        "com.icicibank.pockets", "com.snapwork.hdfc", "com.hdfcbank.payzapp", "com.axis.mobile", "com.msf.kbank.mobile",
        "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge", "com.bankofbaroda.mconnect",
        "com.pnb.pnbone", "com.canarabank.mobility", "com.unionbankofindia.vyom", "com.idfcfirstbank.optimus",
        "com.fss.indus", "com.yesbank", "com.federalbank.fedmobile", "com.mobikwik", "com.cashfree.merchant",
        "com.nextbillion.groww", "in.indwealth", "com.binance.dev",
        "in.amazon.mshop.android.shopping",          // Amazon Pay lives inside the Amazon app
    ).map { it.lowercase() }.toSet()
    private val KEYWORDS = listOf("bank", "upi", ".pay", "paytm", "phonepe", "wallet", "fintech", "trading", "broking",
        "groww", "indmoney", "zerodha", "upstox", "angelone", "paisa", "razorpay", "cred.club")

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Your Time always stays off while this app is in front (built-in list + the user's changes in Settings). */
    fun isPayment(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val p = pkg.lowercase()
        val s = Repo.data.value.settings
        if (p in s.payRemoved) return false
        if (p in s.payExtra) return true
        return isBuiltInPayment(p)
    }

    /** Built-in list only (known payment / bank packages, or a payment-like package name). */
    fun isBuiltInPayment(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val p = pkg.lowercase()
        if (p == "com.yourtime.app") return false
        if (p in MUST_PAUSE || p in BUILT_IN) return true
        val system = p.startsWith("com.android.") || p.startsWith("android.") || p.startsWith("com.google.android.gms")
        return !system && KEYWORDS.any { it in p }
    }

    /** Which payment app we are paused for ("" = not paused). Survives a process death or a restart. */
    fun pausedFor(c: Context): String = prefs(c).getString("paused_for", "") ?: ""
    fun pausedAt(c: Context): Long = prefs(c).getLong("paused_at", 0)
    private fun setPaused(c: Context, pkg: String) {
        prefs(c).edit().putString("paused_for", pkg).putLong("paused_at", if (pkg.isEmpty()) 0 else System.currentTimeMillis()).commit()
    }

    fun canToggle(c: Context) = c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    fun canSeeFront(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun ready(c: Context) = canToggle(c) && canSeeFront(c)

    /**
     * Switcher mode (both permissions granted): Your Time is OFF by default and in Android's list only while a chosen
     * app is in front (KeeperService switches it on, GuardService switches itself off when the app is left).
     * Payment apps therefore never see it, however they are opened (Home, Recents, notification, link, app lock).
     */
    fun switcher(c: Context) = ready(c)

    /**
     * Set when GuardService switched itself off: the usage events can still show the app we just left (or a payment app
     * that has not fully opened yet) as "in front". KeeperService must not switch back on until a NEWER "app came to the
     * front" event arrives, or until [heldUntil] passes.
     */
    @Volatile var heldAt = 0L          // wall clock
    @Volatile var heldUntil = 0L

    /** The payment app that caused a long hold is gone again: a chosen app may switch on at once. */
    fun releaseHold() { heldUntil = minOf(heldUntil, System.currentTimeMillis() + 300) }

    fun turnOn(c: Context, why: String): Boolean {
        if (isListed(c)) return true
        val ok = setOwnEnabled(c, true)
        SwitchLog.add(c, true, if (ok) why else "FAILED ($why)")
        return ok
    }

    fun turnOff(c: Context, why: String, holdMs: Long = 0): Boolean {
        if (holdMs > 0) { val now = System.currentTimeMillis(); heldAt = now; heldUntil = maxOf(heldUntil, now + holdMs) }
        if (!isListed(c)) return true
        val ok = setOwnEnabled(c, false)
        SwitchLog.add(c, false, if (ok) why else "FAILED ($why)")
        return ok
    }

    // ------------------------------------------------------------------ Android's list (our own entry only)

    private const val OWN = "com.yourtime.app/com.yourtime.app.service.GuardService"
    private fun enabledList(c: Context): List<String> =
        (Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').filter { it.isNotBlank() }
    private fun isOwn(e: String) = e.startsWith("com.yourtime.app/", true)

    fun isListed(c: Context): Boolean = enabledList(c).any { isOwn(it) } &&
        Settings.Secure.getInt(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1) == 1

    fun setOwnEnabled(c: Context, on: Boolean): Boolean {
        if (!canToggle(c)) return false
        return runCatching {
            val others = enabledList(c).filterNot { isOwn(it) }
            val list = if (on) others + OWN else others
            Settings.Secure.putString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            if (on) Settings.Secure.putInt(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            else if (list.isEmpty()) Settings.Secure.putInt(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
            true
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------ pause / resume

    /** A payment app is opening / open: get out of its way now. Returns true when we paused. */
    fun pause(svc: GuardService, pkg: String): Boolean {
        val c = svc.applicationContext
        if (switcher(c)) { turnOff(c, "payment app $pkg", holdMs = 15_000); return true }   // KeeperService keeps it off while it is in front
        // Without the permissions: switch off and offer a one-tap "turn back on" notice (old behaviour).
        if (pausedFor(c).isNotEmpty()) return true
        setPaused(c, pkg)
        showTurnBackOn(c, pkg)
        svc.disableSelf()
        return true
    }

    /** Back on: put our entry back (when allowed) and forget the pause. */
    fun resume(c: Context) {
        val app = c.applicationContext
        if (pausedFor(app).isEmpty()) return
        setPaused(app, "")
        if (!setOwnEnabled(app, true)) Notifier.protectionOff(app)   // no permission: one-tap notice
        app.getSystemService(NotificationManager::class.java).cancel(NOTIF)
        KeeperService.startKeepOn(app)              // already running: it just carries on in keep-on mode
    }

    /** The service just connected (owner switched it on, boot, install, our own resume). */
    fun onConnected(c: Context) {
        val app = c.applicationContext
        if (pausedFor(app).isNotEmpty() && !KeeperService.running) {   // switched back on by hand: the pause is over
            setPaused(app, "")
            app.getSystemService(NotificationManager::class.java).cancel(NOTIF)
        }
        KeeperService.startKeepOn(app)
    }

    /** App start / boot / service connected: if we were left paused (process died, phone restarted), recover. */
    fun recover(c: Context) {
        if (pausedFor(c).isEmpty()) return
        // Switcher mode: a pause left by version 0.1.0 is simply forgotten (KeeperService decides on/off now).
        if (switcher(c)) { setPaused(c, ""); c.getSystemService(NotificationManager::class.java)?.cancel(NOTIF); return }
        if (!KeeperService.running) resume(c)
    }

    private fun showTurnBackOn(c: Context, pkg: String) {
        val lc = LocaleUtil.wrap(c)
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, lc.getString(R.string.notif_paused_channel), NotificationManager.IMPORTANCE_LOW)
            .apply { setShowBadge(false); setSound(null, null); enableVibration(false) })
        val label = runCatching { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(c, GuardService::class.java).flattenToString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val target = if (details.resolveActivity(c.packageManager) != null) details
        else Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(c, 21, target, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            nm.notify(NOTIF, NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(lc.getString(R.string.notif_paused_title, label))
                .setContentText(lc.getString(R.string.notif_paused_text))
                .setAutoCancel(true).setSilent(true).setContentIntent(pi).build())
        }
    }

    // ------------------------------------------------------------------ launcher tap -> app label

    private var labelCache: Map<String, String> = emptyMap()
    private var labelAt = 0L

    /** Payment apps check at their very start, before we see their first window: the tap on their icon tells us early. */
    fun paymentPackageForLabel(c: Context, label: CharSequence?): String? {
        val key = label?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it.length < 60 } ?: return null
        val now = android.os.SystemClock.uptimeMillis()
        if (labelCache.isEmpty() || now - labelAt > 120_000) {
            val pm = c.packageManager
            labelCache = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).mapNotNull { ri ->
                    val p = ri.activityInfo.packageName
                    if (!isPayment(p)) null else ri.loadLabel(pm).toString().trim().lowercase() to p
                }.toMap()
            }.getOrDefault(emptyMap())
            labelAt = now
        }
        return labelCache[key]
    }

    /** The app now in front, from Android's usage events (null = unknown). */
    fun frontApp(c: Context): String? {
        val um = c.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = um.queryEvents(now - 15_000, now)
        val e = UsageEvents.Event()
        var front: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) front = e.packageName
            else if (e.eventType == UsageEvents.Event.ACTIVITY_PAUSED && e.packageName == front) front = null
        }
        return front
    }

    fun masterOn() = Repo.data.value.settings.master
}
