package uk.mahiro.journal.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Trend
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.activeIngredientOf
import uk.mahiro.journal.core.fmtDose
import uk.mahiro.journal.core.formatMinutes
import uk.mahiro.journal.core.levelAt
import uk.mahiro.journal.core.own
import uk.mahiro.journal.core.ownSessions
import uk.mahiro.journal.core.substancesOf
import uk.mahiro.journal.core.toleranceRows
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trNamed
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.core.trendOf
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.bleed
import uk.mahiro.journal.ui.Bucket
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LocalDark
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Odometer
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.StackedBars
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.dayMonth
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/* The journal's first tab, as the site lays it out (components/JournalOverview.tsx
   and Stats in pages/Journal.tsx): under the session going on, the numbers
   that were the Stats tab. Sessions over a span, read a column at a time; a
   card a substance; and last the weight, on a chart over the same span. Each
   thing is in one place only: the session list is Log's, a substance's
   tolerance in detail the Tolerance tab's. */

private const val DAY = 86_400_000L

/** Gaps clearly shorter than before are the one thing here worth a colour. */
@Composable
fun shorterColor(): Color = if (LocalDark.current) Color(0xFFF07F77) else Color(0xFFC34F4B)

/** A gap in days as a number: "3.5", or "<1". */
fun dayNumber(d: Double): String = if (d < 1) "<1" else fmtDose((d * 10).roundToLong() / 10.0)

/** How long ago, short enough for a narrow column: past an hour, in whole hours. */
private fun agoShort(t: Long, now: Long): String {
    var mins = max(0L, ((now - t) / 60_000.0).roundToLong())
    if (mins >= 60) mins = (mins / 60.0).roundToLong() * 60
    if (mins < 1) return tr("just now")
    if (mins < 60 * 48) return tr("{0} ago", formatMinutes(mins.toDouble()))
    return tr("{0} days ago", (mins / 1440.0).roundToInt())
}

private class Tally(val name: String) {
    var sessions = 0
    var last = 0L
}

private val RANGE_WORDS = mapOf("30" to "in the last 30 days", "365" to "in the last 12 months", "all" to "in all")

@Composable
fun OverviewStats(now: Long, modifier: Modifier = Modifier, onWeight: () -> Unit) {
    val nav = LocalNav.current
    var range by rememberSaveable { mutableStateOf("30") }
    // The reader's own: what someone else took is no part of their figures.
    val all = Journal.data.ingestions.own()
    val days = when (range) { "30" -> 30; "365" -> 365; else -> 0 }
    val from = if (days > 0) now - days * DAY else 0L
    val sessions = remember(all, from, now) { ownSessions(all).filter { it.start >= from && it.start <= now + DAY } }
    // Each substance: in how many sessions, and when last.
    val rows = remember(sessions, all, from) {
        val t = LinkedHashMap<String, Tally>()
        for (s in sessions) for (x in substancesOf(s)) t.getOrPut(x) { Tally(substanceName(x)) }.sessions++
        for (i in all) {
            if (i.t < from || i.t > now + DAY) continue
            val r = t[i.substance] ?: continue
            r.last = max(r.last, i.t)
        }
        t.entries.sortedWith(compareByDescending<Map.Entry<String, Tally>> { it.value.sessions }.thenByDescending { it.value.last }).map { it.key to it.value }
    }
    val colors = Journal.data.colors
    val order = rows.map { it.first }
    val buckets = remember(sessions, range, now, order, colors) { bucketsOf(sessions, range, now, { Journal.color(it) }, order) }
    // A column read on the chart: the number, and every card under it, say that span.
    var read by remember(range) { mutableStateOf<Int?>(null) }
    val b = read?.let { buckets.getOrNull(it) }
    fun countIn(k: String, bk: Bucket) = bk.counts.firstOrNull { it.first == k }?.second ?: 0
    val peak = max(1, buckets.maxOfOrNull { bk -> bk.counts.maxOfOrNull { it.second } ?: 0 } ?: 1)
    val count = b?.total ?: sessions.size

    // Tolerance now, from every dose far enough back for the slowest to have faded.
    val tolDoses = remember(all, now) { all.filter { it.t <= now && it.t >= now - 110 * DAY } }
    val tolIds = remember(tolDoses) { tolDoses.map { it.substance }.distinct().filter { it in Catalogue.byId } }
    val details = detailsOf(tolIds)
    val levels = remember(tolDoses, details, now) {
        val out = HashMap<String, Double>()
        if (details != null) for (r in toleranceRows(tolDoses, details, now).first) {
            val level = levelAt(r.steps, r.tol, now)
            for (x in listOf(r.id) + r.sources) out[x] = level
        }
        out
    }
    val trends = remember(all, order, now) { order.associateWith { trendOf(all, it, now) } }
    val zh = Words.lang != Lang.En

    Column(modifier) {
        // The range sets this count, the cards under it and the weight chart at the bottom.
        SectionTitle(tr("Sessions"))
        Segmented(listOf("30" to tr("30 days"), "365" to tr("12 months"), "all" to tr("All")), range) { range = it }
        Gap(12.dp)
        Block {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Odometer(count.toDouble(), 0, Type.display.tabular)
                val words = b?.span ?: trNamed("{sessions} {range}", "sessions" to tr(if (sessions.size == 1) "session" else "sessions"), "range" to trSense(RANGE_WORDS.getValue(range), "range"))
                T(words, Type.sm, if (b != null) m.onSurface else m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
            }
            StackedBars(buckets, names = { k -> rows.firstOrNull { it.first == k }?.second?.name ?: k }, idle = "", modifier = Modifier.padding(top = 20.dp).bleed(), onRead = { read = it }, height = 136.dp)
        }

        if (rows.isNotEmpty()) {
            SectionTitle(tr("Substances"))
            // A card a substance, two to a row: when it was last used, its sessions as a number and
            // as a dot a chart column, and how tolerant it leaves you now as a ring.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pair in rows.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The line on how often is kept, blank, beside a card that has one, so the two stand the same height.
                    val often = pair.any { (k, _) -> trends[k]?.recent != null }
                    for ((k, r) in pair) {
                        val n = if (b != null) countIn(k, b) else r.sessions
                        val lvl = levels[k] ?: levels[activeIngredientOf(k)]
                        SubstanceCard(
                            name = r.name,
                            last = agoShort(r.last, now).let { if (zh) tr("Last {0}", it) else it },
                            trend = trends[k],
                            often = often,
                            sessions = n,
                            quiet = b != null && n == 0,
                            tolerance = lvl?.let { (it * 100).roundToInt() },
                            dots = buckets.map { countIn(k, it) },
                            peak = peak,
                            color = Journal.color(k),
                            read = read,
                            modifier = Modifier.weight(1f),
                        ) { nav.push(Screen.History(k)) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            T(tr("Nothing logged in this period."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 16.dp))
        }

        OverviewWeight(days, onWeight)
    }
}

@Composable
private fun SubstanceCard(
    name: String,
    last: String,
    trend: Trend?,
    often: Boolean,
    sessions: Int,
    quiet: Boolean,
    tolerance: Int?,
    dots: List<Int>,
    peak: Int,
    color: Color,
    read: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val muted = m.onSurfaceVariant
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(20.dp), color = m.surface) {
        Column(Modifier.padding(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    T(name, Type.smStrong, if (quiet) muted else m.onSurface, maxLines = 1)
                    T(last, Type.caption, muted, Modifier.padding(top = 2.dp), maxLines = 1)
                    // How often lately: the average gap of the last four weeks, in coral when clearly shorter than before.
                    // The line keeps its room where there is nothing to say only if the card beside it says it.
                    val recent = trend?.recent
                    if (often) T(if (recent != null) tr("Every {0} days", dayNumber(recent)) else "", Type.caption.tabular, if (trend?.change == "shorter") shorterColor() else muted, Modifier.padding(top = 2.dp), maxLines = 1)
                }
                if (tolerance != null) ToleranceRing(tolerance)
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Odometer(sessions.toDouble(), 0, Type.titleLg.tabular, if (sessions > 0) m.onSurface else muted)
                T(tr("Sessions"), Type.caption, muted, Modifier.padding(bottom = 3.dp))
            }
            Dots(dots, peak, color, read, Modifier.padding(top = 12.dp))
        }
    }
}

/** Where a span's dots sit: two lines of them past fifteen, one line of at least eight below. */
private class DotGrid(n: Int, width: Float, val gap: Float) {
    val cols = if (n > 15) ceil(n / 2.0).toInt() else max(n, 8)
    val lines = max(1, ceil(n / cols.toDouble()).toInt())
    val cell = max(0f, (width - gap * (cols - 1)) / cols)
    val height = lines * cell + (lines - 1) * gap
    fun at(j: Int) = Offset((j % cols) * (cell + gap) + cell / 2, (j / cols) * (cell + gap) + cell / 2)
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * A dot a chart column, deeper the more sessions it held; the column being read stands out from the rest.
 *
 * A new span moves the dots rather than redraws them, as the columns above do: matched from the right,
 * the latest with the latest, each dot glides to where its column now is, the card's height easing with
 * them; dots with no place left shrink where they stood, and new ones grow in where they belong.
 */
@Composable
private fun Dots(counts: List<Int>, peak: Int, color: Color, read: Int?, modifier: Modifier = Modifier) {
    val none = c.chartGrid
    val gapDp = 3.dp
    // From the column read before to the one read now, every dot easing at once.
    val turn = remember { Animatable(1f) }
    val reads = remember { arrayOf(read, read) }
    LaunchedEffect(read) {
        if (reads[1] == read) return@LaunchedEffect
        reads[0] = reads[1]
        reads[1] = read
        turn.snapTo(0f)
        turn.animateTo(1f, tween(300))
    }
    // From one span's dots to the next, and how peaks compare, so a dot's depth eases too.
    var from by remember { mutableStateOf(counts to peak) }
    var to by remember { mutableStateOf(counts to peak) }
    val morph = remember { Animatable(1f) }
    val spec = Motion.settle<Float>()
    LaunchedEffect(counts, peak) {
        if (to.first == counts && to.second == peak) return@LaunchedEffect
        from = to
        to = counts to peak
        morph.snapTo(0f)
        morph.animateTo(1f, spec)
    }
    Canvas(
        modifier.fillMaxWidth().clearAndSetSemantics {}.layout { measurable, constraints ->
            val w = constraints.maxWidth
            val gap = gapDp.toPx()
            val t = morph.value.coerceIn(0f, 1f)
            val h = mix(DotGrid(from.first.size, w.toFloat(), gap).height, DotGrid(to.first.size, w.toFloat(), gap).height, t).roundToInt().coerceAtLeast(0)
            val p = measurable.measure(Constraints.fixed(w, h))
            layout(w, h) { p.place(0, 0) }
        },
    ) {
        val gap = gapDp.toPx()
        val t = morph.value.coerceIn(0f, 1f)
        val (was, wasPeak) = from
        val (now, nowPeak) = to
        val a = DotGrid(was.size, size.width, gap)
        val b = DotGrid(now.size, size.width, gap)
        val shift = was.size - now.size
        val r = turn.value
        fun dim(sel: Int?, j: Int) = if (sel == null || sel == j) 1f else 0.32f
        fun fill(n: Int, of: Int) = if (n > 0) color.copy(alpha = color.alpha * (0.45f + 0.55f * n / max(1, of))) else none
        // Those with no column left, the oldest, shrinking where they stood.
        for (i in 0 until shift) drawCircle(fill(was[i], wasPeak), a.cell / 2 * (1 - t), a.at(i))
        now.forEachIndexed { j, n ->
            val i = j + shift
            val alpha = dim(reads[0], j) + (dim(reads[1], j) - dim(reads[0], j)) * r
            val goal = fill(n, nowPeak)
            if (i in was.indices) {
                val p0 = a.at(i)
                val p1 = b.at(j)
                val f = lerp(fill(was[i], wasPeak), goal, t)
                drawCircle(f.copy(alpha = f.alpha * alpha), mix(a.cell, b.cell, t) / 2, Offset(mix(p0.x, p1.x, t), mix(p0.y, p1.y, t)))
            } else {
                drawCircle(goal.copy(alpha = goal.alpha * alpha), b.cell / 2 * t, b.at(j))
            }
        }
    }
}

/** Tolerance now as a ring in its zone's colour, the percent inside. */
@Composable
private fun ToleranceRing(pct: Int) {
    val zone = zoneOf(zones(), pct.toDouble()).color
    val track = c.chartGrid
    val sweep by animateFloatAsState(pct.coerceIn(0, 100) / 100f, Motion.settle(), label = "ring")
    val said = tr("Tolerance") + " $pct%"
    Box(Modifier.size(34.dp).semantics(mergeDescendants = true) { contentDescription = said }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(34.dp)) {
            val w = 3.dp.toPx()
            val inset = 2.5.dp.toPx()
            val box = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(w))
            if (sweep > 0.001f) drawArc(zone, -90f, 360f * sweep, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round))
        }
        Odometer(pct.toDouble(), 0, Type.caption.tabular.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium), if (pct > 0) zone else m.onSurfaceVariant, Modifier.clearAndSetSemantics {})
    }
}

/** Overview's last section: the latest weight as a big number, opening the Weight tab, over its chart for the page's range. */
@Composable
private fun OverviewWeight(days: Int, onWeight: () -> Unit) {
    val weights = Journal.data.weights
    val latest = weights.lastOrNull() ?: return
    val unit = Store.weightUnit
    SectionTitle(tr("Weight"))
    Block {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onWeight),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Odometer(toUnit(latest.kg, unit), 1, Type.display.tabular)
            T(unit, Type.sm, m.onSurface, Modifier.padding(bottom = 6.dp))
            T(dayMonth(latest.time.toLong(), year = true), Type.sm, m.onSurfaceVariant, Modifier.weight(1f).padding(bottom = 6.dp), maxLines = 1)
            Glyph("chevron-right", 20.dp, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
        }
        // One weighing is a number, not yet a curve.
        if (weights.size > 1) WeightChart(weights, unit, Modifier.padding(top = 12.dp).bleed(), given = days)
    }
}
