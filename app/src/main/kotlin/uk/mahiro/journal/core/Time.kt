package uk.mahiro.journal.core

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/* How long a dose lasts, as the site's lib/time.ts works it out: the
   source's ranges laid end to end, each at its middle. */

class Span(val min: Double, val max: Double) {
    val mid get() = (min + max) / 2
}

private val UNIT_MINUTES = mapOf("s" to 1.0 / 60, "min" to 1.0, "h" to 60.0, "d" to 1440.0)
private val PARENS = Regex("\\(.*?\\)")
private val SPAN = Regex("^([\\d.]+)\\s*(?:[–-]\\s*([\\d.]+))?\\s*(s|min|h|d)$")

fun parseSpan(raw: String?): Span? {
    if (raw.isNullOrEmpty()) return null
    val clean = raw.replace(PARENS, " ").replace("+", "").trim()
    val m = SPAN.find(clean) ?: return null
    val k = UNIT_MINUTES.getValue(m.groupValues[3])
    val lo = (m.groupValues[1].toDoubleOrNull() ?: return null) * k
    val hi = (if (m.groupValues[2].isNotEmpty()) m.groupValues[2].toDoubleOrNull() ?: return null else lo / k) * k
    return Span(lo, hi)
}

class Course(
    val firstEffects: Double,
    val peakStart: Double,
    val peakEnd: Double,
    val over: Double,
    val afterEnd: Double?,
    val total: Span?,
    val guessed: Boolean = false,
    val fromHalfLife: Boolean = false,
    val onset: Span? = null,
    val comeup: Span? = null,
    val peak: Span? = null,
    val offset: Span? = null,
    val afterEffects: Span? = null,
    /** How long it holds its session, and the session's chart, open. A level worked out from the half-life can run for days: 12 hours of it at most. */
    val holds: Double = if (fromHalfLife) min(over, 720.0) else over,
)

/** The same course, begun so many minutes later: what a full stomach does to something swallowed. */
fun Course.later(by: Double): Course = if (by <= 0) this else Course(
    firstEffects + by, peakStart + by, peakEnd + by, over + by, afterEnd?.let { it + by }, total, guessed, fromHalfLife,
    onset, comeup, peak, offset, afterEffects, holds + by,
)

fun courseOf(row: DurationRow?): Course? {
    if (row == null) return null
    if (!row.halfLife.isNullOrEmpty()) return halfLifeCourse(row)
    if (row.elapsed == true) return elapsedCourse(row)
    val onset = parseSpan(row.onset)
    val comeup = parseSpan(row.comeup)
    val peak = parseSpan(row.peak)
    val offset = parseSpan(row.offset)
    val after = parseSpan(row.afterEffects)
    val total = parseSpan(row.total)
    if (peak == null && total == null) return null

    fun lay(firstEffects: Double, peakStart: Double, peakEnd: Double, wearOff: Double, guessed: Boolean): Course? {
        if (!(wearOff > 0) || peakEnd < peakStart || peakStart < firstEffects) return null
        val over = peakEnd + wearOff
        return Course(
            firstEffects, peakStart, peakEnd, over, after?.let { over + it.mid }, total, guessed,
            onset = onset, comeup = comeup, peak = if (guessed) null else peak, offset = offset, afterEffects = after,
        )
    }

    val firstEffects = if (onset != null) (if (comeup != null) onset.mid else onset.min) else 0.0
    val comeUpBy = if (comeup != null) firstEffects + comeup.mid else onset?.max ?: 0.0

    if (peak != null && (onset != null || comeup != null)) {
        val peakEnd = comeUpBy + peak.mid
        val wearOff = if (offset != null) offset.mid else if (total != null) total.mid - peakEnd else 0.0
        lay(firstEffects, comeUpBy, peakEnd, wearOff, false)?.let { return it }
    }
    if (total != null) {
        val end = total.mid
        val peakStart = max(comeUpBy, firstEffects + (end - firstEffects) * 0.2)
        val rest = end - peakStart
        val wearOff = if (offset != null && offset.max > 0) min(offset.mid, rest * 0.8) else rest * (2.0 / 3)
        lay(firstEffects, peakStart, end - wearOff, wearOff, true)?.let { return it }
    }
    if (peak != null && total == null) {
        val peakStart = max(comeUpBy, firstEffects + peak.mid * 0.25)
        return lay(firstEffects, peakStart, peakStart + peak.mid, offset?.mid ?: peak.mid, true)
    }
    return null
}

fun halfLifeCourse(row: DurationRow): Course? {
    val half = parseSpan(row.halfLife) ?: return null
    val t = half.mid
    val tmax = parseSpan(row.peak)
    val peakStart = tmax?.mid ?: min(60.0, t / 2)
    val peakEnd = peakStart + t / 4
    return Course(peakStart / 4, peakStart, peakEnd, peakStart + 4 * t, null, null, guessed = true, fromHalfLife = true)
}

fun elapsedCourse(row: DurationRow): Course? {
    val onset = parseSpan(row.onset)
    val peak = parseSpan(row.peak)
    val offset = parseSpan(row.offset)
    val after = parseSpan(row.afterEffects)
    val total = parseSpan(row.total)
    if (peak == null) return courseOf(DurationRow(roa = "", onset = row.onset, total = row.total))
    val firstEffects = min(onset?.min ?: 0.0, peak.min)
    val peakStart = max(peak.min, firstEffects)
    val peakEnd = max(peak.max, peakStart)
    val over = if (total != null) max(total.mid, peakEnd + 1) else if (offset != null) max(offset.max, peakEnd + 1) else return null
    val afterEnd = if (after != null && after.max > over) after.max else null
    return Course(
        firstEffects, peakStart, peakEnd, over, afterEnd, total,
        onset = onset, afterEffects = afterEnd?.let { Span(it - over, it - over) },
    )
}

fun formatMinutes(m: Double): String {
    if (m < 1) return tr("{0} seconds", max(5, ((m * 60) / 5).roundToInt() * 5))
    if (m < 60) return tr("{0} min", m.roundToInt())
    if (m >= 2880) return tr("{0} days", (m / 1440).roundToInt())
    val h = floor(m / 60).toInt()
    val r = ((m - h * 60) / 5).roundToInt() * 5
    if (r == 0 || r == 60) return tr("{0} h", if (r == 60) h + 1 else h)
    return tr("{0} h {1} min", h, r)
}

fun formatSpan(s: Span): String {
    if (s.max < 1) return tr("{0}–{1} seconds", (s.min * 60).roundToInt(), (s.max * 60).roundToInt())
    if (s.min < 1) return tr("{0} seconds to {1}", (s.min * 60).roundToInt(), formatMinutes(s.max))
    if (abs(s.max - s.min) < 0.5) return formatMinutes(s.min)
    if (s.max < 60) return tr("{0}–{1} min", s.min.roundToInt(), s.max.roundToInt())
    if (s.min >= 60 && s.max < 2880 && s.min % 60 == 0.0 && s.max % 60 == 0.0) return tr("{0}–{1} h", s.min / 60, s.max / 60)
    return tr("{0} to {1}", formatMinutes(s.min), formatMinutes(s.max))
}

class ClockAt(val time: String, val dayOffset: Int)

fun two(n: Int) = n.toString().padStart(2, '0')

/** The clock so many minutes after a start, to the nearest five minutes. */
fun clockAt(startMinutes: Int, add: Double): ClockAt {
    val total = ((startMinutes + add) / 5).roundToLong() * 5
    val dayOffset = Math.floorDiv(total, 1440L).toInt()
    val inDay = Math.floorMod(total, 1440L).toInt()
    return ClockAt("${two(inDay / 60)}:${two(inDay % 60)}", dayOffset)
}

/** A moment's time of day. */
fun clockOf(ms: Long): String {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    return "${two(c.get(Calendar.HOUR_OF_DAY))}:${two(c.get(Calendar.MINUTE))}"
}

fun dayWord(offset: Int): String = when {
    offset <= 0 -> ""
    offset == 1 -> tr("tomorrow")
    else -> tr("in {0} days", offset)
}

/** Now, in minutes since midnight, to the nearest quarter of an hour. */
fun nowRounded(): Int {
    val c = Calendar.getInstance()
    return ((c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)) / 15.0).roundToInt() * 15
}

fun nowMinutes(): Int {
    val c = Calendar.getInstance()
    return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
}

class RouteCourse(val course: Course, val exact: Boolean)

/** A route's own course, or the longest any route lasts. */
fun courseFor(rows: List<DurationRow>?, route: String): RouteCourse? {
    courseOf(rows?.firstOrNull { it.roa == route })?.let { return RouteCourse(it, true) }
    val all = (rows ?: emptyList()).mapNotNull { courseOf(it) }
    if (all.isEmpty()) return null
    return RouteCourse(all.reduce { a, b -> if (b.over > a.over) b else a }, false)
}

/** How a substance's time is spoken of (lib/wording.ts). */
enum class Wording { Feel, Level, Absorb, Sugar }

private val SCHEDULED = Regex("antidiabetic|antihypertensive|diuretic|antiarrhythmic|antiandrogen|vitamin", RegexOption.IGNORE_CASE)

fun wordingOf(d: Detail?): Wording = when {
    d == null -> Wording.Feel
    d.id == "water" -> Wording.Absorb
    d.id == "glucose" || d.id == "sugar" -> Wording.Sugar
    d.category in setOf("Endocrine", "Cardiovascular", "Antidepressant", "Antipsychotic") || SCHEDULED.containsMatchIn(d.psychoactiveClass ?: "") -> Wording.Level
    else -> Wording.Feel
}

/* ── curves (lib/curve.ts, components/scrub.ts) ───────────────────────── */

/** A run of straight lines and curves, as the charts draw a dose's effect. */
sealed interface Piece {
    class Line(val x0: Float, val y0: Float, val x1: Float, val y1: Float) : Piece
    class Cubic(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x3: Float, val y3: Float) : Piece
}

private fun cubicYAtX(p: Piece.Cubic, x: Float): Float {
    fun at(u: Float, a: Float, b: Float, c: Float, d: Float): Float {
        val v = 1 - u
        return v * v * v * a + 3 * v * v * u * b + 3 * v * u * u * c + u * u * u * d
    }
    var lo = 0f
    var hi = 1f
    repeat(24) {
        val mid = (lo + hi) / 2
        if (at(mid, p.x0, p.x1, p.x2, p.x3) < x) lo = mid else hi = mid
    }
    return at((lo + hi) / 2, p.y0, p.y1, p.y2, p.y3)
}

/** The line's y at x, or null outside it. */
fun yOnPieces(pieces: List<Piece>, x: Float): Float? {
    for (p in pieces) when (p) {
        is Piece.Line -> if (x >= p.x0 && x <= p.x1) return if (p.x1 == p.x0) p.y1 else p.y0 + (x - p.x0) / (p.x1 - p.x0) * (p.y1 - p.y0)
        is Piece.Cubic -> if (x >= p.x0 && x <= p.x3) return cubicYAtX(p, x)
    }
    return null
}

const val MINUTE = 60_000L

/** One dose on a session's chart. */
class ChartDose(
    val id: String,
    val time: Long,
    val course: Course?,
    val strength: Double,
    val group: String,
    val label: String,
    val colorIndex: Int,
    val category: String?,
    val wording: Wording,
    /** When the last of it was taken, for a dose taken over a while. */
    val until: Long? = null,
) {
    val last: Long get() = until ?: time
}

class Night(val first: Long, val start: Long, val end: Long)

fun nightSpan(doses: List<ChartDose>, now: Long?): Night {
    val first = doses.minOf { it.time }
    val ends = doses.map { it.last + ((it.course?.holds ?: 60.0) * MINUTE).toLong() }
    var start = first - 15 * MINUTE
    var end = max(ends.max(), first + 2 * 3_600_000L)
    end += ((end - start) * 0.06).toLong()
    if (now != null && now > start && now < end + 3 * 3_600_000L) end = max(end, now + 20 * MINUTE)
    end = min(end, start + 36 * 3_600_000L)
    if (now != null && now < start) start = min(start, now)
    return Night(first, start, end)
}

/** One dose's curve. `x` places a time in ms; `y` a level from 0 to 1. */
fun curvePieces(d: ChartDose, x: (Double) -> Float, y: (Double) -> Float): List<Piece> {
    val c = d.course!!
    val h = min(1.15, max(0.35, d.strength)) / 1.15
    val t = { m: Double -> x(d.time + m * MINUTE) }
    val a = c.firstEffects
    val b = c.peakStart
    val e = c.peakEnd
    val f = c.over
    return listOf(
        Piece.Line(t(0.0), y(0.0), t(a), y(0.01)),
        Piece.Cubic(t(a), y(0.01), t(a + (b - a) * 0.55), y(0.04 * h), t(a + (b - a) * 0.6), y(h), t(b), y(h)),
        Piece.Line(t(b), y(h), t(e), y(h)),
        Piece.Cubic(t(e), y(h), t(e + (f - e) * 0.45), y(h), t(e + (f - e) * 0.5), y(0.02), t(f), y(0.0)),
    )
}

/** Doses of one thing are one curve: grouped, in the order taken. */
fun stacks(doses: List<ChartDose>): List<List<ChartDose>> {
    val by = LinkedHashMap<String, MutableList<ChartDose>>()
    for (d in doses.sortedBy { it.time }) by.getOrPut(d.group) { mutableListOf() } += d
    return by.values.toList()
}

/** How many moments a dose taken over a while is read as: so many small doses, evenly apart. */
private const val SIPS = 12

fun levelAt(d: ChartDose, t: Double): Double {
    val c = d.course ?: return 0.0
    if (t <= d.time || t >= d.last + c.over * MINUTE) return 0.0
    // In the dose's own minutes, so floats keep their precision.
    val pieces = curvePieces(d, { ((it - d.time) / MINUTE).toFloat() }, { it.toFloat() })
    fun from(start: Double) = max(0.0, (yOnPieces(pieces, ((t - start) / MINUTE).toFloat()) ?: 0f).toDouble())
    val until = d.until?.takeIf { it > d.time } ?: return from(d.time.toDouble())
    // Taken over a while: the same amount in small parts from its start to its end, so it comes up
    // slower, peaks lower and lasts longer than if it had all been taken at once.
    return (0 until SIPS).sumOf { k -> from(d.time + (until - d.time) * (k + 0.5) / SIPS) } / SIPS
}

private fun stackSpan(ds: List<ChartDose>): Pair<Double, Double> {
    val timed = ds.filter { it.course != null }
    return timed.minOf { it.time }.toDouble() to timed.maxOf { it.last + it.course!!.over * MINUTE }
}

/** A substance's doses in the stretches they run together: a dose taken after the last has wholly worn off begins another. */
private fun runs(timed: List<ChartDose>): List<List<ChartDose>> {
    val out = mutableListOf<MutableList<ChartDose>>()
    var end = 0.0
    for (d in timed.sortedBy { it.time }) {
        if (out.isEmpty() || d.time >= end) out += mutableListOf(d) else out.last() += d
        end = max(end, d.last + d.course!!.over * MINUTE)
    }
    return out
}

fun stackPieces(ds: List<ChartDose>, x: (Double) -> Float, y: (Double) -> Float): List<Piece> {
    // Something with no timing known (a substance of the reader's own) has a mark on the baseline and no curve.
    // Each stretch is drawn by itself, so nothing is drawn along the baseline between one and the next.
    return runs(ds.filter { it.course != null }).flatMap { run ->
        if (run.size == 1 && run[0].until == null) return@flatMap curvePieces(run[0], x, y)
        val (a, b) = stackSpan(run)
        val n = 240
        val pts = (0..n).map { k ->
            val t = a + (b - a) * k / n
            x(t) to y(run.sumOf { levelAt(it, t) })
        }
        (1..n).map { Piece.Line(pts[it - 1].first, pts[it - 1].second, pts[it].first, pts[it].second) }
    }
}

fun stackTop(doses: List<ChartDose>): Double {
    var top = 1.0
    for (ds in stacks(doses)) for (run in runs(ds.filter { it.course != null })) {
        if (run.size < 2) continue
        val (a, b) = stackSpan(run)
        for (k in 0..240) {
            val t = a + (b - a) * k / 240
            top = max(top, run.sumOf { levelAt(it, t) })
        }
    }
    return top
}

fun stackEnd(ds: List<ChartDose>): Double? = if (ds.any { it.course != null }) stackSpan(ds).second else null

fun stackStage(ds: List<ChartDose>, at: Double): String {
    val stages = ds.filter { it.course != null && at >= it.time }.map {
        // A dose taken over a while is read from its middle.
        val m = (at - (it.time + it.last) / 2.0) / MINUTE
        val c = it.course!!
        if (m < c.firstEffects) "starting" else if (m < c.peakStart) "coming up" else if (m < c.peakEnd) "peak" else if (m < c.over) "wearing off" else "over"
    }
    if (stages.isEmpty()) return "none"
    for (s in listOf("peak", "coming up", "wearing off", "starting")) if (s in stages) return s
    return "over"
}

/** The clock times under a session's chart: when it began, then whole hours that keep clear of it. */
fun clockTimes(night: Night, plotW: Float, x: (Double) -> Float, spacing: Float = 64f, gap: Float = 56f): List<Long> {
    val room = max(2, floor(plotW / spacing).toInt())
    val every = listOf(30, 60, 120, 180, 240, 360, 720).map { it * MINUTE }.firstOrNull { (night.end - night.start) / it.toDouble() <= room } ?: (720 * MINUTE)
    val c = Calendar.getInstance()
    c.timeInMillis = night.start
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    val ticks = mutableListOf<Long>()
    var t = c.timeInMillis
    while (t <= night.end) {
        if (t >= night.start) ticks += t
        t += every
    }
    val x0 = x(night.first.toDouble())
    return listOf(night.first) + ticks.filter { abs(x(it.toDouble()) - x0) > gap }
}

/* ── dose bands (lib/doseBands.ts) ────────────────────────────────────── */

private val RECREATIONAL = Regex("PsychonautWiki|TripSit|FreeODwiki")
fun isRecreational(source: String?) = RECREATIONAL.containsMatchIn(source ?: "")

/** Where Extreme begins: a level the site adds, at twice where Heavy does. */
fun extremeFrom(row: DoseRow): Double? {
    val heavy = row.seg("heavy") ?: return null
    if (row.says != null || !isRecreational(row.source)) return null
    return if (row.heavy?.endsWith("+") == true) heavy.first * 2 else max(heavy.first * 2, heavy.second)
}

private fun niceStep(span: Double): Double {
    val raw = span / 80
    val p = Math.pow(10.0, floor(Math.log10(raw)))
    val n = raw / p
    return (if (n < 1.5) 1 else if (n < 3.5) 2 else if (n < 7.5) 5 else 10) * p
}

fun stepOf(row: DoseRow, lo: Double, hi: Double): Double {
    val common = row.seg("common")
    val bySpan = niceStep((row.domain?.getOrNull(1) ?: hi) - lo)
    fun places10(n: Double) = Math.pow(10.0, -(num(n).substringAfter('.', "").length).toDouble())
    return if (common != null) min(bySpan, max(niceStep(common.first / 60 * 80), min(places10(common.first), places10(common.second)))) else bySpan
}
