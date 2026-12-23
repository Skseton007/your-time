package com.yourtime.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class ReelMode(val level: Int) { BLOCKED(2), COUNTER(1), UNRESTRICTED(0) }
enum class KwAction { DEFAULT, COVER, SWIPE, BLOCK }
enum class LimitAction { WARN, CLOSE }

data class Keyword(
    val id: String,
    val text: String,
    val wholeWord: Boolean = false,
    val action: KwAction = KwAction.DEFAULT,
    /** Packages this keyword works in. Empty = every app. */
    val apps: Set<String> = emptySet(),
) {
    fun appliesTo(pkg: String) = apps.isEmpty() || pkg in apps
}

/** mode == null means "use the global setting". */
data class AppRule(
    val pkg: String,
    val label: String,
    val mode: ReelMode? = null,
    val keywordFilter: Boolean = true,
)

/** days: bit0 = Monday ... bit6 = Sunday. Minutes since midnight. */
data class Schedule(
    val id: String,
    val name: String,
    val days: Int,
    val startMin: Int,
    val endMin: Int,
    val enabled: Boolean = true,
)

/** A change waiting out the 30-second rule. */
data class Pending(
    val id: String,
    val kind: String,
    val key: String,
    val value: String,
    val applyAt: Long,
)

data class AppSettings(
    val master: Boolean = true,
    val dark: Boolean = true,
    val lang: String = "en",
    val globalMode: ReelMode = ReelMode.COUNTER,
    val sessionLimit: Int = 100,
    val limitAction: LimitAction = LimitAction.WARN,
    val breakMinutes: Int = 0,
    val resetMinute: Int = 0,
    val character: String = "default", // default | lottie | webp
    val devUnlocked: Boolean = false,
    val devMode: Boolean = false,
    val focusActive: Boolean = false,
    val guideDone: Boolean = false,
    /** package -> mode name each app had before the last Global change ("Restore previous modes"). */
    val prevModes: Map<String, String> = emptyMap(),
    /** Length of the countdown before a relaxation takes effect (seconds). */
    val countdownSec: Int = 30,
    /** Payment list changes (lower-case packages): added by the user / built-in ones the user removed. */
    val payExtra: Set<String> = emptySet(),
    val payRemoved: Set<String> = emptySet(),
    /** Reels per app and day; after that the app is Blocked until the daily reset. 0 = no limit. */
    val dailyLimit: Int = 0,
)

data class AppData(
    val settings: AppSettings = AppSettings(),
    val apps: List<AppRule> = emptyList(),
    val keywords: List<Keyword> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    /** dayKey -> package -> reels watched */
    val stats: Map<String, Map<String, Int>> = emptyMap(),
    /** dayKey -> package -> keyword -> blocked items */
    val log: Map<String, Map<String, Map<String, Int>>> = emptyMap(),
    val pending: List<Pending> = emptyList(),
    /** package -> break-ends-at (epoch ms) */
    val breaks: Map<String, Long> = emptyMap(),
) {
    fun toJson(runtime: Boolean): JSONObject = JSONObject().apply {
        put("format", "yourtime-backup")
        put("version", 1)
        put("settings", JSONObject().apply {
            put("master", settings.master)
            put("dark", settings.dark)
            put("lang", settings.lang)
            put("globalMode", settings.globalMode.name)
            put("sessionLimit", settings.sessionLimit)
            put("limitAction", settings.limitAction.name)
            put("breakMinutes", settings.breakMinutes)
            put("resetMinute", settings.resetMinute)
            put("character", settings.character)
            put("devUnlocked", settings.devUnlocked)
            put("devMode", settings.devMode)
            put("focusActive", settings.focusActive)
            put("guideDone", settings.guideDone)
            put("countdownSec", settings.countdownSec)
            put("payExtra", JSONArray(settings.payExtra.toList()))
            put("payRemoved", JSONArray(settings.payRemoved.toList()))
            put("dailyLimit", settings.dailyLimit)
            put("prevModes",JSONObject().also { o -> settings.prevModes.forEach { (p, m) -> o.put(p, m) } })
        })
        put("apps", JSONArray().also { a ->
            apps.forEach {
                a.put(JSONObject().put("pkg", it.pkg).put("label", it.label)
                    .put("mode", it.mode?.name ?: JSONObject.NULL).put("filter", it.keywordFilter))
            }
        })
        put("keywords", JSONArray().also { a ->
            keywords.forEach {
                a.put(JSONObject().put("id", it.id).put("text", it.text)
                    .put("whole", it.wholeWord).put("action", it.action.name)
                    .put("apps", JSONArray().also { x -> it.apps.forEach { p -> x.put(p) } }))
            }
        })
        put("schedules", JSONArray().also { a ->
            schedules.forEach {
                a.put(JSONObject().put("id", it.id).put("name", it.name).put("days", it.days)
                    .put("start", it.startMin).put("end", it.endMin).put("enabled", it.enabled))
            }
        })
        put("stats", JSONObject().also { o ->
            stats.forEach { (day, m) -> o.put(day, JSONObject().also { d -> m.forEach { (p, c) -> d.put(p, c) } }) }
        })
        put("log", JSONObject().also { o ->
            log.forEach { (day, byPkg) ->
                o.put(day, JSONObject().also { d ->
                    byPkg.forEach { (p, byKw) -> d.put(p, JSONObject().also { k -> byKw.forEach { (w, c) -> k.put(w, c) } }) }
                })
            }
        })
        if (runtime) {
            put("pending", JSONArray().also { a ->
                pending.forEach {
                    a.put(JSONObject().put("id", it.id).put("kind", it.kind).put("key", it.key)
                        .put("value", it.value).put("at", it.applyAt))
                }
            })
            put("breaks", JSONObject().also { o -> breaks.forEach { (p, t) -> o.put(p, t) } })
        }
    }

    companion object {
        private inline fun <reified E : Enum<E>> enumOf(s: String?, def: E): E =
            runCatching { enumValueOf<E>(s ?: "") }.getOrDefault(def)

        fun fromJson(j: JSONObject): AppData {
            val sj = j.optJSONObject("settings") ?: JSONObject()
            val d = AppSettings()
            val settings = AppSettings(
                master = sj.optBoolean("master", d.master),
                dark = sj.optBoolean("dark", d.dark),
                lang = sj.optString("lang", d.lang),
                globalMode = enumOf(sj.optString("globalMode"), d.globalMode),
                sessionLimit = sj.optInt("sessionLimit", d.sessionLimit).coerceIn(1, 100000),
                limitAction = enumOf(sj.optString("limitAction"), d.limitAction),
                breakMinutes = sj.optInt("breakMinutes", d.breakMinutes),
                resetMinute = sj.optInt("resetMinute", d.resetMinute).coerceIn(0, 1439),
                character = sj.optString("character", d.character),
                devUnlocked = sj.optBoolean("devUnlocked", d.devUnlocked),
                devMode = sj.optBoolean("devMode", d.devMode),
                focusActive = sj.optBoolean("focusActive", d.focusActive),
                guideDone = sj.optBoolean("guideDone", d.guideDone),
                countdownSec = sj.optInt("countdownSec", d.countdownSec).coerceIn(5, 3600),
                payExtra = sj.optJSONArray("payExtra")?.let { a -> (0 until a.length()).map { a.optString(it).lowercase() }.filter { it.isNotBlank() }.toSet() } ?: emptySet(),
                payRemoved = sj.optJSONArray("payRemoved")?.let { a -> (0 until a.length()).map { a.optString(it).lowercase() }.filter { it.isNotBlank() }.toSet() } ?: emptySet(),
                dailyLimit = sj.optInt("dailyLimit", 0).coerceIn(0, 100000),
                prevModes = sj.optJSONObject("prevModes")?.let { o -> o.keys().asSequence().associateWith { o.optString(it) } } ?: emptyMap(),
            )
            fun arr(k: String) = j.optJSONArray(k) ?: JSONArray()
            val apps = (0 until arr("apps").length()).map { arr("apps").getJSONObject(it) }.map {
                AppRule(
                    it.getString("pkg"), it.optString("label", it.getString("pkg")),
                    if (it.isNull("mode")) null else enumOf(it.optString("mode"), ReelMode.COUNTER),
                    it.optBoolean("filter", true),
                )
            }
            val kws = (0 until arr("keywords").length()).map { arr("keywords").getJSONObject(it) }.map {
                val ap = it.optJSONArray("apps")
                Keyword(it.getString("id"), it.getString("text"), it.optBoolean("whole", false),
                    enumOf(it.optString("action"), KwAction.DEFAULT),
                    if (ap == null) emptySet() else (0 until ap.length()).map { i -> ap.getString(i) }.toSet())
            }
            val scheds = (0 until arr("schedules").length()).map { arr("schedules").getJSONObject(it) }.map {
                Schedule(it.getString("id"), it.optString("name"), it.optInt("days"), it.optInt("start"),
                    it.optInt("end"), it.optBoolean("enabled", true))
            }
            val stats = HashMap<String, Map<String, Int>>()
            j.optJSONObject("stats")?.let { o ->
                o.keys().forEach { day ->
                    val m = HashMap<String, Int>()
                    o.getJSONObject(day).let { dj -> dj.keys().forEach { p -> m[p] = dj.getInt(p) } }
                    stats[day] = m
                }
            }
            val log = HashMap<String, Map<String, Map<String, Int>>>()
            j.optJSONObject("log")?.let { o ->
                o.keys().forEach { day ->
                    val byPkg = HashMap<String, Map<String, Int>>()
                    val dj = o.getJSONObject(day)
                    dj.keys().forEach { p ->
                        val kj = dj.getJSONObject(p)
                        val byKw = HashMap<String, Int>()
                        kj.keys().forEach { w -> byKw[w] = kj.getInt(w) }
                        byPkg[p] = byKw
                    }
                    log[day] = byPkg
                }
            }
            val pending = (0 until arr("pending").length()).map { arr("pending").getJSONObject(it) }.map {
                Pending(it.getString("id"), it.getString("kind"), it.optString("key"), it.optString("value"), it.getLong("at"))
            }
            val breaks = HashMap<String, Long>()
            j.optJSONObject("breaks")?.let { o -> o.keys().forEach { p -> breaks[p] = o.getLong(p) } }
            return AppData(settings, apps, kws, scheds, stats, log, pending, breaks)
        }
    }
}
