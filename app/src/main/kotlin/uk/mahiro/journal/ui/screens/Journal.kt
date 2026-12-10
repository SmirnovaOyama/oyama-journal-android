@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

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
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Field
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
                    if (now >= end) tr("{0} is over", d.label) else tr("{0}: {1}, ends around {2}", d.label, stageWord(ds, now.toDouble()), clockOf(end.toLong())),
                    Type.sm.tabular,
                    if (now >= end) m.onSurfaceVariant else m.onSurface,
                )
            }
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
    // While the newest is still being read, it isn't listed as a past one only to move a moment later.
    val past = if (live != null || (newest != null && details == null)) sessions.drop(1) else sessions
    val state = rememberLazyListState()
    val atTop by remember { derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 40 } }
    val palette = c
    var tab by rememberSaveable { mutableStateOf("log") }
    var weighing by remember { mutableStateOf(false) }
    var hrtAdding by remember { mutableStateOf(false) }
    val tabs = listOf("log" to trSense("Log", "tab"), "stats" to tr("Stats"), "tolerance" to tr("Tolerance"), "weight" to tr("Weight")) +
        (if (Features.on("hrt")) listOf("hrt" to tr("HRT")) else emptyList())
    if (tabs.none { it.first == tab }) tab = "log"

    Page(
        title = tr("Journal"),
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
            // Four fit across; a fifth, HRT, and they scroll rather than cut a word short.
            if (tabs.size <= 4) PrimaryTabRow(selectedTabIndex = tabs.indexOfFirst { it.first == tab }, containerColor = m.surfaceContainer, divider = {}, tabs = row)
            else PrimaryScrollableTabRow(selectedTabIndex = tabs.indexOfFirst { it.first == tab }, containerColor = m.surfaceContainer, divider = {}, edgePadding = 8.dp, tabs = row)
        },
        fab = when (tab) {
            "log" -> ({
                ExtendedFloatingActionButton(
                    text = { T(tr("Log a dose"), Type.label) },
                    icon = { Glyph("plus", 24.dp, stroke = 2f) },
                    onClick = { nav.push(Screen.Log()) },
                    expanded = atTop,
                    elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                )
            })
            "weight" -> ({
                ExtendedFloatingActionButton(
                    text = { T(tr("Log weight"), Type.label) },
                    icon = { Glyph("plus", 24.dp, stroke = 2f) },
                    onClick = { weighing = true },
                    expanded = atTop,
                    elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                )
            })
            "hrt" -> ({
                ExtendedFloatingActionButton(
                    text = { T(tr("Log a dose"), Type.label) },
                    icon = { Glyph("plus", 24.dp, stroke = 2f) },
                    onClick = { hrtAdding = true },
                    expanded = atTop,
                    elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                )
            })
            else -> null
        },
    ) {
        when (tab) {
            "stats" -> {
                item(key = "panel-stats") { StatsPanel(now, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
            "tolerance" -> {
                item(key = "panel-tolerance") { TolerancePanel(now, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
            "weight" -> {
                item(key = "panel-weight") { WeightPanel(weighing, { weighing = it }, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
            "hrt" -> {
                item(key = "panel-hrt") { HrtPanel(hrtAdding, { hrtAdding = it }, Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                return@Page
            }
        }
        // Nothing is listed until the newest session has been read: listed sooner, the rows under it
        // would stand at the top for a moment and then be moved down by what arrives above them.
        if (newest != null && details == null) return@Page
        if (sessions.isEmpty()) item(key = "empty") {
            Empty("notebook", tr("No doses logged yet"), tr("Log what you take and when. You’ll be warned if you redose too soon or take things that don’t mix."))
        }
        if (live != null && details != null) {
            val doses = chartDoses(live, details)
            val known = substancesOf(live).filter { it in Catalogue.byId }
            item(key = "current") { SectionTitle(tr("Current"), Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
            item(key = "live") {
                Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null), index = 0, count = 2) {
                    T(sessionName(live), Type.titleMd)
                    // "just now in" isn't a length of time: a session a moment old only says when it began.
                    val began = if (now - live.start < 60_000) tr("Taken at {0}", clockOf(live.start)) else tr("Started {0}, {1} in", clockOf(live.start), since(live.start, now))
                    T(began, Type.sm.tabular, m.onSurfaceVariant, Modifier.padding(top = 2.dp))
                    SessionChart(doses, now, Modifier.padding(top = 12.dp))
                    WhereEach(doses, now, Modifier.padding(top = 12.dp))
                }
            }
            item(key = "live-open") {
                Segment(1, 2, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = { nav.push(Screen.Session(live.id)) }, trailing = { Chevron() }) {
                    T(if (live.ingestions.size == 1) tr("1 dose") else tr("{0} doses", live.ingestions.size))
                }
            }
            item(key = "live-help") {
                Column(Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val rows = if (known.isEmpty()) 1 else 2
                    if (known.isNotEmpty()) Segment(0, rows, onClick = { nav.show(Screen.Mix(known)) }, leading = {
                        // One thing laid over another: the session's own colours, or its one colour and something not yet named.
                        val hues = substancesOf(live).map { Journal.color(it) }.distinct()
                        SessionMark(if (hues.size > 1) hues else hues + m.outline, 28.dp)
                    }, trailing = { Chevron() }) {
                        T(tr("See the risks of mixing with {0}", sessionName(live)))
                    }
                    Segment(rows - 1, rows, onClick = { nav.push(Screen.Emergency) }, leading = { Glyph("lifebuoy", 28.dp, m.primary, stroke = 1.6f) }, trailing = { Chevron() }) {
                        T(tr("If something goes wrong: what to do until help arrives"))
                    }
                }
            }
        }
        if (past.isNotEmpty()) {
            item(key = "past") { SectionTitle(tr(if (live != null) "Previous" else "Sessions"), Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
            itemsIndexed(past, key = { _, s -> "session-" + s.id }) { k, s ->
                val meta = Journal.data.meta[s.id]
                val lead = substancesOf(s).firstOrNull { it in Catalogue.byId }
                Segment(
                    k, past.size,
                    modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                    onClick = { nav.push(Screen.Session(s.id)) },
                    leading = lead?.let { id -> { Molecule(id, 40.dp) } },
                    supporting = { T(sessionName(s), Type.sm, maxLines = 2) },
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            meta?.rating?.let { T(it, Type.caption.tabular, m.onSurfaceVariant) }
                            if (meta?.favorite == true) Glyph("heart", 16.dp, palette.accent, stroke = 2.5f)
                            T(clockOf(s.start), Type.caption.tabular, m.onSurfaceVariant)
                        }
                    },
                ) { T(meta?.title?.takeIf { it.isNotBlank() } ?: dayLabel(s.start)) }
            }
        }
        if (sessions.isNotEmpty()) item(key = "kept") {
            Footnote(tr("Stored only on this device. Export it to keep a copy."), Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
}

private fun doseLine(i: Ingestion): String =
    listOfNotNull(doseText(i.dose, i.unit, i.estimate), i.route.takeIf { it.isNotEmpty() }?.let { roaName(it) }).joinToString(" · ")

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
    val known = ids.mapNotNull { Catalogue.byId[it] }
    val over = details != null && sessionOver(s, details, now)
    var asking by remember { mutableStateOf(false) }
    val palette = c

    // What's typed is kept as it's typed, and written once the typing stops or the page is left.
    var title by rememberSaveable(s.id) { mutableStateOf(meta.title ?: "") }
    var note by rememberSaveable(s.id) { mutableStateOf(meta.note ?: "") }
    val keep = {
        val t = title.trim().ifEmpty { null }
        val n = note.trim().ifEmpty { null }
        val had = Journal.data.meta[s.id] ?: SessionMeta()
        if (had.title != t || had.note != n) Journal.setMeta(s.id) { it.copy(title = t, note = n) }
    }
    val keepNow by rememberUpdatedState(keep)
    LaunchedEffect(title, note) {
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
            val doses = chartDoses(s, details)
            item(key = "chart") {
                Block {
                    SessionChart(doses, if (over) null else now, tall = true, marks = feelsOf(s))
                    if (!over) WhereEach(doses, now, Modifier.padding(top = 12.dp))
                    Footnote(tr("Curve height shows strength relative to the peak. Times are estimates based on typical durations and may differ for you."), Modifier.padding(top = 12.dp))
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
        }
        item(key = "doses") {
            SectionTitle(tr("Doses")) {
                // Only while a dose taken now would still be part of this night.
                if (now - s.end <= SESSION_GAP) Btn(tr("Add"), kind = BtnKind.Text, icon = "plus") { nav.push(Screen.Log(join = true)) }
            }
        }
        val taken = s.ingestions.sortedBy { it.time }
        itemsIndexed(taken, key = { _, i -> "dose-" + i.id }) { k, i ->
            Segment(
                k, taken.size,
                modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                onClick = { nav.push(Screen.Log(edit = i.id)) },
                leading = if (i.substance in Catalogue.byId) ({ Molecule(i.substance, 40.dp) }) else null,
                supporting = { T(listOfNotNull(doseLine(i), i.note).joinToString("\n"), Type.sm) },
                trailing = { T(clockOf(i.t), Type.caption.tabular, m.onSurfaceVariant) },
            ) { T(nameOf(i)) }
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
                    Field(title, { title = it }, tr("Session name"), Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = tr("Name this session"))
                }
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
    var open by remember(s.id) { mutableStateOf(false) }
    var rating by remember(s.id) { mutableStateOf<String?>(null) }
    var note by remember(s.id) { mutableStateOf("") }
    var time by remember(s.id) { mutableStateOf(s.end) }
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
