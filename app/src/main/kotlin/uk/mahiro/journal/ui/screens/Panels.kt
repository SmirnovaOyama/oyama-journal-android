@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.ASSUMED_BUILD
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Session
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Tol
import uk.mahiro.journal.core.WeightEntry
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.dataText
import uk.mahiro.journal.core.dayLabel
import uk.mahiro.journal.core.dayNo
import uk.mahiro.journal.core.dayStart
import uk.mahiro.journal.core.doseText
import uk.mahiro.journal.core.fmtDose
import uk.mahiro.journal.core.historyOf
import uk.mahiro.journal.core.levelAt
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.phraseList
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.runOf
import uk.mahiro.journal.core.seriesOf
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.own
import uk.mahiro.journal.core.ownSessions
import uk.mahiro.journal.core.since
import uk.mahiro.journal.core.stage
import uk.mahiro.journal.core.substancesOf
import uk.mahiro.journal.core.toleranceRows
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trNamed
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.core.untilLevel
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Bucket
import uk.mahiro.journal.ui.Disclosure
import uk.mahiro.journal.ui.Facts
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LevelChart
import uk.mahiro.journal.ui.LinearRail
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.ShareBar
import uk.mahiro.journal.ui.StackedBars
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Odometer
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.WhenRow
import uk.mahiro.journal.ui.Zone
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.dateText
import uk.mahiro.journal.ui.dayMonth
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.rememberScrub
import uk.mahiro.journal.ui.scrubbing
import uk.mahiro.journal.ui.tabular
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/* The journal's other tabs, as the site lays them out: what has been taken
   over a stretch of time, how tolerant it is estimated to have left you,
   and body weight. And one substance's history, opened from the stats. */

private const val DAY = 86_400_000L

/** A substance's name: the catalogue's, or as it was logged. */
fun substanceName(id: String): String =
    Catalogue.byId[id]?.let { nameOf(it) } ?: Journal.data.ingestions.lastOrNull { it.substance == id }?.name?.ifEmpty { null } ?: id

private fun zone(): ZoneId = ZoneId.systemDefault()
private fun ms(d: LocalDate) = d.atStartOfDay(zone()).toInstant().toEpochMilli()

/** Sessions per day (the last 30), per month (at least 12) or per year (past two years of months), each shared out among what was in it. */
fun bucketsOf(sessions: List<Session>, range: String, now: Long, color: (String) -> Color, order: List<String>): List<Bucket> {
    data class Span(val start: Long, val end: Long, val label: String, val title: String)
    val spans = ArrayList<Span>()
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone()).toLocalDate()
    val zh = Words.lang != uk.mahiro.journal.core.Lang.En
    if (range == "30") {
        for (k in 29 downTo 0) {
            val d = today.minusDays(k.toLong())
            spans += Span(ms(d), ms(d.plusDays(1)), d.dayOfMonth.toString(), dateText(ms(d), "MMMEd"))
        }
    } else {
        val first = if (range == "365") today.withDayOfMonth(1).minusMonths(11)
        else java.time.Instant.ofEpochMilli(min(now, sessions.minOfOrNull { it.start } ?: now)).atZone(zone()).toLocalDate()
        val months = (today.year - first.year) * 12 + today.monthValue - first.monthValue + 1
        if (months > 24) {
            for (y in first.year..today.year) spans += Span(ms(LocalDate.of(y, 1, 1)), ms(LocalDate.of(y + 1, 1, 1)), y.toString(), y.toString())
        } else {
            for (k in max(months, 12) - 1 downTo 0) {
                val d = today.withDayOfMonth(1).minusMonths(k.toLong())
                val label = if (zh) d.monthValue.toString() else dateText(ms(d), "MMM").take(1)
                spans += Span(ms(d), ms(d.plusMonths(1)), label, dateText(ms(d), "yMMM"))
            }
        }
    }
    return spans.map { sp ->
        val share = LinkedHashMap<String, Double>()
        var total = 0
        val inside = sessions.filter { it.start >= sp.start && it.start < sp.end }
        for (s in inside) {
            val subs = substancesOf(s)
            total++
            // A session counts once, shared out among what was in it.
            for (x in subs) share[x] = (share[x] ?: 0.0) + 1.0 / subs.size
        }
        val parts = order.filter { it in share }.map { Triple(it, share[it]!!, color(it)) }
        val counts = order.map { x -> Triple(x, inside.count { s -> s.ingestions.any { it.substance == x } }, color(x)) }.filter { it.second > 0 }
        Bucket(sp.label, sp.title, parts, total, counts)
    }
}

@Composable
private fun Chevron() = Glyph("chevron-right", 20.dp, m.onSurfaceVariant)

/** A big number with what it counts beside it. */
@Composable
private fun Figure(value: String, about: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        T(value, Type.titleMd.tabular, maxLines = 1)
        T(about, Type.caption, m.onSurfaceVariant)
    }
}

/* ── stats ──────────────────────────────────────────────────────────── */

private class Tally(val name: String) {
    var sessions = 0
    var n = 0
    var sum = 0.0
    var unit = ""
    var mixed = false
    var last = 0L
}

@Composable
fun StatsPanel(now: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    var range by rememberSaveable { mutableStateOf("365") }
    // The reader's own: what someone else took is no part of their figures.
    val all = Journal.data.ingestions.own()
    val days = when (range) { "30" -> 30; "365" -> 365; else -> 0 }
    val from = if (days > 0) now - days * DAY else 0L
    val sessions = remember(all, from, now) { ownSessions(all).filter { it.start >= from && it.start <= now + DAY } }
    val rows = remember(sessions, all, from) {
        val t = LinkedHashMap<String, Tally>()
        for (s in sessions) for (x in substancesOf(s)) t.getOrPut(x) { Tally(substanceName(x)) }.sessions++
        for (i in all) {
            if (i.t < from || i.t > now + DAY) continue
            val r = t[i.substance] ?: continue
            r.n++
            if (i.dose != null) {
                if (r.sum != 0.0 && r.unit != i.unit) r.mixed = true
                r.sum += i.dose
                r.unit = i.unit
            }
            r.last = max(r.last, i.t)
        }
        t.entries.sortedWith(compareByDescending<Map.Entry<String, Tally>> { it.value.sessions }.thenByDescending { it.value.last }).map { it.key to it.value }
    }
    val colors = Journal.data.colors
    val order = rows.map { it.first }
    val buckets = remember(sessions, range, now, order, colors) { bucketsOf(sessions, range, now, { Journal.color(it) }, order) }
    val words = mapOf("30" to "in the last 30 days", "365" to "in the last 12 months", "all" to "in all")

    Column(modifier) {
        Segmented(listOf("30" to tr("30 days"), "365" to tr("12 months"), "all" to tr("All")), range) { range = it }
        Gap(16.dp)
        Block {
            T(tr("Sessions"), Type.smStrong, m.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Odometer(sessions.size.toDouble(), 0, Type.display.tabular)
                T(trNamed("{sessions} {range}", "sessions" to tr(if (sessions.size == 1) "session" else "sessions"), "range" to trSense(words[range]!!, "range")), Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
            }
            StackedBars(
                buckets,
                names = { k -> rows.firstOrNull { it.first == k }?.second?.name ?: k },
                idle = tr(if (range == "30") "One bar per day. Tap a bar for details." else "One bar per month. Tap a bar for details."),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        val top = rows.take(5)
        val most = top.firstOrNull()
        if (most != null) {
            SectionTitle(tr("Most used"))
            Block {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    T(most.second.name, Type.titleMd, modifier = Modifier.weight(1f), maxLines = 1)
                    Molecule(most.first, 44.dp)
                }
                Gap(8.dp)
                for ((k, r) in top) {
                    Row(
                        // The pressed wash reaches a little past the words on both sides, which stay in line with the title.
                        Modifier.layout { measurable, constraints ->
                            val out = 10.dp.roundToPx()
                            val p = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + 2 * out, minWidth = 0))
                            layout(constraints.maxWidth, p.height) { p.place(-out, 0) }
                        }.clip(RoundedCornerShape(10.dp)).clickable { nav.push(Screen.History(k)) }.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        T(r.name, Type.caption, m.onSurfaceVariant, Modifier.width(104.dp), maxLines = 1)
                        ShareBar(r.sessions.toDouble() / most.second.sessions, Journal.color(k), Modifier.weight(1f))
                        T(r.sessions.toString(), Type.caption.tabular, m.onSurfaceVariant, Modifier.width(24.dp))
                    }
                }
            }
        }
        if (rows.isNotEmpty()) {
            SectionTitle(tr("Substances"))
            rows.forEachIndexed { k, (id, r) ->
                Segment(
                    k, rows.size,
                    onClick = { nav.push(Screen.History(id)) },
                    leading = { Molecule(id, 36.dp) },
                    supporting = { T(tr("{0}, last {1}", if (r.sessions == 1) tr("1 session") else tr("{0} sessions", r.sessions), tr("{0} ago", since(r.last, now))), Type.sm) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (r.sum != 0.0 && !r.mixed) T("${fmtDose(r.sum)} ${unitText(r.unit)}", Type.sm.tabular)
                            Chevron()
                        }
                    },
                ) { T(r.name, maxLines = 1) }
            }
        } else {
            Gap(16.dp)
            T(tr("Nothing logged in this period."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp))
        }
    }
}

/* ── one substance's history ────────────────────────────────────────── */

@Composable
fun HistoryScreen(id: String) {
    val nav = LocalNav.current
    val now = rememberNow()
    val all = Journal.data.ingestions
    val doses = remember(all, id) { historyOf(all, id) }
    val name = substanceName(id)
    val sessions = remember(all, id) { ownSessions(all).filter { s -> s.ingestions.any { it.substance == id } } }
    val color = Journal.color(id)
    val measured = doses.filter { it.dose != null }
    val units = measured.map { it.unit }.toSet()
    val routes = doses.map { it.route }.distinct()
    val oneRoute = routes.size == 1
    val sameUnit = if (oneRoute && units.size == 1) units.first() else null
    val total = measured.sumOf { it.dose!! }
    val buckets = remember(sessions, now, color) { bucketsOf(sessions, "365", now, { color }, listOf(id)) }

    Page(
        title = name,
        back = true,
        subtitle = if (doses.size == 1) tr("1 dose") else tr("{0} doses", doses.size),
        actions = {
            if (id in Catalogue.byId) Btn(tr("About"), kind = BtnKind.Text) { nav.push(Screen.Substance(id)) }
        },
    ) {
        if (doses.isEmpty()) {
            item(key = "none") { T(tr("Nothing logged for {0}.", name), Type.sm, m.onSurfaceVariant, Modifier.padding(16.dp)) }
            item(key = "limits") { LimitEditor(id, null) }
            return@Page
        }
        item(key = "figures") {
            Block {
                Row(Modifier.fillMaxWidth()) {
                    val has = sameUnit != null && measured.isNotEmpty()
                    Figure(since(doses.first().t, now), tr("since last dose"), Modifier.weight(1f))
                    Figure(if (has) "${fmtDose(total)} ${unitText(sameUnit!!)}" else sessions.size.toString(), tr(if (has) "in all" else "sessions"), Modifier.weight(1f))
                    Figure(if (has) "${fmtDose(total / measured.size)} ${unitText(sameUnit!!)}" else doses.size.toString(), tr(if (has) "on average" else "doses"), Modifier.weight(1f))
                }
            }
        }
        item(key = "limits") { LimitEditor(id, sameUnit) }
        if (!oneRoute) {
            item(key = "routes") {
                Column {
                    SectionTitle(tr("By route"))
                    routes.forEachIndexed { k, r ->
                        val ds = doses.filter { it.route == r }
                        val ms = ds.filter { it.dose != null }
                        val u = ms.map { it.unit }.toSet().singleOrNull()
                        val sum = ms.sumOf { it.dose!! }
                        val bits = listOfNotNull(
                            if (ds.size == 1) tr("1 dose") else tr("{0} doses", ds.size),
                            u?.let { tr("{0} {1} in all", fmtDose(sum), unitText(it)) },
                            if (u != null && ms.isNotEmpty() && ds.size > 1) tr("{0} {1} on average", fmtDose(sum / ms.size), unitText(u)) else null,
                        )
                        Segment(k, routes.size, trailing = { T(bits.joinToString(tr(", ")), Type.caption.tabular, m.onSurfaceVariant) }) { T(roaName(r)) }
                    }
                    Footnote(tr("Shown separately, because each route absorbs a different amount."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
        item(key = "bars") {
            Column {
                SectionTitle(tr("Sessions in the last 12 months"))
                Block { StackedBars(buckets, names = { name }, idle = tr("One bar per month. Tap a bar for details.")) }
            }
        }
        item(key = "all") { SectionTitle(tr("All doses")) }
        doses.forEachIndexed { k, i ->
            item(key = "dose-" + i.id) {
                val session = sessions.firstOrNull { s -> s.ingestions.any { it.id == i.id } }
                Segment(
                    k, doses.size,
                    onClick = { session?.let { nav.push(Screen.Session(it.id)) } },
                    supporting = { T(roaName(i.route), Type.sm) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            T(doseText(i.dose, i.unit, i.estimate), Type.sm.tabular, if (i.dose != null) m.onSurface else m.onSurfaceVariant)
                            Chevron()
                        }
                    },
                ) { T("${dayLabel(i.t)}, ${clockOf(i.t)}") }
            }
        }
    }
}

private val LIMIT_UNITS = listOf("mg", "μg", "g", "mL", "tabs", "drinks", "puffs")

/** The most of a substance in one session, and the days to leave between two, set while sober. */
@Composable
fun LimitEditor(id: String, usual: String?) {
    if (!uk.mahiro.journal.core.Features.on("limits")) return
    val limit = Person.data.limits[id]
    var max by remember(id) { mutableStateOf(limit?.max?.let { uk.mahiro.journal.core.num(it) } ?: "") }
    var unit by remember(id) { mutableStateOf(limit?.unit ?: usual ?: "mg") }
    var gap by remember(id) { mutableStateOf(limit?.gap?.toString() ?: "") }
    fun save() = Person.setLimit(id, max.replace(',', '.').toDoubleOrNull(), unit, gap.toIntOrNull())
    Column {
        SectionTitle(tr("Limits"))
        Block {
            T(tr("Limits are best set while you’re sober. The dose form warns you when a dose would go over one."), Type.caption, m.onSurfaceVariant)
            Gap(12.dp)
            Field(
                max,
                { v -> if (Regex("""^\d*[.,]?\d*$""").matches(v)) { max = v; save() } },
                tr("Maximum per session"),
                placeholder = tr("No limit"),
                suffix = unitText(unit),
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Gap(8.dp)
            Segmented(listOfNotNull(usual, unit).plus(LIMIT_UNITS).distinct().map { it to unitText(it) }, unit) { unit = it; save() }
            Gap(12.dp)
            Field(
                gap,
                { v -> if (Regex("""^\d*$""").matches(v)) { gap = v; save() } },
                tr("Interval (days)"),
                placeholder = tr("No limit"),
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            val set = Person.data.limits[id]
            if (set != null && (set.max != null || set.gap != null)) Footnote(tr("Set on {0}.", dayMonth(set.at.toLong(), year = true)), Modifier.padding(top = 8.dp))
        }
    }
}

/* ── tolerance ──────────────────────────────────────────────────────── */

@Composable
private fun zones() = listOf(Zone(0.0, c.tierLight), Zone(25.0, c.tierCommon), Zone(50.0, c.tierStrong), Zone(75.0, c.tierHeavy))

private fun zoneOf(z: List<Zone>, pct: Double) = z.lastOrNull { pct >= it.from } ?: z.first()

@Composable
fun TolerancePanel(now: Long, modifier: Modifier = Modifier) {
    val all = Journal.data.ingestions.own()
    val doses = remember(all, now) { all.filter { it.t <= now && it.t >= now - 200 * DAY } }
    val ids = remember(doses) { doses.map { it.substance }.distinct().filter { it in Catalogue.byId } }
    val details = detailsOf(ids)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableStateOf(30) }
    var what by rememberSaveable { mutableStateOf(false) }
    val z = zones()
    if (details == null) return
    val (built, unknown) = remember(doses, details, now) { toleranceRows(doses, details, now) }
    val rows = remember(built, now) {
        built.map { it to levelAt(it.steps, it.tol, now) }
            .filter { (r, l) -> l > 0 || r.last >= now - 90 * DAY }
            .sortedWith(compareByDescending<Pair<uk.mahiro.journal.core.ToleranceRow, Double>> { it.second }.thenByDescending { it.first.last })
    }
    val pick = rows.firstOrNull { it.first.id == picked } ?: rows.firstOrNull()
    Column(modifier) {
        if (pick == null) {
            T(
                if (unknown.isNotEmpty()) tr("No tolerance is documented for {0}.", phraseList(unknown.map(::substanceName))) else tr("Nothing logged in this period."),
                Type.sm, m.onSurfaceVariant, Modifier.padding(16.dp),
            )
            return@Column
        }
        val (r, rawLevel) = pick
        val longest = 90
        val past = remember(r, now) { seriesOf(r.steps, r.tol, now - longest * DAY, now, 480) }
        val ahead = remember(r, now) { seriesOf(r.steps, r.tol, now, now + 30 * DAY, 180) }
        // The rail and the wording glide with the level; the number rolls to it on its reels.
        val level by animateFloatAsState(rawLevel.toFloat(), Motion.settle(), label = "level")
        val pct = (rawLevel * 100).roundToInt()
        val run = max(runOf(r.times, now), runOf(r.times, now - DAY))

        if (rows.size > 1) {
            Block {
                rows.forEach { (x, l) ->
                    val sel = x.id == r.id
                    val dim by animateFloatAsState(if (sel) 1f else 0.5f, Motion.effects(), label = "dim")
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { picked = x.id }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        T(substanceName(x.id), if (sel) Type.smStrong else Type.sm, if (sel) m.onSurface else m.onSurfaceVariant, Modifier.width(88.dp), maxLines = 1)
                        ShareBar(l, zoneOf(z, l * 100).color, Modifier.weight(1f).alpha(dim))
                        T("${(l * 100).roundToInt()}%", Type.sm.tabular, if (sel) m.onSurface else m.onSurfaceVariant, Modifier.width(44.dp))
                    }
                }
            }
            Gap(12.dp)
        }

        Block {
            T(tr("Estimated tolerance"), Type.sm, m.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Odometer(pct.toDouble(), 0, Type.display.tabular)
                T("%", Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.weight(1f))
                if (run > 0) T("${tr("Streak")} ${if (run == 1) tr("1 day") else tr("{0} days", run)}", Type.sm.tabular, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
            }
            val status = tr(if (level > 0.5) "Above half" else if (level >= 0.005) "Some left" else "Back to normal")
            LinearRail(level * 100.0, 0.0..100.0, 50.0..100.0, status, zoneOf(z, pct.toDouble()).color, z, Modifier.padding(top = 16.dp))
            MoreToggle(tr("What tolerance means"), what, Modifier.padding(top = 4.dp)) { what = !what }
            Disclosure(what) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (line in listOf(
                        "Tolerance is a reduced response to the same dose after repeated or continued exposure to a substance, so that a higher dose is needed for the original effect. It arises from pharmacodynamic adaptation, such as receptor downregulation and desensitisation, and from pharmacokinetic adaptation, such as induction of metabolising enzymes.",
                        "The higher the tolerance, the weaker the effect of a given dose and the larger the dose needed for the original effect. The lower the tolerance, the more sensitive the body is to the substance and the closer the effect of a given dose is to that of first use.",
                        "Tolerance does not develop at the same rate for every effect. Tolerance to the subjective effects may not be matched by tolerance to the toxic ones, so raising the dose narrows the margin of safety.",
                        "Tolerance recedes with abstinence, after which the previous dose can cause an overdose.",
                        "The percentage here is an estimate derived from published data, where 0% denotes no tolerance and 100% full tolerance. It is not an individual measurement.",
                    )) T(tr(line), Type.sm)
                }
            }
        }

        SectionTitle(tr("Tolerance (predicted)"))
        Block {
            Segmented(listOf(7 to tr("{0} d", 7), 30 to tr("{0} d", 30), 90 to tr("{0} d", 90)), range) { range = it }
            LevelChart(
                past = past, ahead = ahead, now = now,
                from = now - range * DAY, to = now + max(7, range / 3) * DAY,
                unit = "%", decimals = 0, max = 100.0, zones = z,
                aheadNote = tr("if nothing more is taken"),
                label = tr("Estimated tolerance over time; press and slide along it to read it"),
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        if (rawLevel > 0) {
            SectionTitle(tr("Recovery"))
            Block { Recovery(max(0.005, level.toDouble()), r.tol, now, z) }
        }

        val lastStep = r.steps.last()
        val goneOn = lastStep.t + untilLevel(lastStep.level, 0.0, r.tol).toLong()
        val usedDays = r.times.filter { it >= now - 30 * DAY }.map(::dayNo).toSet().size
        val facts = buildList {
            if (rawLevel <= 0) add(Triple(tr("Back to normal"), tr("since {0}", dayMonth(goneOn)), null))
            add(Triple(tr("Last taken"), tr("{0} ago", since(r.last, now)), null))
            add(Triple(tr("Last 30 days"), if (usedDays == 1) tr("1 day") else tr("{0} days", usedDays), null))
            if (r.sources.size > 1 || r.sources[0] != r.id) add(Triple(tr("Source"), phraseList(r.sources.map(::substanceName)), null))
        }
        Gap(12.dp)
        Facts(facts)

        SectionTitle(tr("Calendar"))
        Block { LevelCalendar(r.steps, r.tol, r.times, now, z) }

        val t = (listOf(r.id) + r.sources).firstNotNullOfOrNull { details[it]?.tolerance }
        val build = t?.stage("Full tolerance") ?: t?.buildUp
        val half = t?.stage("Half tolerance")
        val reset = t?.stage("Baseline") ?: t?.reset
        val cross = t?.crossTolerances.orEmpty().flatMap { it.items }
        fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
        fun after(v: String) = if (Regex("\\d").containsMatchIn(v)) tr("After about {0}", dataText(v)) else cap(dataText(v))
        if (build != null || half != null || reset != null || cross.isNotEmpty()) {
            SectionTitle(tr("Reference"))
            Facts(
                listOfNotNull(
                    build?.let { Triple(tr("Builds up"), cap(dataText(it)), null) },
                    half?.let { Triple(tr("Down to half"), after(it), null) },
                    reset?.let { Triple(tr("Back to normal"), after(it), null) },
                    cross.takeIf { it.isNotEmpty() }?.let { Triple(tr("Also lowers the effect of"), it.joinToString(tr(", ")) { x -> dataText(x) }, null) },
                ),
            )
            if (r.tol.build == null) Footnote(tr("No build-up time in the data: {0} days assumed.", ASSUMED_BUILD), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (unknown.isNotEmpty()) Footnote(tr("No tolerance is documented for {0}.", phraseList(unknown.map(::substanceName))), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

/** A small text button that opens what's under it, its chevron turning to say so. */
@Composable
fun MoreToggle(text: String, open: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, Motion.spatial(), label = "chev")
    Row(
        modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        T(text, Type.caption.copy(fontWeight = FontWeight.Medium), m.onSurfaceVariant)
        Glyph("chevron-down", 14.dp, m.onSurfaceVariant, Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** A mark placed at a fraction of the width, centred on it but kept inside. */
private fun Modifier.at(frac: Float, align: Float) = layout { m, cs ->
    val p = m.measure(cs.copy(minWidth = 0))
    layout(cs.maxWidth, p.height) {
        val x = (cs.maxWidth * frac - p.width * align).roundToInt().coerceIn(0, max(0, cs.maxWidth - p.width))
        p.place(x, 0)
    }
}

/** The way back to normal as a line of time from now, each stretch in the colour of the level it passes through. */
@Composable
private fun Recovery(level: Double, tol: Tol, now: Long, z: List<Zone>) {
    val total = untilLevel(level, 0.0, tol)
    fun at(target: Double) = (untilLevel(level, target, tol) / total).toFloat()
    fun daysTo(target: Double) = max(1, ceil(untilLevel(level, target, tol) / DAY).toInt())
    fun inDays(n: Int) = if (n == 1) tr("in 1 day") else tr("in {0} days", n)
    val half = if (level > 0.5) at(0.5) else null
    val ground = m.surface
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val w = size.width
        val h = size.height
        // From now to the end: each zone the level is in or above, from where it is entered to where it is left.
        val passing = z.filter { level * 100 > it.from }.reversed()
        passing.forEachIndexed { i, zz ->
            val a = if (i == 0) 0f else at(passing[i - 1].from / 100)
            val b = at(zz.from / 100)
            drawRect(zz.color, Offset(a * w, 0f), Size((b - a) * w + 0.5f, h))
        }
        if (half != null) drawRect(ground, Offset(half * w - 1.dp.toPx(), 0f), Size(2.dp.toPx(), h))
    }
    Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        @Composable
        fun mark(name: String, `when`: String, mod: Modifier, end: Boolean = false) = Column(mod, horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
            T(`when`, Type.sm.tabular)
            T(name, Type.caption, m.onSurfaceVariant)
        }
        if (half != null && half > 0.22f && half < 0.7f) mark(tr("Down to half"), inDays(daysTo(0.5)), Modifier.at(half, 0.5f))
        else if (half != null) mark(tr("Down to half"), inDays(daysTo(0.5)), Modifier)
        else mark(tr("Now"), "${(level * 100).roundToInt()}%", Modifier)
        mark(tr("Back to normal"), inDays(daysTo(0.0)), Modifier.align(Alignment.TopEnd), end = true)
    }
}

/** The level day by day: a column a week, Monday at the top, ten weeks back and two ahead. A day used has a hole in it; the days ahead are small. */
@Composable
private fun LevelCalendar(steps: List<uk.mahiro.journal.core.Step>, tol: Tol, times: List<Long>, now: Long, z: List<Zone>) {
    val weeks = 12
    val aheadWeeks = 2
    val used = remember(times) { times.map(::dayNo).toSet() }
    val today = dayNo(now)
    val weekday = (java.time.LocalDate.ofEpochDay(today).dayOfWeek.value - 1)
    val first = today - weekday - (weeks - 1 - aheadWeeks) * 7
    val muted = c.surfaceMuted
    val ground = m.surface
    val ink = m.onSurface
    val said = tr("Estimated tolerance day by day, ten weeks back and two ahead")
    Row(Modifier.fillMaxWidth().semantics { contentDescription = said }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (w in 0 until weeks) {
            val monday = LocalDate.ofEpochDay(first + w * 7)
            val sunday = monday.plusDays(6)
            val month = if (w == 0 || sunday.dayOfMonth <= 7) dateText(ms(if (sunday.dayOfMonth <= 7) sunday else monday), "MMM") else ""
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.height(16.dp)) { T(month, Type.caption.copy(fontSize = Type.caption.fontSize * 0.85f), m.onSurfaceVariant, maxLines = 1) }
                for (i in 0 until 7) {
                    val d = first + w * 7 + i
                    val level = levelAt(steps, tol, if (d == today) now else dayStart(d + 1) - 1)
                    val ahead = d > today
                    val fill = if (level > 0) zoneOf(z, level * 100).color.copy(alpha = (0.35 + 0.65 * level).toFloat()) else muted
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f).then(if (d == today) Modifier.border(1.dp, ink, RoundedCornerShape(4.dp)).padding(2.dp) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.fillMaxSize(if (ahead) 0.5f else 1f).clip(RoundedCornerShape(3.dp)).background(fill))
                        if (d in used) Box(Modifier.fillMaxSize(0.22f).clip(CircleShape).background(ground))
                    }
                }
            }
        }
    }
}

/* ── weight ─────────────────────────────────────────────────────────── */

private const val KG_PER_LB = 0.45359237
private fun toUnit(kg: Double, u: String) = if (u == "lb") kg / KG_PER_LB else kg
private fun fromUnit(n: Double, u: String) = if (u == "lb") n * KG_PER_LB else n
private fun fmtW(kg: Double, u: String) = "%.1f".format(Words.locale, (toUnit(kg, u) * 10).roundToInt() / 10.0)

@Composable
fun WeightPanel(adding: Boolean, onAdding: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val weights = Journal.data.weights
    val unit = Store.weightUnit
    var editing by remember { mutableStateOf<WeightEntry?>(null) }
    val latest = weights.lastOrNull()
    Column(modifier) {
        Segmented(listOf("kg" to "kg", "lb" to "lb"), unit) { Store.chooseWeightUnit(it) }
        Gap(16.dp)
        if (latest == null) {
            Empty("notebook", tr("No weight logged yet"), tr("Log your weight from time to time to see how it changes. It’s saved with your journal, on this device and in your account if you sync. The latest entry is used as your body weight in Settings."))
        } else {
            val month = weights.lastOrNull { it.time <= latest.time - 30 * DAY }
            val change = month?.let { toUnit(latest.kg, unit) - toUnit(it.kg, unit) }
            Block {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Odometer(toUnit(latest.kg, unit), 1, Type.display.tabular)
                    T(unit, Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    if (change != null) {
                        val sign = if (change > 0.05) "+" else if (change < -0.05) "−" else "±"
                        T(tr("{0}{1} {2} in 30 days", sign, "%.1f".format(Words.locale, abs((change * 10).roundToInt() / 10.0)), unit), Type.sm.tabular, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
                    }
                }
                T(tr("Last weighed {0}", dayMonth(latest.time.toLong(), year = true)), Type.caption, m.onSurfaceVariant)
                // One weighing is a number, not yet a curve.
                if (weights.size > 1) WeightChart(weights, unit, Modifier.padding(top = 12.dp))
            }
            SectionTitle(if (weights.size == 1) tr("1 weighing") else tr("{0} weighings", weights.size))
            val newest = weights.asReversed()
            newest.forEachIndexed { k, w ->
                Segment(
                    k, newest.size,
                    onClick = { editing = w },
                    supporting = w.note?.let { n -> { T(n, Type.sm, maxLines = 1) } },
                    trailing = { T("${dayMonth(w.time.toLong(), year = true)}, ${clockOf(w.time.toLong())}", Type.caption.tabular, m.onSurfaceVariant) },
                ) { T("${fmtW(w.kg, unit)} $unit", Type.body.tabular) }
            }
        }
    }
    if (adding || editing != null) {
        WeightSheet(unit, editing, onDone = {
            editing = null
            onAdding(false)
        })
    }
}

@Composable
private fun WeightSheet(unit: String, editing: WeightEntry?, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf(editing?.let { fmtW(it.kg, unit).replace(',', '.') } ?: "") }
    var time by remember { mutableLongStateOf(editing?.time?.toLong() ?: System.currentTimeMillis()) }
    var note by remember { mutableStateOf(editing?.note ?: "") }
    val n = text.replace(',', '.').toDoubleOrNull()
    val kg = n?.let { fromUnit(it, unit) }
    val ok = kg != null && kg in 20.0..400.0
    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = m.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(if (editing != null) tr("Weight") else tr("Log weight"), Type.titleMd)
            Field(
                text,
                { v -> if (Regex("""^\d*[.,]?\d*$""").matches(v)) text = v },
                tr("Weight"),
                placeholder = if (unit == "kg") "62.5" else "138",
                suffix = unit,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            T(tr("Weighed at"), Type.caption, m.onSurfaceVariant)
            WhenRow(time, { time = it })
            Field(note, { note = it }, tr("Note"), placeholder = tr("Morning, after a run…"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (editing != null) tr("Save") else tr("Log it"), enabled = ok) {
                    val k = (kg!! * 1000).roundToInt() / 1000.0
                    val said = note.trim().ifEmpty { null }
                    if (editing != null) Journal.updateWeight(editing.copy(kg = k, time = time.toDouble(), note = said))
                    else Journal.addWeight(k, time, said)
                    // The newest weighing is the body weight doses are judged by.
                    Store.chooseWeight(Journal.data.weights.maxByOrNull { it.time }?.kg)
                    onDone()
                }
                Btn(tr("Cancel"), kind = BtnKind.Tonal) { onDone() }
                Spacer(Modifier.weight(1f))
                if (editing != null) Btn(tr("Delete"), kind = BtnKind.Text, icon = "trash") {
                    Journal.removeWeight(editing.id)
                    Journal.data.weights.maxByOrNull { it.time }?.let { Store.chooseWeight(it.kg) }
                    onDone()
                }
            }
        }
    }
}

/** A smooth line that never swings above or below its points (monotone cubic, Fritsch–Carlson). */
private fun smoothPath(pts: List<Offset>): Path {
    val p = Path()
    val n = pts.size
    if (n == 0) return p
    p.moveTo(pts[0].x, pts[0].y)
    if (n == 1) return p
    val dx = FloatArray(n - 1) { max(1e-6f, pts[it + 1].x - pts[it].x) }
    val s = FloatArray(n - 1) { (pts[it + 1].y - pts[it].y) / dx[it] }
    val t = FloatArray(n)
    t[0] = s[0]
    for (i in 1 until n - 1) t[i] = if (s[i - 1] * s[i] <= 0) 0f else (3 * (dx[i - 1] + dx[i])) / ((2 * dx[i] + dx[i - 1]) / s[i - 1] + (dx[i] + 2 * dx[i - 1]) / s[i])
    t[n - 1] = s[n - 2]
    for (i in 0 until n - 1) {
        val h = dx[i] / 3
        p.cubicTo(pts[i].x + h, pts[i].y + t[i] * h, pts[i + 1].x - h, pts[i + 1].y - t[i + 1] * h, pts[i + 1].x, pts[i + 1].y)
    }
    return p
}

private fun niceStep(raw: Double): Double {
    val p = 10.0.pow(floor(log10(raw)))
    val f = raw / p
    return (if (f <= 1) 1.0 else if (f <= 2) 2.0 else if (f <= 5) 5.0 else 10.0) * p
}

/** Every weighing on a smooth line up to today; another range or unit slides and rescales it. Read by sliding along it. */
@Composable
private fun WeightChart(weights: List<WeightEntry>, unit: String, modifier: Modifier = Modifier) {
    var range by rememberSaveable { mutableStateOf(90) }
    val now = remember { System.currentTimeMillis() }
    val t1 = max(now, weights.last().time.toLong())
    val vals = weights.map { toUnit(it.kg, unit) }
    val first = weights.first().time.toLong()
    val t0Goal = if (range > 0) t1 - range * DAY else min(first - max(((t1 - first) * 0.05).toLong(), DAY), t1 - 7 * DAY)
    var inView = vals.filterIndexed { i, _ -> weights[i].time >= t0Goal }
    if (inView.isEmpty()) inView = listOf(vals.last())
    val pad = max(0.5, (inView.max() - inView.min()) * 0.15)
    val loGoal = inView.min() - pad
    val hiGoal = inView.max() + pad
    val t0 by animateFloatAsState(t0Goal.toFloat(), Motion.settle(), label = "t0")
    val lo by animateFloatAsState(loGoal.toFloat(), Motion.settle(), label = "lo")
    val hi by animateFloatAsState(hiGoal.toFloat(), Motion.settle(), label = "hi")
    val measurer = rememberTextMeasurer()
    val scrub = rememberScrub()
    val accent = c.accent
    val grid = c.chartGrid
    val axis = c.chartAxis
    val ink = m.onSurface
    val muted = m.onSurfaceVariant
    val ground = m.surface
    val edge = m.outlineVariant
    val small = Type.caption
    Column(modifier) {
        Segmented(listOf(30 to tr("{0} d", 30), 90 to tr("{0} d", 90), 365 to tr("1 y"), 0 to tr("All")), range) { range = it }
        Canvas(Modifier.fillMaxWidth().height(188.dp).padding(top = 8.dp).scrubbing(scrub)) {
            val s = 1.dp.toPx()
            val w = size.width
            val h = size.height
            val left = 40 * s
            val right = 12 * s
            val top = 14 * s
            val base = h - 26 * s
            val plotW = w - left - right
            val x = { t: Double -> (left + (t - t0) / max(1.0, (t1 - t0).toDouble()) * plotW).toFloat() }
            val y = { v: Double -> (base - (v - lo) / max(1e-6, (hi - lo).toDouble()) * (base - top)).toFloat() }
            val step = niceStep((hi - lo) / 3.0)
            var g = ceil(lo / step) * step
            while (g <= hi) {
                drawLine(grid, Offset(left, y(g)), Offset(left + plotW, y(g)), 1 * s)
                val l = measurer.measure(uk.mahiro.journal.core.num((g * 10).roundToInt() / 10.0), small.tabular.copy(color = axis))
                drawText(l, topLeft = Offset(left - 6 * s - l.size.width, y(g) - l.size.height / 2f))
                g += step
            }
            val a = measurer.measure(dayMonth(t0.toLong(), year = true), small.tabular.copy(color = axis))
            drawText(a, topLeft = Offset(left, h - 4 * s - a.size.height))
            val b = measurer.measure(dayMonth(t1, year = true), small.tabular.copy(color = axis))
            drawText(b, topLeft = Offset(left + plotW - b.size.width, h - 4 * s - b.size.height))
            val pts = weights.mapIndexed { i, wt -> Offset(x(wt.time), y(vals[i])) }
            val line = smoothPath(pts)
            clipRect(left = left, top = 0f, right = left + plotW, bottom = h) {
                val area = Path().apply {
                    addPath(line)
                    lineTo(pts.last().x, base)
                    lineTo(pts.first().x, base)
                    close()
                }
                drawPath(area, accent.copy(alpha = 0.08f))
                drawPath(line, accent, style = Stroke(2 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // The last weighing held flat to today, dashed: not weighed since.
                val last = pts.last()
                if (x(t1.toDouble()) - last.x > 4 * s) drawLine(accent.copy(alpha = 0.6f), last, Offset(x(t1.toDouble()), last.y), 1.5f * s, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * s, 4 * s)))
            }
            // Each weighing's own mark. Today's stands on the plot's right edge, so the marks are given room past it.
            clipRect(left = left - 5 * s, top = 0f, right = left + plotW + 5 * s, bottom = h) {
                val visible = weights.count { it.time >= t0 }
                if (visible <= 60) for (p in pts) {
                    drawCircle(ground, 3 * s, p)
                    drawCircle(accent, 3 * s, p, style = Stroke(2 * s))
                }
            }
            val reading = scrub.x
            if (reading != null) {
                val k = pts.indices.filter { weights[it].time >= t0 - DAY }.minByOrNull { abs(pts[it].x - reading) }
                if (k != null) {
                    val p = pts[k]
                    drawLine(ink.copy(alpha = 0.5f), Offset(p.x, top), Offset(p.x, base), 1 * s)
                    drawCircle(ground, 7 * s, p)
                    drawCircle(accent, 5 * s, p)
                    val lines = listOf(
                        measurer.measure("${fmtW(weights[k].kg, unit)} $unit", small.tabular.copy(color = ink, fontWeight = FontWeight.Medium)),
                        measurer.measure("${dayMonth(weights[k].time.toLong(), year = true)}, ${clockOf(weights[k].time.toLong())}", small.copy(color = muted)),
                    )
                    val bw = lines.maxOf { it.size.width } + 20 * s
                    val bh = (lines.sumOf { it.size.height } + 12 * s)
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
    }
}
