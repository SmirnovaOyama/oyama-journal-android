package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.FEATURES
import uk.mahiro.journal.core.HABITS
import uk.mahiro.journal.core.habitEntry
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.PairResult
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.VERDICT
import uk.mahiro.journal.core.checkPair
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.rank
import uk.mahiro.journal.core.search
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.IconBtn
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SearchField
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.SubstanceRow
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Toggle
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m

/* What the journal knows of the person besides their doses: the medicines
   taken every day (pages/Medicines.tsx), and which of the journal's extras
   are on (pages/Features.tsx). */

/** The pairs among these that are a caution or worse, worst first. */
@Composable
fun medicinePairs(ids: List<String>): List<PairResult> {
    val entries = ids.mapNotNull { Catalogue.byId[it] }
    val details = detailsOf(entries.map { it.id }) ?: return emptyList()
    return remember(entries, details) {
        val out = ArrayList<PairResult>()
        for (i in entries.indices) for (j in i + 1 until entries.size) out += checkPair(entries[i], entries[j], details[entries[i].id], details[entries[j].id], Catalogue.matrix)
        out.filter { rank(it.verdict) >= rank("Caution") }.sortedByDescending { rank(it.verdict) }
    }
}

@Composable
fun MedicinesScreen() {
    val nav = LocalNav.current
    var q by rememberSaveable { mutableStateOf("") }
    val meds = Person.data.medicines.filter { it.value.on }.entries.sortedByDescending { it.value.at }.map { it.key to it.value.name }
    val hits = remember(q, meds) { if (q.isBlank()) emptyList() else search(Catalogue.index, q, 30).filter { h -> h.entry.learn != true && meds.none { it.first == h.entry.id } }.take(6) }
    val pairs = medicinePairs(meds.map { it.first })
    val palette = c
    Page(title = tr("Daily medicines"), back = true) {
        item(key = "says") {
            T(tr("This is for what you take every day, such as an antidepressant, lithium or a hormone. The mix checker, substance pages and the dose form treat it as already taken."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
        item(key = "find") { SearchField(q, { q = it }, tr("Name or brand name"), Modifier.padding(vertical = 8.dp)) }
        if (isCareSearch(q)) careNote(q)
        if (q.isNotBlank() && hits.isEmpty() && !isCareSearch(q)) item(key = "none") {
            T(tr("No results for “{0}”.", q.trim()), Type.sm, m.onSurfaceVariant, Modifier.padding(16.dp))
        }
        hits.forEachIndexed { k, h ->
            item(key = "hit-" + h.entry.id) {
                SubstanceRow(h.entry, k, hits.size, sub = h.cas?.let { tr("CAS {0}", it) } ?: h.via?.let { tr("Also called {0}", it) }, band = false) {
                    Person.setMedicine(h.entry.id, h.entry.name, true)
                    q = ""
                }
            }
        }
        if (meds.isNotEmpty()) {
            item(key = "every") { SectionTitle(tr("Every day")) }
            meds.forEachIndexed { k, (id, name) ->
                item(key = "med-$id") {
                    val e = Catalogue.byId[id]
                    val shown = e?.let { nameOf(it) } ?: name
                    Segment(
                        k, meds.size,
                        Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                        onClick = { if (e != null) nav.push(Screen.Substance(id)) },
                        leading = e?.let { { Molecule(id, 40.dp) } },
                        trailing = { IconBtn("close", tr("Remove {0}", shown)) { Person.setMedicine(id, name, false) } },
                    ) { T(shown, maxLines = 1) }
                }
            }
        }
        if (pairs.isNotEmpty()) {
            item(key = "together") { SectionTitle(tr("Together")) }
            pairs.forEachIndexed { k, p ->
                item(key = "pair-" + p.a.id + p.b.id) {
                    val v = VERDICT.getValue(p.verdict)
                    Segment(
                        k, pairs.size,
                        onClick = { nav.show(Screen.Mix(listOf(p.a.id, p.b.id))) },
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T(tr(v.label), Type.smStrong, verdictColor(palette, p.verdict))
                                Glyph("chevron-right", 20.dp, m.onSurfaceVariant)
                            }
                        },
                    ) { T("${nameOf(p.a)} + ${nameOf(p.b)}") }
                }
            }
            item(key = "together-says") {
                Footnote(tr("What the sources say about taking these together. If they were prescribed together, that was your prescriber’s call. Don’t stop either one because of this; ask your prescriber."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        item(key = "kept") { Footnote(tr("Everything stays on this device and is never sent anywhere."), Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) }
    }
}

/** What's taken without being logged, a switch each: checked against every dose as if it had been. */
@Composable
fun AlertsScreen() {
    val nav = LocalNav.current
    Page(title = tr("Combination alerts"), back = true) {
        item(key = "says") {
            T(tr("Turn on what you take without logging it: a drink, coffee, the pill. The dose form, substance pages and the mix checker then warn about it as if it were logged."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        for ((group, title) in listOf("Everyday" to "Everyday things", "Medicines" to "Medicines, by kind")) {
            val list = HABITS.filter { it.group == group }.mapNotNull { h -> habitEntry(h.id) }
            item(key = "title-$group") { SectionTitle(tr(title)) }
            list.forEachIndexed { k, e ->
                item(key = "habit-" + e.id) {
                    // Named among the daily medicines, it is checked already, and more exactly.
                    val named = Person.isMedicine(e.id)
                    val on = named || Person.isHabit(e.id)
                    Segment(
                        k, list.size,
                        onClick = { if (!named) Person.setHabit(e.id, !on) },
                        supporting = if (named) ({ T(tr("Already one of your daily medicines"), Type.sm) }) else null,
                        trailing = { Toggle(on) { if (!named) Person.setHabit(e.id, it) } },
                    ) { T(nameOf(e)) }
                }
            }
        }
        item(key = "named") {
            Footnote(tr("A kind is checked by what the sources say of the whole kind. A medicine you can name is checked more exactly under Daily medicines."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (Features.on("medicines")) item(key = "medicines") {
            Segment(0, 1, onClick = { nav.push(Screen.SettingsPage("medicines")) }, trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) }) { T(tr("Daily medicines")) }
        }
        item(key = "kept") { Footnote(tr("Everything stays on this device and is never sent anywhere."), Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) }
    }
}

@Composable
fun FeaturesScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // The session in a notification needs leave to post one: asked as it's turned on, and on only if it's given.
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { given ->
        if (given) Features.set(uk.mahiro.journal.outside.LiveUpdate.FEATURE, true)
    }
    val choose = { id: String, on: Boolean ->
        when {
            id != uk.mahiro.journal.outside.LiveUpdate.FEATURE || !on || uk.mahiro.journal.outside.LiveUpdate.allowed(context) -> Features.set(id, on)
            android.os.Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED ->
                ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            // Allowed, but the app's notifications are turned off in the phone's settings: that's where they're turned on.
            else -> context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }
    Page(title = tr("Features"), back = true) {
        item(key = "says") {
            T(tr("All of these are on by default. Turning one off hides it, but anything it saved (limits, medicines, products) is kept and comes back when you turn it on again."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
        for (g in FEATURES) {
            item(key = "g-" + g.group) { SectionTitle(tr(g.group)) }
            g.items.forEachIndexed { k, f ->
                item(key = "f-" + f.id) {
                    Segment(
                        k, g.items.size,
                        onClick = { choose(f.id, !Features.on(f.id)) },
                        supporting = { T(tr(f.says), Type.sm) },
                        trailing = { Toggle(Features.on(f.id)) { choose(f.id, it) } },
                    ) { T(tr(f.label)) }
                }
            }
        }
    }
}
