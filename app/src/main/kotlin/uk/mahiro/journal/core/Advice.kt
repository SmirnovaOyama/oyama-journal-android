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
    i.last + ((over + stomachDelay(i)) * MINUTE).toLong()
}

fun sessionOver(s: Session, details: Map<String, Detail?>, t: Long) = t >= sessionEnd(s, details)

/** Everyone a session holds doses of: the reader (null) first when they took any, then the others by name. */
fun peopleOf(s: Session): List<String?> {
    val others = s.ingestions.mapNotNull { it.who }.distinct().sorted()
    return if (others.isEmpty() || s.ingestions.any { it.who == null }) listOf<String?>(null) + others else others
}

/** What the one a session is first about took in it: the reader, or with none of the reader's doses, the first other. One person's mix, never two people's. */
fun leadSubstances(s: Session): List<String> = s.ingestions.takenBy(peopleOf(s).first()).map { it.substance }.distinct()

/** One person's doses in a session as a chart draws them, each against its own common dose: the reader's for null. */
fun chartDoses(s: Session, details: Map<String, Detail?>, who: String? = null): List<ChartDose> = s.ingestions.takenBy(who).map { i ->
    val d = details[i.substance]
    val row = d?.doseRows?.firstOrNull { it.roa == i.route }
    val common = row?.seg("common")
    // In the row's own unit: 0.1 mg of LSD is 100 µg against its µg doses.
    val amount = if (i.dose != null && row != null) convertAmount(i.dose, i.unit, row.unit) else null
    ChartDose(
        id = i.id,
        time = i.t,
        course = courseFor(d?.durationRows, i.route)?.course?.later(stomachDelay(i)),
        strength = if (amount != null && common != null) amount / ((common.first + common.second) / 2) else 1.0,
        group = i.substance,
        label = d?.let { nameOf(it) } ?: i.name,
        colorIndex = Journal.colorIndex(i.substance),
        category = d?.category,
        wording = wordingOf(d),
        until = i.end?.toLong()?.takeIf { it > i.t },
    )
}

/** A session's own doses, or with none of the reader's in it, everyone's. */
private fun namedIn(s: Session): List<Ingestion> = s.ingestions.own().ifEmpty { s.ingestions }

/** The name a logged dose goes by: the catalogue's, or as it was written. */
fun nameOf(i: Ingestion): String = Catalogue.byId[i.substance]?.let { nameOf(it) } ?: i.name.ifEmpty { i.substance }

fun substancesOf(s: Session): List<String> = s.ingestions.map { it.substance }.distinct()

fun sessionName(s: Session): String = namedIn(s).let { own -> phraseList(own.map { it.substance }.distinct().map { id -> nameOf(own.first { it.substance == id }) }) }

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

/** A logged dose's amount as it's written: 100 mg, ~100 mg, 100±10 mg. */
fun amountText(i: Ingestion): String =
    if (i.dose != null && i.sd != null && i.sd > 0) "${fmtDose(i.dose)}±${fmtDose(i.sd)} ${unitText(i.unit)}" else doseText(i.dose, i.unit, i.estimate)

/** When a dose was taken: 21:30, or 21:30–22:10 when it took a while. */
fun clockSpan(i: Ingestion): String = if (i.end != null && i.last > i.t) "${clockOf(i.t)}–${clockOf(i.last)}" else clockOf(i.t)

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

/* ── how long a drug stays ──────────────────────────────────────────────
   Some drugs are still at work long after a day: an antidepressant with a
   half-life of days, an MAOI whose effect outlasts the drug itself. A dose
   stays in reckoning for five half-lives, for a day at the least and three
   weeks at the most; where a label gives a longer wait, the label's. */

const val LINGER_DAYS = 35
private const val HOUR = 3_600_000L
private val HALF_SPAN = Regex("""(\d+(?:\.\d+)?)(?:\s*[–-]\s*(\d+(?:\.\d+)?))?\)?\s*(minutes?|mins?|hours?|hrs?|h|days?|d|weeks?)\b""", RegexOption.IGNORE_CASE)

/** The first half-life a line gives, at its upper end, in hours. */
fun halfLifeHours(says: String?): Double? {
    val m = says?.let { HALF_SPAN.find(it) } ?: return null
    val v = m.groupValues[2].ifEmpty { m.groupValues[1] }.toDoubleOrNull() ?: return null
    val u = m.groupValues[3].lowercase()
    val k = when { u.startsWith("min") -> 1 / 60.0; u[0] == 'h' -> 1.0; u[0] == 'd' -> 24.0; u[0] == 'w' -> 168.0; else -> return null }
    return v * k
}

/** Waits a label gives that the half-life wouldn't, in days. */
private val WAITS = mapOf("fluoxetine" to 35, "phenelzine" to 14, "isocarboxazid" to 14, "tranylcypromine" to 14, "selegiline" to 14, "iproniazid" to 14, "nialamide" to 14, "pargyline" to 14)

fun lingerHours(id: String, detail: Detail?): Double {
    WAITS[id]?.let { return it * 24.0 }
    val half = halfLifeHours(detail?.halfLife) ?: return 24.0
    return min(21 * 24.0, max(24.0, half * 5))
}

/** Substances logged more than a day and less than LINGER_DAYS before `time`. */
fun olderThanDay(list: List<Ingestion>, time: Long, skip: String?): List<String> =
    list.filter { it.id != skip && time - it.t > DAY && time - it.t <= LINGER_DAYS * DAY }.map { it.substance }.distinct()

/** The doses logged more than a day before `time` whose drug may still be at work then: the latest of each substance. */
fun lingering(list: List<Ingestion>, details: Map<String, Detail?>, time: Long, skip: String?): List<Ingestion> {
    val latest = LinkedHashMap<String, Ingestion>()
    for (i in list) {
        if (i.id == skip) continue
        val ago = time - i.t
        if (ago <= DAY || ago > LINGER_DAYS * DAY) continue
        if (ago >= lingerHours(i.substance, details[i.substance]) * HOUR) continue
        val had = latest[i.substance]
        if (had == null || had.t < i.t) latest[i.substance] = i
    }
    return latest.values.toList()
}

/** The night a dose at `time` would belong to. */
fun nightOf(list: List<Ingestion>, time: Long, skip: String?): List<Ingestion> {
    val probe = Ingestion(id = "\u0000probe", substance = "", time = time.toDouble())
    val s = sessionsOf(list.filter { it.id != skip } + probe).firstOrNull { x -> x.ingestions.any { it.id == probe.id } }
    return s?.ingestions?.filter { it.id != probe.id } ?: emptyList()
}

/** How much of a substance the night already holds, in `unit`. */
fun nightTotal(list: List<Ingestion>, substance: String, time: Long, unit: String, skip: String?): Double =
    nightOf(list, time, skip).filter { it.substance == substance }.sumOf { i -> i.dose?.let { convertAmount(it, i.unit, unit) } ?: 0.0 }

/** When a substance was last taken on a night before this one, or null. */
fun lastNightOf(list: List<Ingestion>, substance: String, time: Long, skip: String?): Long? {
    val tonight = nightOf(list, time, skip).map { it.id }.toSet()
    return list.filter { it.substance == substance && it.id != skip && it.id !in tonight && it.t < time }.maxOfOrNull { it.t }
}

/* ── what a new dose is met with ──────────────────────────────────────── */

class LogWarning(val text: String, val danger: Boolean, val source: NamedLink? = null)

/** The doses a new one at `time` is weighed against: the day around it. */
fun recentTo(list: List<Ingestion>, time: Long, editing: String?): List<Ingestion> =
    list.filter { it.id != editing && kotlin.math.abs(time - it.t) < DAY && it.t <= time + 3_600_000L }

/**
 * Said before a dose is logged: too much paracetamol in a day, the same
 * thing taken again while it's still at work, and anything from the last
 * day it mixes badly with, one line for each verdict.
 *
 * A dose logged for someone else (`who`) is weighed against what that
 * person took, not the reader: the reader's limits and daily medicines
 * are the reader's alone.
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
    who: String? = null,
): List<LogWarning> {
    val out = ArrayList<LogWarning>()
    val all = Journal.data.ingestions.takenBy(who)
    val shown = entry?.let { nameOf(it) } ?: key
    // The limits set while sober, said back.
    val limit = if (who == null) Person.limit(key) else null
    if (limit?.max != null && limit.unit != null) {
        val mine = dose?.let { convertAmount(it, unit.ifEmpty { limit.unit }, limit.unit) } ?: 0.0
        val total = nightTotal(all, key, time, limit.unit, editing) + mine
        if (total > limit.max) out += LogWarning(tr("Your limit for {2} is {0} {1} per session. With this dose, you’d be at {3} {1}.", fmtAmount(limit.max), unitText(limit.unit), shown, fmtAmount(total)), danger = false)
    }
    if (limit?.gap != null) {
        val last = lastNightOf(all, key, time, editing)
        if (last != null && time - last < limit.gap * DAY)
            out += LogWarning(tr("You set {0} days between sessions of {1}. The last was {2} ago.", limit.gap, shown, formatMinutes(max(1.0, ((time - last) / 60_000.0).roundToInt().toDouble()))), danger = false)
    }
    if (key == PARACETAMOL && Features.on("paracetamol")) {
        val mine = dose?.let { convertAmount(it, unit.ifEmpty { "mg" }, "mg") } ?: 0.0
        val total = paracetamolMg(all, time, editing) + mine
        if (total > PARACETAMOL_DAY_MG) {
            out += LogWarning(
                if (who != null) tr("With this dose, {1} would have {0} of paracetamol in 24 hours, more than the 4 g limit for adults. Too much can damage the liver. Get medical advice now.", gramsText(total), who)
                else tr("With this dose, you’d have {0} of paracetamol in 24 hours, more than the 4 g limit for adults. Too much can damage your liver. Get medical advice now.", gramsText(total)),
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
                who != null && c != null && ago < c.course.over ->
                    tr("{4} took {0}{1} {2} ago. It can last {3}, so another dose adds to what’s still active.", nameOf(entry), amount, formatMinutes(ago), formatMinutes(c.course.over), who)
                who != null -> tr("{3} took {0}{1} {2} ago.", nameOf(entry), amount, formatMinutes(ago), who)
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
    // A medicine taken every day counts as taken today. Then what was logged days ago and may still be at work.
    val further = ArrayList<Pair<PairResult, Long?>>()
    if (who == null) for ((id, _) in Person.medicines) {
        val other = Catalogue.byId[id] ?: continue
        if (other.id == entry.id || !seen.add(other.id)) continue
        further += checkPair(entry, other, detail, others[other.id], Catalogue.matrix) to null
    }
    // And what's taken without being logged: the reader said so once, so it's checked every time.
    val unlogged = ArrayList<PairResult>()
    if (who == null) for (other in habitEntries()) {
        if (other.id == entry.id || !seen.add(other.id)) continue
        unlogged += checkPair(entry, other, detail, others[other.id], Catalogue.matrix)
    }
    if (Features.on("lingering")) for (i in lingering(all, others, time, editing)) {
        val other = Catalogue.byId[i.substance] ?: continue
        if (other.id == entry.id || !seen.add(other.id)) continue
        further += checkPair(entry, other, detail, others[other.id], Catalogue.matrix) to ((time - i.t) / 60_000)
    }
    further.filter { rank(it.first.verdict) >= rank("Caution") }.sortedByDescending { rank(it.first.verdict) }.forEach { (p, ago) ->
        val v = VERDICT.getValue(p.verdict)
        out += LogWarning(
            if (ago == null) tr("{0} with {1}, which you take every day. {2}", tr(v.label), nameOf(p.b), tr(v.meaning))
            else tr("{0} with {1}, taken {2} ago and probably still active. {3}", tr(v.label), nameOf(p.b), formatMinutes(ago.toDouble()), tr(v.meaning)),
            danger = v.tone == "danger",
        )
    }
    unlogged.filter { rank(it.verdict) >= rank("Caution") }.sortedByDescending { rank(it.verdict) }.groupBy { it.verdict }.forEach { (verdict, ps) ->
        val v = VERDICT.getValue(verdict)
        out += LogWarning(tr("{0} with {1}, which you take without logging. {2}", tr(v.label), phraseList(ps.map { nameOf(it.b) }), tr(v.meaning)), danger = v.tone == "danger")
    }
    return out
}

/* ── last time ──────────────────────────────────────────────────────── */

class LastTime(val session: Session, val note: String?, val rating: String?, val title: String?, val doseNotes: List<String>, val doses: List<Ingestion>)

/** The last night `substance` was taken that has something written about
 *  it, before the night a dose at `time` would belong to. */
fun lastTime(data: JournalData, substance: String, time: Long): LastTime? {
    for (s in sessionsOf(data.ingestions)) {
        if (s.end >= time - SESSION_GAP) continue
        val doses = s.ingestions.filter { it.who == null && it.substance == substance }
        if (doses.isEmpty()) continue
        val meta = data.meta[s.id]
        val doseNotes = doses.mapNotNull { it.note?.trim()?.ifEmpty { null } }
        val note = meta?.note?.trim()?.ifEmpty { null }
        if (note == null && doseNotes.isEmpty()) continue
        return LastTime(s, note, meta?.rating, meta?.title, doseNotes, doses)
    }
    return null
}
