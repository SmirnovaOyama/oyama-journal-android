@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.mahiro.journal.core.CATEGORIES
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Entry
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.categoryInfo
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.search
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Doodle
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SearchField
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.SubstanceRow
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Tab
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular

private val QUICK = listOf("alcohol", "caffeine", "monster-energy", "coffee", "nicotine", "estradiol-valerate", "melatonin", "ibuprofen")

@Composable
private fun Chevron() = Glyph("chevron-right", 20.dp, m.onSurfaceVariant)

/** The row that leads to first aid, wherever help is offered. */
fun LazyListScope.emergencyRow(open: () -> Unit) {
    item(key = "emergency") {
        Segment(0, 1, onClick = open, supporting = { T(tr("Emergency numbers and first aid"), Type.sm) }, trailing = { Chevron() }) { T(tr("In an emergency")) }
    }
}

@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    var q by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable(q) { mutableIntStateOf(20) }
    val hits = remember(q) { if (q.isBlank()) emptyList() else search(Catalogue.index, q, 200) }
    val counts = remember { Catalogue.index.groupingBy { it.category }.eachCount() }
    val open = { e: Entry -> nav.push(Screen.Substance(e.id)) }
    Page(
        title = tr("Search"),
        subtitle = tr("{0} substances", java.text.NumberFormat.getIntegerInstance(Words.locale).format(Catalogue.index.size)),
        pinned = { SearchField(q, { q = it }, tr("Name, street name or family"), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) },
    ) {
        if (q.isNotBlank()) {
            // A search made in a hurry finds first aid first; one for something
            // nobody takes for how it feels is met with a kind word. Both go on
            // to the results as usual.
            if (isHelpSearch(q)) emergencyRow { nav.push(Screen.Emergency) }
            if (isCareSearch(q)) careNote(q)
            if (hits.isEmpty()) {
                item(key = "none") {
                    Column(Modifier.animateItem().padding(horizontal = 16.dp, vertical = 32.dp)) {
                        T(tr("No results for “{0}”", q.trim()), Type.heading)
                        T(tr("Try another spelling, a street name, or the family it belongs to, like “tryptamine”."), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 4.dp))
                    }
                }
            } else {
                item(key = "count") {
                    SectionTitle(if (hits.size >= 200) tr("200+ matches") else if (hits.size == 1) tr("One match") else tr("{0} matches", hits.size), Modifier.animateItem())
                }
                val shown = hits.take(limit)
                itemsIndexed(shown, key = { _, h -> "hit-" + h.entry.id }) { k, h ->
                    Box(Modifier.animateItem()) {
                        SubstanceRow(h.entry, k, shown.size, sub = h.cas?.let { tr("CAS {0}", it) } ?: h.via?.let { tr("Also called {0}", it) }) { open(h.entry) }
                    }
                }
                if (hits.size > limit) item(key = "more") {
                    Btn(tr("Show more"), Modifier.animateItem().padding(top = 16.dp), BtnKind.Tonal) { limit += 40 }
                }
            }
        } else {
            val recent = Store.recent.mapNotNull { Catalogue.byId[it] }.take(6)
            if (recent.isNotEmpty()) {
                item(key = "recent") {
                    SectionTitle(tr("Recent"), Modifier.animateItem()) { Btn(tr("Clear"), kind = BtnKind.Text) { Store.clearRecent() } }
                }
                itemsIndexed(recent, key = { _, e -> "recent-" + e.id }) { k, e -> Box(Modifier.animateItem()) { SubstanceRow(e, k, recent.size) { open(e) } } }
            } else {
                item(key = "popular") {
                    Column(Modifier.animateItem()) {
                        SectionTitle(tr("Popular"))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (e in QUICK.mapNotNull { Catalogue.byId[it] }) SuggestionChip(onClick = { open(e) }, label = { T(nameOf(e), Type.label) })
                        }
                    }
                }
            }
            item(key = "kinds") { SectionTitle(tr("Categories"), Modifier.animateItem()) }
            val kinds = CATEGORIES.filter { (counts[it.id] ?: 0) > 0 }
            itemsIndexed(kinds, key = { _, k -> "kind-" + k.id }) { k, kind ->
                Segment(
                    k, kinds.size,
                    modifier = Modifier.animateItem(),
                    onClick = { nav.push(Screen.Kind(kind.id)) },
                    supporting = { T(tr(kind.blurb), Type.sm) },
                    trailing = { T("${counts[kind.id]}", Type.caption.tabular, m.onSurfaceVariant) },
                ) { T(tr(kind.plural)) }
            }
            item(key = "help") { SectionTitle(tr("Help"), Modifier.animateItem()) }
            emergencyRow { nav.push(Screen.Emergency) }
        }
    }
}

private fun documented(e: Entry) = e.src != "wd" || e.primaryBand != null

@Composable
fun KindScreen(id: String) {
    val nav = LocalNav.current
    val info = categoryInfo(id)
    val ofKind = remember(id) { Catalogue.index.filter { it.category == info.id } }
    val known = remember(ofKind) { ofKind.count(::documented) }
    var all by rememberSaveable { mutableStateOf(false) }
    val showAll = all || known == 0
    val byName = remember { java.text.Collator.getInstance(java.util.Locale.ENGLISH) }
    val groups = remember(ofKind, showAll) {
        ofKind.filter { showAll || documented(it) }
            .sortedWith { a, b -> byName.compare(a.name, b.name) }
            .groupBy { e -> e.name.first().uppercaseChar().takeIf { it in 'A'..'Z' } ?: '#' }
            .toList()
    }
    // Where each letter's heading is in the list, for the row of letters to jump to.
    val headingAt = remember(groups, known) {
        var at = if (known in 1 until ofKind.size) 1 else 0
        if (groups.size > 4) at++
        groups.map { (_, items) -> at.also { at += items.size + 1 } }
    }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Page(title = tr(info.plural), back = true, subtitle = tr("{0}. {1} in all.", tr(info.blurb), ofKind.size), state = state) {
        if (known in 1 until ofKind.size) item(key = "filter") {
            Segmented(listOf(false to tr("With doses ({0})", known), true to tr("All ({0})", ofKind.size)), all, Modifier.padding(bottom = 8.dp)) { all = it }
        }
        if (groups.size > 4) item(key = "letters") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEachIndexed { k, (letter, _) ->
                    Chip(if (letter == '#') "0–9" else letter.toString(), on = false) { scope.launch { state.animateScrollToItem(headingAt[k]) } }
                }
            }
        }
        for ((letter, items) in groups) {
            item(key = "letter-$letter") { SectionTitle(if (letter == '#') "0–9" else letter.toString()) }
            itemsIndexed(items, key = { _, e -> e.id }) { k, e -> SubstanceRow(e, k, items.size) { nav.push(Screen.Substance(e.id)) } }
        }
    }
}

/** Nothing here yet: a drawing on one of Material's shapes, a line, and the way on. */
@Composable
fun Empty(doodle: String, title: String, line: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(128.dp).background(m.surface, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) { Doodle(doodle, 64.dp) }
        T(title, Type.heading, modifier = Modifier.padding(top = 24.dp), align = TextAlign.Center)
        T(line, Type.sm, m.onSurfaceVariant, Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp), align = TextAlign.Center)
        if (action != null) Btn(action, Modifier.padding(top = 24.dp), onClick = onAction)
    }
}

@Composable
fun SavedScreen() {
    val nav = LocalNav.current
    val list = Store.savedIds.mapNotNull { Catalogue.byId[it] }
    Page(title = tr("Saved"), subtitle = if (list.isEmpty()) null else if (list.size == 1) tr("1 substance") else tr("{0} substances", list.size)) {
        if (list.isEmpty()) item(key = "empty") {
            Empty("heart", tr("No saved substances yet"), tr("Tap the bookmark on any substance to keep it here."), tr("Search substances")) { nav.go(Tab.Search) }
        }
        itemsIndexed(list, key = { _, e -> e.id }) { k, e -> Box(Modifier.animateItem()) { SubstanceRow(e, k, list.size) { nav.push(Screen.Substance(e.id)) } } }
    }
}
