package com.yourtime.app.service

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Last 50 on/off switches of the accessibility service (debug panel, and `adb logcat -s YT-Switch`).
 * Saved in a small preferences file, so the history survives app restarts and reboots (a few writes per app visit).
 */
object SwitchLog {
    data class Entry(val at: Long, val on: Boolean, val why: String)

    private const val MAX = 50
    private var items: ArrayDeque<Entry>? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("switch_log", Context.MODE_PRIVATE)

    @Synchronized private fun load(c: Context): ArrayDeque<Entry> = items ?: ArrayDeque<Entry>().also { q ->
        runCatching {
            val a = JSONArray(prefs(c).getString("log", "[]"))
            for (i in 0 until a.length()) a.getJSONObject(i).let { q.addLast(Entry(it.getLong("t"), it.getBoolean("on"), it.getString("w"))) }
        }
        items = q
    }

    @Synchronized fun add(c: Context, on: Boolean, why: String) {
        val q = load(c)
        q.addFirst(Entry(System.currentTimeMillis(), on, why))
        while (q.size > MAX) q.removeLast()
        Log.i("YT-Switch", (if (on) "ON  " else "OFF ") + why)
        val a = JSONArray()
        q.forEach { a.put(JSONObject().put("t", it.at).put("on", it.on).put("w", it.why)) }
        prefs(c).edit().putString("log", a.toString()).apply()
    }

    @Synchronized fun all(c: Context): List<Entry> = load(c).toList()
}
