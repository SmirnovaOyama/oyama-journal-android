package uk.mahiro.journal.outside

import kotlinx.serialization.Serializable
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.MINUTE
import uk.mahiro.journal.core.Session
import uk.mahiro.journal.core.Vault
import uk.mahiro.journal.core.chartDoses
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.peopleOf
import uk.mahiro.journal.core.sessionEnd
import uk.mahiro.journal.core.sessionName
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.stackEnd
import uk.mahiro.journal.core.stackStage
import uk.mahiro.journal.core.stacks
import uk.mahiro.journal.core.substancesOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.stageWord

/* The session going on, as it's shown outside the app: in a notification
   that stays while it lasts (a Live Update on Android 16, the nearest
   thing to the Dynamic Island) and on the home screen.

   It's worked out once, while the journal is open, for the whole rest of
   the night: what the notification says from each moment where something
   changes until everything is over. The notification is then moved on by
   alarms that carry it, so nothing has to read the journal again, and
   nothing of it is written anywhere: with the lock on, the journal can't
   be read in the background, and isn't. With the lock on, too, nothing
   shown outside the app says what was taken. */

/** What's said from one moment on. */
@Serializable
class Frame(val at: Long, val lines: List<String>, val stage: String)

/** The rest of the night, worked out. */
@Serializable
class Plan(
    val session: String,
    val title: String,
    val start: Long,
    val end: Long,
    val frames: List<Frame>,
    /** Whether it says what was taken. Not with the lock on. */
    val named: Boolean,
) {
    fun frameAt(t: Long): Frame = frames.lastOrNull { it.at <= t } ?: frames.first()

    /** When what's said next changes, or the bar is due to move on: whichever comes first. */
    fun nextAfter(t: Long): Long? {
        if (t >= end) return null
        val change = frames.firstOrNull { it.at > t }?.at ?: end
        return minOf(change, t + TICK, end)
    }

    companion object {
        /** How often the bar moves on between changes. */
        const val TICK = 10 * MINUTE
    }
}

/** The session still going on, if there is one. Blocking: it reads the catalogue. */
fun liveSession(now: Long): Pair<Session, Long>? {
    val s = sessionsOf(Journal.data.ingestions).firstOrNull() ?: return null
    val details = substancesOf(s).associateWith { Catalogue.detail(it) }
    val end = sessionEnd(s, details)
    return if (now >= end) null else s to end
}

/** The doses a session's chart draws for the one it's about. Blocking. */
fun liveDoses(s: Session): List<ChartDose> {
    val details = substancesOf(s).associateWith { Catalogue.detail(it) }
    return chartDoses(s, details, peopleOf(s).first())
}

/** Each substance's line at a moment, as the journal's Overview says it. */
fun linesAt(doses: List<ChartDose>, t: Long): List<String> = stacks(doses).mapNotNull { ds ->
    val end = stackEnd(ds) ?: return@mapNotNull null
    val d = ds.last()
    if (t >= end) tr("{0} is over", d.label) else tr("{0}: {1}, ends around {2}", d.label, stageWord(ds, t.toDouble()), clockOf(end.toLong()))
}

/** The night as a whole at a moment: the strongest stage anything in it is at. */
fun stageAt(doses: List<ChartDose>, t: Long): String = stackStage(doses, t.toDouble())

/** Where a stage's words are needed without saying what it's of. */
fun stageSaid(stage: String): String = tr(
    when (stage) {
        "starting" -> "starting"
        "coming up" -> "coming up"
        "peak" -> "at its peak"
        "wearing off" -> "wearing off"
        "none" -> "not taken yet"
        else -> "over"
    },
)

/** The line said when it mustn't say what was taken. */
fun unnamedLine(stage: String, end: Long): String = tr("{0}: {1}, ends around {2}", tr("Session"), stageSaid(stage), clockOf(end))

/** Every moment something in the night changes: a dose taken, a stage begun, a substance over. */
private fun changes(doses: List<ChartDose>, from: Long, to: Long): List<Long> {
    val out = sortedSetOf<Long>()
    for (d in doses) {
        out += d.time
        val c = d.course ?: continue
        val mid = (d.time + d.last) / 2.0
        for (m in listOf(c.firstEffects, c.peakStart, c.peakEnd, c.over)) out += (mid + m * MINUTE).toLong()
    }
    for (ds in stacks(doses)) stackEnd(ds)?.let { out += it.toLong() }
    // Within a minute of each other is the same moment.
    val kept = mutableListOf<Long>()
    for (t in out) if (t in (from + 1)..to && (kept.isEmpty() || t - kept.last() >= MINUTE)) kept += t
    return kept
}

/** The rest of the night, from now. Null when nothing is going on. Blocking. */
fun planNow(now: Long = System.currentTimeMillis()): Plan? {
    val (s, end) = liveSession(now) ?: return null
    val doses = liveDoses(s)
    val named = !Vault.on
    val start = minOf(s.start, doses.minOfOrNull { it.time } ?: s.start)

    // From now: what's said, and again at each change.
    val frames = (listOf(now) + changes(doses, now, end)).map { t ->
        val stage = stageAt(doses, t)
        val lines = if (named) linesAt(doses, t).ifEmpty { listOf(unnamedLine(stage, end)) } else listOf(unnamedLine(stage, end))
        Frame(t, lines, stage)
    }

    return Plan(
        session = s.id,
        title = if (named) sessionName(s) else tr("Session"),
        start = start,
        end = end,
        frames = frames,
        named = named,
    )
}
