@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Detail
import uk.mahiro.journal.core.Entry
import uk.mahiro.journal.core.PairResult
import uk.mahiro.journal.core.VERDICT
import uk.mahiro.journal.core.checkPair
import uk.mahiro.journal.core.dataText
import uk.mahiro.journal.core.mechanismFor
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.rank
import uk.mahiro.journal.core.search
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.Mechanism
import uk.mahiro.journal.ui.Advice
import uk.mahiro.journal.ui.Advisories
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Cite
import uk.mahiro.journal.ui.Disclosure
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.Linked
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SearchField
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.SubstanceRow
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m

/* The mix checker. Everything that's going to be taken goes in; the answer
   is the most serious thing any two of them do together, then each pair. */

private val EXAMPLES = listOf("alcohol" to "ketamine", "mdma" to "lsd", "alprazolam" to "oxycodone", "cocaine" to "alcohol", "cannabis" to "mdma")

/** Every pair among the chosen, most serious first. */
fun pairsAmong(chosen: List<Entry>, details: Map<String, Detail?>, daily: List<Entry> = emptyList()): List<PairResult> {
    val out = ArrayList<PairResult>()
    for (i in chosen.indices) {
        for (j in i + 1 until chosen.size) out += checkPair(chosen[i], chosen[j], details[chosen[i].id], details[chosen[j].id], Catalogue.matrix)
        // The medicines taken every day are on the table without being put there.
        for (d in daily) out += checkPair(chosen[i], d, details[chosen[i].id], details[d.id], Catalogue.matrix)
    }
    return out.sortedByDescending { rank(it.verdict) }
}

@Composable
fun detailsOf(ids: List<String>): Map<String, Detail?>? {
    val key = ids.sorted().joinToString(",")
    val loaded by produceState<Pair<String, Map<String, Detail?>>?>(null, key) {
        value = key to withContext(Dispatchers.IO) { ids.associateWith { Catalogue.detail(it) } }
    }
    return loaded?.takeIf { it.first == key }?.second
}

/** Why a pair is dangerous, at length, folded away under it (components/WhyPair.tsx): the reader checking
 *  several pairs has the verdicts first, and the one who wants the mechanism has all of it. */
@Composable
private fun WhyPair(why: Mechanism, open: Boolean, onToggle: () -> Unit) {
    // Its words in line with the pair's, its own inset outside them.
    MoreToggle(tr(why.title), open, Modifier.padding(top = 4.dp).offset(x = (-10).dp), onToggle)
    Disclosure(open) {
        Column(Modifier.padding(top = 4.dp)) {
            Advisories(
                listOf(
                    Advice(tr(why.why), label = tr("Mechanism")),
                    Advice(tr(why.signs), label = tr("Clinical presentation")),
                    Advice(tr(why.worse), label = tr("Risk factors")),
                    Advice(tr(why.watch), label = tr("Warning signs and response")),
                ),
            )
            Cite(why.sources.map { tr(it) to null }, label = tr("References"))
        }
    }
}

@Composable
fun MixScreen(start: List<String>) {
    val nav = LocalNav.current
    var ids by rememberSaveable { mutableStateOf(start.filter { it in Catalogue.byId }) }
    var q by rememberSaveable { mutableStateOf("") }
    // The pairs whose why the reader has opened or closed. Kept here and not in the row, which forgets it once it has scrolled away and another page has been opened over this one.
    var unfolded by rememberSaveable { mutableStateOf(mapOf<String, Boolean>()) }
    val chosen = ids.mapNotNull { Catalogue.byId[it] }
    val hits = remember(q, ids) { if (q.isBlank()) emptyList() else search(Catalogue.index, q, 30).filter { it.entry.learn != true && it.entry.id !in ids }.take(6) }
    val medicines = Person.medicines.mapNotNull { Catalogue.byId[it.first] }.filter { it.id !in ids }
    // What's taken without being logged is on the table too, after the medicines.
    val unlogged = uk.mahiro.journal.core.habitEntries().filter { h -> h.id !in ids && medicines.none { it.id == h.id } }
    val daily = medicines + unlogged
    val details = detailsOf(if (chosen.isEmpty()) EXAMPLES.flatMap { listOf(it.first, it.second) }.distinct() else (ids + daily.map { it.id }.filter { it in Catalogue.byId }).distinct())
    val palette = c

    Page(
        title = tr("Mix"),
        // The answer, each time there is a new one.
        arrive = if (details != null && (chosen.size > 1 || (chosen.size == 1 && daily.isNotEmpty()))) (chosen + daily).map { it.id } else null,
        pinned = {
            SearchField(q, { q = it }, tr(if (chosen.isEmpty()) "Add the first substance" else "Add another"), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
        },
    ) {
        if (chosen.isNotEmpty()) item(key = "chosen") {
            FlowRow(Modifier.fillMaxWidth().animateItem(fadeOutSpec = null, placementSpec = null).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (e in chosen) {
                    InputChip(
                        selected = true,
                        onClick = { ids = ids - e.id },
                        label = { T(nameOf(e), Type.label, maxLines = 1) },
                        trailingIcon = { Glyph("close", 16.dp) },
                    )
                }
            }
        }
        if (q.isNotBlank()) {
            if (hits.isEmpty()) item(key = "none") { T(tr("No results for “{0}”.", q.trim()), Type.sm, m.onSurfaceVariant, Modifier.padding(16.dp)) }
            itemsIndexed(hits, key = { _, h -> "hit-" + h.entry.id }) { k, h ->
                Box(Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) {
                    SubstanceRow(
                        h.entry, k, hits.size,
                        sub = h.cas?.let { tr("CAS {0}", it) } ?: h.via?.let { tr("Also called {0}", it) },
                        trailing = { Glyph("plus", 22.dp, m.primary, stroke = 2f) },
                    ) {
                        ids = ids + h.entry.id
                        q = ""
                    }
                }
            }
            return@Page
        }
        if (daily.isNotEmpty()) item(key = "daily") {
            Column(Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(bottom = 8.dp)) {
                T(tr(if (medicines.isEmpty()) "Taken without logging" else if (unlogged.isEmpty()) "Taken every day" else "Taken every day, or without logging"), Type.caption, m.onSurfaceVariant, Modifier.padding(start = 4.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // A kind (grapefruit, SSRIs) has no page of its own to open: its chip leads to where it's turned on.
                    for (e in daily) AssistChip(onClick = { nav.push(if (e.id in Catalogue.byId) Screen.Substance(e.id) else Screen.SettingsPage("alerts")) }, label = { T(nameOf(e), Type.label, maxLines = 1) })
                    TextButton(onClick = { nav.push(Screen.SettingsPage(if (medicines.isEmpty()) "alerts" else "medicines")) }) { T(tr("Change"), Type.label) }
                }
            }
        }
        when {
            chosen.isEmpty() -> {
                item(key = "intro") { T(tr("Add everything you plan to take, alcohol and medicines included."), Type.sm, m.onSurfaceVariant, Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 12.dp)) }
                item(key = "common") { SectionTitle(tr("Common checks"), Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) }
                val pairs = EXAMPLES.filter { it.first in Catalogue.byId && it.second in Catalogue.byId }
                itemsIndexed(pairs, key = { _, p -> p.first + p.second }) { k, (a, b) ->
                    val ea = Catalogue.byId.getValue(a)
                    val eb = Catalogue.byId.getValue(b)
                    val verdict = details?.takeIf { a in it && b in it }?.let { checkPair(ea, eb, it[a], it[b], Catalogue.matrix).verdict }
                    Segment(
                        k, pairs.size,
                        modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                        onClick = { ids = listOf(a, b) },
                        trailing = verdict?.let { v -> { T(tr(VERDICT.getValue(v).label), Type.xsStrong, verdictColor(palette, v)) } },
                    ) { T("${nameOf(ea)} ${tr("and")} ${nameOf(eb)}") }
                }
            }
            chosen.size == 1 && daily.isEmpty() -> item(key = "one") {
                T(tr("Add another substance to check the combination."), Type.sm, m.onSurfaceVariant, Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 12.dp))
            }
            details == null -> item(key = "checking") {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    LoadingIndicator()
                    T(tr("Checking…"), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 8.dp))
                }
            }
            else -> {
                val pairs = pairsAmong(chosen, details, daily)
                val top = pairs.first()
                val words = VERDICT.getValue(top.verdict)
                val tone = verdictColor(palette, top.verdict)
                item(key = "answer") {
                    // The answer, on a quiet wash of its own colour.
                    Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(top = 4.dp, bottom = 12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (e in (chosen + daily).filter { it.id in Catalogue.byId }.take(5)) Molecule(e.id, 44.dp)
                        }
                        if (pairs.size > 1) T(tr("The most serious of {0} pairs", pairs.size), Type.caption, m.onSurfaceVariant, Modifier.padding(top = 12.dp))
                        T(tr(words.label), Type.headline, tone, Modifier.padding(top = if (pairs.size > 1) 0.dp else 12.dp))
                        T(tr(words.meaning), Type.body, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                itemsIndexed(pairs, key = { _, p -> p.a.id + "+" + p.b.id }) { k, p ->
                    val v = VERDICT.getValue(p.verdict)
                    val colour = verdictColor(palette, p.verdict)
                    Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null), index = k, count = pairs.size) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("${nameOf(p.a)} ${tr("with")} ${nameOf(p.b)}", Type.smStrong, modifier = Modifier.weight(1f))
                            T(tr(v.label), Type.xsStrong, colour)
                        }
                        val says = p.says
                        if (says != null) Linked(says, Type.sm, m.onSurfaceVariant, Modifier.padding(top = 6.dp))
                        else if (pairs.size > 1) T(tr(v.meaning), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 6.dp))
                        when {
                            p.source == "AI" -> Footnote(tr("No source covers this pair, so AI worked this out from what each one does in the body. It may be wrong: ask a pharmacist before relying on it."), Modifier.padding(top = 8.dp))
                            p.source == "Guess" -> Footnote(tr("No data on this exact combination. This is a cautious estimate based on each drug’s class"), Modifier.padding(top = 8.dp))
                            p.verdict == "Unknown" -> Footnote(tr("No source covers this pair"), Modifier.padding(top = 8.dp))
                            p.source != null -> Cite(listOf(p.source to null))
                        }
                        mechanismFor(p.a, p.b, p.verdict)?.let { why ->
                            val pair = p.a.id + "+" + p.b.id
                            // Open from the start where there's one pair to read.
                            val open = unfolded[pair] ?: (pairs.size == 1)
                            WhyPair(why, open) { unfolded = unfolded + (pair to !open) }
                        }
                    }
                }
                item(key = "foot") {
                    Column(Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Footnote(tr("Mixing advice from TripSit and PsychonautWiki. Information, not medical advice. If someone is unresponsive or breathing slowly, call emergency services."))
                        Btn(tr("First aid"), Modifier.padding(top = 8.dp), BtnKind.Tonal) { nav.push(Screen.Emergency) }
                    }
                }
            }
        }
    }
}
