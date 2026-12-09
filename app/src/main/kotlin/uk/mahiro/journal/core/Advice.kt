package uk.mahiro.journal.core

import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* What the journal says back about a night (lib/advice.ts, and the parts
   of pages/Journal.tsx and components/IngestionForm.tsx that read it):
   when a session is over, the doses as a chart draws them, and the
   warnings a new dose is met with. */

const val DAY = 24 * 3_600_000L

/** When everything in a session has ended, each by its own route or the longest any route lasts. */
fun sessionEnd(s: Session, details: Map<String, Detail?>): Long = s.ingestions.maxOf { i ->
    val c = courseFor(details[i.substance]?.durationRows, i.route)
    // A level worked out from the half-life can run for days: it doesn't
    // hold a session open past 12 hours.
    val over = if (c == null) 360.0 else if (c.course.fromHalfLife) min(c.course.over, 720.0) else c.course.over
    i.t + (over * MINUTE).toLong()
}

fun sessionOver(s: Session, details: Map<String, Detail?>, t: Long) = t >= sessionEnd(s, details)

/** A session's doses as its chart draws them: each against its own common dose. */
fun chartDoses(s: Session, details: Map<String, Detail?>): List<ChartDose> = s.ingestions.map { i ->
    val d = details[i.substance]
    val row = d?.doseRows?.firstOrNull { it.roa == i.route }
    val common = row?.seg("common")
    // In the row's own unit: 0.1 mg of LSD is 100 µg against its µg doses.
    val amount = if (i.dose != null && row != null) convertAmount(i.dose, i.unit, row.unit) else null
    ChartDose(
        id = i.id,
        time = i.t,
        course = courseFor(d?.durationRows, i.route)?.course,
        strength = if (amount != null && common != null) amount / ((common.first + common.second) / 2) else 1.0,
        group = i.substance,
        label = d?.let { nameOf(it) } ?: i.name,
        colorIndex = Journal.colorIndex(i.substance),
        category = d?.category,
        wording = wordingOf(d),
    )
}

/** The name a logged dose goes by: the catalogue's, or as it was written. */
fun nameOf(i: Ingestion): String = Catalogue.byId[i.substance]?.let { nameOf(it) } ?: i.name.ifEmpty { i.substance }

fun substancesOf(s: Session): List<String> = s.ingestions.map { it.substance }.distinct()

fun sessionName(s: Session): String = phraseList(substancesOf(s).map { id -> nameOf(s.ingestions.first { it.substance == id }) })

/** Today, Yesterday, or the day as the reader's language writes it. */
fun dayLabel(t: Long): String {
    val d = Calendar.getInstance().apply { timeInMillis = t }
    val today = Calendar.getInstance()
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (same(d, today)) return tr("Today")
    val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (same(d, yesterday)) return tr("Yesterday")
    val skeleton = if (d.get(Calendar.YEAR) != today.get(Calendar.YEAR)) "yMMMEd" else "MMMEd"
    return java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Words.locale, skeleton), Words.locale).format(d.time)
}

/** How long ago, in the journal's words. */
fun since(t: Long, now: Long): String {
    val m = max(0, ((now - t) / 60_000.0).roundToInt())
    if (m < 1) return tr("just now")
    return if (m < 60 * 48) formatMinutes(m.toDouble()) else tr("{0} days", (m / 1440.0).roundToInt())
}

/* ── paracetamol ────────────────────────────────────────────────────────
   Cold medicines carry it beside what they're taken for, and it is the
   part that does the lasting harm. The NHS's limit for an adult is 4 g in
   24 hours. */

const val PARACETAMOL = "apap"
const val PARACETAMOL_DAY_MG = 4000.0
val PARACETAMOL_SOURCE = NamedLink(name = "NHS", url = "https://www.nhs.uk/medicines/paracetamol-for-adults/how-and-when-to-take-paracetamol-for-adults/")

/** Paracetamol logged in the 24 hours up to `time`, in mg. */
fun paracetamolMg(list: List<Ingestion>, time: Long, skipId: String?): Double =
    list.filter { it.substance == PARACETAMOL && it.id != skipId && it.t <= time && it.t > time - DAY }.sumOf { i -> i.dose?.let { convertAmount(it, i.unit, "mg") } ?: 0.0 }

fun gramsText(mg: Double) = if (mg >= 1000) "${fmtAmount(mg / 1000)} g" else "${fmtAmount(mg)} mg"

/* ── what a new dose is met with ──────────────────────────────────────── */

class LogWarning(val text: String, val danger: Boolean, val source: NamedLink? = null)

/** The doses a new one at `time` is weighed against: the day around it. */
fun recentTo(list: List<Ingestion>, time: Long, editing: String?): List<Ingestion> =
    list.filter { it.id != editing && kotlin.math.abs(time - it.t) < DAY && it.t <= time + 3_600_000L }

/**
 * Said before a dose is logged: too much paracetamol in a day, the same
 * thing taken again while it's still at work, and anything from the last
 * day it mixes badly with, one line for each verdict.
 */
fun logWarnings(
    key: String,
    entry: Entry?,
    detail: Detail?,
    dose: Double?,
    unit: String,
    time: Long,
    editing: String?,
    others: Map<String, Detail?>,
): List<LogWarning> {
    val out = ArrayList<LogWarning>()
    val all = Journal.data.ingestions
    if (key == PARACETAMOL) {
        val mine = dose?.let { convertAmount(it, unit.ifEmpty { "mg" }, "mg") } ?: 0.0
        val total = paracetamolMg(all, time, editing) + mine
        if (total > PARACETAMOL_DAY_MG) {
            out += LogWarning(
                tr("With this dose, you’d have {0} of paracetamol in 24 hours, more than the 4 g limit for adults. Too much can damage your liver. Get medical advice now.", gramsText(total)),
                danger = true,
                source = PARACETAMOL_SOURCE,
            )
        }
    }
    if (entry == null) return out
    val recent = recentTo(all, time, editing)
    // The same substance again.
    val same = recent.filter { it.substance == entry.id && it.t <= time }.maxByOrNull { it.t }
    if (same != null) {
        val ago = max(1, ((time - same.t) / 60_000.0).roundToInt()).toDouble()
        // By the route it was taken; if that isn't documented, the longest
        // any route lasts, and the warning says so.
        val c = courseFor(detail?.durationRows, same.route)
        val amount = if (same.dose != null) " (${doseText(same.dose, same.unit, same.estimate)})" else ""
        out += LogWarning(
            when {
                c != null && ago < c.course.over && c.exact ->
                    tr("You took {0}{1} {2} ago. It usually lasts {3}, so another dose adds to what’s still active.", nameOf(entry), amount, formatMinutes(ago), formatMinutes(c.course.over))
                c != null && ago < c.course.over ->
                    tr("You took {0}{1} {2} ago. There’s no data on how long it lasts by this route; by other routes, up to {3}. Another dose may add to what’s still active.", nameOf(entry), amount, formatMinutes(ago), formatMinutes(c.course.over))
                else -> tr("You took {0}{1} {2} ago.", nameOf(entry), amount, formatMinutes(ago))
            },
            danger = false,
        )
    }
    // Anything else from the last day it mixes badly with.
    val seen = HashSet<String>()
    val pairs = ArrayList<PairResult>()
    for (i in recent) {
        val other = Catalogue.byId[i.substance] ?: continue
        if (other.id == entry.id || !seen.add(other.id)) continue
        pairs += checkPair(entry, other, detail, others[other.id], Catalogue.matrix)
    }
    // One line for each verdict, naming everything it holds: five things
    // that each want care are one warning, not five saying the same.
    pairs.filter { rank(it.verdict) >= rank("Caution") }.sortedByDescending { rank(it.verdict) }.groupBy { it.verdict }.forEach { (verdict, ps) ->
        val v = VERDICT.getValue(verdict)
        out += LogWarning(tr("{0} with {1}, taken in the last 24 hours. {2}", tr(v.label), phraseList(ps.map { nameOf(it.b) }), tr(v.meaning)), danger = v.tone == "danger")
    }
    return out
}
