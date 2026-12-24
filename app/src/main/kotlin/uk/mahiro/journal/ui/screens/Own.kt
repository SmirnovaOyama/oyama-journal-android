@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.OwnSubstance
import uk.mahiro.journal.core.OwnUnit
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.fmtDose
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.num
import uk.mahiro.journal.core.own
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.search
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SearchField
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Toggle
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular

/* What the reader keeps of their own beside the catalogue: units they
   count in (a capsule they filled, a pill with a name, a line), things
   the catalogue doesn't have, and which colour each substance's curve is
   drawn in. A unit is described once; after that a dose is so many of it,
   and the journal works out what that comes to. */

private val WORDS = listOf("pill", "capsule", "tablet", "line", "spray", "drop", "puff", "scoop", "drink")
private val OF = listOf("mg", "μg", "g", "mL")
private val ROUTES = listOf("Oral", "Sublingual", "Insufflated", "Smoked", "Vaporized", "Inhaled", "Intravenous", "Intramuscular", "Rectal", "Transdermal")
private val DECIMAL = Regex("""^\d*[.,]?\d*$""")
private fun decimal(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

/** What a unit holds, as a row says it: "40 mg each", "~40 mg each", or that it isn't known. */
internal fun eachText(u: OwnUnit): String =
    if (u.each == null) tr("Amount in each not known")
    else tr("{0} each", (if (u.estimate && u.sd == null) "~" else "") + fmtDose(u.each) + (u.sd?.takeIf { it > 0 }?.let { "±" + fmtDose(it) } ?: "") + " " + unitText(u.of))

private fun substanceNameOf(id: String, fallback: String) = Catalogue.byId[id]?.let { nameOf(it) } ?: fallback.ifEmpty { id }

@Composable
private fun Chevron() = Glyph("chevron-right", 20.dp, m.onSurfaceVariant)

@Composable
private fun SaveFab(enabled: Boolean, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        text = { T(tr("Save"), Type.label) },
        icon = { Glyph("check", 24.dp, stroke = 2.4f) },
        onClick = { if (enabled) onClick() },
        modifier = Modifier.semantics { contentDescription = tr("Save") },
        containerColor = m.primary,
        contentColor = m.onPrimary,
        elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
    )
}

/** A unit of the reader's own, made or changed. With no substance yet, that is asked first. */
@Composable
fun OwnUnitScreen(args: Screen.OwnUnit) {
    val nav = LocalNav.current
    val editing = remember(args.id) { Person.unit(args.id) }
    var substance by rememberSaveable { mutableStateOf(editing?.substance ?: args.substance ?: "") }
    var name by rememberSaveable { mutableStateOf(editing?.name ?: args.name ?: "") }
    var q by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf(editing?.label ?: "") }
    var word by rememberSaveable { mutableStateOf(editing?.unit ?: "pill") }
    var plural by rememberSaveable { mutableStateOf(editing?.plural ?: "") }
    var route by rememberSaveable { mutableStateOf(editing?.route ?: args.route?.takeIf { it.isNotEmpty() } ?: "Oral") }
    var each by rememberSaveable { mutableStateOf(editing?.each?.let { num(it) } ?: "") }
    var of by rememberSaveable { mutableStateOf(editing?.of ?: "mg") }
    var estimate by rememberSaveable { mutableStateOf(editing?.estimate ?: false) }
    var spread by rememberSaveable { mutableStateOf(editing?.sd?.let { num(it) } ?: "") }
    var note by rememberSaveable { mutableStateOf(editing?.note ?: "") }
    var archived by rememberSaveable { mutableStateOf(editing?.archived ?: false) }
    val ready = substance.isNotEmpty() && word.isNotBlank() && (each.isBlank() || decimal(each) != null)

    fun save() {
        val amount = decimal(each)?.takeIf { it > 0 }
        Person.saveUnit(
            OwnUnit(
                id = editing?.id ?: newId(),
                substance = substance,
                name = name,
                label = label.trim(),
                unit = word.trim(),
                plural = plural.trim().ifEmpty { null },
                route = route,
                each = amount,
                of = of,
                estimate = estimate && amount != null,
                sd = decimal(spread)?.takeIf { it > 0 && estimate && amount != null },
                note = note.trim(),
                archived = archived,
            ),
        )
        nav.pop()
    }

    Page(
        title = tr(if (editing != null) "Your unit" else "A unit of your own"),
        back = true,
        fab = if (substance.isEmpty()) null else ({ SaveFab(ready) { save() } }),
    ) {
        item(key = "what") {
            Column {
                SectionTitle(tr("Substance"))
                if (substance.isNotEmpty()) Segment(
                    0, 1,
                    onClick = if (editing == null) ({ substance = "" }) else null,
                    leading = if (substance in Catalogue.byId) ({ Molecule(substance, 40.dp) }) else null,
                    trailing = if (editing == null) ({ T(tr("Change"), Type.label, m.primary) }) else null,
                ) { T(substanceNameOf(substance, name)) }
                else SearchField(q, { q = it }, tr("Name or street name"))
            }
        }
        if (substance.isEmpty()) {
            val hits = if (q.isBlank()) emptyList() else search(Catalogue.index, q, 30).filter { it.entry.learn != true }.take(8)
            val lately = if (q.isNotBlank()) emptyList() else Journal.data.ingestions.sortedByDescending { it.time }.map { it.substance to it.name }.distinctBy { it.first }.take(6)
            val rows = hits.size + if (q.isBlank()) 0 else 1
            item(key = "gap") { Box(Modifier.padding(top = 8.dp)) }
            itemsIndexed(lately, key = { _, e -> "lately-" + e.first }) { k, (id, written) ->
                Segment(k, lately.size, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = {
                    substance = id
                    name = Catalogue.byId[id]?.name ?: written
                }, leading = if (id in Catalogue.byId) ({ Molecule(id, 40.dp) }) else null) { T(substanceNameOf(id, written)) }
            }
            itemsIndexed(hits, key = { _, h -> "hit-" + h.entry.id }) { k, h ->
                Segment(k, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = {
                    substance = h.entry.id
                    name = h.entry.name
                    q = ""
                }, leading = { Molecule(h.entry.id, 40.dp) }) { T(nameOf(h.entry)) }
            }
            if (q.isNotBlank()) item(key = "as-written") {
                Segment(rows - 1, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = {
                    substance = q.trim()
                    name = q.trim()
                    q = ""
                }) { T(tr("Use “{0}” as written", q.trim())) }
            }
            return@Page
        }
        item(key = "word") {
            Column {
                SectionTitle(tr("Counted in"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (w in (WORDS + listOfNotNull(word.takeIf { it.isNotBlank() && it !in WORDS }))) Chip(tr(w), on = word == w) { word = w }
                }
                Block(Modifier.padding(top = 8.dp)) {
                    Field(word, { word = it }, tr("One of it is called"), placeholder = tr("pill, capsule, line…"))
                    Field(plural, { plural = it }, tr("More than one"), Modifier.padding(top = 12.dp), placeholder = uk.mahiro.journal.core.pluralOf(word.trim()).ifEmpty { tr("Optional") })
                    Field(label, { label = it }, tr("Which one"), Modifier.padding(top = 12.dp), placeholder = tr("Blue ones, from March…"), supporting = tr("A name to tell it from your other units."))
                }
            }
        }
        item(key = "each") {
            Column {
                SectionTitle(tr("In each"))
                Block(index = 0, count = 2) {
                    Field(each, { if (DECIMAL.matches(it)) each = it }, tr("Amount"), placeholder = tr("Leave empty if you don’t know"), suffix = unitText(of), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), bare = true)
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (u in OF) Chip(unitText(u), on = of == u) { of = u }
                    }
                }
                Segment(1, 2, onClick = { estimate = !estimate }, supporting = { T(tr("The amount is a guess"), Type.sm) }, trailing = { Toggle(estimate) { estimate = it } }) { T(tr("Estimate")) }
                uk.mahiro.journal.ui.Disclosure(estimate && decimal(each) != null) {
                    Block(Modifier.padding(top = 2.dp)) {
                        Field(spread, { if (DECIMAL.matches(it)) spread = it }, tr("Give or take"), placeholder = tr("Give or take (optional)"), suffix = "± " + unitText(of), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), bare = true)
                    }
                }
                Footnote(tr("A pill’s weight isn’t its dose, and two pills that look alike can hold different amounts. Where you can, have one tested."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        item(key = "route") {
            Column {
                SectionTitle(tr("Route"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in (ROUTES.take(6) + listOfNotNull(route.takeIf { it !in ROUTES.take(6) }))) Chip(roaName(r), on = route == r) { route = r }
                }
            }
        }
        item(key = "note") {
            Column {
                SectionTitle(tr("Note"))
                Block { Field(note, { note = it }, tr("Note"), Modifier.fillMaxWidth(), placeholder = tr("Where it’s from, what a test showed…"), singleLine = false, minLines = 2) }
            }
        }
        if (editing != null) item(key = "keep") {
            Column(Modifier.padding(top = 12.dp)) {
                Segment(0, 1, onClick = { archived = !archived }, supporting = { T(tr("Kept for the doses counted in it, but no longer offered in the dose form."), Type.sm) }, trailing = { Toggle(archived) { archived = it } }) { T(tr("Used up")) }
                Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    Btn(tr("Delete this unit"), kind = BtnKind.Danger, icon = "trash") {
                        Person.removeUnit(editing.id)
                        nav.pop()
                    }
                }
            }
        }
    }
}

/** Every unit the reader keeps: the ones in use, then the ones used up. */
@Composable
fun OwnUnitsScreen() {
    val nav = LocalNav.current
    val units = Person.units
    val live = units.filter { !it.archived }
    val spent = units.filter { it.archived }
    Page(
        title = tr("Your units"),
        back = true,
        fab = {
            ExtendedFloatingActionButton(
                text = { T(tr("New unit"), Type.label) },
                icon = { Glyph("plus", 24.dp, stroke = 2f) },
                onClick = { nav.push(Screen.OwnUnit()) },
                modifier = Modifier.semantics { contentDescription = tr("New unit") },
                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
            )
        },
    ) {
        if (units.isEmpty()) item(key = "empty") {
            Empty("flask", tr("No units yet"), tr("Describe a pill, a capsule or a line once: what it holds, and what you call it. After that you log how many you took, and the amount is worked out for you."))
        }
        for ((title, list) in listOf("In use" to live, "Used up" to spent)) {
            if (list.isEmpty()) continue
            if (spent.isNotEmpty()) item(key = "title-$title") { SectionTitle(tr(title)) }
            itemsIndexed(list, key = { _, u -> "unit-" + u.id }) { k, u ->
                Segment(
                    k, list.size,
                    modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                    onClick = { nav.push(Screen.OwnUnit(id = u.id)) },
                    leading = if (u.substance in Catalogue.byId) ({ Molecule(u.substance, 40.dp) }) else null,
                    supporting = { T(listOf(substanceNameOf(u.substance, u.name), roaName(u.route), eachText(u)).joinToString(" · "), Type.sm.tabular) },
                    trailing = { Chevron() },
                ) { T(u.label.ifBlank { u.unit }) }
            }
        }
    }
}

/** Something the catalogue doesn't have, described by the reader: what it's measured in, and what it is. */
@Composable
fun OwnSubstanceScreen(start: String?) {
    val nav = LocalNav.current
    val editing = remember(start) { start?.let { Person.substance(it) } }
    var name by rememberSaveable { mutableStateOf(editing?.name ?: start ?: "") }
    var unit by rememberSaveable { mutableStateOf(editing?.unit ?: "mg") }
    var says by rememberSaveable { mutableStateOf(editing?.says ?: "") }
    val taken = name.isNotBlank() && Catalogue.resolve(name.trim()) != null
    val ready = name.isNotBlank()

    Page(
        title = tr(if (editing != null) "Your substance" else "A substance of your own"),
        back = true,
        fab = { SaveFab(ready) {
            // Renamed, the old one goes: it is kept under its name.
            if (editing != null && !editing.name.equals(name.trim(), ignoreCase = true)) Person.removeSubstance(editing.name)
            Person.saveSubstance(OwnSubstance(name = name.trim(), unit = unit, says = says.trim()))
            nav.pop()
        } },
    ) {
        item(key = "name") {
            Column {
                Block { Field(name, { name = it }, tr("Name"), placeholder = tr("What you call it")) }
                if (taken) Footnote(tr("The catalogue already has something by this name. Logged from the catalogue, it comes with doses, timings and mix warnings; one of your own doesn’t."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        item(key = "unit") {
            Column {
                SectionTitle(tr("Measured in"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (u in listOf("mg", "μg", "g", "mL", "tabs", "drinks", "puffs")) Chip(unitText(u), on = unit == u) { unit = u }
                }
            }
        }
        item(key = "says") {
            Column {
                SectionTitle(tr("About it"))
                Block { Field(says, { says = it }, tr("About it"), Modifier.fillMaxWidth(), placeholder = tr("What it is, where it’s from, what to watch for…"), singleLine = false, minLines = 3) }
                Footnote(tr("The journal knows nothing about a substance of your own: no dose scale, no timing, no mix warnings. It’s logged as you write it."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        if (editing != null) item(key = "delete") {
            Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                Btn(tr("Delete this description"), kind = BtnKind.Danger, icon = "trash") {
                    Person.removeSubstance(editing.name)
                    nav.pop()
                }
            }
        }
    }
}

@Composable
fun OwnSubstancesScreen() {
    val nav = LocalNav.current
    val list = Person.substances
    Page(
        title = tr("Your substances"),
        back = true,
        fab = {
            ExtendedFloatingActionButton(
                text = { T(tr("New substance"), Type.label) },
                icon = { Glyph("plus", 24.dp, stroke = 2f) },
                onClick = { nav.push(Screen.OwnSubstance(null)) },
                modifier = Modifier.semantics { contentDescription = tr("New substance") },
                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
            )
        },
    ) {
        if (list.isEmpty()) item(key = "empty") {
            Empty("molecule", tr("Nothing of your own yet"), tr("For something the catalogue doesn’t have. Give it a name, a unit and a few words, and it’s offered whenever you log a dose."))
        }
        itemsIndexed(list, key = { _, o -> "own-" + o.name }) { k, o ->
            val doses = Journal.data.ingestions.own().count { it.substance.equals(o.name, ignoreCase = true) }
            Segment(
                k, list.size,
                modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null),
                onClick = { nav.push(Screen.OwnSubstance(o.name)) },
                supporting = { T(listOfNotNull(unitText(o.unit), if (doses == 1) tr("1 dose") else if (doses > 1) tr("{0} doses", doses) else null, o.says.takeIf { it.isNotBlank() }).joinToString(" · "), Type.sm, maxLines = 2) },
                trailing = { Chevron() },
            ) { T(o.name) }
        }
    }
}

/** One of the ten colours a curve can be drawn in, to choose. */
@Composable
private fun Swatch(index: Int, on: Boolean, onClick: () -> Unit) {
    val said = tr("Colour {0}", index + 1)
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .then(if (on) Modifier.border(2.dp, m.onSurface, CircleShape) else Modifier)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                selected = on
                contentDescription = said
            },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(if (on) 22.dp else 26.dp).clip(CircleShape).background(Tok.curves[index])) }
}

/** Which colour each substance in the journal is drawn in, on every chart. */
@Composable
fun CurveColoursScreen() {
    val ids = remember(Journal.data.ingestions) { Journal.data.ingestions.sortedByDescending { it.time }.map { it.substance to it.name }.distinctBy { it.first } }
    Page(title = tr("Curve colours"), back = true) {
        if (ids.isEmpty()) item(key = "empty") { T(tr("A substance gets a colour the first time you log it."), Type.sm, m.onSurfaceVariant, Modifier.padding(16.dp)) }
        else item(key = "says") { Footnote(tr("Each substance keeps one colour on every chart. They’re handed out in order; change any of them here."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        itemsIndexed(ids, key = { _, e -> "colour-" + e.first }) { k, (id, written) ->
            val chosen = Journal.colorIndex(id)
            Block(Modifier.animateItem(fadeOutSpec = null, placementSpec = null), index = k, count = ids.size) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (id in Catalogue.byId) Molecule(id, 32.dp)
                    T(substanceNameOf(id, written), Type.body, modifier = Modifier.weight(1f))
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Tok.curves.indices.forEach { n -> Swatch(n, n == chosen) { Journal.setColor(id, Tok.curveNames[n]) } }
                }
            }
        }
    }
}
