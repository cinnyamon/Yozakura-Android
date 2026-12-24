package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.toyai.yozakura.data.ActionKind
import dev.toyai.yozakura.data.DeviceProfile
import dev.toyai.yozakura.data.PatternSlot
import dev.toyai.yozakura.data.buildPatternSchedule

/**
 * Oscilloscope-style shapes for every motor action, so each speed or pattern
 * button can show what it actually does. A segment moves the level from
 * `from` to `to` over `ms`; equal ends are a square step, different ends are
 * a ramp. Durations are visual proportions only.
 */
data class WaveSeg(val from: Float, val to: Float, val ms: Long)

private fun sq(level: Float, ms: Long) = WaveSeg(level, level, ms)
private fun ramp(from: Float, to: Float, ms: Long) = WaveSeg(from, to, ms)
private fun pulse(level: Float, onMs: Long, offMs: Long) = listOf(sq(level, onMs), sq(0.04f, offMs))

/**
 * LoveSpouse shapes: vibration modes as rising steps, suction as a
 * pulse train that quickens with level, heat as a slow warm ramp. Returns null
 * for actions belonging to another device family.
 */
private fun lovespouseWave(action: String, compact: Boolean): List<WaveSeg>? {
    if (action == "heat_on") return listOf(ramp(0.1f, 0.9f, 4000))
    if (action == "heat_off") return listOf(sq(0.04f, 1000))
    if (action.length != 2) return null
    return when (action[0]) {
        'v' -> legacyModeWave(action[1].digitToIntOrNull() ?: 1, compact)
        's' -> {
            val lvl = (action[1].digitToIntOrNull() ?: 1).coerceIn(1, 5)
            val n = if (compact) 2 else lvl + 1
            val level = (0.3f + lvl * 0.14f).coerceAtMost(1f)
            List(n) { pulse(level, (180 + lvl * 110).toLong(), (620 - lvl * 90).toLong()) }.flatten()
        }
        else -> null
    }
}

/**
 * Catalog shapes, driven by the action's kind and position: modes borrow the
 * original toy's designs (see [legacyModeWave]), suction keeps its quickening
 * pulse train and heat its warm ramp. Returns null for legacy actions or
 * actions of another device.
 */
private fun catalogWave(action: String, compact: Boolean, profile: DeviceProfile?): List<WaveSeg>? {
    if (profile == null || !profile.isCatalog) return null
    if (action == "off") return listOf(sq(0.04f, 1000))
    val ta = profile.actionById(action) ?: return null
    val cmd = ta.command ?: return listOf(sq(0.5f, 1000))
    return when (ta.kind) {
        ActionKind.HEAT ->
            if (cmd and 1 == 1) listOf(ramp(0.1f, 0.9f, 4000)) else listOf(sq(0.04f, 1000))
        ActionKind.VIBRATION, ActionKind.GENERIC ->
            legacyModeWave(ta.level + 1, compact)
        ActionKind.SUCTION -> {
            val lvl = (cmd and 0x0F).coerceIn(1, 9)
            val n = if (compact) 2 else lvl + 1
            val level = (0.3f + lvl * 0.08f).coerceAtMost(1f)
            List(n) { pulse(level, (180 + lvl * 60).toLong(), (620 - lvl * 40).toLong()) }.flatten()
        }
    }
}

/**
 * The original toy's design for a mode by its position in its group: 1-3 are
 * the three speed waves, 4-9 are the six pattern waves, and beyond nine it
 * cycles through the patterns. Every catalog and LoveSpouse vibration mode
 * borrows this vocabulary, so a "Mode 2" anywhere looks like Speed 2.
 */
fun legacyModeWave(pos: Int, compact: Boolean): List<WaveSeg> = when {
    pos <= 1 -> speedWave("speed1")
    pos == 2 -> speedWave("speed2")
    pos == 3 -> speedWave("speed3")
    else -> patternWave(4 + (pos - 4) % 6, compact)
}

/**
 * Smooth analog wave for a constant speed: taller and denser as the speed
 * rises. This is the visual every speed card uses, so the Room, the call
 * controls, chat bubbles, playback traces and the floating window all agree.
 */
fun speedWave(action: String, samples: Int = 64): List<WaveSeg> {
    val amp = when (action) {
        "speed3" -> 0.45f
        "speed2" -> 0.32f
        else -> 0.2f
    }
    val cycles = when (action) {
        "speed3" -> 4f
        "speed2" -> 3f
        else -> 2f
    }
    val n = samples.coerceAtLeast(8)
    return (0 until n).map { i ->
        val a = 0.5f + amp * kotlin.math.sin(2.0 * Math.PI * cycles * i / n).toFloat()
        val b = 0.5f + amp * kotlin.math.sin(2.0 * Math.PI * cycles * (i + 1) / n).toFloat()
        WaveSeg(a, b, 10)
    }
}

/**
 * The one canonical visual for an action: speeds use the smooth [speedWave],
 * catalog actions follow their command byte, everything else uses the
 * built-in pattern shape. `compact` drops detail so the shape still reads at
 * icon size (a few cycles instead of dozens).
 */
fun actionWave(action: String, compact: Boolean = true, profile: DeviceProfile? = null): List<WaveSeg> =
    if (action.startsWith("speed")) speedWave(action)
    else waveFor(action, compact, profile)

/**
 * The shape of one action. `compact` drops detail so the shape still reads at
 * icon size (a few cycles instead of dozens). Speeds go through [actionWave]
 * so they keep their sine shape everywhere.
 */
fun waveFor(action: String, compact: Boolean = false, profile: DeviceProfile? = null): List<WaveSeg> =
    catalogWave(action, compact, profile) ?: lovespouseWave(action, compact) ?: when {
    action == "speed1" -> speedWave("speed1")
    action == "speed2" -> speedWave("speed2")
    action == "speed3" -> speedWave("speed3")
    action == "off" -> listOf(sq(0.04f, 1000))
    action.startsWith("pattern") ->
        patternWave(action.removePrefix("pattern").toIntOrNull() ?: 4, compact)
    else -> listOf(sq(0.5f, 1000))
}

/** The six built-in pattern shapes, numbered 4..9 like the original toy's buttons. */
private fun patternWave(n: Int, compact: Boolean): List<WaveSeg> = when (n) {
    // 5 extremely quick bursts, then medium pulses at ~1s intervals.
    4 -> {
        val fast = if (compact) 3 else 5
        val mid = if (compact) 2 else 3
        listOf(sq(0.95f, if (compact) 300 else 1000)) +
            List(fast) { pulse(0.9f, 110, 130) }.flatten() +
            List(mid) { pulse(0.5f, 450, 550) }.flatten()
    }

    // Two quick steps, one bigger increment, climbing to max, 1s cut, 1s max.
    5 -> {
        val stages = if (compact) listOf(0.25f, 0.6f, 1f)
                     else listOf(0.2f, 0.4f, 0.6f, 0.8f, 1f)
        stages.flatMap { lvl -> List(2) { pulse(lvl, 150, 170) }.flatten() } +
            listOf(sq(0.04f, 1000), sq(1f, 1000))
    }

    // 10 slow low pulses, 10 medium, 5 long ones.
    6 -> {
        val n = if (compact) 3 else 10
        List(n) { pulse(0.25f, 300, 300) }.flatten() +
            List(n) { pulse(0.6f, 250, 260) }.flatten() +
            List(if (compact) 2 else 5) { pulse(0.85f, 1000, 500) }.flatten()
    }

    // 10 quick on/off beats, then one long 4s hold, repeating. The beats are
    // the pattern's identity, so keep all ten even in compact form; only the
    // long hold shrinks so the icon stays legible.
    7 -> {
        List(10) { pulse(0.7f, 160, 140) }.flatten() +
            listOf(sq(0.7f, if (compact) 1600 else 4000))
    }

    // Smooth 0 to 100 climb, cut to 0, climb again.
    8 -> {
        val runs = if (compact) 2 else 3
        List(runs) { listOf(ramp(0.04f, 1f, 6000), sq(0.04f, 900)) }.flatten()
    }

    // High 1s, low 1s, square wave.
    9 -> {
        val n = if (compact) 3 else 4
        List(n) { listOf(sq(0.85f, 1000), sq(0.08f, 1000)) }.flatten()
    }

    else -> listOf(sq(0.5f, 1000))
}

/**
 * The average level (0..1) of one action's compact shape, used when a pattern
 * is too dense to draw per step and each cycle collapses to a single bar.
 */
fun avgLevel(action: String, profile: DeviceProfile? = null): Float {
    val segs = waveFor(action, compact = true, profile = profile)
    if (segs.isEmpty()) return 0.5f
    return (segs.sumOf { (it.from + it.to) / 2.0 } / segs.size).toFloat().coerceIn(0.05f, 1f)
}

/**
 * The whole timeline of a pattern built from its definition. Random order and
 * random intervals use the schedule's seed so the preview stays stable; the
 * real playback exposes the exact schedule it is running.
 */
fun timelineFor(
    steps: List<String>,
    intervalMs: Long,
    durationMs: Long,
    randomOrder: Boolean = false,
    maxIntervalMs: Long = 0L,
    seed: Long = 0L,
    profile: DeviceProfile? = null,
): List<WaveSeg> {
    val duration = durationMs.coerceAtLeast(1L)
    val schedule = buildPatternSchedule(
        steps, intervalMs, duration, randomOrder, maxIntervalMs, seed,
    )
    return timelineFor(schedule, duration, profile)
}

/**
 * Draw a concrete schedule. Every slot is stretched across its real time span
 * using the same visual as the Room cards; very long patterns collapse to one
 * bar per slot (or time bin) while still spanning the exact duration, so the
 * playhead lines up with what the toy is actually doing.
 */
fun timelineFor(
    schedule: List<PatternSlot>,
    durationMs: Long,
    profile: DeviceProfile? = null,
): List<WaveSeg> {
    val duration = durationMs.coerceAtLeast(1L)
    val slots = schedule.filter { it.endMs > it.startMs }
    if (slots.isEmpty()) return listOf(sq(0.04f, duration))

    fun shapeFor(slot: PatternSlot): List<WaveSeg> {
        val len = (slot.endMs - slot.startMs).coerceAtLeast(1L)
        val raw = if (slot.action.startsWith("speed")) speedWave(slot.action, samples = 32)
                  else actionWave(slot.action, compact = true, profile = profile)
        return rescale(raw, len)
    }

    val shapes = ArrayList<List<WaveSeg>>(slots.size)
    var segCount = 0L
    var fits = true
    for (slot in slots) {
        val shape = shapeFor(slot)
        shapes.add(shape)
        segCount += shape.size
        if (segCount > TIMELINE_SEG_BUDGET) { fits = false; break }
    }
    if (fits) {
        val out = ArrayList<WaveSeg>(segCount.toInt())
        shapes.forEach { out.addAll(it) }
        return out
    }

    // Long pattern: one bar per slot if the slot count still fits the budget,
    // otherwise one bar per uniform time bin across the full duration.
    if (slots.size <= TIMELINE_SEG_BUDGET) {
        return slots.map { slot ->
            val level = stepLevel(slot.action, profile)
            WaveSeg(level, level, (slot.endMs - slot.startMs).coerceAtLeast(1L))
        }
    }
    val bins = 180
    val out = ArrayList<WaveSeg>(bins)
    var cursor = 0
    for (b in 0 until bins) {
        val t0 = duration * b / bins
        val t1 = duration * (b + 1) / bins
        val mid = t0 + (t1 - t0) / 2
        while (cursor < slots.lastIndex && slots[cursor].endMs <= mid) cursor++
        val level = stepLevel(slots[cursor].action, profile)
        out.add(WaveSeg(level, level, (t1 - t0).coerceAtLeast(1L)))
    }
    return out
}

private const val TIMELINE_SEG_BUDGET = 720L

/** Rescale a shape so its segment durations sum to exactly [targetMs]. */
private fun rescale(segs: List<WaveSeg>, targetMs: Long): List<WaveSeg> {
    if (segs.isEmpty()) return emptyList()
    val target = targetMs.coerceAtLeast(1L)
    val total = segs.sumOf { it.ms }.coerceAtLeast(1L)
    val out = ArrayList<WaveSeg>(segs.size)
    var used = 0L
    segs.forEachIndexed { i, s ->
        val ms = if (i == segs.lastIndex) (target - used).coerceAtLeast(1L)
                 else (s.ms * target / total).coerceAtLeast(1L)
        out.add(s.copy(ms = ms))
        if (i != segs.lastIndex) used += ms
    }
    return out
}

/** A single height that tells a step apart in a long-pattern overview. */
private fun stepLevel(action: String, profile: DeviceProfile? = null): Float = when (action) {
    "speed3" -> 0.95f
    "speed2" -> 0.82f
    "speed1" -> 0.7f
    else -> avgLevel(action, profile).coerceAtLeast(0.08f)
}

/** Level (0..1) at a fraction of the timeline, for the playhead dot. */
fun levelAt(segs: List<WaveSeg>, frac: Float): Float {
    if (segs.isEmpty()) return 0f
    val total = segs.sumOf { it.ms }.coerceAtLeast(1)
    var t = (frac.coerceIn(0f, 1f) * total).toLong()
    for (s in segs) {
        if (t < s.ms) return s.from + (s.to - s.from) * (t.toFloat() / s.ms)
        t -= s.ms
    }
    return segs.last().to
}

/** Draw the trace. `progress` (0..1) adds a playhead line and dot. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.trace(
    segs: List<WaveSeg>,
    color: Color,
    progress: Float?,
    stroke: Float,
) {
    val w = size.width
    val h = size.height
    val pad = stroke * 2f + 2f
    val usableW = w - pad * 2
    val usableH = h - pad * 2
    val total = segs.sumOf { it.ms }.coerceAtLeast(1)
    // Corner points: the start, plus the end of every segment.
    val pts = ArrayList<androidx.compose.ui.geometry.Offset>(segs.size + 1)
    var x = pad
    var y = pad + usableH * (1f - (segs.firstOrNull()?.from ?: 0.04f))
    pts.add(androidx.compose.ui.geometry.Offset(x, y))
    for (s in segs) {
        // Corner at the segment's start level so a jump between two levels
        // stays vertical, then the endpoint at the new level.
        pts.add(Offset(x, pad + usableH * (1f - s.from)))
        x += usableW * (s.ms.toFloat() / total)
        y = pad + usableH * (1f - s.to)
        pts.add(Offset(x, y))
    }
    // Round every corner: back off from the vertex by a small radius and
    // bridge the gap with a quadratic, so the whole trace feels soft.
    val r0 = (stroke * 2.4f).coerceAtMost(usableH * 0.3f)
    val path = Path()
    path.moveTo(pts.first().x, pts.first().y)
    for (i in 1 until pts.size - 1) {
        val p = pts[i]
        val a = pts[i - 1]
        val b = pts[i + 1]
        val din = p - a
        val dout = b - p
        val dinL = din.getDistance()
        val doutL = dout.getDistance()
        val rr = minOf(r0, dinL * 0.5f, doutL * 0.5f)
        if (dinL < 0.01f || doutL < 0.01f || rr <= 0.5f) {
            path.lineTo(p.x, p.y)
        } else {
            val enter = Offset(p.x - din.x / dinL * rr, p.y - din.y / dinL * rr)
            val exit = Offset(p.x + dout.x / doutL * rr, p.y + dout.y / doutL * rr)
            path.lineTo(enter.x, enter.y)
            path.quadraticBezierTo(p.x, p.y, exit.x, exit.y)
        }
    }
    path.lineTo(pts.last().x, pts.last().y)
    drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    if (progress != null) {
        val px = pad + usableW * progress.coerceIn(0f, 1f)
        drawLine(color.copy(alpha = 0.35f),
                  androidx.compose.ui.geometry.Offset(px, pad),
                  androidx.compose.ui.geometry.Offset(px, h - pad), stroke)
        val ly = pad + usableH * (1f - levelAt(segs, progress))
        drawCircle(color, radius = stroke * 2.2f,
                   center = androidx.compose.ui.geometry.Offset(px, ly))
    }
}

/** Small oscilloscope icon, e.g. under a pattern button label. */
@Composable
fun WaveIcon(
    action: String,
    modifier: Modifier = Modifier,
    tint: Color = Yozakura.Moon,
    profile: DeviceProfile? = null,
) {
    val segs = remember(action, profile) { actionWave(action, compact = true, profile = profile) }
    Canvas(modifier = modifier) { trace(segs, tint, null, 1.6.dp.toPx()) }
}

/** The canonical small visual for an action: its waveform. Used by every card
 *  that names an action, so a mode looks the same everywhere it appears. */
@Composable
fun ActionViz(
    action: String,
    modifier: Modifier = Modifier,
    tint: Color = Yozakura.Moon,
    profile: DeviceProfile? = null,
) {
    WaveIcon(action, modifier = modifier, tint = tint, profile = profile)
}

/** Large animated waveform for the playback screen. */
@Composable
fun WaveformView(
    segs: List<WaveSeg>,
    progress: Float?,
    modifier: Modifier = Modifier,
    tint: Color = Yozakura.Blossom,
    strokeWidth: Dp = 2.5.dp,
) {
    Canvas(modifier = modifier) { trace(segs, tint, progress, strokeWidth.toPx()) }
}