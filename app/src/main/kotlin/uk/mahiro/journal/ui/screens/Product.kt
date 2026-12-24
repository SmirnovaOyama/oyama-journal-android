package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.KnownProduct
import uk.mahiro.journal.core.PARACETAMOL
import uk.mahiro.journal.core.PARACETAMOL_DAY_MG
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Product
import uk.mahiro.journal.core.ProductPart
import uk.mahiro.journal.core.SESSION_GAP
import uk.mahiro.journal.core.convertAmount
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.gramsText
import uk.mahiro.journal.core.knownProduct
import uk.mahiro.journal.core.knownWhat
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.paracetamolMg
import uk.mahiro.journal.core.phraseList
import uk.mahiro.journal.core.search
import uk.mahiro.journal.core.searchKnownProducts
import uk.mahiro.journal.core.sessionName
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.IconBtn
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SearchField
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.AmountRail
import uk.mahiro.journal.ui.Advisories
import uk.mahiro.journal.ui.Advice
import uk.mahiro.journal.core.logWarnings
import uk.mahiro.journal.core.own
import uk.mahiro.journal.core.recentTo
import uk.mahiro.journal.core.PARACETAMOL_SOURCE
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Tab
import uk.mahiro.journal.ui.Toggle
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.WhenRow
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular

/* Logging a product with more than one ingredient (components/ProductForm.tsx):
   a cold medicine, taken for one thing in it, that carries others with it.
   Its ingredients are read off the box once and kept; after that, so many
   tablets are logged as so much of each ingredient, each a dose of its own,
   so the journal's warnings and paracetamol's running total see what was
   really taken. A box comes filled in only where its label is on a public
   record, said where it was read and to be checked against the box in hand. */

private val PERS = listOf("tablet", "capsule", "mL", "sachet", "piece")
private val PART_UNITS = listOf("mg", "μg", "g")
private val DECIMAL = Regex("""^\d*[.,]?\d*$""")
private fun num(s: String) = s.trim().replace(',', '.').toDoubleOrNull()

private data class DraftPart(val substance: String, val name: String, val amount: String, val unit: String)
private data class Draft(val id: String, val name: String, val per: String, val parts: List<DraftPart>, val route: String? = null, val from: String? = null)

private fun draftOf(k: KnownProduct, id: String = newId()) = Draft(
    id = id, name = k.name, per = k.per, from = k.id,
    parts = k.parts.map { DraftPart(it.substance, it.name, fmtAmount("%.4g".format(java.util.Locale.ROOT, it.amount).toDouble()), it.unit) },
)

private fun partName(substance: String, name: String) = Catalogue.byId[substance]?.let { nameOf(it) } ?: name

@Composable
private fun PartName(substance: String, name: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (substance in Catalogue.byId) Molecule(substance, 28.dp)
        T(partName(substance, name), Type.sm)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductScreen(args: Screen.Product) {
    val nav = LocalNav.current
    val products = Person.products
    val known = args.initial?.takeIf { it.startsWith("known:") }?.let { knownProduct(it.removePrefix("known:")) }
    val keptKnown = known?.let { k -> products.firstOrNull { it.name == k.name } }
    var chosen by rememberSaveable {
        mutableStateOf(keptKnown?.id ?: args.initial?.takeIf { id -> products.any { it.id == id } } ?: products.singleOrNull()?.takeIf { known == null }?.id)
    }
    var draft by remember {
        mutableStateOf(if (known != null && keptKnown == null) draftOf(known) else if (products.isNotEmpty() || known != null) null else Draft(newId(), "", "tablet", emptyList()))
    }
    var q by rememberSaveable { mutableStateOf("") }
    var countText by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var fresh by rememberSaveable { mutableStateOf(!args.join) }
    val product = chosen?.let { id -> products.firstOrNull { it.id == id } }

    val d = draft
    if (d != null) {
        val valid = d.parts.filter { (num(it.amount) ?: 0.0) > 0 }
        val canSave = d.name.isNotBlank() && valid.isNotEmpty() && valid.size == d.parts.size
        val fromKnown = d.from?.let { knownProduct(it) }
        val hits = remember(q) { if (q.isBlank()) emptyList() else search(Catalogue.index, q, 7).filter { it.entry.learn != true }.take(5) }
        fun setPart(k: Int, p: DraftPart) { draft = d.copy(parts = d.parts.mapIndexed { i, x -> if (i == k) p else x }) }
        fun addPart(substance: String, name: String) {
            if (d.parts.none { it.substance == substance }) draft = d.copy(parts = d.parts + DraftPart(substance, name, "", "mg"))
            q = ""
        }
        Page(
            title = tr("Product"),
            back = true,
            fab = if (!canSave) null else ({
                ExtendedFloatingActionButton(
                    text = { T(tr("Save"), Type.label) },
                    icon = { Glyph("check", 24.dp, stroke = 2.4f) },
                    onClick = {
                        val saved = Product(id = d.id, name = d.name.trim(), per = d.per, parts = d.parts.map { ProductPart(it.substance, it.name, num(it.amount)!!, it.unit) }, route = d.route)
                        Person.saveProduct(saved)
                        chosen = saved.id
                        draft = null
                    },
                    modifier = Modifier.semantics { contentDescription = tr("Save") },
                    containerColor = m.primary,
                    contentColor = m.onPrimary,
                    elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                )
            }),
        ) {
            item(key = "name") {
                Column {
                    Block { Field(d.name, { draft = d.copy(name = it) }, tr("Product"), placeholder = tr("Its name, as on the box")) }
                    if (d.from == null) for (k in searchKnownProducts(d.name)) {
                        Segment(0, 1, Modifier.padding(top = 8.dp), onClick = { draft = draftOf(k, d.id) }, supporting = { T(knownWhat(k), Type.sm) }) {
                            T(tr("Fill in from the label of {0}", k.name), color = m.primary)
                        }
                    }
                }
            }
            item(key = "per") {
                Column {
                    SectionTitle(tr("Comes as"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (p in PERS) Chip(trSense(p, "per"), on = d.per == p) { draft = d.copy(per = p) }
                    }
                }
            }
            item(key = "in-one") { SectionTitle(tr("In one {0}", trSense(d.per, "per"))) }
            d.parts.forEachIndexed { k, p ->
                item(key = "part-" + p.substance) {
                    Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null), index = k, count = d.parts.size) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PartName(p.substance, p.name, Modifier.weight(1f))
                            IconBtn("close", tr("Remove {0}", partName(p.substance, p.name))) { draft = d.copy(parts = d.parts.filterIndexed { i, _ -> i != k }) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Field(p.amount, { if (DECIMAL.matches(it)) setPart(k, p.copy(amount = it)) }, tr("Amount"), Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (u in PART_UNITS) Chip(u, on = p.unit == u) { setPart(k, p.copy(unit = u)) } }
                        }
                    }
                }
            }
            item(key = "find") { SearchField(q, { q = it }, if (d.parts.isEmpty()) tr("Add an ingredient") else tr("Add another ingredient"), Modifier.padding(top = 8.dp)) }
            if (q.isNotBlank()) {
                val rows = hits.size + 1
                hits.forEachIndexed { k, h ->
                    item(key = "hit-" + h.entry.id) {
                        Segment(k, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = { addPart(h.entry.id, h.entry.name) }, leading = { Molecule(h.entry.id, 36.dp) }) { T(nameOf(h.entry)) }
                    }
                }
                item(key = "as-written") {
                    Segment(rows - 1, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = { addPart(q.trim(), q.trim()) }) { T(tr("Add “{0}” as written", q.trim()), color = m.onSurfaceVariant) }
                }
            }
            item(key = "says") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (fromKnown != null) {
                        val per = if (fromKnown.per == "mL") tr("{0} mL", fromKnown.labelPer) else tr("{0} tablets", fromKnown.labelPer)
                        Footnote(
                            tr("Filled in from the label of {0} as sold in Japan: what it lists for {1}, divided by {1}. Check it against your box, which may differ by country or by year.", fromKnown.name, per) + " " +
                                tr("Amounts are of the salt the label names: {0}.", phraseList(fromKnown.parts.map { it.label })),
                        )
                        uk.mahiro.journal.ui.Cite(listOf(tr("PMDA package insert") to fromKnown.source.url))
                    } else Footnote(tr("Each active ingredient and its amount are listed on the box or leaflet. Products differ from country to country, so nothing is filled in for you."))
                    if (products.isNotEmpty()) Btn(tr("Cancel"), Modifier.padding(top = 8.dp), BtnKind.Text) { draft = null }
                }
            }
        }
        return
    }

    // So many of one that's kept.
    val count = num(countText)?.takeIf { it > 0 }
    val taken = if (product != null && count != null) product.parts.map { it to it.amount * count } else emptyList()
    val byMl = product?.per == "mL"
    val all = Journal.data.ingestions
    val mine = all.own()
    val joins = remember(all, time / 60_000) {
        val before = all.filter { it.t <= time }
        if (before.isEmpty()) null else sessionsOf(before).first().takeIf { time - it.end <= SESSION_GAP }
    }
    // Each ingredient's page, and those of what was taken in the day around it, for the scales and the warnings.
    val around = remember(all, time / 60_000) { recentTo(all, time, null) }
    val pages = detailsOf((taken.map { it.first.substance } + around.map { it.substance } + Person.medicines.map { it.first } + Person.habits).distinct().filter { it in Catalogue.byId })
    val weight = Store.weightKg
    val warnings = if (pages == null) emptyList() else taken.flatMap { (p, total) ->
        logWarnings(p.substance, Catalogue.byId[p.substance], pages[p.substance], total, p.unit, time, null, pages)
    }.filter { it.source != PARACETAMOL_SOURCE }.distinctBy { it.text }
    val apap = taken.firstOrNull { it.first.substance == PARACETAMOL }
    val apapTotal = apap?.let { (p, total) -> convertAmount(total, p.unit, "mg")?.let { it + paracetamolMg(mine, time, null) } }

    fun log() {
        if (product == null || count == null) return
        val note = if (byMl) tr("{0} mL of {1}", fmtAmount(count), product.name) else "${fmtAmount(count)} × ${product.name}"
        // A new session starts at the first ingredient; the rest follow a
        // millisecond later, so they join it and not the old one.
        val startsNew = joins != null && fresh
        taken.forEachIndexed { k, (p, total) ->
            Journal.add(
                Ingestion(
                    id = newId(),
                    substance = p.substance,
                    name = Catalogue.byId[p.substance]?.name ?: p.name,
                    route = product.route ?: "Oral",
                    dose = "%.6g".format(java.util.Locale.ROOT, total).toDouble(),
                    unit = p.unit,
                    time = (if (startsNew && k > 0) time + 1 else time).toDouble(),
                    note = note,
                    fresh = if (startsNew && k == 0) true else null,
                ),
            )
        }
        // Back past the dose form it was opened from, to the journal.
        if (nav.tab == Tab.Journal) while (nav.stack.size > 1 && nav.stack.last().screen.let { it is Screen.Product || it is Screen.Log }) nav.pop()
        else nav.go(Tab.Journal)
    }

    Page(
        title = tr("A product with several ingredients"),
        back = true,
        fab = if (taken.isEmpty()) null else ({
            ExtendedFloatingActionButton(
                text = { T(tr("Log it"), Type.label) },
                icon = { Glyph("check", 24.dp, stroke = 2.4f) },
                onClick = { log() },
                modifier = Modifier.semantics { contentDescription = tr("Log it") },
                containerColor = m.primary,
                contentColor = m.onPrimary,
                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
            )
        }),
    ) {
        item(key = "products") {
            Column {
                SectionTitle(tr("Product"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in products) Chip(p.name, on = chosen == p.id) { chosen = p.id }
                    Chip(tr("New product"), on = false) { draft = Draft(newId(), "", "tablet", emptyList()) }
                }
            }
        }
        if (product == null) return@Page
        item(key = "in-one") { SectionTitle(tr("In one {0}", trSense(product.per, "per"))) }
        product.parts.forEachIndexed { k, p ->
            item(key = "has-" + product.id + p.substance) {
                Segment(k, product.parts.size, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), trailing = { T("${fmtAmount(p.amount)} ${p.unit}", Type.sm.tabular, m.onSurfaceVariant) }) { PartName(p.substance, p.name) }
            }
        }
        item(key = "edit-" + product.id) {
            Row(Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) {
                Btn(tr("Edit"), kind = BtnKind.Text) { draft = Draft(product.id, product.name, product.per, product.parts.map { DraftPart(it.substance, it.name, fmtAmount(it.amount), it.unit) }, product.route) }
                Btn(tr("Delete"), kind = BtnKind.Text) {
                    Person.removeProduct(product.id)
                    chosen = null
                }
            }
        }
        item(key = "count") {
            Column {
                Block { Field(countText, { if (DECIMAL.matches(it)) countText = it }, if (byMl) tr("Volume (mL)") else tr("Quantity"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)) }
                Gap(8.dp)
            }
        }
        taken.forEachIndexed { k, (p, total) ->
            item(key = "taken-" + p.substance) {
                // By the product's route where this ingredient is documented by it, else by the first it is.
                val rows = pages?.get(p.substance)?.doseRows?.filter { it.segments != null }
                val row = rows?.firstOrNull { it.roa == (product.route ?: "Oral") } ?: rows?.firstOrNull()
                val onScale = row?.let { convertAmount(total, p.unit, it.unit, weight) }
                Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null), index = k, count = taken.size) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PartName(p.substance, p.name, Modifier.weight(1f))
                        T("${fmtAmount(total)} ${p.unit}", Type.smStrong.tabular)
                    }
                    if (row != null && onScale != null) AmountRail(row, onScale, Modifier.padding(top = 10.dp), sugar = p.substance == "glucose" || p.substance == "sugar", quiet = true)
                }
            }
        }
        if (warnings.isNotEmpty()) item(key = "warnings") {
            Column(Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val grave = warnings.filter { it.danger }
                val mild = warnings.filter { !it.danger }
                if (grave.isNotEmpty()) Advisories(grave.map { Advice(it.text, source = it.source?.name, url = it.source?.url) }, tone = c.danger)
                if (mild.isNotEmpty()) Advisories(mild.map { Advice(it.text, source = it.source?.name, url = it.source?.url) })
            }
        }
        if (apapTotal != null && Features.on("paracetamol")) item(key = "apap") {
            val over = apapTotal > PARACETAMOL_DAY_MG
            T(
                if (over) tr("With this dose, you’d have {0} of paracetamol in 24 hours, more than the 4 g limit for adults. Too much can damage your liver. Get medical advice now.", gramsText(apapTotal))
                else tr("With this dose: {0} of paracetamol in 24 hours. The adult limit is 4 g.", gramsText(apapTotal)),
                Type.sm, if (over) c.danger else m.onSurfaceVariant, Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        item(key = "when") {
            Column {
                SectionTitle(tr("Taken at"))
                WhenRow(time, { time = it })
                if (joins != null) {
                    val name = Journal.data.meta[joins.id]?.title?.takeIf { it.isNotBlank() } ?: sessionName(joins)
                    Segment(
                        0, 1, Modifier.padding(top = 8.dp),
                        onClick = { fresh = !fresh },
                        supporting = { T(if (fresh) tr("This starts a new one, apart from {0}.", name) else tr("Added to {0}.", name), Type.sm) },
                        trailing = { Toggle(fresh) { fresh = it } },
                    ) { T(tr("Start a new session")) }
                }
            }
        }
    }
}
