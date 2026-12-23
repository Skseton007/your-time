package com.yourtime.app.data

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

private val Context.store: DataStore<Preferences> by preferencesDataStore("yourtime")

/** Single source of truth. Lives in the app process, shared by the UI and the accessibility service. */
object Repo {
    const val COUNTDOWN_MS = 30_000L

    private lateinit var app: Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val KEY = stringPreferencesKey("data")
    private val saveTrigger = Channel<Unit>(Channel.CONFLATED)
    private var ticker: Job? = null

    val data = MutableStateFlow(AppData())

    /** Latest developer-mode read-out (what the service currently sees). */
    val devInfo = MutableStateFlow("")

    /** true once saved data was read without error (also on a fresh install with nothing saved yet). */
    @Volatile var loadedOk = false
        private set

    fun init(a: Application) {
        app = a
        runCatching {
            val raw = runBlocking { a.store.data.first()[KEY] }
            loadedOk = raw == null
            // Unreadable data would be overwritten by the next save: keep a copy first.
            if (raw != null && runCatching { AppData.fromJson(JSONObject(raw)) }.isFailure)
                java.io.File(a.filesDir, "data-unreadable.json").writeText(raw)
            if (raw != null) AppData.fromJson(JSONObject(raw)).let { d ->
                // The old "Your Time test screen" entry is gone for good: drop it from saved data.
                // Apps that followed "Global" now carry that mode themselves (no Global option any more).
                data.value = d.copy(apps = d.apps.filter { it.pkg != a.packageName }
                    .map { if (it.mode == null) it.copy(mode = d.settings.globalMode) else it })
                loadedOk = true
            }
        }
        scope.launch {
            for (u in saveTrigger) {
                delay(250)
                val s = data.value.toJson(true).toString()
                runCatching { a.store.edit { it[KEY] = s } }
            }
        }
        applyDue()
        ensureTicker()
    }

    fun mutate(f: (AppData) -> AppData) {
        data.update(f)
        statsJob?.cancel(); statsJob = null      // this save includes any batched stats
        saveTrigger.trySend(Unit)
        ensureTicker()
    }

    /**
     * Reel counts and keyword-match logs: changed in memory at once (UI and counter see them), saved in one batch
     * at most every [STATS_SAVE_MS] instead of one full-file write per reel. [flush] saves at once (app left,
     * screen off, service stopped), so at most a few seconds of counts can be lost if the process is killed.
     */
    private var statsJob: Job? = null
    private const val STATS_SAVE_MS = 5_000L

    private fun mutateStats(f: (AppData) -> AppData) {
        data.update(f)
        if (statsJob?.isActive == true) return
        statsJob = scope.launch { delay(STATS_SAVE_MS); saveTrigger.trySend(Unit) }
    }

    /** Save batched stats now (no-op when nothing is waiting). */
    fun flush() {
        val j = statsJob ?: return
        if (!j.isActive) return
        j.cancel(); statsJob = null
        saveTrigger.trySend(Unit)
    }

    private fun settings(f: (AppSettings) -> AppSettings) = mutate { it.copy(settings = f(it.settings)) }

    // ---------------------------------------------------------------- time helpers

    /** Stats day. The day rolls over at the user's reset time, not at midnight. */
    fun dayKey(ms: Long = System.currentTimeMillis(), d: AppData = data.value): String =
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
            .minusMinutes(d.settings.resetMinute.toLong()).toLocalDate().toString()

    fun today(): LocalDate = LocalDate.parse(dayKey())

    // ---------------------------------------------------------------- modes

    fun scheduleActive(d: AppData = data.value, nowMs: Long = System.currentTimeMillis()): Boolean {
        val t = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
        val dow = t.dayOfWeek.value - 1 // Mon = 0
        val prev = (dow + 6) % 7
        val min = t.hour * 60 + t.minute
        return d.schedules.any { s ->
            if (!s.enabled) return@any false
            if (s.startMin <= s.endMin) {
                (s.days shr dow) and 1 == 1 && min >= s.startMin && min < s.endMin
            } else { // overnight window
                ((s.days shr dow) and 1 == 1 && min >= s.startMin) ||
                    ((s.days shr prev) and 1 == 1 && min < s.endMin)
            }
        }
    }

    fun effectiveMode(rule: AppRule, d: AppData = data.value): ReelMode {
        if (!d.settings.master) return ReelMode.UNRESTRICTED
        if (d.settings.focusActive || scheduleActive(d) || dailyLimitReached(rule.pkg, d)) return ReelMode.BLOCKED
        return rule.mode ?: d.settings.globalMode
    }

    /** This app used up its reels for today. */
    fun dailyLimitReached(pkg: String, d: AppData = data.value): Boolean =
        d.settings.dailyLimit > 0 && (d.stats[dayKey(d = d)]?.get(pkg) ?: 0) >= d.settings.dailyLimit

    // ---------------------------------------------------------------- 30-second rule

    private fun addPending(kind: String, key: String = "", value: String = "") = mutate { d ->
        if (d.pending.any { it.kind == kind && it.key == key }) d
        else d.copy(pending = d.pending + Pending(UUID.randomUUID().toString(), kind, key, value,
            System.currentTimeMillis() + d.settings.countdownSec * 1000L))
    }

    fun cancelPending(id: String) = mutate { d -> d.copy(pending = d.pending.filter { it.id != id }) }

    fun applyDue() {
        val now = System.currentTimeMillis()
        val due = data.value.pending.filter { it.applyAt <= now }
        if (due.isEmpty()) return
        mutate { d ->
            var x = d.copy(pending = d.pending.filter { it.applyAt > now })
            due.forEach { x = applyPending(x, it) }
            x
        }
    }

    private fun applyPending(d: AppData, p: Pending): AppData = when (p.kind) {
        "MASTER_OFF" -> d.copy(settings = d.settings.copy(master = false))
        "FOCUS_OFF" -> d.copy(settings = d.settings.copy(focusActive = false))
        "REMOVE_APP" -> d.copy(apps = d.apps.filter { it.pkg != p.key })
        "SET_MODE" -> d.copy(apps = d.apps.map {
            if (it.pkg == p.key) it.copy(mode = runCatching { ReelMode.valueOf(p.value) }.getOrNull()) else it
        })
        "SET_GLOBAL" -> ReelMode.valueOf(p.value).let { m -> d.copy(apps = d.apps.map { it.copy(mode = m) }, settings = d.settings.copy(globalMode = m)) }
        "RESTORE_MODES" -> restored(d)
        "FILTER_OFF" -> d.copy(apps = d.apps.map { if (it.pkg == p.key) it.copy(keywordFilter = false) else it })
        "REMOVE_KEYWORD" -> d.copy(keywords = d.keywords.filter { it.id != p.key })
        "SCHED_OFF" -> d.copy(schedules = d.schedules.map { if (it.id == p.key) it.copy(enabled = false) else it })
        "DAILY_LIMIT" -> d.copy(settings = d.settings.copy(dailyLimit = p.value.toIntOrNull() ?: 0))
        "PAY_ADD" -> d.copy(settings = withPayment(d.settings, p.key, true))
        "REMOVE_SCHED" -> d.copy(schedules = d.schedules.filter { it.id != p.key })
        else -> d
    }

    private fun ensureTicker() {
        if (data.value.pending.isEmpty() || ticker?.isActive == true) return
        ticker = scope.launch {
            while (data.value.pending.isNotEmpty()) {
                delay(500)
                applyDue()
            }
        }
    }

    // ---------------------------------------------------------------- guarded actions

    fun setMaster(on: Boolean) {
        if (on) mutate { it.copy(settings = it.settings.copy(master = true), pending = it.pending.filter { p -> p.kind != "MASTER_OFF" }) }
        else addPending("MASTER_OFF")
    }

    fun setFocus(on: Boolean) {
        if (on) mutate { it.copy(settings = it.settings.copy(focusActive = true), pending = it.pending.filter { p -> p.kind != "FOCUS_OFF" }) }
        else addPending("FOCUS_OFF")
    }

    fun addApp(pkg: String, label: String) = mutate { d ->
        if (d.apps.any { it.pkg == pkg }) d else d.copy(apps = d.apps + AppRule(pkg, label, mode = d.settings.globalMode))
    }

    fun removeApp(pkg: String) {
        val r = data.value.apps.firstOrNull { it.pkg == pkg } ?: return
        val level = (r.mode ?: data.value.settings.globalMode).level
        if (level > 0) addPending("REMOVE_APP", pkg) else mutate { it.copy(apps = it.apps.filter { a -> a.pkg != pkg }) }
    }

    fun setAppMode(pkg: String, mode: ReelMode?) {
        val d = data.value
        val r = d.apps.firstOrNull { it.pkg == pkg } ?: return
        val old = (r.mode ?: d.settings.globalMode).level
        val new = (mode ?: d.settings.globalMode).level
        if (new < old) addPending("SET_MODE", pkg, mode?.name ?: "")
        else mutate { x -> x.copy(apps = x.apps.map { if (it.pkg == pkg) it.copy(mode = mode) else it },
            pending = x.pending.filter { p -> !(p.kind == "SET_MODE" && p.key == pkg) }) }
    }

    /** Sets the mode of EVERY app at once (whatever each had before). If any app gets weaker, ONE countdown covers the whole change. */
    fun setGlobalMode(mode: ReelMode) {
        val d = data.value
        val g = d.settings.globalMode
        val weaker = d.apps.any { mode.level < (it.mode ?: g).level }
        // Remember each app's own mode so it can be restored, unless apps are all the same already
        // (then an earlier snapshot, if any, is the one worth keeping).
        val before = d.apps.associate { it.pkg to (it.mode ?: g).name }
        val snapshot = if (before.values.toSet().size > 1 || d.settings.prevModes.isEmpty()) before else d.settings.prevModes
        mutate { x ->
            x.copy(
                apps = if (weaker) x.apps else x.apps.map { it.copy(mode = mode) },
                settings = x.settings.copy(prevModes = snapshot, globalMode = if (weaker) x.settings.globalMode else mode),
                pending = x.pending.filter { it.kind != "SET_MODE" && it.kind != "SET_GLOBAL" && it.kind != "RESTORE_MODES" },
            )
        }
        if (weaker) addPending("SET_GLOBAL", "", mode.name)
    }

    private fun restored(d: AppData): AppData = d.copy(
        apps = d.apps.map { a ->
            val m = d.settings.prevModes[a.pkg]?.let { runCatching { ReelMode.valueOf(it) }.getOrNull() }
            if (m != null) a.copy(mode = m) else a
        },
        settings = d.settings.copy(prevModes = emptyMap()),
    )

    /** Puts every app back to the mode it had before the last Global change. One countdown if any app gets weaker. */
    fun restorePrevModes() {
        val d = data.value
        val prev = d.settings.prevModes
        if (prev.isEmpty()) return
        val weaker = d.apps.any { a ->
            val m = prev[a.pkg]?.let { runCatching { ReelMode.valueOf(it) }.getOrNull() } ?: return@any false
            m.level < (a.mode ?: d.settings.globalMode).level
        }
        mutate { x -> x.copy(pending = x.pending.filter { it.kind != "SET_MODE" && it.kind != "SET_GLOBAL" && it.kind != "RESTORE_MODES" }) }
        if (weaker) addPending("RESTORE_MODES") else mutate { restored(it) }
    }

    fun setCountdown(sec: Int) = settings { it.copy(countdownSec = sec.coerceIn(5, 3600)) }
    fun setKeywordFilter(pkg: String, on: Boolean) {
        if (on) mutate { x -> x.copy(apps = x.apps.map { if (it.pkg == pkg) it.copy(keywordFilter = true) else it },
            pending = x.pending.filter { p -> !(p.kind == "FILTER_OFF" && p.key == pkg) }) }
        else addPending("FILTER_OFF", pkg)
    }

    fun addKeyword(text: String, whole: Boolean, action: KwAction, apps: Set<String> = emptySet()) = mutate { d ->
        d.copy(keywords = d.keywords + Keyword(UUID.randomUUID().toString(), text.trim(), whole, action, apps))
    }

    fun updateKeyword(k: Keyword) = mutate { d -> d.copy(keywords = d.keywords.map { if (it.id == k.id) k else it }) }
    fun removeKeyword(id: String) = addPending("REMOVE_KEYWORD", id)

    fun addSchedule(s: Schedule) = mutate { d -> d.copy(schedules = d.schedules + s) }
    fun updateSchedule(s: Schedule) = mutate { d -> d.copy(schedules = d.schedules.map { if (it.id == s.id) s else it }) }
    fun setScheduleEnabled(id: String, on: Boolean) {
        if (on) mutate { d -> d.copy(schedules = d.schedules.map { if (it.id == id) it.copy(enabled = true) else it }) }
        else addPending("SCHED_OFF", id)
    }
    fun removeSchedule(id: String) = addPending("REMOVE_SCHED", id)

    // ---------------------------------------------------------------- plain settings

    fun setDark(on: Boolean) = settings { it.copy(dark = on) }
    fun setLang(l: String) = settings { it.copy(lang = l) }
    fun setLimit(n: Int) = settings { it.copy(sessionLimit = n.coerceIn(1, 100000)) }
    fun setLimitAction(a: LimitAction) = settings { it.copy(limitAction = a) }
    fun setBreakMinutes(m: Int) = settings { it.copy(breakMinutes = m) }
    fun setResetMinute(m: Int) = settings { it.copy(resetMinute = m.coerceIn(0, 1439)) }
    fun setCharacter(c: String) = settings { it.copy(character = c) }
    fun setGuideDone(v: Boolean) = settings { it.copy(guideDone = v) }
    fun setDevUnlocked(v: Boolean) = settings { it.copy(devUnlocked = v, devMode = if (v) it.devMode else false) }
    fun setDevMode(v: Boolean) = settings { it.copy(devMode = v) }

    /** Payment & bank app list: [on] = Your Time always stays off while this app is open. */
    fun setPayment(pkg: String, on: Boolean) {
        // A chosen app on the payment list is not limited any more: that is a relaxation, so it waits like the others.
        if (on && data.value.settings.master && data.value.apps.any { it.pkg.equals(pkg, true) }) addPending("PAY_ADD", pkg.lowercase())
        else settings { withPayment(it, pkg, on) }
    }

    /** Lower (or first) limit: at once. Higher or none: after the countdown. */
    fun setDailyLimit(n: Int) {
        val old = data.value.settings.dailyLimit
        mutate { d -> d.copy(pending = d.pending.filter { it.kind != "DAILY_LIMIT" }) }
        if (old != 0 && (n == 0 || n > old)) addPending("DAILY_LIMIT", value = n.toString())
        else settings { it.copy(dailyLimit = n) }
    }

    private fun withPayment(it: AppSettings, pkg: String, on: Boolean): AppSettings {
        val p = pkg.lowercase()
        val builtIn = com.yourtime.app.service.PaymentGuard.isBuiltInPayment(p)
        return it.copy(
            payExtra = if (on && !builtIn) it.payExtra + p else it.payExtra - p,
            payRemoved = if (!on && builtIn) it.payRemoved + p else it.payRemoved - p,
        )
    }

    // ---------------------------------------------------------------- stats

    fun addReel(pkg: String) = mutateStats { d ->
        val k = dayKey(d = d)
        val day = d.stats[k] ?: emptyMap()
        d.copy(stats = d.stats + (k to (day + (pkg to ((day[pkg] ?: 0) + 1)))))
    }

    fun logMatch(pkg: String, keyword: String) = mutateStats { d ->
        val k = dayKey(d = d)
        val byPkg = d.log[k] ?: emptyMap()
        val byKw = byPkg[pkg] ?: emptyMap()
        d.copy(log = d.log + (k to (byPkg + (pkg to (byKw + (keyword to ((byKw[keyword] ?: 0) + 1)))))))
    }

    fun setBreak(pkg: String, untilMs: Long) = mutate { d -> d.copy(breaks = d.breaks + (pkg to untilMs)) }

    fun todayTotal(d: AppData = data.value): Int = d.stats[dayKey(d = d)]?.values?.sum() ?: 0

    // ---------------------------------------------------------------- backup

    fun exportJson(): String = data.value.toJson(false).toString(2)

    /** Returns null on success or an error message. */
    fun importJson(raw: String): String? = runCatching {
        val j = JSONObject(raw)
        require(j.optString("format") == "yourtime-backup") { "Not a Your Time backup file" }
        val imported = AppData.fromJson(j)
        mutate { cur -> imported.copy(pending = emptyList(), breaks = cur.breaks, settings = imported.settings.copy(guideDone = true)) }
        null
    }.getOrElse { it.message ?: "Invalid file" }
}
