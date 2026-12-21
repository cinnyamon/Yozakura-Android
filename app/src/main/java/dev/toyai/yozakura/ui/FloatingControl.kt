package dev.toyai.yozakura.ui

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

// Plain-View ARGB mirrors of the Compose palette (Paint/GradientDrawable need Ints).
private val Ink = Yozakura.Ink.toArgb()
private val Line = Yozakura.Line.toArgb()
private val Paper = Yozakura.Paper.toArgb()
private val Dim = Yozakura.Dim.toArgb()
private val Blossom = Yozakura.Blossom.toArgb()
private val Jade = Yozakura.Jade.toArgb()
private val Panel2 = Yozakura.Panel2.toArgb()
private fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/**
 * A small draggable card drawn over other apps while Yozakura is in the
 * background. It shows the waveform of whatever is playing (saved or AI pattern,
 * or a lone speed) with a playhead, plus a single pause/resume button.
 *
 * The window is owned by the WindowManager so it survives the activity being
 * stopped. It is built from plain Views (not Compose) because a WindowManager
 * window has no activity lifecycle to host a ComposeView, and it reads playback
 * state straight from the [ChatViewModel] via coroutines.
 */
object FloatingControl {
    private var windowManager: WindowManager? = null
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var scope: CoroutineScope? = null
    var visible: Boolean = false
        private set

    /** True when the SYSTEM_ALERT_WINDOW grant is present (or not required). */
    fun canDraw(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    /** Intent that opens the per-app "display over other apps" page. */
    fun requestIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + context.packageName),
        )

    /** Add the floating card to the screen if it isn't already showing. */
    fun show(context: Context, vm: ChatViewModel) {
        if (visible) return
        if (!canDraw(context)) return
        val app = context.applicationContext
        val manager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = app.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 18f * d
                setColor(withAlpha(Ink, 245))
                setStroke(dp(1), Line)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val dot = View(app).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Jade)
            }
        }
        val title = TextView(app).apply {
            setTextColor(Paper)
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(7), 0, dp(7), 0)
        }
        val button = PausePlayButton(app)
        button.setOnClickListener { vm.togglePause() }

        val header = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(dot, LinearLayout.LayoutParams(dp(7), dp(7)))
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(button, LinearLayout.LayoutParams(dp(34), dp(34)))
        card.addView(header)

        val wave = WaveView(app)
        card.addView(
            wave,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)),
        )

        // Drag anywhere on the card to move the window.
        var lastX = 0f
        var lastY = 0f
        card.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastX = e.rawX; lastY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    val p = params ?: return@setOnTouchListener true
                    p.x += (e.rawX - lastX).toInt()
                    p.y += (e.rawY - lastY).toInt()
                    lastX = e.rawX; lastY = e.rawY
                    runCatching { windowManager?.updateViewLayout(card, p) }
                    true
                }
                else -> false
            }
        }

        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = (app.resources.displayMetrics.widthPixels * 0.62f).toInt()
        p.y = (app.resources.displayMetrics.heightPixels * 0.18f).toInt()
        runCatching { manager.addView(card, p) }
        windowManager = manager
        root = card
        params = p
        visible = true

        // Drive the card from playback state until it is removed.
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        s.launch {
            combine(vm.playingPatternId, vm.runningAction, vm.paused, vm.patternHead) {
                    pid, run, paused, head ->
                Quad(pid, run, paused, head)
            }.collect { (pid, run, paused, head) ->
                val pattern = pid?.let { id ->
                    vm.patterns.all().firstOrNull { it.id == id }
                }
                val segs = when {
                    pattern != null ->
                        timelineFor(pattern.steps, pattern.intervalMs, pattern.durationMs)
                    run != null -> waveFor(run, compact = true)
                    else -> listOf(WaveSeg(0.04f, 0.04f, 1000))
                }
                wave.setWave(segs)
                wave.tint = if (paused) Dim else Blossom
                wave.setProgress(if (pattern != null && !paused) head else null)
                title.text = when {
                    pattern != null -> pattern.name
                    run != null -> actionTitle(run)
                    else -> "Paused"
                }
                (dot.background as? GradientDrawable)?.setColor(if (paused) Dim else Jade)
                button.paused = paused
            }
        }
    }

    /** Nudge the window by a drag delta (kept for parity with the old API). */
    fun move(dx: Float, dy: Float) {
        val p = params ?: return
        val card = root ?: return
        p.x += dx.toInt()
        p.y += dy.toInt()
        runCatching { windowManager?.updateViewLayout(card, p) }
    }

    /** Remove the floating card. */
    fun hide() {
        scope?.cancel()
        scope = null
        val manager = windowManager ?: return
        val card = root ?: return
        runCatching { manager.removeView(card) }
        windowManager = null
        root = null
        params = null
        visible = false
    }
}

private data class Quad(
    val pid: String?, val run: String?, val paused: Boolean, val head: Float,
)

/** Human-readable title for a raw motor action, for the card's label. */
private fun actionTitle(action: String): String = when {
    action == "off" -> "Idle"
    action.startsWith("speed") -> "Speed " + action.removePrefix("speed")
    action.startsWith("pattern") -> "Pattern " + action.removePrefix("pattern")
    action == "heat_on" -> "Heat on"
    action == "heat_off" -> "Heat off"
    action.length == 2 && action[0] == 'v' -> "Vibration " + action[1]
    action.length == 2 && action[0] == 's' -> "Suction " + action[1]
    else -> action
}

/** Oscilloscope trace of the current segments, with an optional playhead. */
private class WaveView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var segs: List<WaveSeg> = listOf(WaveSeg(0.04f, 0.04f, 1000))
    private var progress: Float? = null
    var tint: Int = Blossom
        set(v) { field = v; paint.color = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        strokeCap = Paint.Cap.ROUND
        color = Blossom
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Blossom
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        color = withAlpha(Blossom, 89)
    }

    fun setWave(s: List<WaveSeg>) { segs = s; invalidate() }
    fun setProgress(p: Float?) { progress = p; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = paint.strokeWidth * 2f + 2f
        val uw = w - pad * 2
        val uh = h - pad * 2
        val total = segs.sumOf { it.ms }.coerceAtLeast(1L)
        var x = pad
        val path = Path()
        path.moveTo(pad, pad + uh * (1f - (segs.firstOrNull()?.from ?: 0.04f)))
        for (s in segs) {
            path.lineTo(x, pad + uh * (1f - s.from))
            x += uw * (s.ms.toFloat() / total)
            path.lineTo(x, pad + uh * (1f - s.to))
        }
        fill.color = tint
        line.color = withAlpha(tint, 89)
        canvas.drawPath(path, paint)
        val p = progress ?: return
        val px = pad + uw * p.coerceIn(0f, 1f)
        canvas.drawLine(px, pad, px, h - pad, line)
        canvas.drawCircle(px, pad + uh * (1f - levelAt(segs, p)), paint.strokeWidth * 2.2f, fill)
    }
}

/** Round pause/resume button; draws two bars or a play triangle. */
private class PausePlayButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    var paused: Boolean = false
        set(v) { field = v; invalidate() }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Panel2
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Paper
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = 10f * d
        canvas.drawRoundRect(0f, 0f, w, h, r, r, bg)
        glyph.color = if (paused) Blossom else Paper
        val cx = w / 2
        val cy = h / 2
        if (paused) {
            val s = 6f * d
            val path = Path()
            path.moveTo(cx - s * 0.6f, cy - s)
            path.lineTo(cx + s, cy)
            path.lineTo(cx - s * 0.6f, cy + s)
            path.close()
            canvas.drawPath(path, glyph)
        } else {
            val bw = 3f * d
            val bh = 12f * d
            val gap = 4f * d
            canvas.drawRoundRect(cx - gap - bw, cy - bh / 2, cx - gap, cy + bh / 2, bw / 2, bw / 2, glyph)
            canvas.drawRoundRect(cx + gap, cy - bh / 2, cx + gap + bw, cy + bh / 2, bw / 2, bw / 2, glyph)
        }
    }
}