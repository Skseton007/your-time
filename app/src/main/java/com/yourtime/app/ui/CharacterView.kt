package com.yourtime.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieCompositionFactory
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object CharacterStore {
    const val MAX_BYTES = 500 * 1024

    fun file(ctx: Context, kind: String): File? = when (kind) {
        "lottie" -> File(ctx.filesDir, "character.json")
        "webp" -> File(ctx.filesDir, "character.webp")
        else -> null
    }?.takeIf { it.exists() }

    /** Returns null on success, otherwise a string-resource id explaining the problem. */
    fun import(ctx: Context, uri: Uri): Int? {
        val cr = ctx.contentResolver
        val size = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
        if (size > MAX_BYTES) return R.string.char_too_big
        val bytes = runCatching {
            cr.openInputStream(uri)?.use { ins ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (out.size() <= MAX_BYTES) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return R.string.char_invalid
        if (bytes.size > MAX_BYTES) return R.string.char_too_big
        val head = String(bytes, 0, min(bytes.size, 128), Charsets.ISO_8859_1)
        when {
            head.startsWith("GIF8") -> return R.string.char_unsupported
            bytes.size > 12 && head.substring(4, 8) == "ftyp" -> return R.string.char_unsupported
            head.startsWith("RIFF") && head.substring(8, 12) == "WEBP" -> {
                if (!head.contains("ANIM")) return R.string.char_not_animated
                File(ctx.filesDir, "character.webp").writeBytes(bytes)
                File(ctx.filesDir, "character.json").delete()
                Repo.setCharacter("webp")
                return null
            }
            head.trimStart().startsWith("{") -> {
                val json = bytes.toString(Charsets.UTF_8)
                val ok = runCatching { LottieCompositionFactory.fromJsonStringSync(json, null).value != null }.getOrDefault(false)
                if (!ok) return R.string.char_invalid
                File(ctx.filesDir, "character.json").writeText(json)
                File(ctx.filesDir, "character.webp").delete()
                Repo.setCharacter("lottie")
                return null
            }
        }
        return R.string.char_invalid
    }

    fun resetToDefault(ctx: Context) {
        File(ctx.filesDir, "character.json").delete()
        File(ctx.filesDir, "character.webp").delete()
        Repo.setCharacter("default")
    }
}

/**
 * Character shown next to the counter. Runs at ~30 fps while started, nothing when stopped.
 * Default creature is drawn with code; users may supply Lottie JSON or animated WebP (<= 500 KB).
 */
class CharacterView(ctx: Context) : FrameLayout(ctx) {
    private val creature = CreatureView(ctx)
    private var lottie: LottieAnimationView? = null
    private var image: ImageView? = null
    private var webp: AnimatedImageDrawable? = null
    private var loadedKey = ""
    private var running = false
    private val h = Handler(Looper.getMainLooper())
    private val t0 = SystemClock.uptimeMillis()

    private val tick = object : Runnable {
        override fun run() {
            if (!running || !shown) return
            // Not in the middle of a blink (it would keep its eyes closed).
            if (animUntil != 0L && SystemClock.uptimeMillis() >= animUntil && (SystemClock.uptimeMillis() / 1000f) % 4.2f > 0.3f) { stop(); return }
            val l = lottie
            if (l != null) {
                val dur = l.composition?.duration ?: 0f
                if (dur > 0f) l.progress = (((SystemClock.uptimeMillis() - t0) * 0.85f) % dur) / dur
            } else if (webp == null) creature.invalidate()
            h.postDelayed(this, FRAME_MS)
        }
    }

    init {
        addView(creature, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setSource(kind: String, file: File?) {
        val key = kind + (file?.lastModified() ?: 0L)
        if (key == loadedKey) return
        loadedKey = key
        lottie?.let { removeView(it) }; lottie = null
        image?.let { removeView(it) }; image = null
        webp?.stop(); webp = null
        creature.visibility = View.VISIBLE
        if (file != null && kind == "lottie") {
            val comp = runCatching { LottieCompositionFactory.fromJsonStringSync(file.readText(), key).value }.getOrNull()
            if (comp != null) {
                lottie = LottieAnimationView(context).also {
                    it.setComposition(comp)
                    addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                }
                creature.visibility = View.GONE
            }
        } else if (file != null && kind == "webp") {
            val d = runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) }.getOrNull()
            if (d != null) {
                image = ImageView(context).also {
                    it.setImageDrawable(d)
                    it.scaleType = ImageView.ScaleType.FIT_CENTER
                    addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                }
                (d as? AnimatedImageDrawable)?.let { a -> a.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; webp = a }
                creature.visibility = View.GONE
            }
        }
        if (running) { running = false; start() }
    }

    private var animUntil = 0L       // 0 = until stop()

    /** Move for [ms], then stand still without drawing any frames. */
    fun startFor(ms: Long) {
        val until = SystemClock.uptimeMillis() + ms
        if (!running) start()
        animUntil = maxOf(animUntil, until)
    }

    fun start() {
        animUntil = 0L
        if (running) return
        running = true
        if (shown) { webp?.start(); h.post(tick) }
    }

    private var shown = true

    /** App left or screen off: no frames at all (it used to keep running at 30 fps behind the Settings screen). */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        val now = visibility == View.VISIBLE
        if (now == shown) return
        shown = now
        h.removeCallbacks(tick)
        if (!running) return
        if (now) { webp?.start(); h.post(tick) } else webp?.stop()
    }

    fun stop() {
        running = false
        h.removeCallbacks(tick)
        webp?.stop()
    }

    /** Special animation when the session limit is reached. */
    fun celebrate() {
        creature.celebrateUntil = SystemClock.uptimeMillis() + 2500
        if (!running || animUntil != 0L) startFor(2_700)
        if (creature.visibility != View.VISIBLE) {
            repeat(3) { i ->
                h.postDelayed({
                    animate().scaleX(1.35f).scaleY(1.35f).rotation(12f).setDuration(200).withEndAction {
                        animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(200).start()
                    }.start()
                }, i * 450L)
            }
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    companion object { const val FRAME_MS = 33L } // ~30 fps cap
}

private class CreatureView(ctx: Context) : View(ctx) {
    var celebrateUntil = 0L
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF9A4D.toInt() }
    private val tuft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC28A.toInt() }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val pupil = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B1B1B.toInt() }
    private val cheek = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FF5C7A }
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE066.toInt() }
    private val mouth = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B1B1B.toInt(); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val rect = RectF()

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val now = SystemClock.uptimeMillis()
        val t = now / 1000f
        val cel = now < celebrateUntil
        val bob = if (cel) abs(sin(t * 7f)) * s * 0.10f else sin(t * 1.3f) * s * 0.02f
        val cx = width / 2f
        val cy = height / 2f + s * 0.06f - bob

        // flame tuft on top (nod to the app logo)
        path.reset()
        path.moveTo(cx - 0.13f * s, cy - 0.28f * s)
        path.quadTo(cx - 0.10f * s, cy - 0.50f * s, cx + 0.04f * s, cy - 0.55f * s)
        path.quadTo(cx + 0.02f * s, cy - 0.42f * s, cx + 0.13f * s, cy - 0.28f * s)
        path.close()
        c.drawPath(path, tuft)
        c.drawCircle(cx, cy, 0.36f * s, body)

        // eyes: calm drifting look, blink every ~4 s
        val blink = if (t % 4.2f < 0.12f) 0.12f else 1f
        val lx = sin(t * 0.6f) * 0.035f * s
        val ly = 0.02f * s + cos(t * 0.45f) * 0.012f * s
        for (side in intArrayOf(-1, 1)) {
            val ex = cx + side * 0.14f * s
            val ey = cy - 0.03f * s
            val r = 0.10f * s
            rect.set(ex - r, ey - r * blink, ex + r, ey + r * blink)
            c.drawOval(rect, white)
            if (blink > 0.5f) c.drawCircle(ex + lx, ey + ly, 0.05f * s, pupil)
            c.drawCircle(ex + side * 0.12f * s, ey + 0.13f * s, 0.045f * s, cheek)
        }
        // mouth
        mouth.strokeWidth = 0.03f * s
        if (cel) {
            mouth.style = Paint.Style.FILL
            c.drawOval(cx - 0.05f * s, cy + 0.09f * s, cx + 0.05f * s, cy + 0.19f * s, mouth)
            mouth.style = Paint.Style.STROKE
        } else {
            rect.set(cx - 0.08f * s, cy + 0.06f * s, cx + 0.08f * s, cy + 0.18f * s)
            c.drawArc(rect, 20f, 140f, false, mouth)
        }
        if (cel) {
            for (i in 0 until 3) {
                val a = t * 3f + i * 2.094f
                val sx = cx + cos(a) * 0.46f * s
                val sy = cy - 0.1f * s + sin(a) * 0.40f * s
                c.drawCircle(sx, sy, 0.04f * s, star)
                c.drawRect(sx - 0.07f * s, sy - 0.008f * s, sx + 0.07f * s, sy + 0.008f * s, star)
                c.drawRect(sx - 0.008f * s, sy - 0.07f * s, sx + 0.008f * s, sy + 0.07f * s, star)
            }
        }
    }
}

@Composable
fun CharacterPreview(kind: String, size: Dp = 96.dp) {
    val ctx = LocalContext.current
    AndroidView(
        modifier = Modifier.size(size),
        factory = { CharacterView(it).apply { setSource(kind, CharacterStore.file(it, kind)); start() } },
        update = { it.setSource(kind, CharacterStore.file(ctx, kind)) },
        onRelease = { it.stop() },
    )
}
