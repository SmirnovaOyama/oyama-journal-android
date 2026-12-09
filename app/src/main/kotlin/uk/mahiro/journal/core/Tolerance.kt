package uk.mahiro.journal.core

import uk.mahiro.journal.gen.AI_TRAITS
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/* How tolerant the doses so far have left someone, as one number over time,
   as the site's lib/tolerance.ts estimates it from the three things the data
   gives: how fast it builds (each day of use adds its share, up to full),
   when it is down to half, and when it is gone. An estimate of a pattern,
   not a measurement of anyone. */

/** ms from full down to half, and down to none; days of use in a row to full (0 at once, null where no number is given). */
data class Tol(val half: Double, val reset: Double, val build: Int?)

/** A level right after a dose. */
data class Step(val t: Long, val level: Double)

const val ASSUMED_BUILD = 14
private const val DAYMS = 86_400_000.0

/** The day a time falls on, counted from 1970 in the reader's own time. */
fun dayNo(t: Long): Long = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

/** The start of a day counted that way. */
fun dayStart(d: Long): Long = LocalDate.ofEpochDay(d).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun clockOf(level: Double, tol: Tol) =
    if (level >= 0.5) ((1 - level) / 0.5) * tol.half else tol.half + ((0.5 - level) / 0.5) * (tol.reset - tol.half)

private fun levelOn(c: Double, tol: Tol) = when {
    c <= 0 -> 1.0
    c < tol.half -> 1 - (0.5 * c) / tol.half
    c < tol.reset -> 0.5 * (1 - (c - tol.half) / (tol.reset - tol.half))
    else -> 0.0
}

/** A level, dt later with nothing taken. */
fun fade(level: Double, dt: Double, tol: Tol) = if (level <= 0) 0.0 else levelOn(clockOf(level, tol) + max(0.0, dt), tol)

/** How long a level takes to fade to a lower one. */
fun untilLevel(level: Double, target: Double, tol: Tol) = if (level <= target) 0.0 else clockOf(target, tol) - clockOf(level, tol)

/** The level right after each dose. A day's first dose adds that day's share; more the same day only bring it back to where that left it. */
fun stepsOf(times: List<Long>, tol: Tol): List<Step> {
    val add = if (tol.build == 0) 1.0 else 1.0 / (tol.build ?: ASSUMED_BUILD)
    val out = ArrayList<Step>()
    var level = 0.0
    var last = 0L
    var day = Long.MIN_VALUE
    var peak = 0.0
    for (t in times.sorted()) {
        val faded = if (out.isNotEmpty()) fade(level, (t - last).toDouble(), tol) else 0.0
        if (dayNo(t) != day) {
            level = min(1.0, faded + add)
            day = dayNo(t)
            peak = level
        } else level = max(faded, peak)
        last = t
        out += Step(t, level)
    }
    return out
}

/** The level at a time: the last dose's, faded since. */
fun levelAt(steps: List<Step>, tol: Tol, t: Long): Double {
    var s: Step? = null
    for (x in steps) {
        if (x.t > t) break
        s = x
    }
    return s?.let { fade(it.level, (t - it.t).toDouble(), tol) } ?: 0.0
}

/** A point of a level line. */
data class LevelPoint(val t: Long, val v: Double)

/** The level from one time to another as points to draw, with each dose's jump and each bend exactly where it is. */
fun seriesOf(steps: List<Step>, tol: Tol, from: Long, to: Long, n: Int = 160): List<LevelPoint> {
    val ts = sortedSetOf<Long>()
    for (i in 0..n) ts += (from + (to - from) * i.toDouble() / n).roundToLong()
    for (s in steps) for (t in listOf(s.t - 1.0, s.t.toDouble(), s.t + untilLevel(s.level, 0.5, tol), s.t + untilLevel(s.level, 0.0, tol)))
        if (t >= from && t <= to) ts += t.roundToLong()
    return ts.map { LevelPoint(it, levelAt(steps, tol, it) * 100) }
}

/** Days of use in a row up to the day t falls on (0 when nothing that day). */
fun runOf(times: List<Long>, t: Long): Int {
    val days = times.map(::dayNo).toSet()
    var n = 0
    var d = dayNo(t)
    while (d in days) {
        n++
        d--
    }
    return n
}

/* ── from a substance's data (components/ToleranceChart.tsx) ─────────── */

private val SPAN = Regex("""([\d.]+)(?:\s*[-–]\s*([\d.]+))?\s*(hour|day|week|month)""", RegexOption.IGNORE_CASE)

/** "1 - 2 weeks", "2.5 months" as milliseconds, the longer end of a range. */
private fun spanMs(s: String?): Double? {
    val m = s?.let { SPAN.find(it) } ?: return null
    val n = (m.groupValues[2].ifEmpty { m.groupValues[1] }).toDoubleOrNull() ?: return null
    val unit = when (m.groupValues[3].lowercase()) { "hour" -> 3_600_000.0; "day" -> DAYMS; "week" -> 7 * DAYMS; else -> 30 * DAYMS }
    return if (n > 0) n * unit else null
}

/** Days of use in a row before tolerance is above half, as the data says it; null where it gives no number. */
fun buildDays(s: String?): Int? {
    if (s == null) return 0
    val t = s.lowercase()
    if ("immediate" in t) return 0
    if (Regex("not").containsMatchIn(t)) return null
    fun unit(u: String) = when (u) { "day" -> 1; "week" -> 7; else -> 30 }
    Regex("""([\d.]+)(?:\s*[-–]\s*([\d.]+))?\s*(day|week|month)""").find(t)?.let { m ->
        return ceil((m.groupValues[2].ifEmpty { m.groupValues[1] }).toDouble() * unit(m.groupValues[3])).toInt()
    }
    Regex("""\b(a couple of|a few|several|a|one)\s+(day|week|month)""").find(t)?.let { m ->
        val n = when (m.groupValues[1]) { "a couple of" -> 2; "a few", "several" -> 3; else -> 1 }
        return n * unit(m.groupValues[2])
    }
    return null
}

fun Tolerance.stage(label: String): String? = milestones?.firstOrNull { it.label == label }?.value

/** How long a dose of this leaves you above half, then some, tolerant, and the days in a row to get above half. */
fun toleranceOf(d: Detail?): Tol? {
    val t = d?.tolerance ?: return null
    val reset = spanMs(t.stage("Baseline") ?: t.reset) ?: return null
    val half = spanMs(t.stage("Half tolerance"))
    return Tol(half = if (half != null && half < reset) half else reset / 2, reset = reset, build = buildDays(t.stage("Full tolerance") ?: t.buildUp))
}

/** Things with caffeine in them share caffeine's tolerance. */
fun activeIngredientOf(id: String): String = if (id != "caffeine" && AI_TRAITS[id]?.contains("caffeine") == true) "caffeine" else id

class ToleranceRow(val id: String, val sources: List<String>, val tol: Tol, val times: List<Long>, val steps: List<Step>) {
    val last: Long get() = times.last()
}

/** Each active ingredient's tolerance from the doses up to `until`, and those whose loaded entry says nothing of it. */
fun toleranceRows(doses: List<Ingestion>, details: Map<String, Detail?>, until: Long): Pair<List<ToleranceRow>, List<String>> {
    val byActive = LinkedHashMap<String, MutableList<Ingestion>>()
    for (d in doses.sortedBy { it.time }) {
        if (d.t > until) continue
        byActive.getOrPut(activeIngredientOf(d.substance)) { mutableListOf() } += d
    }
    val rows = ArrayList<ToleranceRow>()
    val unknown = ArrayList<String>()
    for ((id, own) in byActive) {
        val sources = own.map { it.substance }.distinct()
        val tol = (listOf(id) + sources).firstNotNullOfOrNull { toleranceOf(details[it]) }
        if (tol == null) {
            if (sources.any { details[it] != null }) unknown += id
            continue
        }
        val times = own.map { it.t }
        rows += ToleranceRow(id, sources, tol, times, stepsOf(times, tol))
    }
    return rows.sortedBy { it.times.first() } to unknown
}
