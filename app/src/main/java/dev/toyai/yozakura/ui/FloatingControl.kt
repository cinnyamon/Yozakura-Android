package dev.toyai.yozakura.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.toyai.yozakura.data.AppSettings
import dev.toyai.yozakura.data.PatternSchedule
import dev.toyai.yozakura.data.SavedPattern
import dev.toyai.yozakura.data.buildPatternSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.sqrt

private fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/** Plain-View ARGB snapshot of the active theme for the overlay card. */
private data class FloatingPalette(
    val bg: Int,
    val stroke: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val onAccent: Int,
    val chip: Int,
)

private data class FloatingButton(
    val key: String,
    val label: String,
    val action: String? = null,
    val pattern: SavedPattern? = null,
)

private data class FloatingUiConfig(
    val showWave: Boolean = true,
    val pausePos: String = "top_end",
)

private data class FloatingModel(
    val title: String,
    val paused: Boolean,
    val segs: List<WaveSeg>,
    val level: Float? = null,
    val progress: Float? = null,
    val activeKey: String? = null,
)

private data class FloatingWave(
    val title: String,
    val segs: List<WaveSeg>,
    val level: Float? = null,
    val activeKey: String? = null,
)

private class FloatingCallbacks(
    val onPause: () -> Unit,
    val onQuick: (FloatingButton) -> Unit,
)

private class OverlayGestures(
    val onDragBy: (Float, Float, Float, Float) -> Boolean,
    val onDragEnd: (Boolean) -> Unit,
    val onHoldClose: () -> Unit,
    val onZone: (Boolean) -> Unit,
)

internal fun floatingWidthFraction(size: String): Float = when (size) {
    "small" -> 0.25f
    "large" -> 0.40f
    else -> 0.33f
}

private fun floatingWidthPx(screenWidthPx: Int, density: Float, size: String): Int =
    maxOf((screenWidthPx * floatingWidthFraction(size)).toInt(), (112f * density).toInt())
        .coerceAtMost((screenWidthPx - 16f * density).toInt().coerceAtLeast(1))

private fun floatingWidthDp(screenWidthDp: Float, size: String): Float =
    maxOf(screenWidthDp * floatingWidthFraction(size), 112f)
        .coerceAtMost((screenWidthDp - 16f).coerceAtLeast(96f))

private val builtInFloatingButtons = listOf(
    "speed1" to "1", "speed2" to "2", "speed3" to "3",
    "pattern4" to "P4", "pattern5" to "P5", "pattern6" to "P6",
    "pattern7" to "P7", "pattern8" to "P8", "pattern9" to "P9",
)

/**
 * The quick buttons the user turned on, in display order. Catalog devices
 * offer their own controls as candidates; legacy families keep the built-in
 * speed/pattern set. Saved pattern keys work for every device.
 */
private fun floatingButtons(
    keys: Set<String>,
    patterns: List<SavedPattern>,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
): List<FloatingButton> {
    val out = ArrayList<FloatingButton>()
    val candidates = if (profile != null && profile.isCatalog) {
        profile.groups.flatMap { g -> g.actions.map { it.id to it.label } }
    } else {
        builtInFloatingButtons
    }
    candidates.forEach { (action, label) ->
        if (action in keys) out.add(FloatingButton(action, label, action = action))
    }
    patterns.forEach { p ->
        val key = "p:${p.id}"
        if (key in keys) out.add(FloatingButton(key, shortPatternLabel(p), pattern = p))
    }
    return out
}

private fun shortPatternLabel(p: SavedPattern): String {
    val raw = p.name.trim().ifEmpty { "Pattern" }
    return if (raw.length <= 10) raw else raw.take(9).trimEnd() + "…"
}

private fun floatingPalette(scheme: ColorScheme, accentName: String): FloatingPalette {
    val accent = when (accentName) {
        "blossom" -> Yozakura.Blossom
        "jade" -> Yozakura.Jade
        "moon" -> Yozakura.Moon
        "lantern" -> Yozakura.Lantern
        else -> scheme.primary
    }
    val onAccent = when (accentName) {
        "blossom" -> Color(0xFF2A0F1D)
        "jade" -> Color(0xFF0F2A20)
        "moon" -> Color(0xFF1A1322)
        "lantern" -> Color(0xFF2A1A05)
        else -> scheme.onPrimary
    }
    return FloatingPalette(
        bg = withAlpha(scheme.surfaceContainerHigh.toArgb(), 250),
        stroke = scheme.outlineVariant.toArgb(),
        text = scheme.onSurface.toArgb(),
        muted = scheme.onSurfaceVariant.toArgb(),
        accent = accent.toArgb(),
        onAccent = onAccent.toArgb(),
        chip = scheme.surfaceContainerHighest.toArgb(),
    )
}

private fun overlayPalette(context: Context, settings: AppSettings): FloatingPalette {
    val scheme = if (settings.dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        dynamicDarkColorScheme(context) else YozakuraColors
    return floatingPalette(scheme, settings.floatingAccent)
}

private fun buildFloatingWave(
    run: String?,
    activePattern: SavedPattern?,
    schedule: PatternSchedule?,
    paused: Boolean,
    sampleWhenIdle: Boolean,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
): FloatingWave {
    if (activePattern != null) {
        val slots = schedule?.takeIf { it.patternId == activePattern.id }?.slots
            ?: buildPatternSchedule(
                activePattern.steps, activePattern.intervalMs, activePattern.durationMs,
                activePattern.randomOrder, activePattern.maxIntervalMs,
                seed = activePattern.id.hashCode().toLong(),
            )
        return FloatingWave(
            title = activePattern.name,
            segs = timelineFor(slots, activePattern.durationMs, profile = profile),
            activeKey = "p:${activePattern.id}",
        )
    }
    if (run != null) {
        return FloatingWave(
            actionTitle(run, profile),
            actionWave(run, compact = true, profile = profile),
            activeKey = run,
        )
    }
    if (sampleWhenIdle) {
        val slots = buildPatternSchedule(listOf("speed1", "speed3"), 1200L, 6000L, seed = 7L)
        return FloatingWave("Preview", timelineFor(slots, 6000L))
    }
    return FloatingWave(
        title = if (paused) "Paused" else "Idle",
        segs = listOf(WaveSeg(0.04f, 0.04f, 1000)),
    )
}

/** Live preview of the floating card in Setup, rendered with the same view. */
@Composable
internal fun FloatingPreview(
    vm: ChatViewModel,
    accent: String,
    size: String,
    pausePos: String,
    showWave: Boolean,
    buttonKeys: Set<String>,
    modifier: Modifier = Modifier,
) {
    val pid by vm.playingPatternId.collectAsState()
    val run by vm.runningAction.collectAsState()
    val paused by vm.paused.collectAsState()
    val head by vm.patternHead.collectAsState()
    val schedule by vm.patternSchedule.collectAsState()
    val patterns by vm.patternList.collectAsState()
    val deviceId by vm.deviceId.collectAsState()
    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady.collectAsState()
    val profile = remember(deviceId, catalogReady) {
        dev.toyai.yozakura.data.Devices.profile(deviceId)
    }

    val activePattern = remember(pid, patterns) {
        pid?.let { id -> patterns.firstOrNull { it.id == id } }
    }
    val wave = remember(run, activePattern?.id, schedule, patterns, paused, profile) {
        buildFloatingWave(run, activePattern, schedule, paused, sampleWhenIdle = true, profile = profile)
    }
    val sample = activePattern == null && run == null
    val model = FloatingModel(
        title = wave.title,
        paused = paused,
        segs = wave.segs,
        level = wave.level,
        progress = when {
            activePattern != null -> head
            sample -> 0.34f
            else -> null
        },
        activeKey = if (sample) "speed1" else wave.activeKey,
    )
    val buttons = remember(buttonKeys, patterns, profile) { floatingButtons(buttonKeys, patterns, profile) }
    val scheme = MaterialTheme.colorScheme
    val palette = floatingPalette(scheme, accent)
    val config = FloatingUiConfig(showWave, pausePos)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val cardWidth = floatingWidthDp(screenWidthDp, size).dp
    val stageShape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(stageShape)
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, stageShape)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.width(cardWidth).wrapContentHeight(),
            factory = { ctx -> FloatingCardView(ctx) },
            update = { view ->
                view.bind(config, palette, buttons, interactive = false, callbacks = null, model = model)
            },
        )
    }
}

/**
 * A small draggable card drawn over other apps while Yozakura is in the
 * background. It shows the waveform of whatever is playing, a pause/resume
 * button, and any quick controls the user chose in Setup.
 *
 * Drag it to the bottom edge, or hold it for a moment, to close it. The window
 * is owned by WindowManager and built from plain Views; playback state comes
 * straight from [ChatViewModel] via coroutines.
 */
object FloatingControl {
    private var windowManager: WindowManager? = null
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var scope: CoroutineScope? = null
    /** Full-screen, non-touchable window holding the drag-to-dismiss affordance. */
    private var zoneView: View? = null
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
        snapAnimator?.cancel()
        snapAnimator = null
        magnetized = false
        val app = context.applicationContext
        val manager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = app.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dm = app.resources.displayMetrics
        val settings = AppSettings(app)
        val profile = dev.toyai.yozakura.data.Devices.profile(settings.deviceId)

        vm.refreshPatterns()
        val palette = overlayPalette(app, settings)
        val config = FloatingUiConfig(
            showWave = settings.floatingShowWave,
            pausePos = settings.floatingPausePos,
        )
        val buttons = floatingButtons(settings.floatingButtons, vm.patterns.all(), profile)
        val callbacks = FloatingCallbacks(
            onPause = { vm.togglePause() },
            onQuick = { button ->
                val pattern = button.pattern
                if (pattern != null) vm.toggleFloatingPattern(pattern)
                else button.action?.let { vm.toggleQuickAction(it) }
            },
        )
        val idle = FloatingModel(
            title = "Idle",
            paused = false,
            segs = listOf(WaveSeg(0.04f, 0.04f, 1000)),
        )
        val card = FloatingCardView(app).apply {
            bind(config, palette, buttons, interactive = true, callbacks = callbacks, model = idle)
        }

        val widthPx = floatingWidthPx(dm.widthPixels, d, settings.floatingSize)
        val p = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - widthPx - dp(12)).coerceAtLeast(dp(8))
            y = (dm.heightPixels * 0.18f).toInt()
        }

        card.setOverlayGestures(OverlayGestures(
            onDragBy = { dx, dy, rawX, rawY ->
                lastRawX = rawX
                lastRawY = rawY
                val cur = params
                if (cur == null) false else {
                    val vh = root?.height ?: 0
                    if (!magnetized) {
                        val vw = root?.width ?: cur.width.coerceAtLeast(1)
                        cur.x = (cur.x + dx.toInt()).coerceIn(0, (dm.widthPixels - vw).coerceAtLeast(0))
                        cur.y = (cur.y + dy.toInt()).coerceIn(0, (dm.heightPixels - vh).coerceAtLeast(0))
                        runCatching { manager.updateViewLayout(card, cur) }
                    }
                    // While magnetized the snap owns the window and the finger
                    // only decides whether the magnet holds: leave the region
                    // and the card goes back to following the hand.
                    dismissRegionHit(rawX, rawY, dm)
                }
            },
            onDragEnd = { close -> if (close) hide() },
            onHoldClose = { hide() },
            onZone = { near ->
                if (near) {
                    showZone()
                    magnetizeCard()
                } else {
                    hideZone()
                    releaseMagnet()
                }
            },
        ))

        val added = runCatching { manager.addView(card, p) }.isSuccess
        if (!added) return
        windowManager = manager
        root = card
        params = p
        visible = true

        // The dismiss affordance lives in its own full-screen window so the
        // gradient and the X can span the bottom edge without ever stealing a
        // touch from the card: it is NOT_TOUCHABLE, and releasing the card
        // inside the zone is what closes it.
        val zone = DismissZoneView(app, palette)
        val zoneParams = WindowManager.LayoutParams(
            dm.widthPixels,
            dm.heightPixels,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                // Without this the window is placed under the status bar and
                // its bottom edge lands below the screen, pushing the affordance
                // into the gesture pill; NO_LIMITS pins it to the true screen.
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        if (runCatching { manager.addView(zone, zoneParams) }.isSuccess) {
            // The zone window lives as long as the card but must not show its
            // scrim until the drag enters the zone: start it transparent.
            zone.alpha = 0f
            zoneView = zone
            // Pin the window to the true screen. A top-anchored overlay lands
            // under the status bar and a bottom-anchored one stops at the nav
            // bar, either of which leaves the gradient's opaque end short of
            // the physical screen bottom as a hard cut. Measure where it
            // actually landed and shift it to y=0; the scrim then starts at
            // the screen edge and tapers up from there.
            zone.post {
                val loc = IntArray(2)
                zone.getLocationOnScreen(loc)
                if (loc[1] != 0) {
                    zoneParams.y -= loc[1]
                    runCatching { manager.updateViewLayout(zone, zoneParams) }
                }
            }
        }

        // Drive the card from playback state until it is removed. Waveforms
        // are rebuilt only when the pattern/schedule/action changes; head
        // ticks just move the playhead.
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        s.launch {
            var cachedPatternId: String? = null
            var cachedPattern: SavedPattern? = null
            var cachedSchedule: PatternSchedule? = null
            var cachedSegs: List<WaveSeg> = emptyList()
            var cachedRun: String? = null
            var cachedRunWave: FloatingWave? = null

            combine(
                vm.playingPatternId, vm.runningAction, vm.paused, vm.patternHead,
                vm.patternSchedule,
            ) { pid, run, paused, head, schedule ->
                State5(pid, run, paused, head, schedule)
            }.collect { st ->
                val pid = st.pid
                if (pid != null) {
                    if (cachedPatternId != pid) {
                        cachedPatternId = pid
                        cachedPattern = vm.patterns.all().firstOrNull { it.id == pid }
                        cachedSchedule = null
                        cachedSegs = emptyList()
                    }
                    val pattern = cachedPattern
                    if (pattern != null) {
                        if (cachedSegs.isEmpty() || cachedSchedule !== st.schedule) {
                            val slots = st.schedule?.takeIf { it.patternId == pattern.id }?.slots
                                ?: buildPatternSchedule(
                                    pattern.steps, pattern.intervalMs, pattern.durationMs,
                                    pattern.randomOrder, pattern.maxIntervalMs,
                                    seed = pattern.id.hashCode().toLong(),
                                )
                            cachedSegs = timelineFor(slots, pattern.durationMs, profile = profile)
                            cachedSchedule = st.schedule
                        }
                        card.updateModel(FloatingModel(
                            title = pattern.name,
                            paused = st.paused,
                            segs = cachedSegs,
                            progress = st.head,
                            activeKey = "p:${pattern.id}",
                        ))
                        return@collect
                    }
                }
                val run = st.run
                if (run != null) {
                    val wave = if (cachedRun == run) cachedRunWave!! else
                        buildFloatingWave(run, null, null, st.paused, sampleWhenIdle = false, profile = profile).also {
                            cachedRun = run
                            cachedRunWave = it
                        }
                    card.updateModel(FloatingModel(
                        title = wave.title,
                        paused = st.paused,
                        segs = wave.segs,
                        level = wave.level,
                        activeKey = wave.activeKey,
                    ))
                } else {
                    val wave = buildFloatingWave(null, null, null, st.paused, sampleWhenIdle = false)
                    card.updateModel(FloatingModel(
                        title = wave.title,
                        paused = st.paused,
                        segs = wave.segs,
                    ))
                }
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

    /** Alpha driver for the zone window; kept so re-entry can cancel it. */
    private var zoneAlphaAnimator: ValueAnimator? = null

    /** Position driver while the card is magnetized into the X disc. */
    private var snapAnimator: ValueAnimator? = null

    /** True while the card is committed to the disc instead of the finger. */
    private var magnetized = false

    /** Latest finger position, for the magnet release re-grab. */
    private var lastRawX = 0f
    private var lastRawY = 0f

    /** Finger offset inside the card when the magnet took over. */
    private var grabDX = 0f
    private var grabDY = 0f

    /**
     * The dismiss region: the bottom center of the screen only. The side
     * margins are deliberate padding so the card can be parked in a bottom
     * corner and survives the release; only a drag into the center strip,
     * where the disc lives, commits to closing.
     */
    private fun dismissRegionHit(rawX: Float, rawY: Float, dm: android.util.DisplayMetrics): Boolean {
        val bandTop = dm.heightPixels - 160f * dm.density
        return rawY >= bandTop &&
            rawX >= dm.widthPixels * 0.25f &&
            rawX <= dm.widthPixels * 0.75f
    }

    private fun dpOf(context: Context, v: Int) =
        (v * context.resources.displayMetrics.density).toInt()

    /**
     * Pull the card into the X disc with a short overshoot while the disc
     * grows beneath it: the commit to "release closes" should feel like the
     * card docking into a target, not a silent hand-off. The spring-like
     * overshoot is interruptible by pulling the finger back out of the band.
     */
    private fun magnetizeCard() {
        val manager = windowManager ?: return
        val card = root ?: return
        val p = params ?: return
        val dm = card.context.resources.displayMetrics
        magnetized = true
        // Remember where the finger sits inside the card right now, so the
        // release can put the card back under the hand instead of leaving it
        // stranded on the disc with the finger far away. The layout params are
        // the truth here: getLocationOnScreen would report the previous
        // frame's position because updateViewLayout re-lays out async.
        grabDX = lastRawX - p.x
        grabDY = lastRawY - p.y
        val startX = p.x.toFloat()
        val startY = p.y.toFloat()
        val targetX = ((dm.widthPixels - card.width) / 2f)
            .coerceIn(0f, (dm.widthPixels - card.width).toFloat().coerceAtLeast(0f))
        // Disc centre, in screen coordinates: read where the zone window
        // actually landed instead of recomputing it. WMS places overlay
        // windows with insets a recomputation gets wrong, and the card must
        // dock onto the disc as drawn, not as assumed.
        val zone = zoneView
        val discCenterY = if (zone != null) {
            val loc = IntArray(2)
            zone.getLocationOnScreen(loc)
            loc[1] + zone.height - dpOf(card.context, 54) - dpOf(card.context, 25)
        } else {
            dm.heightPixels - dpOf(card.context, 54) - dpOf(card.context, 25)
        }
        val targetY = (discCenterY - card.height / 2f)
            .coerceIn(0f, (dm.heightPixels - card.height).toFloat().coerceAtLeast(0f))
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = OvershootInterpolator(1.3f)
            addUpdateListener {
                val t = it.animatedValue as Float
                p.x = (startX + (targetX - startX) * t).toInt()
                p.y = (startY + (targetY - startY) * t).toInt()
                runCatching { manager.updateViewLayout(card, p) }
            }
            start()
        }
        (zoneView as? DismissZoneView)?.animateScaleTo(DISC_SNAP_SCALE)
    }

    /**
     * Hand position control back to the finger; the disc settles back. The
     * card jumps to the finger at the same offset it had before the magnet
     * took over, so dragging out of the region never looks like pulling
     * something from far away.
     */
    private fun releaseMagnet() {
        magnetized = false
        snapAnimator?.cancel()
        snapAnimator = null
        (zoneView as? DismissZoneView)?.animateScaleTo(1f)
        val manager = windowManager ?: return
        val card = root ?: return
        val p = params ?: return
        val dm = card.context.resources.displayMetrics
        p.x = (lastRawX - grabDX).toInt()
            .coerceIn(0, (dm.widthPixels - card.width).coerceAtLeast(0))
        p.y = (lastRawY - grabDY).toInt()
            .coerceIn(0, (dm.heightPixels - card.height).coerceAtLeast(0))
        runCatching { manager.updateViewLayout(card, p) }
    }

    /** Fade the dismiss affordance in: bottom gradient plus the round X. */
    private fun showZone() {
        val z = zoneView ?: return
        zoneAlphaAnimator?.cancel()
        z.visibility = View.VISIBLE
        z.alpha = 0f
        (z as? DismissZoneView)?.xScale = 0.55f
        // ValueAnimator, not View.animate(): on a bare overlay window the
        // view's own property animator can silently never tick, which would
        // leave the zone stuck at alpha 0 - present in dumpsys, invisible.
        zoneAlphaAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener { z.alpha = it.animatedValue as Float }
            start()
        }
        // The disc's grow-in is owned by magnetizeCard: one continuous
        // spring to the snap scale instead of two competing pops.
    }

    /** Fade the dismiss affordance back out when the card leaves the zone. */
    private fun hideZone() {
        val z = zoneView ?: return
        zoneAlphaAnimator?.cancel()
        val from = z.alpha
        zoneAlphaAnimator = ValueAnimator.ofFloat(from, 0f).apply {
            duration = 160
            interpolator = DecelerateInterpolator()
            addUpdateListener { z.alpha = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    z.visibility = View.GONE
                }
            })
            start()
        }
    }

    /**
     * Close the floating card by absorbing it into the X: the card shrinks
     * and fades into the disc while the disc and its scrim fade with it, so
     * the exit retraces the snap that brought them together.
     */
    fun hide() {
        scope?.cancel()
        scope = null
        zoneAlphaAnimator?.cancel()
        zoneAlphaAnimator = null
        snapAnimator?.cancel()
        snapAnimator = null
        magnetized = false
        val manager = windowManager
        val card = root
        val zone = zoneView
        zoneView = null
        if (manager != null && card != null) {
            (card as? FloatingCardView)?.setOverlayGestures(null)
            card.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f)
                .setDuration(200)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction { runCatching { manager.removeView(card) } }
                .start()
        }
        zone?.let { z ->
            z.animate().alpha(0f).setDuration(200)
                .withEndAction { runCatching { manager?.removeView(z) } }
                .start()
        }
        windowManager = null
        root = null
        params = null
        visible = false
    }
}

private data class State5(
    val pid: String?,
    val run: String?,
    val paused: Boolean,
    val head: Float,
    val schedule: PatternSchedule?,
)

/** Human-readable title for a raw motor action, for the card's label. */
private fun actionTitle(
    action: String,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
): String = profile?.actionById(action)?.label ?: when {
    action == "off" -> "Idle"
    action.startsWith("speed") -> "Speed " + action.removePrefix("speed")
    action.startsWith("pattern") -> "Pattern " + action.removePrefix("pattern")
    action == "heat_on" -> "Heat on"
    action == "heat_off" -> "Heat off"
    action.length == 2 && action[0] == 'v' -> "Vibration " + action[1]
    action.length == 2 && action[0] == 's' -> "Suction " + action[1]
    else -> action
}

private fun circleDrawable(color: Int) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
}

private fun chipDrawable(palette: FloatingPalette, active: Boolean, density: Float) =
    GradientDrawable().apply {
        cornerRadius = 7f * density
        if (active) {
            setColor(palette.accent)
        } else {
            setColor(palette.chip)
            setStroke((1f * density).toInt().coerceAtLeast(1), palette.stroke)
        }
    }

/**
 * The floating card itself, reused verbatim by the Setup preview so the
 * preview never drifts from the real overlay.
 */
private class FloatingCardView(context: Context) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var palette: FloatingPalette? = null
    private var title: TextView? = null
    private var dot: View? = null
    private var wave: WaveView? = null
    private var pauseViews: MutableList<PausePlayButton> = mutableListOf()
    private var quickViews: MutableList<Pair<TextView, FloatingButton>> = mutableListOf()
    private var callbacks: FloatingCallbacks? = null
    private var model: FloatingModel? = null
    private var hintText: String? = null
    private var buildKey: String? = null

    private var gestures: OverlayGestures? = null
    private var dragging = false
    private var inCloseZone = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f

    private val holdHintRunnable = Runnable {
        if (gestures != null && !dragging) {
            hintText = "Hold to close…"
            applyModel()
        }
    }
    private val holdCloseRunnable = Runnable {
        if (gestures != null && !dragging) {
            hintText = null
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            gestures?.onHoldClose?.invoke()
        }
    }

    fun bind(
        config: FloatingUiConfig,
        palette: FloatingPalette,
        buttons: List<FloatingButton>,
        interactive: Boolean,
        callbacks: FloatingCallbacks?,
        model: FloatingModel,
    ) {
        this.callbacks = callbacks
        val key = buildString {
            append(config.showWave).append('|').append(config.pausePos).append('|')
            append(palette.hashCode()).append('|').append(interactive).append('|')
            buttons.forEach { append(it.key).append(':').append(it.label).append(',') }
        }
        this.model = model
        if (key != buildKey) {
            buildKey = key
            rebuild(config, palette, buttons, interactive)
        } else {
            applyModel()
        }
    }

    fun updateModel(model: FloatingModel) {
        this.model = model
        applyModel()
    }

    fun setOverlayGestures(g: OverlayGestures?) {
        gestures = g
        if (g == null) {
            cancelHoldTimers()
            dragging = false
            inCloseZone = false
            alpha = 1f
        }
    }

    private fun cancelHoldTimers() {
        handler.removeCallbacks(holdHintRunnable)
        handler.removeCallbacks(holdCloseRunnable)
    }

    private fun rebuild(
        config: FloatingUiConfig,
        palette: FloatingPalette,
        buttons: List<FloatingButton>,
        interactive: Boolean,
    ) {
        removeAllViews()
        this.palette = palette
        pauseViews = mutableListOf()
        quickViews = mutableListOf()
        title = null
        dot = null
        wave = null
        hintText = null
        alpha = 1f

        orientation = VERTICAL
        setPadding((10f * d).toInt(), (8f * d).toInt(), (10f * d).toInt(), (8f * d).toInt())
        background = GradientDrawable().apply {
            cornerRadius = 16f * d
            setColor(palette.bg)
            setStroke((1f * d).toInt().coerceAtLeast(1), palette.stroke)
        }

        fun newPause(): PausePlayButton {
            val p = PausePlayButton(context, palette)
            if (interactive) p.setOnClickListener { callbacks?.onPause?.invoke() }
            return p
        }

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dotView = View(context).apply { background = circleDrawable(palette.muted) }
        dot = dotView
        header.addView(dotView, LinearLayout.LayoutParams((6f * d).toInt(), (6f * d).toInt()))

        val titleView = TextView(context).apply {
            setTextColor(palette.text)
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding((5f * d).toInt(), 0, (5f * d).toInt(), 0)
        }
        title = titleView
        header.addView(titleView, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        if (config.pausePos == "top_start") {
            val pause = newPause()
            val lp = LinearLayout.LayoutParams((28f * d).toInt(), (28f * d).toInt()).apply {
                marginEnd = (5f * d).toInt()
            }
            header.addView(pause, 0, lp)
            pauseViews.add(pause)
        } else if (config.pausePos == "top_end") {
            val pause = newPause()
            val lp = LinearLayout.LayoutParams((28f * d).toInt(), (28f * d).toInt()).apply {
                marginStart = (5f * d).toInt()
            }
            header.addView(pause, lp)
            pauseViews.add(pause)
        }
        addView(header, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        if (config.showWave) {
            val w = WaveView(context)
            wave = w
            addView(w, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, (34f * d).toInt()).apply {
                topMargin = (6f * d).toInt()
            })
        }

        if (buttons.isNotEmpty()) {
            val flow = FlowLayout(context, (4f * d).toInt())
            buttons.forEach { button ->
                val chip = TextView(context).apply {
                    text = button.label
                    setTextColor(palette.text)
                    textSize = 10f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                    setPadding((7f * d).toInt(), (4f * d).toInt(), (7f * d).toInt(), (4f * d).toInt())
                    background = chipDrawable(palette, false, d)
                    if (interactive) setOnClickListener { callbacks?.onQuick?.invoke(button) }
                }
                flow.addView(chip, ViewGroup.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                quickViews.add(chip to button)
            }
            addView(flow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6f * d).toInt()
            })
        }

        if (config.pausePos.startsWith("bottom")) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = if (config.pausePos == "bottom_end") Gravity.END else Gravity.START
            }
            row.addView(newPause(), LinearLayout.LayoutParams((28f * d).toInt(), (28f * d).toInt()))
            pauseViews.add(row.getChildAt(0) as PausePlayButton)
            addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6f * d).toInt()
            })
        }

        applyModel()
    }

    private fun applyModel() {
        val m = model ?: return
        val pal = palette ?: return
        title?.text = hintText ?: m.title
        title?.setTextColor(if (hintText != null) pal.accent else pal.text)
        val active = !m.paused && m.activeKey != null
        (dot?.background as? GradientDrawable)?.setColor(if (active) pal.accent else pal.muted)
        val tint = if (!active) pal.muted else pal.accent
        wave?.setData(m.segs, m.level, m.progress, tint)
        pauseViews.forEach { it.paused = m.paused }
        quickViews.forEach { (view, button) ->
            val on = button.key == m.activeKey
            view.background = chipDrawable(pal, on, d)
            view.setTextColor(if (on) pal.onAccent else pal.text)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val g = gestures ?: return super.dispatchTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                lastRawX = ev.rawX
                lastRawY = ev.rawY
                dragging = false
                inCloseZone = false
                cancelHoldTimers()
                handler.postDelayed(holdHintRunnable, HOLD_HINT_MS)
                handler.postDelayed(holdCloseRunnable, HOLD_CLOSE_MS)
                super.dispatchTouchEvent(ev)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (dx * dx + dy * dy > touchSlop * touchSlop) {
                        dragging = true
                        cancelHoldTimers()
                        if (hintText != null) {
                            hintText = null
                            applyModel()
                        }
                        alpha = 1f
                        val cancel = MotionEvent.obtain(ev)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                        lastRawX = downRawX
                        lastRawY = downRawY
                    }
                }
                if (dragging) {
                    val dx = ev.rawX - lastRawX
                    val dy = ev.rawY - lastRawY
                    lastRawX = ev.rawX
                    lastRawY = ev.rawY
                    val near = g.onDragBy(dx, dy, ev.rawX, ev.rawY)
                    if (near != inCloseZone) {
                        inCloseZone = near
                        alpha = if (near) 0.72f else 1f
                        // The gradient and the round X carry the signal now;
                        // a light tick confirms the card crossed the zone.
                        if (near) {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        g.onZone(near)
                        if (hintText != null) {
                            hintText = null
                            applyModel()
                        }
                    }
                    return true
                }
                return super.dispatchTouchEvent(ev)
            }
            MotionEvent.ACTION_UP -> {
                cancelHoldTimers()
                if (dragging) {
                    val close = inCloseZone
                    dragging = false
                    inCloseZone = false
                    alpha = 1f
                    hintText = null
                    applyModel()
                    g.onDragEnd(close)
                    return true
                }
                if (hintText != null) {
                    hintText = null
                    applyModel()
                }
                return super.dispatchTouchEvent(ev)
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelHoldTimers()
                if (dragging) {
                    dragging = false
                    inCloseZone = false
                    alpha = 1f
                    hintText = null
                    applyModel()
                    g.onDragEnd(false)
                }
                return super.dispatchTouchEvent(ev)
            }
            else -> return super.dispatchTouchEvent(ev)
        }
    }

    override fun onDetachedFromWindow() {
        cancelHoldTimers()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val HOLD_HINT_MS = 500L
        private const val HOLD_CLOSE_MS = 1800L
    }
}

/** How much the X disc swells while the card docks into it. */
private const val DISC_SNAP_SCALE = 1.35f

/**
 * The drag-to-dismiss affordance for the floating card: a gradient rising
 * from the bottom of the screen with a round X button hovering above it,
 * the way other Android floating windows signal "release here to close".
 * Purely visual - the window is not touchable - so [xScale] can be animated
 * in with an overshoot while the card keeps every touch it needs.
 */
private class DismissZoneView(
    context: Context,
    private val palette: FloatingPalette,
) : View(context) {
    private val d = resources.displayMetrics.density
    // No anti-alias: the gradient is axis-aligned stacked slices, and AA
    // seams would show between them.
    private val gradientPaint = Paint()
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
        color = palette.stroke
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.4f * d
        color = palette.text
    }

    /** Scale of the X disc, animated in with an overshoot when the zone opens. */
    var xScale: Float = 1f
        set(value) {
            field = value
            invalidate()
        }

    private var scaleAnimator: ValueAnimator? = null

    /**
     * Spring the disc towards [target]: it grows while the card docks into it
     * and settles back when the finger pulls away. A ValueAnimator (not
     * View.animate) so it ticks even on a bare overlay window, and it honours
     * the system animation scale, so reduced motion collapses it to instant.
     */
    fun animateScaleTo(target: Float) {
        scaleAnimator?.cancel()
        scaleAnimator = ValueAnimator.ofFloat(xScale, target).apply {
            duration = 260
            interpolator = OvershootInterpolator(1.4f)
            addUpdateListener { xScale = it.animatedValue as Float }
            start()
        }
    }

    private val zoneHeight get() = 190f * d

    private companion object {
        /** Slices the bottom gradient is stacked from, top to dark. 96 keeps
         * the per-slice alpha step under ~3, which is invisible even over the
         * white search bar; 28 banded visibly. */
        const val GRADIENT_SLICES = 96

        /** Opaque end of the gradient: ~78% black, like a scrim. */
        const val MAX_GRADIENT_A = 200
    }
    private val discRadius get() = 25f * d
    // Well clear of the gesture pill and the nav bar: the disc must never
    // sit half-under the system UI at the bottom edge.
    private val bottomPad get() = 54f * d

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        // Stacked solid-alpha slices rather than a LinearGradient shader: the
        // shader rectangle silently composited to nothing on some stacks, and
        // the affordance must never vanish when the card needs it most.
        val top = h - zoneHeight
        val sliceH = zoneHeight / GRADIENT_SLICES
        var i = 0
        // Integer, contiguous slice boundaries: fractional edges with the
        // rasterizer's anti-aliasing off would leave a seam line per slice.
        var y0 = Math.round(top)
        while (i < GRADIENT_SLICES) {
            val t = (i + 1f) / GRADIENT_SLICES
            val a = (MAX_GRADIENT_A * Math.pow(t.toDouble(), 1.7)).toInt()
            val y1 = Math.round(top + (i + 1) * sliceH)
            gradientPaint.color = a shl 24
            canvas.drawRect(0f, y0.toFloat(), w, y1.toFloat(), gradientPaint)
            y0 = y1
            i++
        }

        canvas.save()
        canvas.translate(w / 2f, h - bottomPad - discRadius)
        canvas.scale(xScale, xScale)
        discPaint.color = withAlpha(palette.chip, 242)
        canvas.drawCircle(0f, 0f, discRadius, discPaint)
        canvas.drawCircle(0f, 0f, discRadius, ringPaint)
        val s = 7f * d
        canvas.drawLine(-s, -s, s, s, glyphPaint)
        canvas.drawLine(-s, s, s, -s, glyphPaint)
        canvas.restore()
    }
}

/** Wraps its children onto new rows, used for the quick-control chips. */
private class FlowLayout(context: Context, private val gap: Int) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val maxW = if (widthMode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2 else widthSize
        var x = 0
        var y = 0
        var rowH = 0
        var maxRowW = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(
                MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            )
            val cw = child.measuredWidth
            val ch = child.measuredHeight
            if (x > 0 && x + cw > maxW) {
                x = 0
                y += rowH + gap
                rowH = 0
            }
            x += cw + gap
            rowH = maxOf(rowH, ch)
            maxRowW = maxOf(maxRowW, x - gap)
        }
        val totalH = if (childCount == 0) 0 else y + rowH
        setMeasuredDimension(
            if (widthMode == MeasureSpec.EXACTLY) widthSize else maxRowW,
            resolveSize(totalH, heightMeasureSpec),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l
        var x = 0
        var y = 0
        var rowH = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val cw = child.measuredWidth
            val ch = child.measuredHeight
            if (x > 0 && x + cw > maxW) {
                x = 0
                y += rowH + gap
                rowH = 0
            }
            child.layout(x, y, x + cw, y + ch)
            x += cw + gap
            rowH = maxOf(rowH, ch)
        }
    }
}

/** Oscilloscope trace of the current segments, with an optional playhead. */
private class WaveView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var segs: List<WaveSeg> = listOf(WaveSeg(0.04f, 0.04f, 1000))
    private var level: Float? = null
    private var progress: Float? = null
    private var tint: Int = 0

    private var cachedPath: Path? = null
    private var cachedSegs: List<WaveSeg>? = null
    private var cachedW = -1
    private var cachedH = -1

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun setData(newSegs: List<WaveSeg>, newLevel: Float?, newProgress: Float?, newTint: Int) {
        val changed = newSegs !== segs || newLevel != level ||
            newProgress != progress || newTint != tint
        if (!changed) return
        if (newSegs !== segs || newLevel != level) {
            cachedPath = null
            cachedSegs = null
        }
        segs = newSegs
        level = newLevel
        progress = newProgress
        tint = newTint
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cachedPath = null
        cachedSegs = null
        super.onSizeChanged(w, h, oldw, oldh)
    }

    override fun onDraw(canvas: Canvas) {
        val color = tint
        val lvl = level
        if (lvl != null) {
            drawLevel(canvas, lvl.coerceIn(0f, 1f), color)
            return
        }
        if (segs.isEmpty()) return

        val stroke = 1.8f * d
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = stroke * 2f + 2f
        val uw = w - pad * 2
        val uh = h - pad * 2

        if (cachedPath == null || cachedSegs !== segs || cachedW != width || cachedH != height) {
            cachedPath = buildTrace(stroke, pad, uw, uh)
            cachedSegs = segs
            cachedW = width
            cachedH = height
        }
        strokePaint.color = color
        strokePaint.strokeWidth = stroke
        cachedPath?.let { canvas.drawPath(it, strokePaint) }

        val p = progress ?: return
        val px = pad + uw * p.coerceIn(0f, 1f)
        strokePaint.color = withAlpha(color, 89)
        canvas.drawLine(px, pad, px, h - pad, strokePaint)
        fillPaint.color = color
        val ly = pad + uh * (1f - levelAt(segs, p))
        canvas.drawCircle(px, ly, stroke * 2.2f, fillPaint)
    }

    private fun drawLevel(canvas: Canvas, lvl: Float, color: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 3f * d
        val base = h - pad
        val y = pad + (base - pad) * (1f - lvl)
        strokePaint.color = withAlpha(color, 56)
        strokePaint.strokeWidth = 1f * d
        canvas.drawLine(pad, base, w - pad, base, strokePaint)
        fillPaint.color = withAlpha(color, 26)
        canvas.drawRect(pad, y, w - pad, base, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 2f * d
        canvas.drawLine(pad, y, w - pad, y, strokePaint)
    }

    /** Same rounded trace geometry as the Compose [WaveformView] / Room cards. */
    private fun buildTrace(stroke: Float, pad: Float, uw: Float, uh: Float): Path {
        val total = segs.sumOf { it.ms }.coerceAtLeast(1L)
        val pts = ArrayList<PointF>(segs.size + 1)
        var x = pad
        var y = pad + uh * (1f - (segs.firstOrNull()?.from ?: 0.04f))
        pts.add(PointF(x, y))
        for (s in segs) {
            pts.add(PointF(x, pad + uh * (1f - s.from)))
            x += uw * (s.ms.toFloat() / total)
            y = pad + uh * (1f - s.to)
            pts.add(PointF(x, y))
        }
        val r0 = (stroke * 2.4f).coerceAtMost(uh * 0.3f)
        val path = Path()
        path.moveTo(pts.first().x, pts.first().y)
        for (i in 1 until pts.size - 1) {
            val p = pts[i]
            val a = pts[i - 1]
            val b = pts[i + 1]
            val dinX = p.x - a.x
            val dinY = p.y - a.y
            val doutX = b.x - p.x
            val doutY = b.y - p.y
            val dinL = sqrt(dinX * dinX + dinY * dinY)
            val doutL = sqrt(doutX * doutX + doutY * doutY)
            val rr = minOf(r0, dinL * 0.5f, doutL * 0.5f)
            if (dinL < 0.01f || doutL < 0.01f || rr <= 0.5f) {
                path.lineTo(p.x, p.y)
            } else {
                val enterX = p.x - dinX / dinL * rr
                val enterY = p.y - dinY / dinL * rr
                val exitX = p.x + doutX / doutL * rr
                val exitY = p.y + doutY / doutL * rr
                path.lineTo(enterX, enterY)
                path.quadTo(p.x, p.y, exitX, exitY)
            }
        }
        path.lineTo(pts.last().x, pts.last().y)
        return path
    }
}

/** Round pause/resume button; draws two bars or a play triangle. */
private class PausePlayButton(
    context: Context,
    private val palette: FloatingPalette,
) : View(context) {
    private val d = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = palette.chip
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = palette.text
    }

    var paused: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                contentDescription = if (value) "Resume" else "Pause"
                invalidate()
            }
        }

    init {
        contentDescription = "Pause"
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = 9f * d
        bgPaint.color = palette.chip
        canvas.drawRoundRect(0f, 0f, w, h, r, r, bgPaint)
        glyph.color = if (paused) palette.accent else palette.text
        val cx = w / 2f
        val cy = h / 2f
        if (paused) {
            val s = 5.5f * d
            val path = Path()
            path.moveTo(cx - s * 0.6f, cy - s)
            path.lineTo(cx + s, cy)
            path.lineTo(cx - s * 0.6f, cy + s)
            path.close()
            canvas.drawPath(path, glyph)
        } else {
            val bw = 2.8f * d
            val bh = 11f * d
            val gap = 3.5f * d
            canvas.drawRoundRect(cx - gap - bw, cy - bh / 2, cx - gap, cy + bh / 2, bw / 2, bw / 2, glyph)
            canvas.drawRoundRect(cx + gap, cy - bh / 2, cx + gap + bw, cy + bh / 2, bw / 2, bw / 2, glyph)
        }
    }
}
