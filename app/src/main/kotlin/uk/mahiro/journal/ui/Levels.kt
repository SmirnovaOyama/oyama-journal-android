package uk.mahiro.journal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.LevelPoint
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.tr
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* The site's level charts (components/HrtChart.tsx, StackedBars.tsx,
   LevelRail.tsx): a level over days with what lies ahead dashed, columns
   stacked in the colours of what made them up, and a reading on a scale. */


private const val DAYMS = 86_400_000L

/** A date in the reader's language, from a skeleton such as "MMMd" or "yMMM". */
fun dateText(t: Long, skeleton: String): String =
    java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Words.locale, skeleton), Words.locale).format(java.util.Date(t))

/** "3 Dec", with the year when it isn't this one (or when asked). */
fun dayMonth(t: Long, year: Boolean = false): String {
    val other = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).year != java.time.LocalDate.now().year
    return dateText(t, if (year || other) "yMMMd" else "MMMd")
}

/** A line's value at any time: straight between its points, level beyond its ends. */
fun valueAt(pts: List<LevelPoint>, t: Long): Double {
    if (pts.isEmpty()) return 0.0
    if (t <= pts.first().t) return pts.first().v
    if (t >= pts.last().t) return pts.last().v
    var lo = 0
    var hi = pts.size - 1
    while (hi - lo > 1) {
        val mid = (lo + hi) ushr 1
        if (pts[mid].t <= t) lo = mid else hi = mid
    }
    val a = pts[lo]
    val b = pts[hi]
    return if (b.t == a.t) b.v else a.v + (b.v - a.v) * (t - a.t) / (b.t - a.t)
}

private fun blend(p: List<LevelPoint>, q: List<LevelPoint>, e: Float): List<LevelPoint> {
    if (p.isEmpty() || e >= 1f) return q
    val ts = (p.map { it.t } + q.map { it.t }).toSortedSet()
    return ts.map { t -> val a = valueAt(p, t); LevelPoint(t, a + (valueAt(q, t) - a) * e) }
}

/**
 * A level over time: the estimate as one line up to now, the days ahead as a
 * dashed one, the band (or zones) shaded behind, measurements as diamonds.
 * A new window is reached by sliding its ends there and a new line bends out
 * of the old one, on a spring that never overshoots; the dates under it fade
 * between the old spacing and the new. Press and slide along it to read it.
 */
@Composable
fun LevelChart(
    past: List<LevelPoint>,
    ahead: List<LevelPoint>,
    now: Long,
    from: Long,
    to: Long,
    unit: String,
    decimals: Int,
    modifier: Modifier = Modifier,
    labs: List<LevelPoint> = emptyList(),
    band: ClosedFloatingPointRange<Double>? = null,
    max: Double? = null,
    zones: List<Zone>? = null,
    aheadNote: String = tr("if the plan is kept"),
    label: String = tr("Estimated level over time; press and slide along it to read it"),
) {
    val measurer = rememberTextMeasurer()
    val scrub = rememberScrub()
    // The window's ends glide to a new stretch of time together, on one spring that is off quickly and
    // settles slowly with no overshoot (lib/spring.ts). Kept as doubles: a float can't hold a time to the minute.
    var left0 by remember { mutableStateOf(from.toDouble() to to.toDouble()) }
    var goal by remember { mutableStateOf(from to to) }
    val glide = remember { Animatable(1f) }
    LaunchedEffect(from, to) {
        if (goal.first == from && goal.second == to) return@LaunchedEffect
        val g = glide.value
        left0 = (left0.first + (goal.first - left0.first) * g) to (left0.second + (goal.second - left0.second) * g)
        goal = from to to
        glide.snapTo(0f)
        glide.animateTo(1f, Motion.settle())
    }
    val a = left0.first + (goal.first - left0.first) * glide.value
    val b = left0.second + (goal.second - left0.second) * glide.value
    // New lines over the same days bend out of the old ones.
    var drawn by remember { mutableStateOf(past to ahead) }
    var target by remember { mutableStateOf(past to ahead) }
    val bend = remember { Animatable(1f) }
    val bendSpec = Motion.settle<Float>()
    LaunchedEffect(past, ahead) {
        if (target.first === past && target.second === ahead) return@LaunchedEffect
        val e = bend.value
        drawn = blend(drawn.first, target.first, e) to blend(drawn.second, target.second, e)
        target = past to ahead
        bend.snapTo(0f)
        bend.animateTo(1f, bendSpec)
    }
    val e = bend.value
    val pastLine = remember(drawn, target, e) { blend(drawn.first, target.first, e) }
    val aheadLine = remember(drawn, target, e) { blend(drawn.second, target.second, e) }

    val goalTop = run {
        val peak = max ?: listOf((band?.endInclusive ?: 0.0) * 1.1, (past + ahead + labs).filter { it.t in from..to }.maxOfOrNull { it.v } ?: 0.0, 1.0).max()
        val step = listOf(10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0, 1000.0, 2000.0).firstOrNull { peak / it <= 4.5 } ?: 5000.0
        ceil(peak / step) * step to step
    }
    val top by animateFloatAsState(goalTop.first.toFloat(), Motion.settle(), label = "top")

    val grid = c.chartGrid
    val axis = c.chartAxis
    val ink = m.onSurface
    val muted = m.onSurfaceVariant
    val ground = m.surface
    val edge = m.outlineVariant
    val accent = c.accent
    val small = Type.caption
    val nowWord = tr("Now")
    Canvas(modifier.fillMaxWidth().height(250.dp).semantics { contentDescription = label }.scrubbing(scrub)) {
        val s = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val left = 40 * s
        val right = 12 * s
        val topY = 14 * s
        val base = h - 26 * s
        val plotW = w - left - right
        val from0 = a
        val to0 = b
        val x = { t: Double -> (left + (t - from0) / max(1.0, to0 - from0) * plotW).toFloat() }
        val y = { v: Double -> (base - (min(v, top.toDouble()) / top) * (base - topY)).toFloat() }
        fun inkAt(v: Double) = zones?.lastOrNull { v >= it.from }?.color ?: zones?.firstOrNull()?.color ?: accent

        if (zones != null) {
            zones.forEachIndexed { i, z ->
                val hi = zones.getOrNull(i + 1)?.from ?: top.toDouble()
                if (z.from >= top) return@forEachIndexed
                drawRect(z.color.copy(alpha = 0.08f), Offset(left, y(hi)), Size(plotW, max(0f, y(z.from) - y(hi))))
            }
        } else if (band != null) {
            drawRect(accent.copy(alpha = 0.07f), Offset(left, y(band.endInclusive)), Size(plotW, max(0f, y(band.start) - y(band.endInclusive))))
        }
        var g = 0.0
        while (g <= top * 1.001) {
            drawLine(grid.copy(alpha = if (g == 0.0) 1f else 0.55f), Offset(left, y(g)), Offset(left + plotW, y(g)), 1 * s)
            val l = measurer.measure(if (g % 1.0 == 0.0) g.toInt().toString() else g.toString(), small.tabular.copy(color = axis))
            drawText(l, topLeft = Offset(left - 8 * s - l.size.width, y(g) - l.size.height / 2f))
            g += goalTop.second
        }
        // Days along the bottom, as many as fit, counted out from today so they stay put while the window slides.
        // While it slides, the dates the old window showed fade out and the new window's fade in; a date is
        // shown only as far as its neighbours leave it room, and fades as it nears an edge or "Now".
        val nx = x(now.toDouble())
        fun everyFor(span: Double) = listOf(1, 2, 3, 5, 7, 10, 14, 21, 30, 60, 90).firstOrNull { span / DAYMS / it <= max(2.0, floor(plotW / (64 * s).toDouble())) } ?: 120
        fun ease(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val gl = glide.value
        val was = everyFor(left0.second - left0.first)
        val next = everyFor((goal.second - goal.first).toDouble())
        val first = uk.mahiro.journal.core.dayStart(uk.mahiro.journal.core.dayNo(now))
        val dates = HashMap<Long, Float>()
        for ((every, role) in listOf(was to 1 - ease((gl - 0.3f) / 0.6f), next to if (was == next) 1f else ease(gl / 0.4f))) {
            val room = ease(((every * DAYMS / max(1.0, to0 - from0) * plotW).toFloat() - 40 * s) / (20 * s))
            if (role * room < 0.02f) continue
            var t = first - floor((first - from0) / (every * DAYMS)).toLong() * every * DAYMS
            while (t < to0) {
                dates[t] = max(dates[t] ?: 0f, role * room)
                t += every * DAYMS
            }
        }
        for ((t, shown) in dates) {
            val tx = x(t.toDouble())
            val alpha = shown * ease((tx - left - 10 * s) / (14 * s)) * ease((left + plotW - 10 * s - tx) / (14 * s)) * ease((abs(tx - nx) - 26 * s) / (12 * s))
            if (alpha < 0.02f) continue
            val l = measurer.measure(dayMonth(t), small.tabular.copy(color = axis))
            drawText(l, topLeft = Offset(tx - l.size.width / 2f, h - 4 * s - l.size.height), alpha = alpha)
        }
        if (now > from0 && now < to0) {
            drawLine(muted.copy(alpha = 0.7f), Offset(nx, topY), Offset(nx, base), 1 * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * s, 3 * s)))
            val l = measurer.measure(nowWord, small.copy(color = ink))
            drawText(l, topLeft = Offset(nx - l.size.width / 2f, h - 4 * s - l.size.height))
        }
        fun path(pts: List<LevelPoint>): Path = Path().apply {
            pts.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.t.toDouble()), y(p.v)) else lineTo(x(p.t.toDouble()), y(p.v)) }
        }
        val pastIn = pastLine.filter { it.t >= from0 - DAYMS && it.t <= to0 }
        val aheadIn = aheadLine.filter { it.t >= from0 && it.t <= to0 + DAYMS }
        clipRect(left = left, top = 0f, right = left + plotW, bottom = h) {
            // Each stretch of the scale draws the line in its own colour.
            val bands = zones?.mapIndexed { i, z -> z to (zones.getOrNull(i + 1)?.from ?: Double.MAX_VALUE) } ?: listOf(Zone(0.0, accent) to Double.MAX_VALUE)
            for ((z, upTo) in bands) {
                val y0 = y(min(upTo, top.toDouble()))
                val y1 = if (z.from <= 0) h else y(z.from)
                clipRect(left = left, top = y0, right = left + plotW, bottom = y1) {
                    if (aheadIn.size > 1) drawPath(path(aheadIn), z.color.copy(alpha = 0.7f), style = Stroke(1.75f * s, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * s, 4 * s))))
                    if (pastIn.size > 1) drawPath(path(pastIn), z.color, style = Stroke(1.75f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
        if (now > from0 && now < to0 && pastLine.isNotEmpty()) {
            val v = pastLine.last().v
            drawCircle(inkAt(v), 3.5f * s, Offset(nx, y(v)))
        }
        for (l in labs) {
            if (l.t < from0 || l.t > to0) continue
            val at = Offset(x(l.t.toDouble()), y(l.v))
            rotate(45f, at) {
                drawRect(ground, Offset(at.x - 4 * s, at.y - 4 * s), Size(8 * s, 8 * s))
                drawRect(accent, Offset(at.x - 4 * s, at.y - 4 * s), Size(8 * s, 8 * s), style = Stroke(1.75f * s))
            }
        }
        val reading = scrub.x
        if (reading != null) {
            val all = (pastIn + aheadIn).filter { it.t >= from0 && it.t <= to0 }
            val cx = reading.coerceIn(left, left + plotW)
            val hit = all.minByOrNull { abs(x(it.t.toDouble()) - cx) }
            if (hit != null) {
                val hx = x(hit.t.toDouble())
                drawLine(ink.copy(alpha = 0.5f), Offset(hx, topY), Offset(hx, base), 1 * s)
                drawCircle(ground, 7 * s, Offset(hx, y(hit.v)))
                drawCircle(inkAt(hit.v), 5 * s, Offset(hx, y(hit.v)))
                val lines = listOf(
                    measurer.measure("${"%.${decimals}f".format(Words.locale, hit.v)} $unit".trim(), small.tabular.copy(color = ink, fontWeight = FontWeight.Medium)),
                    measurer.measure("${dayMonth(hit.t)}, ${clockOf(hit.t)}${if (hit.t > now) ", $aheadNote" else ""}", small.copy(color = muted)),
                )
                val bw = lines.maxOf { it.size.width } + 20 * s
                val bx = if (hx < w / 2) hx + 10 * s else hx - 10 * s - bw
                val bh = lines.sumOf { it.size.height } + 12 * s
                drawRoundRect(ground, Offset(bx.coerceIn(0f, max(0f, w - bw)), 4 * s), Size(bw, bh.toFloat()), CornerRadius(12 * s))
                drawRoundRect(edge, Offset(bx.coerceIn(0f, max(0f, w - bw)), 4 * s), Size(bw, bh.toFloat()), CornerRadius(12 * s), style = Stroke(1 * s))
                var ty = 10 * s
                for (l in lines) {
                    drawText(l, topLeft = Offset(bx.coerceIn(0f, max(0f, w - bw)) + 10 * s, ty))
                    ty += l.size.height
                }
            }
        }
    }
}

/** The widest a bar is drawn, whatever room its column has. */
private val BAR_MAX = 12.dp

/** A column of a stacked bar chart: a day, a month or a year. */
data class Bucket(val label: String, val span: String, val parts: List<Triple<String, Double, Color>>, val total: Int, val counts: List<Triple<String, Int, Color>>)

/**
 * Columns, each stacked in the colours of what made it up. Tap one, or press
 * and slide across them, to read it; the rest step back.
 *
 * Columns are matched from the right, the latest with the latest, so a new
 * span (30 days to 12 months) reshapes the chart rather than redraws it:
 * each column eases to its new height, columns no longer there narrow away
 * as new ones widen in, and each label goes with its column.
 */
@Composable
fun StackedBars(
    buckets: List<Bucket>,
    names: (String) -> String,
    idle: String,
    modifier: Modifier = Modifier,
    count: (Int) -> String = { n -> if (n == 1) tr("1 session") else tr("{0} sessions", n) },
    empty: String = tr("Nothing logged"),
    /** Given, the column read is told to the page, which says it in its own words: no line is written above the chart. */
    onRead: ((Int?) -> Unit)? = null,
    height: Dp = 112.dp,
) {
    var sel by remember(buckets.size) { mutableStateOf<Int?>(null) }
    if (onRead != null) LaunchedEffect(sel, buckets.size) { onRead(sel) }
    val most = max(1, buckets.maxOfOrNull { it.total } ?: 1)
    val every = if (buckets.size > 16) ceil(buckets.size / 8.0).toInt() else 1
    val muted = m.onSurfaceVariant
    Column(modifier) {
        if (onRead == null) Box(Modifier.heightIn(min = 44.dp).padding(bottom = 8.dp)) {
            val b = sel?.let { buckets.getOrNull(it) }
            if (b == null) T(idle, Type.caption, muted)
            else Column {
                T("${b.span}: ${count(b.total)}", Type.caption.copy(fontWeight = FontWeight.Medium))
                T(
                    if (b.counts.isEmpty()) empty else b.counts.joinToString("   ") { "${names(it.first)} ${it.second}" },
                    Type.caption, muted,
                )
            }
        }
        class Col(val id: Int, val bucket: Bucket, val live: Boolean)
        fun live() = buckets.mapIndexed { k, b -> Col(buckets.size - 1 - k, b, true) }
        var cols by remember { mutableStateOf(live()) }
        var settled by remember { mutableStateOf(false) }
        LaunchedEffect(buckets) {
            if (!settled) {
                settled = true
                return@LaunchedEffect
            }
            val ids = buckets.size
            // The oldest are on the left: leaving ones are older than any kept.
            cols = cols.filter { it.id >= ids }.sortedByDescending { it.id }.map { Col(it.id, it.bucket, false) } + live()
            delay(900)
            cols = cols.filter { it.live }
        }
        val lead = cols.count { !it.live }
        val size = buckets.size
        Row(
            Modifier.fillMaxWidth().height(height).pointerInput(size) {
                fun at(px: Float) = (px / this.size.width * size).toInt().coerceIn(0, size - 1)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val k = at(down.position.x)
                    sel = if (sel == k) null else k
                    while (true) {
                        val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        if (abs(ch.position.x - down.position.x) > viewConfiguration.touchSlop) {
                            ch.consume()
                            sel = at(ch.position.x)
                        }
                    }
                }
            },
            verticalAlignment = Alignment.Bottom,
        ) {
            cols.forEachIndexed { n, col ->
                key(col.id) {
                    val k = n - lead
                    val b = col.bucket
                    // A column that wasn't there widens in from nothing; one no longer there narrows away.
                    val grow = remember { Animatable(if (settled) 0f else 1f) }
                    LaunchedEffect(col.live) { grow.animateTo(if (col.live) 1f else 0f, Motion.settle()) }
                    val goal = if (b.total == 0) 0f else max(0.04f, b.total.toFloat() / most)
                    val hgt by animateFloatAsState(goal, Motion.settle(), label = "bar")
                    val dim by animateFloatAsState(if (sel == null || sel == k) 1f else 0.32f, Motion.effects(), label = "dim")
                    Box(Modifier.weight(max(grow.value, 0.0001f)).fillMaxSize().padding(horizontal = 1.5.dp), contentAlignment = Alignment.BottomCenter) {
                        // However few the columns, a bar stays slim: the room it doesn't take is left between them.
                        if (b.total == 0) Box(Modifier.widthIn(max = BAR_MAX).fillMaxWidth().height(2.dp).background(c.chartGrid, RoundedCornerShape(1.dp)))
                        else Column(
                            Modifier.widthIn(max = BAR_MAX).fillMaxWidth().fillMaxSize(hgt.coerceAtLeast(0.001f)).clip(RoundedCornerShape(3.dp)),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            val total = b.parts.sumOf { it.second }
                            for (p in b.parts.asReversed()) key(p.first) {
                                val share by animateFloatAsState((p.second / total).toFloat().coerceAtLeast(0.001f), Motion.settle(), label = "share")
                                Box(Modifier.fillMaxWidth().weight(share).background(p.third.copy(alpha = dim)))
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(14.dp)) {
            cols.forEachIndexed { n, col ->
                key(col.id) {
                    val k = n - lead
                    val grow by animateFloatAsState(if (col.live) 1f else 0f, Motion.settle(), label = "label")
                    val text = if (col.live && (k % every == 0 || sel == k)) col.bucket.label else ""
                    // Each label keeps to its column as it widens or narrows, written whole whatever room it has.
                    // It shows only once its column is mostly open, so labels on the way out never crowd those coming in.
                    Box(Modifier.weight(max(grow, 0.0001f)).fillMaxHeight().wrapContentWidth(unbounded = true).graphicsLayer { alpha = ((grow - 0.6f) / 0.4f).coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
                        Crossfade(text, animationSpec = tween(260), label = "label") {
                            T(it, Type.caption.tabular.copy(fontSize = Type.caption.fontSize * 0.85f), if (sel == k) m.onSurface else c.chartAxis, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/**
 * A reading on a scale: the scale in its zones, the band it should be in
 * marked, a tick where the value is and what it means above it.
 */
@Composable
fun LinearRail(value: Double, domain: ClosedFloatingPointRange<Double>, band: ClosedFloatingPointRange<Double>?, label: String, tone: Color, zones: List<Zone>? = null, modifier: Modifier = Modifier) {
    val v by animateFloatAsState(value.toFloat(), Motion.spatial(), label = "rail")
    val track = c.surfaceMuted
    val ink = m.onSurface
    val accent = c.accent
    val measurer = rememberTextMeasurer()
    val style = Type.caption.copy(color = tone, fontWeight = FontWeight.Medium)
    Canvas(modifier.fillMaxWidth().height(44.dp)) {
        val s = 1.dp.toPx()
        val w = size.width
        val y = size.height - 8 * s
        val span = domain.endInclusive - domain.start
        fun x(d: Double) = ((d - domain.start) / span * w).toFloat().coerceIn(0f, w)
        drawRoundRect(track, Offset(0f, y - 3 * s), Size(w, 6 * s), CornerRadius(3 * s))
        if (zones != null) zones.forEachIndexed { i, z ->
            val hi = zones.getOrNull(i + 1)?.from ?: domain.endInclusive
            drawRect(z.color.copy(alpha = 0.35f), Offset(x(z.from), y - 3 * s), Size(x(hi) - x(z.from), 6 * s))
        }
        if (band != null) drawRoundRect(accent.copy(alpha = if (zones == null) 0.5f else 0f), Offset(x(band.start), y - 3 * s), Size(x(band.endInclusive) - x(band.start), 6 * s), CornerRadius(3 * s))
        val vx = x(v.toDouble())
        drawLine(ink, Offset(vx, y - 9 * s), Offset(vx, y + 6 * s), 2.5f * s, cap = StrokeCap.Round)
        val l: TextLayoutResult = measurer.measure(label, style)
        drawText(l, topLeft = Offset((vx - l.size.width / 2f).coerceIn(0f, w - l.size.width), y - 14 * s - l.size.height))
    }
}

/** A horizontal share of a whole: a track with a filled part in one colour. */
@Composable
fun ShareBar(fraction: Double, color: Color, modifier: Modifier = Modifier, height: Dp = 10.dp) {
    val f by animateFloatAsState(fraction.toFloat().coerceIn(0f, 1f), Motion.spatial(), label = "share")
    Box(modifier.height(height).clip(RoundedCornerShape(50)).background(c.surfaceMuted)) {
        Box(Modifier.fillMaxWidth(f).fillMaxSize().clip(RoundedCornerShape(50)).background(color))
    }
}

/** A square that stays square. */
fun Modifier.square() = this.aspectRatio(1f)

internal fun Int.pct() = "$this%"

@Suppress("unused")
private fun roundTo(v: Double, n: Int) = (v * n).roundToInt() / n.toDouble()
