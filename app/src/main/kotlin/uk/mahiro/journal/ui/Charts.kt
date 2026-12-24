package uk.mahiro.journal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.DAY
import uk.mahiro.journal.core.Feeling
import uk.mahiro.journal.core.Course
import uk.mahiro.journal.core.Piece
import uk.mahiro.journal.core.Wording
import uk.mahiro.journal.core.clockAt
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.clockTimes
import uk.mahiro.journal.core.dayWord
import uk.mahiro.journal.core.formatMinutes
import uk.mahiro.journal.core.nightSpan
import uk.mahiro.journal.core.nowMinutes
import uk.mahiro.journal.core.num
import uk.mahiro.journal.core.stackPieces
import uk.mahiro.journal.core.stackStage
import uk.mahiro.journal.core.stackTop
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.stacks
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trNamed
import uk.mahiro.journal.core.yOnPieces
import uk.mahiro.journal.gen.Tok
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* The site's two charts, drawn with the same numbers: a substance's course
   from taking it to its end, and a session's doses laid over the clock.
   Each draws itself on from the left; press and slide along either to read
   any moment. */

fun piecesPath(pieces: List<Piece>): Path {
    val p = Path()
    var endX = Float.NaN
    for (piece in pieces) when (piece) {
        is Piece.Line -> {
            // A piece that doesn't begin where the last ended begins a stretch of its own.
            if (!(abs(piece.x0 - endX) < 0.5f)) p.moveTo(piece.x0, piece.y0)
            p.lineTo(piece.x1, piece.y1)
            endX = piece.x1
        }
        is Piece.Cubic -> {
            if (!(abs(piece.x0 - endX) < 0.5f)) p.moveTo(piece.x0, piece.y0)
            p.cubicTo(piece.x1, piece.y1, piece.x2, piece.y2, piece.x3, piece.y3)
            endX = piece.x3
        }
    }
    return p
}

private fun firstX(pieces: List<Piece>) = when (val p = pieces.first()) {
    is Piece.Line -> p.x0
    is Piece.Cubic -> p.x0
}

private fun lastX(pieces: List<Piece>) = when (val p = pieces.last()) {
    is Piece.Line -> p.x1
    is Piece.Cubic -> p.x3
}

/** Where a finger is reading a chart. It lingers a moment after the finger lifts; a scroll takes it away at once. */
class Scrub(private val scope: CoroutineScope) {
    var x by mutableStateOf<Float?>(null)
        private set
    private var job: Job? = null

    fun at(v: Float) {
        job?.cancel()
        x = v
    }

    fun release() {
        job?.cancel()
        job = scope.launch {
            delay(1400)
            x = null
        }
    }

    fun clear() {
        job?.cancel()
        x = null
    }
}

@Composable
fun rememberScrub(): Scrub {
    val scope = rememberCoroutineScope()
    return remember { Scrub(scope) }
}

/** Press, then slide sideways to read. Sliding up or down is the page's, and lets go. */
fun Modifier.scrubbing(scrub: Scrub): Modifier = pointerInput(scrub) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        scrub.at(down.position.x)
        var sideways = false
        var taken = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!sideways) {
                val dx = abs(change.position.x - down.position.x)
                val dy = abs(change.position.y - down.position.y)
                if (change.isConsumed || (dy > viewConfiguration.touchSlop && dy >= dx)) {
                    taken = true
                    break
                }
                if (dx > viewConfiguration.touchSlop) sideways = true
            }
            if (sideways) change.consume()
            scrub.at(change.position.x)
        }
        if (taken) scrub.clear() else scrub.release()
    }
}

private fun DrawScope.textAt(layout: TextLayoutResult, x: Float, y: Float, alpha: Float = 1f) = drawText(layout, topLeft = Offset(x, y), alpha = alpha)

/** A small sheet of words beside the cursor. */
private fun DrawScope.readout(lines: List<TextLayoutResult>, left: Float, top: Float, ground: Color, edge: Color) {
    val s = 1.dp.toPx()
    val w = lines.maxOf { it.size.width } + 20 * s
    val h = lines.sumOf { it.size.height } + 12 * s
    drawRoundRect(ground, Offset(left, top), Size(w, h), CornerRadius(12 * s))
    drawRoundRect(edge, Offset(left, top), Size(w, h), CornerRadius(12 * s), style = Stroke(1 * s))
    var y = top + 6 * s
    for (l in lines) {
        textAt(l, left + 10 * s, y)
        y += l.size.height
    }
}

private fun phaseOf(course: Course, m: Double, wording: Wording): String {
    val a = course.firstEffects
    val b = course.peakStart
    val c = course.peakEnd
    val d = course.over
    return when (wording) {
        Wording.Absorb -> tr(if (m < a) "Not absorbed yet" else if (m < b) "Being absorbed" else if (m < c) "Most absorbed" else if (m < d) "Being passed" else "Mostly passed")
        Wording.Sugar -> tr(if (m < a) "Not rising yet" else if (m < b) "Blood sugar rising" else if (m < c) "Blood sugar highest" else if (m < d) "Blood sugar falling" else "Mostly back down")
        else -> tr(
            if (m < a) "Before it starts"
            else if (m < b) (if (wording == Wording.Level) "Rising" else "Coming up")
            else if (m < c) "Peak"
            else if (m < d) "Wearing off"
            else if (course.afterEnd != null && m < course.afterEnd) "After-effects"
            else "Over",
        )
    }
}

/** A substance's course: how strongly it's felt from taking it until it's over, against the clock. */
@Composable
fun CourseChart(course: Course, start: Int, relative: Boolean, wording: Wording, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val scrub = rememberScrub()
    val sweep = remember(course) { Animatable(0f) }
    val words = remember(course) { Animatable(0f) }
    LaunchedEffect(course) {
        launch { sweep.animateTo(1f, Motion.ink(Tok.durationSweep)) }
        words.animateTo(1f, Motion.standard(Tok.durationBase, 300))
    }
    val now by produceState(nowMinutes()) {
        while (true) {
            delay(20_000)
            value = nowMinutes()
        }
    }
    val grid = c.chartGrid
    val line = c.chartLine
    val axis = c.chartAxis
    val dot = c.chartDot
    val ink = m.onSurface
    val muted = m.onSurfaceVariant
    val ground = m.surface
    val edge = m.outlineVariant
    val small = Type.caption
    val peakWord = tr(when (wording) {
        Wording.Absorb -> "Most absorbed"
        Wording.Sugar -> "Highest"
        else -> "Peak"
    })
    Canvas(modifier.fillMaxWidth().height(240.dp).scrubbing(scrub)) {
        val s = 1.dp.toPx()
        val left = 16 * s
        val top = 16 * s
        val base = 206 * s
        val plotW = size.width - 2 * left
        val a = course.firstEffects
        val b = course.peakStart
        val pe = course.peakEnd
        val over = course.over
        val tailEnd = course.afterEnd?.let { min(it, over * 1.5) }
        val settle = if (tailEnd == null) max((over - pe) * 0.35, over * 0.06) else 0.0
        val end = (tailEnd ?: (over + settle)) * 1.03
        fun x(mm: Double) = left + (mm / end).toFloat() * plotW
        fun y(l: Double) = base - l.toFloat() * (base - top - 10 * s)
        val d = over + settle
        val low = if (settle > 0) 0.0 else 0.08
        val pieces = listOf(
            Piece.Line(x(0.0), y(0.0), x(a), y(0.02)),
            Piece.Cubic(x(a), y(0.02), x(a + (b - a) * 0.55), y(0.05), x(a + (b - a) * 0.6), y(1.0), x(b), y(1.0)),
            Piece.Line(x(b), y(1.0), x(pe), y(1.0)),
            Piece.Cubic(x(pe), y(1.0), x(pe + (d - pe) * 0.45), y(1.0), x(pe + (d - pe) * 0.5), y(low), x(d), y(low)),
        )
        val tail = tailEnd?.let {
            listOf(Piece.Cubic(x(d), y(0.08), x(d + (it - d) * 0.5), y(0.06), x(it - (it - d) * 0.2), y(0.01), left + plotW, y(0.01)))
        }
        val all = pieces + (tail ?: emptyList())

        for (l in listOf(0.0, 0.5, 1.0)) drawLine(grid, Offset(left, y(l)), Offset(left + plotW, y(l)), 1 * s)

        // The peak: a wash between its two ends, each a dashed upright.
        drawRect(line.copy(alpha = 0.06f * sweep.value), Offset(x(b), top), Size(x(pe) - x(b), base - top))
        val dashes = PathEffect.dashPathEffect(floatArrayOf(2 * s, 4 * s))
        for (at in listOf(b, pe)) drawLine(axis.copy(alpha = 0.6f * words.value), Offset(x(at), top), Offset(x(at), base), 1 * s, pathEffect = dashes)
        // Its name sits on the plateau, clear of the line.
        val peakLabel = measurer.measure(peakWord, small.copy(color = axis))
        textAt(peakLabel, x(b) + 4 * s, y(1.0) - peakLabel.size.height - 3 * s, words.value)

        // The line draws itself on from the dose.
        val whole = piecesPath(pieces)
        val drawn = Path()
        val measure = PathMeasure().apply { setPath(whole, false) }
        measure.getSegment(0f, measure.length * sweep.value, drawn, true)
        drawPath(drawn, line, style = Stroke(2 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (tail != null) {
            drawPath(
                piecesPath(tail), line.copy(alpha = 0.7f * words.value),
                style = Stroke(1.5f * s, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * s, 4 * s))),
            )
        }
        drawCircle(dot, 4 * s, Offset(x(0.0), y(0.0)))
        drawCircle(line, 4 * s, Offset(x(0.0), y(0.0)), style = Stroke(2 * s))

        // The clock along the bottom: as many times as there's room for.
        val days = !relative && end > 2160
        val room = max(2, floor(plotW / s / (if (days) 76 else 64)).toInt())
        val steps = if (relative) listOf(0.5, 1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 60.0)
        else if (days) listOf(720.0, 1440.0, 2880.0, 4320.0, 5760.0, 10080.0, 20160.0, 40320.0)
        else listOf(60.0, 120.0, 180.0, 240.0, 360.0, 720.0, 1440.0)
        val every = steps.firstOrNull { end / it <= room } ?: steps.last()
        var t = if (relative) every else ceil(start / every) * every - start
        while (t < end) {
            val tx = x(t)
            if (tx > left + 14 * s && tx < left + plotW - 14 * s) {
                val label = if (relative) (if (t < 1) tr("{0} s", (t * 60).roundToInt()) else tr("{0} min", num(t)))
                else if (days && ((start + t).toLong() % 1440L) == 0L) dayWord(((start + t) / 1440).toInt())
                else clockAt(start, t).time
                val l = measurer.measure(label, small.tabular.copy(color = axis))
                textAt(l, tx - l.size.width / 2f, 240 * s - 10 * s - l.size.height * 0.8f)
            }
            t += every
        }

        val reading = scrub.x
        val since = Math.floorMod(now - start, 1440).toDouble()
        if (reading == null && !relative && since > 0.5 && since < end) {
            val nx = x(since)
            val ny = yOnPieces(all, nx) ?: y(0.0)
            drawLine(ink.copy(alpha = 0.7f * words.value), Offset(nx, top), Offset(nx, base), 1 * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1 * s, 3 * s)))
            drawCircle(ground.copy(alpha = words.value), 6.5f * s, Offset(nx, ny))
            drawCircle(line.copy(alpha = words.value), 4.5f * s, Offset(nx, ny))
        }
        if (reading != null) {
            val cx = reading.coerceIn(left, left + plotW)
            val mm = ((cx - left) / plotW * end)
            val cy = yOnPieces(all, cx) ?: y(0.0)
            drawLine(ink.copy(alpha = 0.5f), Offset(cx, top), Offset(cx, base), 1 * s)
            drawCircle(ground, 7 * s, Offset(cx, cy))
            drawCircle(line, 5 * s, Offset(cx, cy))
            val clock = clockAt(start, mm)
            val at = if (clock.dayOffset > 0) trNamed("{time} {day}", "time" to clock.time, "day" to dayWord(clock.dayOffset)) else clock.time
            val detail = if (relative) (if (mm < 1) tr("{0} s in", (mm * 60).roundToInt()) else tr("{0} min in", num((mm * 10).roundToInt() / 10.0)))
            else if (wording == Wording.Absorb) tr("{0}, {1} after drinking", at, formatMinutes(max(1.0, mm)))
            else tr("{0}, {1} after", at, formatMinutes(max(1.0, mm)))
            val lines = listOf(
                measurer.measure(phaseOf(course, mm, wording), small.copy(color = ink, fontWeight = FontWeight.Medium)),
                measurer.measure(detail, small.tabular.copy(color = muted)),
            )
            val w = lines.maxOf { it.size.width } + 20 * s
            val h = lines.sumOf { it.size.height } + 12 * s
            // Of the four places beside the cursor, the one that hides least of the line.
            val places = listOf(cx + 10 * s to 4 * s, cx - 10 * s - w to 4 * s, cx + 10 * s to base - 4 * s - h, cx - 10 * s - w to base - 4 * s - h)
                .filter { it.first >= 0 && it.first + w <= size.width }
                .ifEmpty { listOf((cx + 10 * s).coerceIn(0f, size.width - w) to 4 * s) }
            val (bx, by) = places.minBy { (px, py) ->
                (0..8).count { k -> (yOnPieces(all, px + w * k / 8f) ?: y(0.0)).let { it > py - 2 * s && it < py + h + 2 * s } }
            }
            readout(lines, bx, by, ground, edge)
        }
    }
}

/* A session as A Borrowed Spring has it, a small year: the wind rising, the blossom opening, the cicadas
   singing, the leaves coming down. Each stage of a curve is drawn underneath in lines of its own: the wind in
   waves across, the blossom in lines rising, the cicadas' song standing straight up, the leaves falling. */
/** The seasons' own colours, for their lines when the reader turns colour on: spring green, blossom pink, summer gold, autumn red. */
private fun seasonTints(dark: Boolean): List<Color> =
    if (dark) listOf(Color(0xFF8FD37E), Color(0xFFF2A2C0), Color(0xFFF0C75A), Color(0xFFF08A5B))
    else listOf(Color(0xFF5EA94C), Color(0xFFE07BA3), Color(0xFFD9A21E), Color(0xFFD2602F))

private fun seasonOf(stage: String): Int? = when (stage) {
    "starting" -> 0
    "coming up" -> 1
    "peak" -> 2
    "wearing off", "over" -> 3
    else -> null
}

/** Where along a curve each season runs, from [x0] to [x1], read every [step]: (from, to, season). */
private fun seasonsAlong(ds: List<ChartDose>, x0: Float, x1: Float, step: Float, timeAt: (Float) -> Double): List<Triple<Float, Float, Int>> {
    val out = ArrayList<Triple<Float, Float, Int>>()
    var from = x0
    var was: Int? = null
    var px = x0
    while (true) {
        val season = seasonOf(stackStage(ds, timeAt(px)))
        if (season != was) {
            if (was != null) out += Triple(from, px, was)
            from = px
            was = season
        }
        if (px >= x1) break
        px = min(px + step, x1)
    }
    if (was != null && from < x1) out += Triple(from, x1, was)
    return out
}

/** One season's lines across a strip, [a] to [b], [top] to [base]: on one grid for every curve, so they line up. */
private fun DrawScope.seasonLines(season: Int, a: Float, b: Float, top: Float, base: Float, colour: Color, s: Float, blend: androidx.compose.ui.graphics.BlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver) {
    val gap = 6 * s
    val width = 1.1f * s
    val tall = base - top
    when (season) {
        // Wind: gentle waves across.
        0 -> {
            var y = top + gap / 2
            while (y < base) {
                val wave = Path()
                var x = a
                while (x <= b + 2 * s) {
                    val wy = y + 1.4f * s * kotlin.math.sin(x / (18 * s) * 2 * kotlin.math.PI.toFloat())
                    if (x == a) wave.moveTo(x, wy) else wave.lineTo(x, wy)
                    x += 2 * s
                }
                drawPath(wave, colour, style = Stroke(width, cap = StrokeCap.Round), blendMode = blend)
                y += gap * 1.2f
            }
        }
        // Blossom: lines rising to the right.
        1, 3 -> {
            val step = gap * 1.414f
            var c = floor((a - tall) / step) * step
            while (c <= b) {
                if (season == 1) drawLine(colour, Offset(c, base), Offset(c + tall, top), width, blendMode = blend)
                else drawLine(colour, Offset(c, top), Offset(c + tall, base), width, blendMode = blend)
                c += step
            }
        }
        // Cicadas: the song standing straight up.
        else -> {
            // As far apart across as the slanting lines are, so no season reads heavier than another.
            val step = gap * 1.414f
            var x = ceil(a / step) * step
            while (x <= b) {
                drawLine(colour, Offset(x, top), Offset(x, base), width, blendMode = blend)
                x += step
            }
        }
    }
}

fun stageWord(ds: List<ChartDose>, at: Double): String {
    val stage = stackStage(ds, at)
    if (stage == "none") return if (at < ds[0].time) tr("not taken yet") else tr("taken at {0}", clockOf(ds[0].time))
    return when (ds[0].wording) {
        Wording.Absorb -> tr(when (stage) {
            "starting" -> "starting to be absorbed"
            "coming up" -> "being absorbed"
            "peak" -> "most absorbed"
            "wearing off" -> "being passed"
            else -> "mostly passed"
        })
        Wording.Sugar -> tr(when (stage) {
            "starting" -> "blood sugar starting to rise"
            "coming up" -> "blood sugar rising"
            "peak" -> "blood sugar at its highest"
            "wearing off" -> "blood sugar falling"
            else -> "blood sugar mostly back down"
        })
        else -> tr(when (stage) {
            "starting" -> "starting"
            "coming up" -> "coming up"
            "peak" -> "at its peak"
            "wearing off" -> "wearing off"
            else -> "over"
        })
    }
}

/** When something ends: the time of day, or the date once that's a day or more away, since a time alone is read as the next one. */
fun endWord(end: Long, now: Long): String = if (end - now < DAY) clockOf(end) else dayMonth(end)

/** A session: each substance's doses added into one curve, over the hours of the night. */
@Composable
fun SessionChart(doses: List<ChartDose>, now: Long?, modifier: Modifier = Modifier, tall: Boolean = false, marks: List<Feeling> = emptyList(), still: Boolean = false, touch: Boolean = true) {
    if (doses.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val scrub = rememberScrub()
    val key = doses.joinToString { it.id + it.time }
    val groups = remember(key) { stacks(doses) }
    val landing = 900 + groups.size * 80
    // Still, for a picture: drawn as it lands, at once.
    val clock = remember(key) { Animatable(if (still) (landing + 300).toFloat() else 0f) }
    if (!still) LaunchedEffect(key) { clock.animateTo((landing + 300).toFloat(), tween(landing + 300, easing = LinearEasing)) }
    val grid = c.chartGrid
    val axis = c.chartAxis
    val ink = m.onSurface
    val muted = m.onSurfaceVariant
    val ground = m.surface
    val edge = m.outlineVariant
    val small = Type.caption
    val nowWord = tr("now")
    val shade = Store.shade
    val tints = if (Store.shadeColourful) seasonTints(LocalDark.current) else null
    val heightDp = if (tall) 280 else 196
    val said = tr("The session over time; press and slide along it to read any moment")
    // Without touch (the intro’s example) a finger on it is left to the page under it.
    Canvas(modifier.fillMaxWidth().height(heightDp.dp).semantics { contentDescription = said }.then(if (touch) Modifier.scrubbing(scrub) else Modifier)) {
        val s = 1.dp.toPx()
        val w = size.width
        val h = heightDp * s
        val top = 14 * s
        val base = h - 36 * s
        val night = nightSpan(doses, now)
        val span = (night.end - night.start).toDouble()
        val x = { t: Double -> ((t - night.start) / span).toFloat() * w }
        val y = { l: Double -> base - l.toFloat() * (base - top - 8 * s) }
        val peak = stackTop(doses)
        val yc = { l: Double -> y(l / peak) }
        val curves = groups.map { ds -> stackPieces(ds, x, yc) }
        val elapsed = clock.value
        val reading = scrub.x

        for (l in listOf(0.0, 0.5, 1.0)) drawLine(grid, Offset(0f, y(l)), Offset(w, y(l)), 1 * s)

        val first = night.first
        for (t in clockTimes(night, w, x, 64 * s, 56 * s)) {
            val tx = x(t.toDouble())
            if (t != first && !(tx > 18 * s && tx < w - 18 * s)) continue
            val l = measurer.measure(clockOf(t), small.tabular.copy(color = axis))
            val lx = if (t == first && tx < 20 * s) tx else tx - l.size.width / 2f
            textAt(l, lx.coerceIn(0f, w - l.size.width), h - 10 * s - l.size.height * 0.8f)
        }

        // While it is going on, the curves are cut at now, as the widget has them: inked as far as now, pencilled from there on.
        val cut = if (now != null && now > night.start && now < night.end) x(now.toDouble()) else null
        // Each substance's curve draws on from the left, one a moment after another.
        groups.forEachIndexed { k, ds ->
            val pieces = curves[k]
            if (pieces.isEmpty()) return@forEachIndexed
            val colour = Tok.curves[ds[0].colorIndex % Tok.curves.size]
            val p = Tok.easeInk.transform(((elapsed - 60 - k * 80) / 900f).coerceIn(0f, 1f))
            val x0 = firstX(pieces)
            // One that outlasts the chart is drawn as far as its edge.
            val x1 = min(lastX(pieces), w)
            val path = piecesPath(pieces)
            val filled = Path().apply {
                addPath(path)
                lineTo(lastX(pieces), y(0.0))
                lineTo(x0, y(0.0))
                close()
            }
            val dim = if (reading != null) 0.7f else 1f
            val stroke = Stroke(2 * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val seasons = if (shade == "seasons") seasonsAlong(ds, x0, x1, 2 * s) { px -> night.start + px / w * span } else emptyList()
            // Under the curve, as the reader chose in settings: its four seasons in lines, a plain wash, or nothing.
            fun under(strength: Float) = when (shade) {
                "none" -> Unit
                "plain" -> drawPath(filled, colour.copy(alpha = 0.10f * dim * strength))
                else -> {
                    drawPath(filled, colour.copy(alpha = 0.035f * dim * strength))
                    clipPath(filled) {
                        for ((a, b, season) in seasons) clipRect(left = a, right = b) {
                            // In the season's own colour, a little stronger so the lighter hues still read; else the curve's.
                            val ink = tints?.get(season)?.let { it.copy(alpha = 0.5f * dim * strength) } ?: colour.copy(alpha = 0.34f * dim * strength)
                            seasonLines(season, a, b, top, base, ink, s)
                        }
                    }
                }
            }
            clipRect(left = 0f, top = 0f, right = x0 + (x1 - x0) * p + 2 * s, bottom = h) {
                clipRect(right = cut ?: w) {
                    under(1f)
                    drawPath(path, colour, style = stroke)
                }
                if (cut != null) clipRect(left = cut) {
                    under(0.45f)
                    drawPath(path, colour.copy(alpha = 0.42f), style = stroke)
                }
            }
        }
        // Where each dose was taken: a ring on the baseline, and nothing else drawn along it. One taken over a
        // while has its ring where it began; its slower rise is in the curve.
        doses.filter { it.time <= night.end }.sortedBy { it.time }.forEachIndexed { k, d ->
            val p = Tok.easeOut.transform(((elapsed - k * 80) / 220f).coerceIn(0f, 1f))
            if (p <= 0f) return@forEachIndexed
            val at = Offset(x(d.time.toDouble()), y(0.0))
            drawCircle(ground, 4 * s * p, at)
            drawCircle(Tok.curves[d.colorIndex % Tok.curves.size], 4 * s * p, at, style = Stroke(2 * s))
        }

        // How it felt, where it was felt: a fine upright with its mark on Shulgin's scale above.
        val felt = marks.filter { it.time >= night.start && it.time <= night.end }.map { it to x(it.time) }
        val landed = ((elapsed - landing) / 220f).coerceIn(0f, 1f)
        for ((f, fx) in felt) {
            drawLine(muted.copy(alpha = 0.7f * landed), Offset(fx, top + 12 * s), Offset(fx, base), 1 * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1 * s, 3 * s)))
            val r = f.rating ?: continue
            if (reading == null && now != null && abs(fx - x(now.toDouble())) <= 26 * s) continue
            val l = measurer.measure(r, small.tabular.copy(color = muted))
            textAt(l, (fx - l.size.width / 2f).coerceIn(0f, w - l.size.width), top - 2 * s - l.size.height, landed)
        }
        if (reading == null && now != null && now > night.start && now < night.end) {
            val shown = ((elapsed - landing) / 220f).coerceIn(0f, 1f)
            val nx = x(now.toDouble())
            drawLine(ink.copy(alpha = 0.7f * shown), Offset(nx, top), Offset(nx, base), 1 * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1 * s, 3 * s)))
            // Where each substance is now, on its own curve: read without a finger on it.
            groups.forEachIndexed { k, ds ->
                val cy = curves[k].takeIf { it.isNotEmpty() }?.let { yOnPieces(it, nx) } ?: return@forEachIndexed
                drawCircle(ground.copy(alpha = shown), 6.5f * s * shown, Offset(nx, cy))
                drawCircle(Tok.curves[ds[0].colorIndex % Tok.curves.size].copy(alpha = shown), 4.5f * s * shown, Offset(nx, cy))
            }
            val l = measurer.measure(nowWord, small.copy(color = muted))
            textAt(l, (if (nx > w - 30 * s) nx - l.size.width else nx - l.size.width / 2f).coerceIn(0f, w - l.size.width), top - 2 * s - l.size.height, shown)
        }
        if (reading != null) {
            val cx = reading.coerceIn(0f, w)
            val at = night.start + (cx / w) * span
            drawLine(ink.copy(alpha = 0.5f), Offset(cx, top), Offset(cx, base), 1 * s)
            val lines = ArrayList<TextLayoutResult>()
            lines += measurer.measure(clockOf(at.toLong()), small.tabular.copy(color = ink, fontWeight = FontWeight.Medium))
            groups.forEachIndexed { k, ds ->
                val colour = Tok.curves[ds[0].colorIndex % Tok.curves.size]
                val cy = curves[k].takeIf { it.isNotEmpty() }?.let { yOnPieces(it, cx) }
                if (cy != null) {
                    drawCircle(ground, 7 * s, Offset(cx, cy))
                    drawCircle(colour, 5 * s, Offset(cx, cy))
                }
                lines += measurer.measure(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colour, fontWeight = FontWeight.Medium)) { append(ds[0].label) }
                        append("  ")
                        withStyle(SpanStyle(color = muted)) { append(stageWord(ds, at)) }
                    },
                    small,
                )
            }
            // What was felt nearest the cursor, when one is within a finger's width of it.
            felt.filter { abs(it.second - cx) <= 14 * s }.minByOrNull { abs(it.second - cx) }?.first?.let { f ->
                lines += measurer.measure(
                    buildAnnotatedString {
                        f.rating?.let { withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append("$it ") } }
                        f.note?.let { append(it) }
                    },
                    small.copy(color = ink),
                )
            }
            val bw = lines.maxOf { it.size.width } + 20 * s
            val bx = if (cx < w / 2) cx + 10 * s else cx - 10 * s - bw
            readout(lines, bx.coerceIn(0f, max(0f, w - bw)), 4 * s, ground, edge)
        }
    }
}

/** One substance on the widget's picture of the night: its doses, and what's written of it. */
class NightRow(val doses: List<ChartDose>, val name: String, val stage: String, val ends: String?, val endsBare: String?)

/** The night as a home screen widget draws it with the substances laid one over another, as the session's chart
 *  has them: one line they all rise from, on one clock, inked as far as now and pencilled from there on. Above
 *  it a line a substance, by its colour: its name, where it is, and when it ends.
 *
 *  Two pictures the same size, to lie one on the other: the curves in their colours, and the words in white,
 *  for the widget to tint with the text's colour as light or dark has it. `type` is a pixel to an sp. */
fun nightOverlayBitmaps(rows: List<NightRow>, start: Long, end: Long, now: Long, w: Int, h: Int, s: Float, type: Float, nowWord: String?): Pair<android.graphics.Bitmap, android.graphics.Bitmap> {
    val colours = androidx.compose.ui.graphics.ImageBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
    val words = android.graphics.Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
    if (rows.isEmpty()) return colours.asAndroidBitmap() to words
    val live = now > start && now < end
    val lineH = 17 * type
    // Short of room for both, the curves alone.
    val labelled = h - rows.size * lineH - 15 * type >= 34 * s
    val caption = if (nowWord != null && live && labelled) 15 * type else 0f
    val labels = if (labelled) rows.size * lineH + 4 * s else 0f
    val top = labels + 4 * s
    val base = h - caption - 6 * s
    val inset = 5 * s
    val span = (end - start).toDouble().coerceAtLeast(1.0)
    val x = { t: Double -> inset + ((t - start) / span).toFloat() * (w - 2 * inset) }
    val nx = x(now.toDouble().coerceIn(start.toDouble(), end.toDouble()))
    val peak = stackTop(rows.flatMap { it.doses })
    val y = { l: Double -> base - (l / peak).toFloat().coerceIn(0f, 1f) * (base - top - 1.5f * s) }
    val canvas = android.graphics.Canvas(words)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    val bold = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false)
    fun said(text: String, at: Float, baseline: Float, strong: Boolean) {
        paint.typeface = if (strong) bold else android.graphics.Typeface.DEFAULT
        paint.alpha = if (strong) 255 else 158
        canvas.drawText(text, at, baseline, paint)
    }
    fun wide(text: String, strong: Boolean): Float {
        paint.typeface = if (strong) bold else android.graphics.Typeface.DEFAULT
        return paint.measureText(text)
    }
    val clear = androidx.compose.ui.graphics.BlendMode.Clear
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(colours), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()),
    ) {
        // The line they rise from, in the words' colour.
        paint.alpha = 46
        canvas.drawRect(0f, base - 0.5f * s, w.toFloat(), base + 0.5f * s, paint)
        val line = Stroke(1.75f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val drawn = rows.map { row ->
            val pieces = stackPieces(row.doses, x, y)
            Triple(row, pieces, Tok.curves[row.doses[0].colorIndex % Tok.curves.size])
        }.filter { it.second.isNotEmpty() }
            // The longest behind, so a short one over it isn't hidden.
            .sortedByDescending { lastX(it.second) - firstX(it.second) }
        val shapes = drawn.map { (_, pieces, _) ->
            val curve = piecesPath(pieces)
            curve to Path().apply {
                addPath(curve)
                lineTo(lastX(pieces), base)
                lineTo(firstX(pieces), base)
                close()
            }
        }
        // Under the curves as the app has them, chosen in its settings: the four seasons in lines, a wash, or nothing.
        val shade = Store.shade
        // One picture serves the widget light and dark, so the seasons' deeper colours, which read on both.
        val tints = if (Store.shadeColourful) seasonTints(false) else null
        val seasons = drawn.map { (row, pieces, _) ->
            if (shade == "seasons") seasonsAlong(row.doses, firstX(pieces), lastX(pieces), 2 * s) { px -> start + ((px - inset) / (w - 2 * inset)) * span } else emptyList()
        }
        fun lines(k: Int, ink: (Int) -> Color, blend: BlendMode = BlendMode.SrcOver) = clipPath(shapes[k].second) {
            for ((a, b, season) in seasons[k]) clipRect(left = a, right = b) { seasonLines(season, a, b, top, base, ink(season), s, blend) }
        }
        // Pencilled: all of each, pale.
        drawn.forEachIndexed { k, (_, _, colour) ->
            when (shade) {
                "none" -> Unit
                "plain" -> drawPath(shapes[k].second, colour.copy(alpha = 0.14f))
                else -> {
                    drawPath(shapes[k].second, colour.copy(alpha = 0.07f))
                    lines(k, { season -> tints?.get(season)?.copy(alpha = 0.42f) ?: colour.copy(alpha = 0.34f) })
                }
            }
            drawPath(shapes[k].first, colour.copy(alpha = 0.55f), style = line)
        }
        // Inked: what's already behind, each cut clear of the one under it.
        if (now > start) clipRect(right = if (now >= end) w.toFloat() else nx) {
            drawn.forEachIndexed { k, (_, _, colour) ->
                if (shade != "none") drawPath(shapes[k].second, Color.Black, blendMode = clear)
                if (k > 0) drawPath(shapes[k].first, Color.Black, style = Stroke(5 * s, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = clear)
                if (shade != "none") drawPath(shapes[k].second, colour)
                // The seasons cut out of the ink, or drawn over it in their own colours.
                if (shade == "seasons") {
                    if (tints != null) lines(k, { season -> tints[season] }) else lines(k, { Color.Black }, clear)
                }
                drawPath(shapes[k].first, colour, style = line)
            }
        }
        // Each dose: a ring on the line where it was taken, as the session's chart marks one.
        for (row in rows) for (d in row.doses.sortedBy { it.time }) {
            val at = Offset(x(d.time.toDouble()), base)
            drawCircle(Color.Black, 4.25f * s, at, blendMode = clear)
            drawCircle(Tok.curves[d.colorIndex % Tok.curves.size], 3.25f * s, at, style = Stroke(1.75f * s))
        }
        // Now: the picture is cut there, and a fine line stands in the cut.
        if (live) {
            drawRect(Color.Black, Offset(nx - 1.5f * s, top - 2 * s), androidx.compose.ui.geometry.Size(3 * s, base - top + 7 * s), blendMode = clear)
            paint.alpha = 200
            canvas.drawRoundRect(nx - 0.5f * s, top - 3 * s, nx + 0.5f * s, base + 5 * s, s, s, paint)
        }
        if (labelled) {
            paint.textSize = 12.5f * type
            val gap = 5 * s
            val room = 10 * s
            val left = 13 * s
            rows.forEachIndexed { k, row ->
                val baseline = k * lineH + 12.5f * type
                drawCircle(Tok.curves[row.doses[0].colorIndex % Tok.curves.size], 3.5f * s, Offset(4 * s, baseline - 4.25f * type))
                val nameW = wide(row.name, true)
                val stageW = gap + wide(row.stage, false)
                // When it ends is at the line's end; said shorter, then without where it is, until it fits.
                val ends = listOfNotNull(row.ends, row.endsBare).firstOrNull { left + nameW + stageW + room + wide(it, false) <= w }
                    ?: row.endsBare?.takeIf { left + nameW + room + wide(it, false) <= w }
                val stage = ends == null || left + nameW + stageW + room + wide(ends, false) <= w
                said(row.name, left, baseline, true)
                if (stage) said(row.stage, left + nameW + gap, baseline, false)
                ends?.let { said(it, w - wide(it, false), baseline, false) }
            }
        }
        if (caption > 0f && nowWord != null) {
            paint.textSize = 10.5f * type
            val tw = wide(nowWord, false)
            said(nowWord, (nx - tw / 2).coerceIn(0f, w - tw), h - 3.5f * type, false)
        }
    }
    return colours.asAndroidBitmap() to words
}

/** The last four weeks as a home screen widget draws them when nothing is going on: a dot a day, a week a
 *  row, today last, and a day with a session on it in that session's colour. In two pictures, as the night is. */
fun restDaysBitmaps(days: List<Int?>, w: Int, h: Int, s: Float): Pair<android.graphics.Bitmap, android.graphics.Bitmap> {
    val colours = androidx.compose.ui.graphics.ImageBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
    val marks = androidx.compose.ui.graphics.ImageBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
    val rows = ceil(days.size / 7.0).toInt().coerceAtLeast(1)
    val across = w / 7f
    val down = h.toFloat() / rows
    val ring = min(min(across, down) / 2 - s, 9 * s)
    val big = ring - 3 * s
    val small = 1.6f * s
    val at = { k: Int -> Offset(across * (k % 7 + 0.5f), down * (k / 7 + 0.5f)) }
    fun scope(image: androidx.compose.ui.graphics.ImageBitmap, block: DrawScope.() -> Unit) = androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(image), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()), block,
    )
    scope(colours) {
        days.forEachIndexed { k, colour -> if (colour != null) drawCircle(Color(colour), big, at(k)) }
    }
    scope(marks) {
        days.forEachIndexed { k, colour ->
            if (colour == null) drawCircle(Color.White, small, at(k), alpha = if (k == days.lastIndex) 1f else 0.34f)
            // Today is ringed, whatever is on it.
            if (k == days.lastIndex) drawCircle(Color.White, ring, at(k), alpha = 0.62f, style = Stroke(1.25f * s))
        }
    }
    return colours.asAndroidBitmap() to marks.asAndroidBitmap()
}
