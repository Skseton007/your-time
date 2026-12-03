package com.yourtime.app.engine

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.yourtime.app.data.Sel

/** Light copy of one on-screen node. Only text that is visible on screen is ever read. */
class SNode(
    val id: String?,
    val text: String?,
    val desc: String?,
    val rect: Rect,
    val cls: String?,
    val parent: SNode?,
    /** A list/pager that scrolls up-down (not sideways). */
    val vertical: Boolean = false,
) {
    val kids = ArrayList<SNode>(4)
    fun label(): String = listOfNotNull(text?.takeIf { it.isNotBlank() }, desc?.takeIf { it.isNotBlank() }).joinToString(" ")
}

class Snapshot(val all: List<SNode>, val w: Int, val h: Int) {

    fun matches(n: SNode, s: Sel): Boolean {
        if (s.isEmpty) return false
        if (s.minYFrac > 0f && n.rect.top < s.minYFrac * h) return false
        if (s.maxYFrac < 1f && n.rect.top > s.maxYFrac * h) return false
        val id = n.id
        if (id != null && s.ids.any { id == it || id.endsWith("/$it") }) return true
        val d = n.desc
        if (d != null && s.descs.any { d.equals(it, true) || d.startsWith("$it,", true) }) return true
        if (d != null && s.descSuffixes.any { d.endsWith(it, true) }) return true
        if (d != null && s.descPrefixes.any { d.startsWith(it, true) }) return true
        val t = n.text
        if (t != null && s.texts.any { t.equals(it, true) }) return true
        val c = n.cls
        if (c != null && s.classes.any { c == it }) return true
        return false
    }

    /** True if the node or anything below it matches. */
    fun anyIn(n: SNode, s: Sel): Boolean = !s.isEmpty && (matches(n, s) || n.kids.any { anyIn(it, s) })

    fun find(s: Sel): List<SNode> = if (s.isEmpty) emptyList() else all.filter { matches(it, s) }
    fun has(s: Sel): Boolean = !s.isEmpty && all.any { matches(it, s) }

    /**
     * App-independent short-video detection: a full-screen list that scrolls up-down and shows one
     * screen-high page at a time (Reels, Shorts, TikTok-style feeds in any app). Normal feeds have items
     * smaller than the screen; sideways tab pagers are not vertical.
     */
    fun verticalPager(): SNode? = all.firstOrNull { n ->
        n.vertical && n.rect.width() >= w * 0.9f && n.rect.height() >= h * 0.8f &&
            n.kids.any { k -> k.rect.width() >= w * 0.9f && k.rect.height() >= n.rect.height() * 0.9f }
    }

    /** All text under a node (including itself), de-duplicated, capped. */
    fun textOf(n: SNode, cap: Int = 300): String {
        val sb = StringBuilder()
        fun go(x: SNode) {
            if (sb.length >= cap) return
            val l = x.label()
            if (l.isNotEmpty() && !sb.contains(l)) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(l)
            }
            x.kids.forEach { go(it) }
        }
        go(n)
        return if (sb.length > cap) sb.substring(0, cap) else sb.toString()
    }

    companion object {
        private const val NODE_CAP = 700
        private const val DEPTH_CAP = 45     // YouTube Shorts (2026-11) puts the caption at depth ~32

        /** One capped, visible-only walk. Called at most a few times per second, only while a chosen app is open. */
        fun take(root: AccessibilityNodeInfo, w: Int, h: Int): Snapshot {
            val out = ArrayList<SNode>(128)
            walk(root, null, 0, out)
            return Snapshot(out, w, h)
        }

        private fun isVertical(n: AccessibilityNodeInfo): Boolean {
            if (!n.isScrollable) return false
            val ci = n.collectionInfo
            if (ci != null) return ci.rowCount > 1 && ci.columnCount <= 1
            return n.actionList.any {
                it.id == android.R.id.accessibilityActionScrollDown || it.id == android.R.id.accessibilityActionScrollUp
            }
        }

        private fun walk(n: AccessibilityNodeInfo, parent: SNode?, depth: Int, out: ArrayList<SNode>): SNode? {
            if (out.size >= NODE_CAP || depth > DEPTH_CAP || !n.isVisibleToUser) return null
            val r = Rect()
            n.getBoundsInScreen(r)
            // Never read password fields (or anything the app marks as a password).
            val secret = n.isPassword
            val s = SNode(
                n.viewIdResourceName, if (secret) null else n.text?.toString()?.take(300),
                if (secret) null else n.contentDescription?.toString()?.take(300), r, n.className?.toString(), parent,
                isVertical(n),
            )
            out.add(s)
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                walk(c, s, depth + 1, out)?.let { s.kids.add(it) }
            }
            return s
        }
    }
}
