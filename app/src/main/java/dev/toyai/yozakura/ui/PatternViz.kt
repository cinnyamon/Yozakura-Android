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
        'v' -> {
            val lvl = ((action[1].digitToIntOrNull() ?: 1) / 9f).coerceIn(0.15f, 1f)
            listOf(sq(lvl, 1000))
        }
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
 * everything else uses the built-in pattern shape. `compact` drops detail so
 * the shape still reads at icon size (a few cycles instead of dozens).
 */
fun actionWave(action: String, compact: Boolean = true): List<WaveSeg> =
    if (action.startsWith("speed")) speedWave(action)
    else waveFor(action, compact)

/** LoveSpouse vibration levels read as a level meter, not a waveform. */
fun actionLevel(action: String): Float? {
    if (action.length != 2 || action[0] != 'v') return null
    val n = action[1].digitToIntOrNull() ?: return null
    return (n / 9f).coerceIn(0.05f, 1f)
}

/**
 * The shape of one action. `compact` drops detail so the shape still reads at
 * icon size (a few cycles instead of dozens). Speeds go through [actionWave]
 * so they keep their sine shape everywhere.
 */
fun waveFor(action: String, compact: Boolean = false): List<WaveSeg> =
    lovespouseWave(action, compact) ?: when (action) {
    "speed1" -> speedWave("speed1")
    "speed2" -> speedWave("speed2")
    "speed3" -> speedWave("speed3")
    "off" -> listOf(sq(0.04f, 1000))

    // 5 extremely quick bursts, then medium pulses at ~1s intervals.
    "pattern4" -> {
        val fast = if (compact) 3 else 5
        val mid = if (compact) 2 else 3
        listOf(sq(0.95f, if (compact) 300 else 1000)) +
            List(fast) { pulse(0.9f, 110, 130) }.flatten() +
            List(mid) { pulse(0.5f, 450, 550) }.flatten()
    }

    // Two quick steps, one bigger increment, climbing to max, 1s cut, 1s max.
    "pattern5" -> {
        val stages = if (compact) listOf(0.25f, 0.6f, 1f)
                     else listOf(0.2f, 0.4f, 0.6f, 0.8f, 1f)
        stages.flatMap { lvl -> List(2) { pulse(lvl, 150, 170) }.flatten() } +
            listOf(sq(0.04f, 1000), sq(1f, 1000))
    }

    // 10 slow low pulses, 10 medium, 5 long ones.
    "pattern6" -> {
        val n = if (compact) 3 else 10
        List(n) { pulse(0.25f, 300, 300) }.flatten() +
            List(n) { pulse(0.6f, 250, 260) }.flatten() +
            List(if (compact) 2 else 5) { pulse(0.85f, 1000, 500) }.flatten()
    }

    // 10 quick on/off beats, then one long 4s hold, repeating. The beats are
    // the pattern's identity, so keep all ten even in compact form; only the
    // long hold shrinks so the icon stays legible.
    "pattern7" -> {
        List(10) { pulse(0.7f, 160, 140) }.flatten() +
            listOf(sq(0.7f, if (compact) 1600 else 4000))
    }

    // Smooth 0 to 100 climb, cut to 0, climb again.
    "pattern8" -> {
        val runs = if (compact) 2 else 3
        List(runs) { listOf(ramp(0.04f, 1f, 6000), sq(0.04f, 900)) }.flatten()
    }

    // High 1s, low 1s, square wave.
    "pattern9" -> {
        val n = if (compact) 3 else 4
        List(n) { listOf(sq(0.85f, 1000), sq(0.08f, 1000)) }.flatten()
    }

    else -> listOf(sq(0.5f, 1000))
}

/**
 * The average level (0..1) of one action's compact shape, used when a pattern
 * is too dense to draw per step and each cycle collapses to a single bar.
 */
fun avgLevel(action: String): Float {
    val segs = waveFor(action, compact = true)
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
): List<WaveSeg> {
    val duration = durationMs.coerceAtLeast(1L)
    val schedule = buildPatternSchedule(
        steps, intervalMs, duration, randomOrder, maxIntervalMs, seed,
    )
    return timelineFor(schedule, duration)
}

/**
 * Draw a concrete schedule. Every slot is stretched across its real time span
 * using the same visual as the Room cards; very long patterns collapse to one
 * bar per slot (or time bin) while still spanning the exact duration, so the
 * playhead lines up with what the toy is actually doing.
 */
fun timelineFor(schedule: List<PatternSlot>, durationMs: Long): List<WaveSeg> {
    val duration = durationMs.coerceAtLeast(1L)
    val slots = schedule.filter { it.endMs > it.startMs }
    if (slots.isEmpty()) return listOf(sq(0.04f, duration))

    fun shapeFor(slot: PatternSlot): List<WaveSeg> {
        val len = (slot.endMs - slot.startMs).coerceAtLeast(1L)
        val raw = if (slot.action.startsWith("speed")) speedWave(slot.action, samples = 32)
                  else actionWave(slot.action, compact = true)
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
            val level = stepLevel(slot.action)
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
        val level = stepLevel(slots[cursor].action)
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
private fun stepLevel(action: String): Float = when (action) {
    "speed3" -> 0.95f
    "speed2" -> 0.82f
    "speed1" -> 0.7f
    else -> avgLevel(action).coerceAtLeast(0.08f)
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
fun WaveIcon(action: String, modifier: Modifier = Modifier, tint: Color = Yozakura.Moon) {
    val segs = remember(action) { actionWave(action, compact = true) }
    Canvas(modifier = modifier) { trace(segs, tint, null, 1.6.dp.toPx()) }
}

/** The canonical small visual for an action: level meter for vibration
 *  modes, otherwise its waveform. Used by every card that names an action. */
@Composable
fun ActionViz(action: String, modifier: Modifier = Modifier, tint: Color = Yozakura.Moon) {
    val level = actionLevel(action)
    if (level != null) SpeedViz(level = level, color = tint, modifier = modifier)
    else WaveIcon(action, modifier = modifier, tint = tint)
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