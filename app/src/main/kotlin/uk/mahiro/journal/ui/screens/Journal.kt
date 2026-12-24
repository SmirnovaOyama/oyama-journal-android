@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import uk.mahiro.journal.ui.WhenRow
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Feeling
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import uk.mahiro.journal.core.rank
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.RATINGS
import uk.mahiro.journal.core.SESSION_GAP
import uk.mahiro.journal.core.Session
import uk.mahiro.journal.core.SessionMeta
import uk.mahiro.journal.core.VERDICT
import uk.mahiro.journal.core.chartDoses
import uk.mahiro.journal.core.leadSubstances
import uk.mahiro.journal.core.Detail
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.amountText
import uk.mahiro.journal.core.clockSpan
import uk.mahiro.journal.core.convertAmount
import uk.mahiro.journal.core.countedText
import uk.mahiro.journal.core.fmtDose
import uk.mahiro.journal.core.formatMinutes
import uk.mahiro.journal.core.peopleOf
import uk.mahiro.journal.core.takenBy
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.dayLabel
import uk.mahiro.journal.core.doseText
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.sessionName
import uk.mahiro.journal.core.sessionOver
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.since
import uk.mahiro.journal.core.stackEnd
import uk.mahiro.journal.core.stacks
import uk.mahiro.journal.core.substancesOf
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.bleed
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.IconBtn
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.endWord
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.SessionMark
import uk.mahiro.journal.ui.KeySquare
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.SessionChart
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.stageWord
import uk.mahiro.journal.ui.tabular

/* The journal: what was taken and when, kept on this device. A night's
   doses are one session, drawn as the curves they follow; the one still
   going leads the page and says where each thing is in its course. */

/** The time, kept true while the page is open: it moves on with each minute. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000 + 50)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
private fun Chevron() = Glyph("chevron-right", 20.dp, m.onSurfaceVariant)

/** Where each substance is in its course, in its curve's colour: the chart's reading, in words. */
@Composable
private fun WhereEach(doses: List<ChartDose>, now: Long, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (ds in stacks(doses)) {
            val end = stackEnd(ds) ?: continue
            val d = ds.last()
            Row(verticalAlignment = Alignment.CenterVertically) {
                KeySquare(Tok.curves[d.colorIndex])
                Spacer(Modifier.width(8.dp))
                T(
                    if (now >= end) tr("{0} is over", d.label) else tr("{0}: {1}, ends around {2}", d.label, stageWord(ds, now.toDouble()), endWord(end.toLong(), now)),
                    Type.sm.tabular,
                    if (now >= end) m.onSurfaceVariant else m.onSurface,
                )
            }
        }
    }
}

/** One session in a list: its colours, when it was, what was in it. */
@Composable
fun SessionRow(s: Session, index: Int, count: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val meta = Journal.data.meta[s.id]
    Segment(
        index, count,
        modifier = modifier,
        onClick = onClick,
        // Every session the same way: a disc in each substance's colour, laid over the last.
        leading = { SessionMark(leadSubstances(s).map { Journal.color(it) }, 40.dp) },
        supporting = { T(sessionName(s), Type.sm, maxLines = 2) },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                meta?.rating?.let { T(it, Type.caption.tabular, m.onSurfaceVariant) }
                if (meta?.favorite == true) Glyph("heart", 16.dp, c.accent, stroke = 2.5f)
                T(clockOf(s.start), Type.caption.tabular, m.onSurfaceVariant)
            }
        },
    ) { T(meta?.title?.takeIf { it.isNotBlank() } ?: dayLabel(s.start)) }
}

private val LOOKS = listOf("list" to "List", "calendar" to "Calendar", "map" to "Map")

/** How the log's sessions are shown: three icons at the end of the heading's line, the one chosen filled in. */
@Composable
private fun LookPick() {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((id, label) in LOOKS) {
            val on = Store.look == id
            val said = if (id == "calendar") trSense(label, "sessions") else tr(label)
            FilledTonalIconToggleButton(
                checked = on,
                onCheckedChange = { Store.chooseLook(id) },
                modifier = Modifier.size(40.dp).semantics { contentDescription = said },
                shapes = IconButtonDefaults.toggleableShapes(),
                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(containerColor = Color.Transparent, contentColor = m.onSurfaceVariant, checkedContainerColor = m.surfaceContainerHighest, checkedContentColor = m.onSurface),
            ) { Glyph(id, 20.dp) }
        }
    }
}

@Composable
fun JournalScreen() {
    val nav = LocalNav.current
    val now = rememberNow()
    val all = Journal.data.ingestions
    val sessions = remember(all) { sessionsOf(all) }
    val newest = sessions.firstOrNull()
    val details = detailsOf(newest?.let { substancesOf(it) } ?: emptyList())
    // The session still going, if there is one: everything in it has to have ended for it to be over.
    val live = newest?.takeIf { details != null && !sessionOver(it, details, now) }
    val state = rememberLazyListState()
    val atTop by remember { derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 40 } }
    val palette = c
    var tab by rememberSaveable { mutableStateOf("overview") }
    var weighing by rememberSaveable { mutableStateOf(false) }
    var reading by rememberSaveable { mutableStateOf(false) }
    var onlyStarred by rememberSaveable { mutableStateOf(false) }
    val tabs = listOfNotNull(
        "overview" to trSense("Overview", "tab"),
        "log" to trSense("Log", "tab"),
        "tolerance" to tr("Tolerance"),
        "weight" to tr("Weight"),
        ("levels" to tr("Levels")).takeIf { Features.on("levels") },
    )
    if (tabs.none { it.first == tab }) tab = "overview"

    @Composable
    fun Add(text: String, onClick: () -> Unit) = ExtendedFloatingActionButton(
        text = { T(text, Type.label) },
        icon = { Glyph("plus", 24.dp, stroke = 2f) },
        onClick = onClick,
        // Material keeps the words from a screen reader and goes by the icon, which has no name of its own.
        modifier = Modifier.semantics { contentDescription = text },
        expanded = atTop,
        elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
    )

    Page(
        title = tr("Journal"),
        actions = {
            if (tab == "log" && sessions.isNotEmpty()) FilledTonalIconToggleButton(
                checked = onlyStarred,
                onCheckedChange = { onlyStarred = it },
                modifier = Modifier.semantics { contentDescription = tr("Favourites") },
                shapes = IconButtonDefaults.toggleableShapes(),
            ) { Glyph("heart", 22.dp, stroke = if (onlyStarred) 2.5f else 1.75f) }
            // Safer use is a tap from the journal, whatever it holds.
            IconBtn("shield", tr("Safer use")) { nav.push(Screen.Guide()) }
        },
        arrive = tab,
        subtitle = if (sessions.isEmpty()) null else if (sessions.size == 1) tr("1 session") else tr("{0} sessions", sessions.size),
        state = state,
        pinned = {
            val row: @Composable () -> Unit = {
                tabs.forEach { (id, label) ->
                    Tab(
                        selected = id == tab,
                        onClick = { tab = id },
                        text = { T(label, Type.label, maxLines = 1) },
                        selectedContentColor = m.primary,
                        unselectedContentColor = m.onSurfaceVariant,
                    )
                }
            }
            // Four fit across; with a fifth they scroll rather than cut a word short.
            if (tabs.size <= 4) PrimaryTabRow(selectedTabIndex = tabs.indexOfFirst { it.first == tab }, containerColor = m.surfaceContainer, divider = {}, tabs = row)
            else PrimaryScrollableTabRow(selectedTabIndex = tabs.indexOfFirst { it.first == tab }, containerColor = m.surfaceContainer, divider = {}, edgePadding = 8.dp, tabs = row)
        },
        fab = when (tab) {
            "weight" -> ({ Add(tr("Log weight")) { weighing = true } })
            "levels" -> ({ Add(tr("Log a result")) { reading = true } })
            else -> ({ Add(tr("Log a dose")) { nav.push(Screen.Log()) } })
        },
    ) {
        when (tab) {
            "tolerance" -> {
                item(key = "panel-tolerance") { TolerancePanel(now, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
            "weight" -> {
                item(key = "panel-weight") { WeightPanel(weighing, { weighing = it }, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
            "levels" -> {
                item(key = "panel-levels") { LevelsPanel(reading, { reading = it }, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
        }
        if (sessions.isEmpty()) {
            item(key = "empty") {
                Empty("notebook", tr("No doses logged yet"), tr("Log what you take and when. You’ll be warned if you redose too soon or take things that don’t mix."))
            }
            return@Page
        }
        if (tab == "log") {
            // Every session there is, the one going on among them: as a list, on a calendar, or where each was.
            val shown = if (onlyStarred) sessions.filter { Journal.data.meta[it.id]?.favorite == true } else sessions
            val look = Store.look
            item(key = "sessions") {
                SectionTitle(tr(if (onlyStarred) "Favourites" else "Sessions"), Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) { LookPick() }
            }
            when {
                look == "map" -> item(key = "map") {
                    SessionMap(shown, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) { nav.push(Screen.Session(it.id)) }
                }
                shown.isEmpty() -> item(key = "no-favourites") {
                    T(tr("No favourites yet. Tap the heart on a session to add it here."), Type.sm, m.onSurfaceVariant, Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 8.dp))
                }
                look == "calendar" -> item(key = "calendar") {
                    JournalCalendar(shown, now, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onlyStarred = onlyStarred) { nav.push(Screen.Session(it.id)) }
                }
                else -> {
                    // Each year its own heading once the record runs past this one: this year's sit under the heading above.
                    val years = shown.groupBy { yearOf(it.start) }
                    val thisYear = yearOf(now)
                    years.entries.forEachIndexed { n, (year, list) ->
                        if (!(n == 0 && (year == thisYear || years.size == 1))) item(key = "year-$year") {
                            SectionTitle(year.toString(), Modifier.animateItem(fadeOutSpec = null, placementSpec = null))
                        }
                        itemsIndexed(list, key = { _, s -> "session-" + s.id }) { k, s ->
                            SessionRow(s, k, list.size, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) { nav.push(Screen.Session(s.id)) }
                        }
                    }
                }
            }
            item(key = "kept") {
                Footnote(tr("Stored only on this device. Export it to keep a copy."), Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 12.dp))
            }
            return@Page
        }
        // Overview. Nothing stands under the session going on until it has been read: shown sooner,
        // what's under it would stand at the top for a moment and then be moved down.
        if (details == null) return@Page
        if (live != null) {
            val doses = chartDoses(live, details, peopleOf(live).first())
            // What doesn't mix, as one line: the reasons are on the session's page.
            val risky = pairsAmong(leadSubstances(live).mapNotNull { Catalogue.byId[it] }, details).filter { rank(it.verdict) >= rank("Caution") }
            val rows = if (risky.isEmpty()) 2 else 3
            item(key = "current") { SectionTitle(tr("Current"), Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
            item(key = "live") {
                Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null), index = 0, count = rows) {
                    T(sessionName(live), Type.titleMd)
                    // "just now in" isn't a length of time: a session a moment old only says when it began.
                    val began = if (now - live.start < 60_000) tr("Taken at {0}", clockOf(live.start)) else tr("Started {0}, {1} in", clockOf(live.start), since(live.start, now))
                    T(began, Type.sm.tabular, m.onSurfaceVariant, Modifier.padding(top = 2.dp))
                    SessionChart(doses, now, Modifier.padding(top = 12.dp).bleed(), marks = feelsOf(live))
                    WhereEach(doses, now, Modifier.padding(top = 12.dp))
                }
            }
            if (risky.isNotEmpty()) item(key = "live-risks") {
                val worst = risky.first()
                Segment(
                    1, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                    onClick = { nav.push(Screen.Session(live.id)) },
                    trailing = { T(tr(VERDICT.getValue(worst.verdict).label), Type.smStrong, verdictColor(palette, worst.verdict)) },
                ) { T(if (risky.size == 1) "${nameOf(worst.a)} + ${nameOf(worst.b)}" else tr("{0} combinations", risky.size), maxLines = 1) }
            }
            item(key = "live-open") {
                Segment(rows - 1, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = { nav.push(Screen.Session(live.id)) }, trailing = { Chevron() }) {
                    T(if (live.ingestions.size == 1) tr("1 dose") else tr("{0} doses", live.ingestions.size))
                }
            }
        }
        item(key = "panel-overview") { OverviewStats(now, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) { tab = "weight" } }
    }
}

private fun yearOf(t: Long): Int = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).year

private fun doseLine(i: Ingestion): String =
    listOfNotNull(amountText(i), countedText(i), i.route.takeIf { it.isNotEmpty() }?.let { roaName(it) }).joinToString(" · ")

/** What's said under a dose: its amount and route, how full the stomach was, and its note. */
private fun doseSays(i: Ingestion): String = listOfNotNull(
    doseLine(i),
    i.stomach?.takeIf { i.route == "Oral" }?.let { STOMACH_WORDS[it] }?.let { tr("Stomach: {0}", tr(it).lowercase()) },
    i.note,
).joinToString("\n")

/** When a dose was taken, as the reader chose to have it said: by the clock, how long ago,
 *  how long after the session's first dose, or how long after the dose before it. */
private fun timeOf(i: Ingestion, before: Ingestion?, start: Long, now: Long): String = when (Store.timeShow) {
    "ago" -> tr("{0} ago", since(i.t, now))
    "start" -> if (i.t <= start) clockSpan(i) else "+" + formatMinutes(((i.t - start) / 60_000.0).coerceAtLeast(1.0))
    "apart" -> if (before == null) clockSpan(i) else "+" + formatMinutes(((i.t - before.t) / 60_000.0).coerceAtLeast(1.0))
    else -> clockSpan(i)
}

/** Each substance taken more than once, added up: "MDMA 180 mg". Only where its doses share a unit, or convert to one. */
private fun totalsOf(doses: List<Ingestion>): List<Pair<Ingestion, String>> = doses.groupBy { it.substance }.values.mapNotNull { own ->
    val measured = own.filter { it.dose != null }
    if (measured.size < 2) return@mapNotNull null
    val unit = measured.first().unit
    val parts = measured.map { convertAmount(it.dose!!, it.unit, unit) ?: return@mapNotNull null }
    measured.first() to "${if (measured.any { it.estimate }) "~" else ""}${fmtDose(parts.sum())} ${unitText(unit)}"
}

private val TIME_SHOWN = listOf("clock" to "Clock", "ago" to "Ago", "start" to "From start", "apart" to "Apart")

/** One person's doses in a session, a row each, and under them what each substance comes to. */
private fun androidx.compose.foundation.lazy.LazyListScope.doseRows(s: Session, who: String?, now: Long, onOpen: (Ingestion) -> Unit) {
    val taken = s.ingestions.takenBy(who).sortedBy { it.time }
    val totals = totalsOf(taken)
    val rows = taken.size + if (totals.isEmpty()) 0 else 1
    itemsIndexed(taken, key = { _, i -> "dose-" + i.id }) { k, i ->
        Segment(
            k, rows,
            modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
            onClick = { onOpen(i) },
            leading = if (i.substance in Catalogue.byId) ({ Molecule(i.substance, 40.dp) }) else null,
            supporting = { T(doseSays(i), Type.sm) },
            trailing = { T(timeOf(i, taken.getOrNull(k - 1), s.start, now), Type.caption.tabular, m.onSurfaceVariant) },
        ) { T(nameOf(i)) }
    }
    if (totals.isNotEmpty()) item(key = "totals-" + (who ?: "")) {
        Segment(rows - 1, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T(tr("In all"), Type.caption, m.onSurfaceVariant)
                for ((i, total) in totals) Row(verticalAlignment = Alignment.CenterVertically) {
                    KeySquare(Journal.color(i.substance))
                    Spacer(Modifier.width(8.dp))
                    T(nameOf(i), Type.sm, modifier = Modifier.weight(1f))
                    T(total, Type.smStrong.tabular)
                }
            }
        }
    }
}

@Composable
fun SessionScreen(id: String) {
    val nav = LocalNav.current
    val now = rememberNow()
    val all = Journal.data.ingestions
    val s: Session? = remember(all, id) { sessionsOf(all).firstOrNull { it.id == id } }
    if (s == null) {
        // Its last dose was moved or deleted: there is nothing to show, so the page steps back.
        Page(title = tr("Session"), back = true) {
            item(key = "gone") { T(tr("This session no longer exists."), Type.sm, m.onSurfaceVariant, Modifier.padding(16.dp)) }
        }
        return
    }
    val meta = Journal.data.meta[s.id] ?: SessionMeta()
    val ids = substancesOf(s)
    val details = detailsOf(ids)
    // Combinations are one person's: what the reader took, not what was taken around them.
    val known = leadSubstances(s).mapNotNull { Catalogue.byId[it] }
    val over = details != null && sessionOver(s, details, now)
    var asking by remember { mutableStateOf(false) }
    val palette = c

    // What's typed is kept as it's typed, and written once the typing stops or the page is left.
    var title by rememberSaveable(s.id) { mutableStateOf(meta.title ?: "") }
    var note by rememberSaveable(s.id) { mutableStateOf(meta.note ?: "") }
    var place by rememberSaveable(s.id) { mutableStateOf(meta.place ?: "") }
    val keep = {
        val t = title.trim().ifEmpty { null }
        val n = note.trim().ifEmpty { null }
        val p = place.trim().ifEmpty { null }
        val had = Journal.data.meta[s.id] ?: SessionMeta()
        if (had.title != t || had.note != n || had.place != p) Journal.setMeta(s.id) { it.copy(title = t, note = n, place = p) }
    }
    val keepNow by rememberUpdatedState(keep)
    // Whose doses these are: the reader's first, where they took any; then anyone else's, each kept apart.
    val people = peopleOf(s)
    val lead = people.first()
    LaunchedEffect(title, note, place) {
        delay(600)
        keepNow()
    }
    DisposableEffect(s.id) { onDispose { if (Journal.data.ingestions.any { it.id == s.id }) keepNow() } }

    Page(
        title = meta.title?.takeIf { it.isNotBlank() } ?: dayLabel(s.start),
        subtitle = sessionName(s),
        back = true,
        actions = {
            if (details != null && Features.on("picture")) SavePicture(s, details)
            FilledTonalIconToggleButton(checked = meta.favorite == true, onCheckedChange = { on -> Journal.setMeta(s.id) { it.copy(favorite = on) } }, shapes = IconButtonDefaults.toggleableShapes()) {
                Glyph("heart", 22.dp, stroke = if (meta.favorite == true) 2.5f else 1.75f)
            }
            Spacer(Modifier.width(8.dp))
        },
    ) {
        // The page waits for what its substances are: the doses would otherwise stand at the top
        // and be moved down a moment later, when the chart arrives above them.
        if (details == null) return@Page
        run {
            val doses = chartDoses(s, details, lead)
            item(key = "chart") {
                Block {
                    if (lead != null) T(lead, Type.caption, m.onSurfaceVariant, Modifier.padding(bottom = 8.dp))
                    SessionChart(doses, if (over) null else now, tall = true, marks = feelsOf(s))
                    if (!over) WhereEach(doses, now, Modifier.padding(top = 12.dp))
                    Footnote(tr("Curve height shows strength relative to the peak. Times are estimates based on typical durations and may differ for you."), Modifier.padding(top = 12.dp))
                }
            }
        }
        item(key = "doses") {
            SectionTitle(if (lead == null) tr("Doses") else tr("{0}’s doses", lead)) {
                // Only while a dose taken now would still be part of this night.
                if (now - s.end <= SESSION_GAP) Btn(tr("Add"), kind = BtnKind.Text, icon = "plus") { nav.push(Screen.Log(join = true)) }
            }
        }
        // With more than one dose, how each is timed is the reader's to choose.
        if (s.ingestions.size > 1) item(key = "time-shown") {
            FlowRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, label) in TIME_SHOWN) Chip(tr(label), on = Store.timeShow == id) { Store.chooseTimeShow(id) }
            }
        }
        doseRows(s, lead, now) { nav.push(Screen.Log(edit = it.id)) }
        // Anyone else whose doses were logged that night: theirs to read, with a chart of their own.
        for (other in people.drop(1)) {
            item(key = "person-$other") {
                Column {
                    SectionTitle(tr("{0}’s doses", other ?: ""))
                    Block(index = 0, count = 2) {
                        SessionChart(chartDoses(s, details, other), if (over) null else now)
                        if (!over) WhereEach(chartDoses(s, details, other), now, Modifier.padding(top = 12.dp))
                    }
                }
            }
            doseRows(s, other, now) { nav.push(Screen.Log(edit = it.id)) }
        }
        if (people.size > 1) item(key = "apart") {
            Footnote(tr("Other people’s doses are kept apart from yours: they don’t count toward your tolerance, limits or totals."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (Features.on("feelings")) item(key = "feelings") { Feelings(s, live = !over) }
        // The session going on, shared with someone trusted.
        item(key = "rating") {
            Column {
                SectionTitle(tr("How was it"))
                Block {
                    T(tr("Shulgin rating"), Type.smStrong)
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (r in RATINGS) Chip(r, on = meta.rating == r) { Journal.setMeta(s.id) { it.copy(rating = if (it.rating == r) null else r) } }
                    }
                    Footnote(tr("Shulgin scale: − is nothing, ++++ is the strongest."))
                    Field(note, { note = it }, tr("Notes"), Modifier.fillMaxWidth().padding(top = 16.dp), placeholder = tr("What happened, how it felt, what you’d do differently…"), singleLine = false, minLines = 3)
                }
            }
        }
        if (known.size > 1) {
            val pairs = pairsAmong(known, details)
            item(key = "pairs") { SectionTitle(tr("Combinations")) }
            itemsIndexed(pairs, key = { _, p -> "pair-" + p.a.id + "+" + p.b.id }) { k, p ->
                Segment(
                    k, pairs.size,
                    onClick = { nav.push(Screen.Mix(listOf(p.a.id, p.b.id))) },
                    trailing = { T(tr(VERDICT.getValue(p.verdict).label), Type.xsStrong, verdictColor(palette, p.verdict)) },
                ) { T("${nameOf(p.a)} ${tr("with")} ${nameOf(p.b)}") }
            }
            item(key = "pairs-note") { Footnote(tr("Every combination in this session, most serious first."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        // While it is going on: check something more against what's in, and the way to help.
        if (!over) item(key = "live-help") {
            Column(Modifier.padding(top = 12.dp)) {
                val rows = if (known.isEmpty()) 2 else 3
                if (known.isNotEmpty()) Segment(0, rows, onClick = { nav.show(Screen.Mix(known.map { it.id })) }, leading = {
                    // One thing laid over another: the session's own colours, or its one colour and something not yet named.
                    val hues = leadSubstances(s).map { Journal.color(it) }.distinct()
                    SessionMark(if (hues.size > 1) hues else hues + m.outline, 28.dp)
                }, trailing = { Chevron() }) {
                    T(tr("See the risks of mixing with {0}", sessionName(s)))
                }
                Segment(rows - 2, rows, onClick = { nav.push(Screen.Emergency) }, leading = { Glyph("lifebuoy", 28.dp, m.primary, stroke = 1.6f) }, trailing = { Chevron() }) {
                    T(tr("If something goes wrong: what to do until help arrives"))
                }
                Segment(rows - 1, rows, onClick = { nav.push(Screen.Guide()) }, leading = { Glyph("shield", 28.dp, m.primary, stroke = 1.6f) }, trailing = { Chevron() }) {
                    T(tr("Safer use"))
                }
            }
        }
        // Name and place as one block at the foot, above Delete.
        item(key = "name") {
            Block(Modifier.padding(top = 20.dp)) {
                Field(title, { title = it }, tr("Session name"), Modifier.fillMaxWidth(), placeholder = tr("Name this session"), bare = true)
                PlaceField(
                    place, { place = it },
                    pinned = meta.lat != null && meta.lon != null,
                    modifier = Modifier.padding(top = 12.dp),
                ) { lat, lon -> Journal.setMeta(s.id) { it.copy(lat = lat, lon = lon) } }
            }
        }
        item(key = "delete") {
            Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                Btn(tr("Delete this session"), kind = BtnKind.Danger, icon = "trash") { asking = true }
            }
        }
    }
    if (asking) {
        val n = s.ingestions.size
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { T(tr("Delete this session?"), Type.titleMd) },
            text = { T(if (n == 1) tr("Its one dose goes with it. This can’t be undone.") else tr("All {0} doses in it go with it. This can’t be undone.", n), Type.body) },
            confirmButton = {
                Btn(tr("Delete"), kind = BtnKind.Danger) {
                    asking = false
                    Journal.remove(s.ingestions.map { it.id })
                    nav.pop()
                }
            },
            dismissButton = { Btn(tr("Cancel"), kind = BtnKind.Text) { asking = false } },
        )
    }
}

/** A session's feelings, oldest first: from its start until the next session began. */
fun feelsOf(s: Session): List<Feeling> {
    val sessions = sessionsOf(Journal.data.ingestions)
    val k = sessions.indexOfFirst { it.id == s.id }
    val until = if (k > 0) sessions[k - 1].start.toDouble() else Double.MAX_VALUE
    return Journal.data.feels.filter { it.time >= s.start && it.time < until }.sortedBy { it.time }
}

/* How it felt along the way (components/Feelings.tsx): a mark on Shulgin's
   scale, a few words, or both, written at the moment and drawn on the
   session's chart where it was felt. While the session is going, it's there
   to be touched; once it's over, a feeling is added afterwards, with its time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Feelings(s: Session, live: Boolean) {
    val mine = feelsOf(s)
    var open by rememberSaveable(s.id) { mutableStateOf(false) }
    var rating by rememberSaveable(s.id) { mutableStateOf<String?>(null) }
    var note by rememberSaveable(s.id) { mutableStateOf("") }
    var time by rememberSaveable(s.id) { mutableStateOf(s.end) }
    var picked by remember(s.id) { mutableStateOf<String?>(null) }
    val ready = rating != null || note.isNotBlank()
    fun save() {
        if (!ready) return
        Journal.saveFeeling(Feeling(newId(), (if (live) System.currentTimeMillis() else time).toDouble(), rating, note.trim().ifEmpty { null }))
        rating = null
        note = ""
        open = false
    }
    val writing = live || open
    Column {
        SectionTitle(tr("Along the way"))
        if (writing || mine.isNotEmpty()) Block {
            if (writing) {
                T(tr("Shulgin rating"), Type.caption, m.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (r in RATINGS) Chip(r, on = rating == r) { rating = if (rating == r) null else r }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                    Field(note, { note = it }, tr("A few words"), Modifier.weight(1f), onDone = { save() }, bare = true)
                    Btn(tr("Note it"), Modifier.padding(start = 12.dp), BtnKind.Text, enabled = ready) { save() }
                }
                if (!live) WhenRow(time, { time = it }, Modifier.padding(top = 8.dp))
            }
            mine.forEachIndexed { k, f ->
                Row(
                    Modifier.fillMaxWidth().padding(top = if (k == 0 && !writing) 0.dp else 8.dp).clickable { picked = if (picked == f.id) null else f.id }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    T(clockOf(f.time.toLong()), Type.caption.tabular, m.onSurfaceVariant, Modifier.width(44.dp))
                    T(f.rating ?: "", Type.smStrong.tabular, m.primary, Modifier.width(40.dp))
                    T(f.note ?: "", Type.sm, modifier = Modifier.weight(1f))
                    if (picked == f.id) Btn(tr("Delete"), kind = BtnKind.Text) { Journal.removeFeeling(f.id) }
                }
            }
        }
        if (!writing) Btn(tr("Add feeling"), kind = BtnKind.Text, icon = "plus") { open = true }
    }
}

/* Where a session was (components/PlaceField.tsx): a few words, and, if asked
   for, where the device was then, kept to three decimals (about a hundred
   metres), which is enough to find it on the journal's map and no more. The
   device is asked only when the pin is pressed. */
@Composable
private fun PlaceField(place: String, onPlace: (String) -> Unit, pinned: Boolean, modifier: Modifier = Modifier, onPin: (Double?, Double?) -> Unit) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun round(x: Double) = Math.round(x * 1000) / 1000.0
    fun ask() {
        asking = true
        failed = false
        // Where the device was in the last ten minutes is near enough for a place kept to a hundred metres.
        locate(context, maxAge = 10 * 60_000L) { f ->
            asking = false
            if (f == null) failed = true else onPin(round(f.lat), round(f.lon))
        }
    }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        if (got.values.any { it }) ask() else failed = true
    }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph("pin", 18.dp, if (pinned) m.onSurface else m.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Field(place, onPlace, tr("Place"), Modifier.weight(1f), bare = true)
            if (pinned) Btn(tr("Pinned"), Modifier.semantics { contentDescription = tr("Clear location") }, BtnKind.Text, icon = "close") { onPin(null, null) }
            else Btn(tr("Pin location"), kind = BtnKind.Text, enabled = !asking) {
                val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
                if (granted) ask() else permit.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
        if (failed) Footnote(tr("This device didn’t say where it is. You can allow location for this app in the system settings."), Modifier.padding(top = 6.dp))
    }
}
