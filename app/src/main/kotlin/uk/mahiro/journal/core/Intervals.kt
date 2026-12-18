package uk.mahiro.journal.core

/* How often a substance is used and how much a week (the site's
   lib/intervals.ts): what Overview's cards and a substance history's
   Interval and Weekly amount read. A use is a substance's doses less than
   USE_GAP apart, so a redose later the same night isn't a day's gap of
   nought. The last RECENT_WEEKS of the WEEKS shown are set against the weeks
   before them. */

const val WEEKS = 12
const val RECENT_WEEKS = 4
private const val USE_GAP = 12 * 3_600_000L

/** One use: when its first dose was, and its doses added up where all were measured in one unit (null if none was measured). */
class Use(val time: Long, val amount: Double?, val unit: String)

/** A substance's uses, oldest first. */
fun usesOf(list: List<Ingestion>, substance: String): List<Use> {
    class Run(val time: Long, var last: Long, var amount: Double?, var unit: String)
    val out = ArrayList<Run>()
    for (i in list.filter { it.substance == substance }.sortedBy { it.time }) {
        val cur = out.lastOrNull()
        if (cur != null && i.t - cur.last < USE_GAP) {
            cur.last = i.t
            if (i.dose != null && (cur.amount == null || cur.unit == i.unit)) {
                cur.amount = (cur.amount ?: 0.0) + i.dose
                cur.unit = i.unit
            }
        } else out += Run(i.t, i.t, i.dose, i.unit)
    }
    return out.map { Use(it.time, it.amount, it.unit) }
}

/** A use's days since the one before it. */
class Gap(val time: Long, val days: Double)

/** A week: when it starts, its uses and their amount added up. */
class Week(val start: Long, val uses: Int, val amount: Double)

class Trend(
    /** Where the weeks begin: WEEKS weeks before `now`. */
    val from: Long,
    /** The uses in the weeks. */
    val uses: List<Use>,
    /** Each use's days since the one before it (which may be before `from`). */
    val gaps: List<Gap>,
    /** The average gap in the last RECENT_WEEKS, and in the weeks before; null with no gap there. */
    val recent: Double?,
    val before: Double?,
    /** Whether the gaps lately are clearly "shorter" or "longer" than before, or the "same". */
    val change: String,
    /** Each week, oldest first. */
    val weeks: List<Week>,
    /** The unit the amounts are in; "" when they aren't in one unit. */
    val unit: String,
)

private fun mean(xs: List<Double>): Double? = if (xs.isEmpty()) null else xs.sum() / xs.size

fun trendOf(list: List<Ingestion>, substance: String, now: Long): Trend {
    val all = usesOf(list, substance).filter { it.time <= now }
    val from = now - WEEKS * 7 * DAY
    val uses = all.filter { it.time >= from }
    val gaps = all.mapIndexedNotNull { k, u -> if (k > 0 && u.time >= from) Gap(u.time, (u.time - all[k - 1].time) / DAY.toDouble()) else null }
    val split = now - RECENT_WEEKS * 7 * DAY
    val recent = mean(gaps.filter { it.time >= split }.map { it.days })
    val before = mean(gaps.filter { it.time < split }.map { it.days })
    // A quarter shorter or a third longer counts; less than that is noise.
    val change = if (recent == null || before == null) "same" else if (recent < before * 0.75) "shorter" else if (recent > before * 1.33) "longer" else "same"
    val units = uses.filter { it.amount != null }.map { it.unit }.toSet()
    val unit = units.singleOrNull() ?: ""
    val weeks = (0 until WEEKS).map { k ->
        val start = from + k * 7 * DAY
        val ins = uses.filter { it.time >= start && (it.time < start + 7 * DAY || k == WEEKS - 1) }
        Week(start, ins.size, if (unit.isNotEmpty()) ins.sumOf { it.amount ?: 0.0 } else 0.0)
    }
    return Trend(from, uses, gaps, recent, before, change, weeks, unit)
}
