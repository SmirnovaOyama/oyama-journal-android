package uk.mahiro.journal.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.RECENT_WEEKS
import uk.mahiro.journal.core.Trend
import uk.mahiro.journal.core.WEEKS
import uk.mahiro.journal.core.Week
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.fmtDose
import uk.mahiro.journal.core.own
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trendOf
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.dayMonth
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.rememberScrub
import uk.mahiro.journal.ui.scrubbing
import uk.mahiro.journal.ui.tabular
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/* How often a substance is used lately, and how much a week, on its history
   (the site's components/UsageTrend.tsx): its Interval chart and Weekly
   amount line. The numbers come from core/Intervals.kt; Overview's cards
   show the gap lately in one line.

   Both charts are in the hand of the weight chart: a smooth line, open dots,
   the axis in small grey type, and a press and a slide reads the use or the
   week nearest. They start where the uses do, at most twelve weeks back, so
   a substance taken only lately isn't a squiggle in a corner. */

private const val DAY = 86_400_000L

private fun daysText(d: Double?) = if (d == null) "–" else tr("{0} days", dayNumber(d))

/** A gap as the reading says it: hours under a day. */
private fun gapText(d: Double) = if (d < 1) tr("{0} h", max(1, (d * 24).roundToInt())) else tr("{0} days", dayNumber(d))

private val CHANGE_LONG = mapOf("shorter" to "Interval shorter", "longer" to "Interval longer", "same" to "Interval steady")

/** One substance's last twelve weeks: the average gap lately and before, each gap as a point, and the amount a week. */
@Composable
fun SubstanceInterval(id: String, now: Long) {
    val all = Journal.data.ingestions.own()
    val t = remember(all, id, now) { trendOf(all, id, now) }
    if (t.uses.size < 2 || t.gaps.isEmpty()) return
    val color = Journal.color(id)
    val unit = t.unit.takeIf { it.isNotEmpty() }?.let { unitText(it) }
    val lately = t.weeks.takeLast(RECENT_WEEKS)
    Column {
        SectionTitle(tr("Interval")) {
            T(tr(CHANGE_LONG.getValue(t.change)), Type.xsStrong, if (t.change == "shorter") shorterColor() else m.onSurfaceVariant, Modifier.padding(end = 12.dp))
        }
        Block {
            Row(Modifier.fillMaxWidth()) {
                Figure(daysText(t.recent), tr("Interval, last 4 weeks"), Modifier.weight(1f))
                Figure(daysText(t.before), tr("Interval before"), Modifier.weight(1f))
                if (unit != null) Figure("${fmtDose(lately.sumOf { it.amount } / RECENT_WEEKS)} $unit", tr("A week, last 4 weeks"), Modifier.weight(1f))
                else Figure(fmtDose(lately.sumOf { it.uses }.toDouble() / RECENT_WEEKS), tr("Uses a week, last 4 weeks"), Modifier.weight(1f))
            }
            GapChart(t, now, color, Modifier.padding(top = 16.dp))
        }
        SectionTitle(tr(if (unit != null) "Weekly amount" else "Uses a week")) {
            T(tr("Last 12 weeks"), Type.caption, m.onSurfaceVariant, Modifier.padding(end = 12.dp))
        }
        Block { WeekChart(t, unit, color) }
    }
}

/** Each use's days since the one before, on a smooth line up to today. */
@Composable
private fun GapChart(t: Trend, now: Long, color: Color, modifier: Modifier = Modifier) {
    val split = now - RECENT_WEEKS * 7 * DAY
    // From a day before the first gap, and at least a week.
    val x0 = max(t.from, min(now - 7 * DAY, t.gaps.first().time - DAY))
    fun at(time: Long) = ((time - x0).toDouble() / (now - x0)).toFloat()
    // Whole days up the side: every day for short gaps, then two, a week, a fortnight.
    val most = t.gaps.maxOf { it.days }
    val step = listOf(1, 2, 7, 14, 28).firstOrNull { most / it <= 4 } ?: 28
    val top = max(step, ceil(most / step).toInt() * step)
    val shaded = split > x0 + DAY
    TrendChart(
        height = 164.dp,
        xs = t.gaps.map { at(it.time) },
        ys = t.gaps.map { it.days },
        top = top.toDouble(),
        grid = (0..top / step).map { (it * step).toDouble() },
        gridText = { it.roundToInt().toString() },
        shade = if (shaded) at(split) else null,
        shadeBack = 0f,
        left = dayMonth(x0),
        right = tr("Today"),
        // "Last 4 weeks" under the shade's edge, when it has room between the dates at the ends.
        mid = if (shaded) at(split) to tr("Last 4 weeks") else null,
        color = color,
        said = tr("Days between uses; press and slide along it to read each one"),
        modifier = modifier,
    ) { k ->
        val g = t.gaps[k]
        listOf(gapText(g.days), tr("since the use before"), "${dayMonth(g.time)} ${clockOf(g.time)}")
    }
}

/** The uses, or the amount, each week, on a smooth line. */
@Composable
private fun WeekChart(t: Trend, unit: String?, color: Color, modifier: Modifier = Modifier) {
    fun value(w: Week) = if (unit != null) w.amount else w.uses.toDouble()
    // From the week before the first use, but never fewer than the last four weeks.
    val firstUsed = t.weeks.indexOfFirst { value(it) > 0 }
    val k0 = max(0, min(if (firstUsed < 0) 0 else firstUsed - 1, WEEKS - RECENT_WEEKS))
    val weeks = t.weeks.drop(k0)
    val n = weeks.size
    val peak = weeks.maxOf { value(it) }
    // Uses are whole numbers, so the side counts in whole steps.
    val raw = niceStep(max(peak, 1.0) / 4)
    val step = if (unit != null) raw else max(1.0, raw.roundToLong().toDouble())
    val top = max(step, ceil(peak / step) * step)
    TrendChart(
        height = 140.dp,
        xs = List(n) { it.toFloat() / (n - 1) },
        ys = weeks.map { value(it) },
        top = top,
        grid = (0..(top / step).roundToInt()).map { (it * step * 1000).roundToLong() / 1000.0 },
        gridText = { fmtDose(it) },
        shade = if (k0 < WEEKS - RECENT_WEEKS) (n - RECENT_WEEKS).toFloat() / (n - 1) else null,
        shadeBack = 0.5f / (n - 1),
        left = dayMonth(weeks.first().start),
        right = tr("This week"),
        mid = null,
        color = color,
        said = tr(if (unit != null) "Amount each week; press and slide along it to read each week" else "Uses each week; press and slide along it to read each week"),
        modifier = modifier,
    ) { k ->
        val w = weeks[k]
        // A week starts at this time of day, so it is read as the seven days it ends on: the last one today.
        listOf(
            if (unit != null) "${fmtDose(value(w))} $unit" else tr("{0} times", w.uses),
            "${dayMonth(w.start + DAY)} – ${dayMonth(w.start + 7 * DAY)}",
        )
    }
}

/**
 * A line through points placed across the plot (`xs`, 0 to 1) at heights up
 * to `top`. The last weeks stand on a wash of the line's colour from `shade`
 * on, begun up to `shadeBack` of the width sooner. The point nearest a press
 * is read by `reading`: its first line the figure, the rest what it is.
 */
@Composable
private fun TrendChart(
    height: Dp,
    xs: List<Float>,
    ys: List<Double>,
    top: Double,
    grid: List<Double>,
    gridText: (Double) -> String,
    shade: Float?,
    shadeBack: Float,
    left: String,
    right: String,
    mid: Pair<Float, String>?,
    color: Color,
    said: String,
    modifier: Modifier = Modifier,
    reading: (Int) -> List<String>,
) {
    val measurer = rememberTextMeasurer()
    val scrub = rememberScrub()
    // The line draws on from the left once, easing to a stop, as the weight chart's does.
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, Motion.out(700)) }
    val gridLine = c.chartGrid
    val axis = c.chartAxis
    val ink = m.onSurface
    val muted = m.onSurfaceVariant
    val ground = m.surface
    val edge = m.outlineVariant
    val small = Type.caption
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = said }.scrubbing(scrub)) {
        val s = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val leftPad = 36 * s
        val rightPad = 12 * s
        val topPad = 14 * s
        val base = h - 26 * s
        val plotW = w - leftPad - rightPad
        val x = { f: Float -> leftPad + f * plotW }
        val y = { v: Double -> (base - v / max(1e-9, top) * (base - topPad)).toFloat() }
        if (shade != null) {
            val from = x(shade) - min(12 * s, shadeBack * plotW)
            drawRoundRect(color.copy(alpha = 0.08f), Offset(from, topPad - 6 * s), Size(leftPad + plotW + (if (shadeBack > 0) 6 * s else 0f) - from, base - topPad + (if (shadeBack > 0) 12 else 6) * s), CornerRadius(6 * s))
        }
        for (g in grid) {
            drawLine(gridLine, Offset(leftPad, y(g)), Offset(leftPad + plotW, y(g)), 1 * s)
            val l = measurer.measure(gridText(g), small.tabular.copy(color = axis))
            drawText(l, topLeft = Offset(leftPad - 6 * s - l.size.width, y(g) - l.size.height / 2f))
        }
        val a = measurer.measure(left, small.tabular.copy(color = axis))
        drawText(a, topLeft = Offset(leftPad, h - 4 * s - a.size.height))
        val b = measurer.measure(right, small.tabular.copy(color = axis))
        drawText(b, topLeft = Offset(leftPad + plotW - b.size.width, h - 4 * s - b.size.height))
        if (mid != null) {
            val l = measurer.measure(mid.second, small.copy(color = axis))
            val mx = x(mid.first)
            // Only with room between the dates at the two ends.
            if (mx - l.size.width / 2f > leftPad + a.size.width + 8 * s && mx + l.size.width / 2f < leftPad + plotW - b.size.width - 8 * s)
                drawText(l, topLeft = Offset(mx - l.size.width / 2f, h - 4 * s - l.size.height))
        }
        val pts = xs.indices.map { Offset(x(xs[it]), y(ys[it])) }
        clipRect(left = 0f, top = 0f, right = leftPad + (plotW + 6 * s) * reveal.value, bottom = h) {
            if (pts.size > 1) drawPath(smoothPath(pts), color, style = Stroke(2 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (p in pts) {
                drawCircle(ground, 3 * s, p)
                drawCircle(color, 3 * s, p, style = Stroke(2 * s))
            }
        }
        val at = scrub.x?.coerceIn(leftPad, leftPad + plotW)
        val k = if (at == null) null else pts.indices.minByOrNull { abs(pts[it].x - at) }
        if (k != null) {
            val p = pts[k]
            drawLine(ink.copy(alpha = 0.5f), Offset(p.x, topPad), Offset(p.x, base), 1 * s)
            drawCircle(ground, 7 * s, p)
            drawCircle(color, 5 * s, p)
            val lines = reading(k).mapIndexed { n, text ->
                measurer.measure(text, if (n == 0) small.tabular.copy(color = ink, fontWeight = FontWeight.Medium) else small.tabular.copy(color = muted))
            }
            val bw = lines.maxOf { it.size.width } + 20 * s
            val bh = lines.sumOf { it.size.height } + 12 * s
            val bx = (if (p.x < w / 2) p.x + 10 * s else p.x - 10 * s - bw).coerceIn(0f, max(0f, w - bw))
            drawRoundRect(ground, Offset(bx, 0f), Size(bw, bh), CornerRadius(12 * s))
            drawRoundRect(edge, Offset(bx, 0f), Size(bw, bh), CornerRadius(12 * s), style = Stroke(1 * s))
            var ty = 6 * s
            for (l in lines) {
                drawText(l, topLeft = Offset(bx + 10 * s, ty))
                ty += l.size.height
            }
        }
    }
}
