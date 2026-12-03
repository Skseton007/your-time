package com.yourtime.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A way of finding screen elements. All lists are OR-ed. */
data class Sel(
    val ids: List<String> = emptyList(),
    val descs: List<String> = emptyList(),
    val texts: List<String> = emptyList(),
    val classes: List<String> = emptyList(),
    val minYFrac: Float = 0f,
    val maxYFrac: Float = 1f,
    val headerCoverHeightFrac: Float = 0.4f,
    val descSuffixes: List<String> = emptyList(),
    val descPrefixes: List<String> = emptyList(),
) {
    val isEmpty get() = ids.isEmpty() && descs.isEmpty() && texts.isEmpty() && classes.isEmpty() &&
        descSuffixes.isEmpty() && descPrefixes.isEmpty()
}

data class AppRules(
    val pkg: String,
    val label: String,
    val testOnly: Boolean,
    val reelsTab: Sel,
    val reelsScreen: Sel,
    val reelCaption: Sel,
    val reelCreator: Sel,
    val shelves: Sel,
    val feedCards: Sel,
    val feedLists: Sel,
    val watchScreen: Sel,
    val watchTitle: Sel,
    val allowedScreens: Sel,
    val linkOpenEnabled: Boolean,
    val launchWindowMs: Long,
    /** true: a reel is identified by caption + creator rules only (ignores rotating song lines etc). */
    val keyByRulesOnly: Boolean = false,
    /** A feed row containing this starts a new post. Rows from one such row up to the next are ONE post. */
    val postStart: Sel = Sel(),
    /** Rows containing this are never part of a post (story tray, gaps). */
    val postIgnore: Sel = Sel(),
    /** true: also find short-video screens without app-specific ids (full-screen vertical pager). */
    val generic: Boolean = false,
) {
    companion object {
        fun empty(pkg: String) = AppRules(pkg, pkg, false, Sel(), Sel(), Sel(), Sel(), Sel(), Sel(), Sel(), Sel(), Sel(), Sel(), false, 0)

        private val LISTS = listOf("androidx.recyclerview.widget.RecyclerView", "android.support.v7.widget.RecyclerView", "android.widget.ListView")

        /**
         * Rules for ANY app that has no entry in rules.json: the same features (block, counter, keywords)
         * work through app-independent detection instead of view ids.
         */
        fun generic(pkg: String) = AppRules(
            pkg, pkg, false,
            reelsTab = Sel(descs = listOf("Shorts", "Reels", "Short videos", "Spotlight", "Moments"),
                texts = listOf("Shorts", "Reels", "Short videos", "Spotlight"), minYFrac = 0.85f),
            reelsScreen = Sel(), reelCaption = Sel(), reelCreator = Sel(), shelves = Sel(), feedCards = Sel(),
            feedLists = Sel(classes = LISTS), watchScreen = Sel(), watchTitle = Sel(), allowedScreens = Sel(),
            linkOpenEnabled = true, launchWindowMs = 4500, generic = true,
        )
    }
}

class RulesConfig(val apps: Map<String, AppRules>)

object Rules {
    private fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }

    private fun sel(o: JSONObject?): Sel = if (o == null) Sel() else Sel(
        strings(o.optJSONArray("ids")), strings(o.optJSONArray("descs")), strings(o.optJSONArray("texts")),
        strings(o.optJSONArray("classes")), o.optDouble("minYFrac", 0.0).toFloat(),
        o.optDouble("maxYFrac", 1.0).toFloat(), o.optDouble("headerCoverHeightFrac", 0.4).toFloat(),
        strings(o.optJSONArray("descSuffixes")), strings(o.optJSONArray("descPrefixes")),
    )

    fun parse(raw: String): RulesConfig {
        val apps = JSONObject(raw).getJSONObject("apps")
        val out = HashMap<String, AppRules>()
        apps.keys().forEach { pkg ->
            val o = apps.getJSONObject(pkg)
            val link = o.optJSONObject("linkOpen")
            out[pkg] = AppRules(
                pkg, o.optString("label", pkg), o.optBoolean("testOnly", false),
                sel(o.optJSONObject("reelsTab")), sel(o.optJSONObject("reelsScreen")),
                sel(o.optJSONObject("reelCaption")), sel(o.optJSONObject("reelCreator")),
                sel(o.optJSONObject("shelves")), sel(o.optJSONObject("feedCards")),
                sel(o.optJSONObject("feedLists")), sel(o.optJSONObject("watchScreen")),
                sel(o.optJSONObject("watchTitle")), sel(o.optJSONObject("allowedScreens")),
                link?.optBoolean("enabled", true) ?: true, link?.optLong("launchWindowMs", 4500) ?: 4500,
                o.optString("keyBy", "") == "rules",
                sel(o.optJSONObject("postStart")), sel(o.optJSONObject("postIgnore")),
                o.optBoolean("generic", false),
            )
        }
        return RulesConfig(out)
    }

    /** Built-in assets/rules.json, with entries from files/rules.json (if present and valid) replacing same-app entries. */
    fun load(ctx: Context): RulesConfig {
        val base = runCatching { parse(ctx.assets.open("rules.json").bufferedReader().use { it.readText() }).apps }
            .getOrDefault(emptyMap())
        val override = File(ctx.filesDir, "rules.json")
        val extra = if (override.exists()) runCatching { parse(override.readText()).apps }.getOrDefault(emptyMap()) else emptyMap()
        return RulesConfig(base + extra)
    }
}
