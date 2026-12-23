package com.yourtime.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import com.yourtime.app.ui.CharacterStore
import com.yourtime.app.ui.CharacterView
import com.yourtime.app.util.LocaleUtil

/** clip = area the cover may never leave (the feed list), so it never slides over the status bar or tab bar. */
class CoverSpec(val key: String, val rect: Rect, val label: String, val clip: Rect? = null)

/**
 * All floating windows Your Time draws. Nothing here runs unless the service asks for it;
 * every window is removed when the chosen app leaves the foreground.
 */
class Overlays(private val svc: AccessibilityService) {
    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())

    private val covers = HashMap<String, Pair<View, Rect>>()
    private var counterRow: LinearLayout? = null
    private var counterChar: CharacterView? = null
    private var counterText: TextView? = null
    private var counterToday: TextView? = null
    private var bannerView: TextView? = null
    private val bannerHide = Runnable { removeBanner() }
    private var dialog: View? = null

    private fun ctx(): Context = LocaleUtil.wrap(svc)
    private fun dp(v: Float) = (v * svc.resources.displayMetrics.density).toInt()
    /** Accessibility overlays sit below the status bar, quick settings and notification shade, so they never cover system UI. */
    private fun winType() = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    val anyShown get() = coverCount > 0 || counterRow != null || bannerView != null || dialog != null

    private fun statusBar(): Int {
        val id = svc.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) svc.resources.getDimensionPixelSize(id) else dp(24f)
    }

    private fun safeRemove(v: View?) { if (v != null) runCatching { wm.removeView(v) } }

    private fun pill(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    // ------------------------------------------------------------------ covers ("parda")
    //
    // Two kinds:
    //  - "fixed" covers (a tab button): a small separate window that swallows taps. Never moves with scrolling.
    //  - "moving" covers (a post, a Shorts card, a shelf row): all drawn by ONE screen-wide layer that lets
    //    touches through. Moving them is just a redraw - no window moves, no system slide animation, no lag.

    private var layer: CoverLayer? = null

    private fun isFixed(key: String) = key.startsWith("tab")

    fun setCovers(specs: List<CoverSpec>) {
        val valid = specs.filter { it.rect.width() >= 4 && it.rect.height() >= 4 }
        // fixed covers
        val keep = HashSet<String>()
        for (s in valid.filter { isFixed(it.key) }) {
            keep += s.key
            val ex = covers[s.key]
            if (ex == null) {
                val v = makeCover("")
                try { wm.addView(v, fixedParams(s.rect)) } catch (e: Exception) { continue }
                covers[s.key] = v to Rect(s.rect)
            } else if (ex.second != s.rect) {
                val lp = ex.first.layoutParams as WindowManager.LayoutParams
                lp.x = s.rect.left; lp.y = s.rect.top; lp.width = s.rect.width(); lp.height = s.rect.height()
                runCatching { wm.updateViewLayout(ex.first, lp) }
                covers[s.key] = ex.first to Rect(s.rect)
            }
        }
        val it = covers.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in keep) { safeRemove(e.value.first); it.remove() }
        }
        // moving covers
        val moving = valid.filter { !isFixed(it.key) }
        if (moving.isEmpty()) { layer?.setItems(emptyList()); return }
        val l = layer ?: CoverLayer(ctx()).also { v ->
            try { wm.addView(v, layerParams()) } catch (e: Exception) { return }
            layer = v
        }
        l.setItems(moving.map { CoverLayer.Item(it.key, RectF(it.rect), it.label, it.clip?.let { c -> RectF(c) }) })
    }

    /** Covers drawn on the scrolling content (not the fixed tab cover). */
    val movingCount get() = layer?.count ?: 0
    val coverCount get() = covers.size + (layer?.count ?: 0)

    /** The feed scrolled by dy pixels: move post covers with it right now (fixed tab covers stay where they are). */
    fun shiftCovers(dy: Int) { if (dy != 0) layer?.shift(dy.toFloat()) }

    fun hitsCover(r: Rect) = (layer?.hits(r) ?: false)

    private fun removeLayer() { safeRemove(layer); layer = null }

    /** A window that never plays the system "move" slide animation. */
    private fun noAnim(lp: WindowManager.LayoutParams) = lp.apply {
        windowAnimations = 0
        if (android.os.Build.VERSION.SDK_INT >= 33) setCanPlayMoveAnimation(false)
    }

    private fun fixedParams(r: Rect) = noAnim(
        WindowManager.LayoutParams(
            r.width(), r.height(), winType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = r.left; y = r.top },
    )

    private fun layerParams() = noAnim(
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, winType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START; x = 0; y = 0
            if (android.os.Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        },
    )

    private fun makeCover(label: String): View {
        val c = ctx()
        return FrameLayout(c).apply {
            background = pill(0xFF161616.toInt(), 14f)
            addView(TextView(c).apply {
                text = label; setTextColor(0xFFB5B5B5.toInt()); textSize = 13f; gravity = Gravity.CENTER
                setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
    }

    // ------------------------------------------------------------------ counter popup

    fun counter(count: Int, today: Int = -1, todayLabel: String = "") {
        if (counterRow == null) {
            val c = ctx()
            val kind = Repo.data.value.settings.character
            val ch = CharacterView(c).apply { setSource(kind, CharacterStore.file(c, kind)) }
            val tv = TextView(c).apply { setTextColor(Color.WHITE); textSize = 20f; typeface = Typeface.DEFAULT_BOLD }
            val td = TextView(c).apply { setTextColor(0xFFB5B5B5.toInt()); textSize = 12f; setPadding(dp(8f), 0, 0, 0) }
            val row = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = pill(0xCC1B1B1B.toInt(), 24f)
                setPadding(dp(6f), dp(2f), dp(16f), dp(2f))
                addView(ch, LinearLayout.LayoutParams(dp(44f), dp(44f)))
                addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(td, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            counterToday = td
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, winType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = statusBar() + dp(2f) }
            try { wm.addView(row, lp) } catch (e: Exception) { return }
            counterRow = row; counterChar = ch; counterText = tv
        }
        // Lively for a moment at every new reel, then still: a constant 30 fps drew power the whole time.
        val n = count.toString()
        if (counterText?.text?.toString() != n) { counterText?.text = n; counterChar?.startFor(3_000) }
        counterToday?.let { it.text = todayLabel; it.visibility = if (today >= 0 && todayLabel.isNotEmpty()) View.VISIBLE else View.GONE }
    }

    fun celebrate() { counterChar?.celebrate() }

    fun hideCounter() {
        counterChar?.stop()
        safeRemove(counterRow)
        counterRow = null; counterChar = null; counterText = null; counterToday = null
    }

    // ------------------------------------------------------------------ banner

    fun banner(text: String) {
        removeBanner()
        val c = ctx()
        val tv = TextView(c).apply {
            this.text = text; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            background = pill(0xE6C0392B.toInt(), 18f)
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, winType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = statusBar() + dp(58f) }
        try { wm.addView(tv, lp) } catch (e: Exception) { return }
        bannerView = tv
        main.postDelayed(bannerHide, 3500)
    }

    private fun removeBanner() {
        main.removeCallbacks(bannerHide)
        safeRemove(bannerView); bannerView = null
    }

    // ------------------------------------------------------------------ "Go back / Continue" popup

    fun choice(videoTitle: String, onBack: () -> Unit, onContinue: () -> Unit) {
        hideDialog()
        val c = ctx()
        fun btn(label: String, fill: Int, textColor: Int, click: () -> Unit) = Button(c).apply {
            text = label; isAllCaps = false; setTextColor(textColor); background = pill(fill, 12f)
            setOnClickListener { click() }
        }
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = pill(0xFF222222.toInt(), 18f)
            setPadding(dp(20f), dp(18f), dp(20f), dp(16f))
            addView(TextView(c).apply {
                text = c.getString(R.string.choice_title); setTextColor(Color.WHITE); textSize = 17f; typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(c).apply {
                text = videoTitle.take(120); setTextColor(0xFFB5B5B5.toInt()); textSize = 13f
                setPadding(0, dp(6f), 0, dp(14f)); maxLines = 3
            })
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(btn(c.getString(R.string.choice_back), 0xFFFF9A4D.toInt(), 0xFF1B1B1B.toInt()) { hideDialog(); onBack() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6f) })
            row.addView(btn(c.getString(R.string.choice_continue), 0xFF3A3A3A.toInt(), Color.WHITE) { hideDialog(); onContinue() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6f) })
            addView(row)
        }
        val lp = WindowManager.LayoutParams(
            dp(300f), WindowManager.LayoutParams.WRAP_CONTENT, winType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        try { wm.addView(card, lp) } catch (e: Exception) { return }
        dialog = card
    }

    fun hideDialog() { safeRemove(dialog); dialog = null }
    val dialogShown get() = dialog != null

    // ------------------------------------------------------------------ cleanup

    /** Everything off, for when another window (system UI, another app, lock screen) is in front. */
    fun hideAll() {
        setCovers(emptyList())
        removeLayer()
        hideCounter()
        hideDialog()
        removeBanner()
    }
}

/** One screen-wide, touch-through layer that draws every moving cover. Shifting = redraw, so it is instant. */
private class CoverLayer(ctx: Context) : View(ctx) {
    /** Always fully solid from the first frame: a see-through moment would show the hidden post. */
    class Item(val key: String, val rect: RectF, val label: String, val clip: RectF? = null) { var alpha = 1f }

    private val items = LinkedHashMap<String, Item>()
    private val d = ctx.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF161616.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB5B5B5.toInt(); textSize = 13f * ctx.resources.displayMetrics.scaledDensity; textAlign = Paint.Align.CENTER
    }
    private val radius = 14f * d
    private var fading = false
    private val loc = IntArray(2)

    val count get() = items.size

    fun setItems(list: List<Item>) {
        val next = LinkedHashMap<String, Item>()
        for (n in list) {
            val old = items[n.key]
            if (old != null) { old.rect.set(n.rect); next[n.key] = Item(n.key, old.rect, n.label, n.clip).also { it.alpha = old.alpha } }
            else next[n.key] = n
        }
        items.clear(); items.putAll(next)
        if (items.values.any { it.alpha < 1f }) fading = true
        invalidate()
    }

    fun shift(dy: Float) {
        if (items.isEmpty()) return
        for (i in items.values) i.rect.offset(0f, dy)
        invalidate()
    }

    fun hits(r: Rect): Boolean = items.values.any { RectF.intersects(it.rect, RectF(r)) }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)          // rects are in screen coordinates
        c.save(); c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        var again = false
        for (i in items.values) {
            if (i.alpha < 1f) { i.alpha = (i.alpha + 0.34f).coerceAtMost(1f); again = true }   // ~3 frames fade-in
            fill.alpha = (255 * i.alpha).toInt()
            c.save()
            i.clip?.let { c.clipRect(it) }
            c.drawRoundRect(i.rect, radius, radius, fill)
            if (i.label.isNotEmpty() && i.rect.height() > 90 * d && i.rect.width() > 120 * d) {
                text.alpha = (255 * i.alpha).toInt()
                // keep the label inside the visible part of the cover
                val area = RectF(i.rect); i.clip?.let { area.intersect(it) }
                val cy = if (area.height() > 0) area.centerY() else i.rect.centerY()
                c.drawText(i.label, i.rect.centerX(), cy - (text.descent() + text.ascent()) / 2f, text)
            }
            c.restore()
        }
        c.restore()
        if (again) postInvalidateOnAnimation() else fading = false
    }
}
