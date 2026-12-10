@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.DAY
import uk.mahiro.journal.core.Detail
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.SESSION_GAP
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.convertAmount
import uk.mahiro.journal.core.dayLabel
import uk.mahiro.journal.core.doseText
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.isPerKg
import uk.mahiro.journal.core.logWarnings
import uk.mahiro.journal.core.olderThanDay
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.LastTime
import uk.mahiro.journal.core.lastTime
import uk.mahiro.journal.core.knownWhat
import uk.mahiro.journal.core.searchKnownProducts
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.num
import uk.mahiro.journal.core.recentTo
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.search
import uk.mahiro.journal.core.sessionName
import uk.mahiro.journal.core.sessionOver
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.substancesOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.ui.Advice
import uk.mahiro.journal.ui.Advisories
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.dayMonth
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.IconBtn
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SearchField
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.SubstanceRow
import uk.mahiro.journal.ui.AmountRail
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Tab
import uk.mahiro.journal.ui.Toggle
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/* Logging a dose, or changing one: what, how, how much and when. What the
   journal already holds is read as it's filled in, and anything worth
   knowing before the dose is taken is said above the button. */

private val ROUTES = listOf("Oral", "Sublingual", "Insufflated", "Smoked", "Vaporized", "Inhaled", "Intravenous", "Intramuscular", "Rectal", "Transdermal")
private val UNITS = listOf("mg", "μg", "g", "mL", "tabs", "drinks", "puffs")
private val MASS = Regex("^(g|mg|μg|µg)$")
private val AMOUNT = Regex("^\\d*[.,]?\\d*$")

/** When a dose was taken, as the form says it: Now, Today 21:30, Yesterday 23:10, or the day. */
private fun whenLabel(t: Long, now: Long, following: Boolean): String {
    if (following) return tr("Now")
    val hm = clockOf(t)
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val day = Calendar.getInstance().apply { timeInMillis = t }
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (same(day, today)) return tr("Today {0}", hm)
    today.add(Calendar.DAY_OF_YEAR, -1)
    if (same(day, today)) return tr("Yesterday {0}", hm)
    return "${dayLabel(t)} $hm"
}

@Composable
fun LogScreen(args: Screen.Log) {
    val nav = LocalNav.current
    val now = rememberNow()
    val editing: Ingestion? = remember(args.edit) { Journal.data.ingestions.firstOrNull { it.id == args.edit } }
    val start = editing?.substance ?: args.substance

    var substance by rememberSaveable { mutableStateOf(start?.takeIf { it in Catalogue.byId }) }
    var custom by rememberSaveable { mutableStateOf(editing?.takeIf { it.substance !in Catalogue.byId }?.let { it.name.ifEmpty { it.substance } } ?: "") }
    var q by rememberSaveable { mutableStateOf("") }
    var route by rememberSaveable { mutableStateOf(editing?.route ?: args.route ?: "") }
    var amount by rememberSaveable { mutableStateOf((editing?.dose ?: args.dose)?.let { num(it) } ?: "") }
    var unit by rememberSaveable { mutableStateOf(editing?.unit ?: args.unit ?: "") }
    var estimate by rememberSaveable { mutableStateOf(editing?.estimate ?: false) }
    // Until a time is chosen, a new dose is taken now, whenever the button is pressed.
    var chosen by rememberSaveable { mutableStateOf(editing?.t) }
    val time = chosen ?: now
    var note by rememberSaveable { mutableStateOf(editing?.note ?: "") }
    var fresh by rememberSaveable { mutableStateOf(if (editing != null) editing.fresh == true else !args.join) }
    var pickingTime by remember { mutableStateOf(false) }
    var pickingDay by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }

    val entry = substance?.let { Catalogue.byId[it] }
    // What this dose is logged under: the catalogue's id, or the name as typed.
    val key = entry?.id ?: custom.trim()
    val loaded by produceState<Pair<String, Detail?>?>(null, substance) {
        val id = substance
        value = if (id == null) null else id to withContext(Dispatchers.IO) { Catalogue.detail(id) }
    }
    val loading = substance != null && loaded?.first != substance
    val detail = loaded?.takeIf { it.first == substance }?.second

    // The routes this substance is documented by, once its page is read:
    // offered before, six chips shrank to the one that applies.
    val routes: List<String>? = remember(detail, loading, key) {
        if (loading || key.isEmpty()) null
        else ((detail?.doseRows?.map { it.roa } ?: emptyList()) + (detail?.durationRows?.map { it.roa } ?: emptyList())).filter { it.isNotEmpty() }.distinct().ifEmpty { ROUTES.take(6) }
    }
    val row = detail?.doseRows?.firstOrNull { it.roa == route }
    // One effect, in order: the route first, then the unit that route is
    // dosed in. As two, the second ran in the same pass as the first and
    // still saw no row for the route just chosen, so everything came out in mg.
    LaunchedEffect(routes, route) {
        if (routes == null) return@LaunchedEffect
        if (route.isEmpty() || (route !in routes && route !in ROUTES)) {
            route = routes[0]
            return@LaunchedEffect
        }
        if (unit.isEmpty()) unit = detail?.doseRows?.firstOrNull { it.roa == route }?.unit?.takeIf { it.isNotEmpty() } ?: "mg"
    }

    val dose = amount.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    val doseOk = amount.isBlank() || dose != null
    val weight = Store.weightKg
    val inRowUnit = if (row != null && dose != null) convertAmount(dose, unit, row.unit, weight) else null
    val perKg = if (weight != null && dose != null && dose > 0 && MASS.matches(unit.substringBefore('/').trim()) && !isPerKg(unit)) {
        tr("{0} {1}/kg at {2}", fmtAmount(dose / weight), unitText(unit), "${num(weight)} ${tr("kg")}")
    } else null

    val all = Journal.data.ingestions
    // The session this dose would join: one within twelve hours before it.
    val joins = remember(all, time / 60_000, editing?.id) {
        val before = all.filter { it.id != editing?.id && it.t <= time }
        if (before.isEmpty()) null else sessionsOf(before).first().takeIf { time - it.end <= SESSION_GAP }
    }
    val around = remember(all, time / 60_000, editing?.id) { recentTo(all, time, editing?.id) }
    // And what reaches further back than a day: the medicines taken every day, and whatever may still be at work.
    val older = remember(all, time / 3_600_000, editing?.id) { if (Features.on("lingering")) olderThanDay(all, time, editing?.id) else emptyList() }
    val others = detailsOf(((joins?.let { substancesOf(it) } ?: emptyList()) + around.map { it.substance } + older + Person.medicines.map { it.first }).distinct().filter { it in Catalogue.byId })
    val joinsOver = joins != null && others != null && sessionOver(joins, others, time)
    val warnings = if (key.isEmpty() || loading) emptyList() else logWarnings(key, entry, detail, dose, unit, time, editing?.id, others ?: emptyMap())
    val ready = key.isNotEmpty() && !loading && doseOk && route.isNotEmpty()
    val palette = c

    fun save() {
        val i = Ingestion(
            id = editing?.id ?: newId(),
            substance = key,
            name = entry?.name ?: custom.trim(),
            route = route,
            dose = dose,
            unit = unit,
            estimate = estimate && dose != null,
            time = (chosen ?: System.currentTimeMillis()).toDouble(),
            note = note.trim().ifEmpty { null },
            fresh = if (joins != null && fresh) true else null,
        )
        if (editing != null) Journal.update(i) else Journal.add(i)
        // Back to where the journal is: the page it was opened from, or the journal itself.
        if (nav.tab == Tab.Journal) nav.pop() else nav.go(Tab.Journal)
    }

    Page(
        title = tr(if (editing != null) "Edit" else "Log a dose"),
        back = true,
        actions = { if (editing != null) IconBtn("trash", tr("Delete"), tint = m.error) { asking = true } },
        // Always in reach, however long the form: nothing has to be scrolled to before the dose is logged.
        fab = if (key.isEmpty()) null else ({
            ExtendedFloatingActionButton(
                text = { T(tr(if (editing != null) "Save" else "Log it"), Type.label) },
                icon = { Glyph("check", 24.dp, stroke = 2.4f) },
                onClick = { if (ready) save() },
                containerColor = m.primary,
                contentColor = m.onPrimary,
                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
            )
        }),
    ) {
        item(key = "what") {
            Column {
                SectionTitle(tr("Substance"))
                when {
                    entry != null -> SubstanceRow(entry, 0, 1, trailing = { T(tr("Change"), Type.label, m.primary) }) {
                        substance = null
                        route = ""
                        unit = ""
                    }
                    custom.isNotBlank() -> Segment(0, 1, onClick = { custom = "" }, supporting = { T(tr("Not in the catalogue"), Type.sm) }, trailing = { T(tr("Change"), Type.label, m.primary) }) { T(custom) }
                    else -> SearchField(q, { q = it }, tr("Name or street name"))
                }
            }
        }
        if (key.isEmpty()) {
            // Nothing else is asked until it's known what the dose is of.
            val hits = if (q.isBlank()) emptyList() else search(Catalogue.index, q, 30).filter { it.entry.learn != true }.take(8)
            val rows = hits.size + if (q.isBlank()) 0 else 1
            item(key = "gap") { Box(Modifier.padding(top = 8.dp)) }
            if (q.isBlank() && Features.on("products")) item(key = "product") {
                Btn(tr("A product with several ingredients"), Modifier.animateItem(fadeOutSpec = null, placementSpec = null), BtnKind.Text) { nav.push(Screen.Product(join = args.join)) }
            }
            // A box the journal knows, opened in the product form.
            if (Features.on("products")) {
                val boxes = searchKnownProducts(q)
                boxes.forEachIndexed { k, p ->
                    item(key = "box-" + p.id) {
                        Segment(k, boxes.size, Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(bottom = if (k == boxes.size - 1) 8.dp else 0.dp), onClick = { nav.push(Screen.Product("known:" + p.id, args.join)) }, supporting = { T(knownWhat(p), Type.sm) }) { T(p.name) }
                    }
                }
            }
            if (q.isBlank()) {
                // Before anything is typed: what was logged or looked at lately, one tap away.
                val lately = (Journal.data.ingestions.sortedByDescending { it.time }.map { it.substance } + Store.recent + Store.savedIds).distinct().mapNotNull { Catalogue.byId[it] }.take(6)
                itemsIndexed(lately, key = { _, e -> "lately-" + e.id }) { k, e ->
                    Box(Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) { SubstanceRow(e, k, lately.size) { substance = e.id } }
                }
            }
            itemsIndexed(hits, key = { _, h -> "hit-" + h.entry.id }) { k, h ->
                Box(Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) {
                    SubstanceRow(h.entry, k, rows, sub = h.cas?.let { tr("CAS {0}", it) } ?: h.via?.let { tr("Also called {0}", it) }) {
                        substance = h.entry.id
                        q = ""
                    }
                }
            }
            if (q.isNotBlank()) item(key = "as-written") {
                Segment(rows - 1, rows, Modifier.animateItem(fadeOutSpec = null, placementSpec = null), onClick = {
                    custom = q.trim()
                    q = ""
                }) { T(tr("Log “{0}” as written", q.trim())) }
            }
            return@Page
        }

        // What the journal has to say about this dose, before anything else is filled in.
        if (warnings.isNotEmpty()) item(key = "warnings") {
            Column(Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val grave = warnings.filter { it.danger }
                val mild = warnings.filter { !it.danger }
                if (grave.isNotEmpty()) Advisories(grave.map { Advice(it.text, source = it.source?.name, url = it.source?.url) }, tone = palette.danger)
                if (mild.isNotEmpty()) Advisories(mild.map { Advice(it.text, source = it.source?.name, url = it.source?.url) })
            }
        }
        // What was written the last night this was taken, shown before it's taken again.
        val last = if (editing == null && Features.on("lastTime")) lastTime(Journal.data, key, time) else null
        if (last != null) item(key = "last-time") { LastTimeNote(last, Modifier.animateItem(fadeOutSpec = null, placementSpec = null).padding(top = 12.dp)) { nav.push(Screen.Session(last.session.id)) } }
        if (editing == null && key.isNotEmpty() && Features.on("limits") && Person.limit(key) == null) item(key = "set-limit") {
            Btn(tr("Set a limit for {0}", entry?.let { nameOf(it) } ?: key), kind = BtnKind.Text, modifier = Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) { nav.push(Screen.History(key)) }
        }
        item(key = "route") {
            Column {
                SectionTitle(tr("Route"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in routes ?: emptyList()) Chip(roaName(r), on = r == route) {
                        // Another route is dosed in its own unit; an amount already typed keeps the one it was typed in.
                        if (r != route && amount.isBlank()) unit = ""
                        route = r
                    }
                }
            }
        }
        item(key = "amount") {
            val focus = LocalFocusManager.current
            Column {
                SectionTitle(tr("Amount"))
                Block(index = 0, count = 2) {
                    Field(
                        amount, { typed -> if (AMOUNT.matches(typed)) amount = typed }, tr("Amount"), Modifier.fillMaxWidth(),
                        placeholder = tr("Optional"),
                        suffix = unit.takeIf { it.isNotEmpty() }?.let { unitText(it) },
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        bare = true,
                    )
                    // Where the amount falls on this route's scale. The rail sets the amount as well as showing it.
                    if (row?.segments != null) AmountRail(
                        row, inRowUnit, Modifier.padding(top = 12.dp),
                        sugar = detail?.id == "glucose" || detail?.id == "sugar",
                    ) { picked ->
                        // The rail writes the amount now, so the keyboard and the caret leave the field.
                        focus.clearFocus()
                        // In the unit already chosen where the two convert; otherwise in the scale's own.
                        val mine = convertAmount(picked, row.unit, unit, weight)
                        if (mine == null) unit = row.unit
                        amount = java.math.BigDecimal(mine ?: picked).round(java.math.MathContext(4)).stripTrailingZeros().toPlainString()
                    }
                    perKg?.let { T(it, Type.caption.tabular, m.onSurfaceVariant, Modifier.padding(top = 4.dp)) }
                    // A liquid made of it (Volumetric) is measured in mL in the product form.
                    if (editing == null && Features.on("products")) {
                        for (l in Person.products.filter { p -> p.per == "mL" && p.parts.any { it.substance == key } }) {
                            Btn(tr("Measure it from {0}", l.name), Modifier.padding(top = 4.dp), BtnKind.Text) { nav.push(Screen.Product(l.id, args.join)) }
                        }
                    }
                    if (row != null && isPerKg(row.unit) && weight == null) {
                        Footnote(tr("Doses for this are per kilogram. With your body weight set in Settings, you can see how this amount compares."), Modifier.padding(top = 8.dp))
                    }
                    T(tr("Unit"), Type.caption, m.onSurfaceVariant, Modifier.padding(top = 12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (u in (listOfNotNull(row?.unit?.takeIf { it.isNotEmpty() }) + UNITS + listOfNotNull(unit.takeIf { it.isNotEmpty() })).distinct()) {
                            Chip(unitText(u), on = u == unit) { unit = u }
                        }
                    }
                }
                Segment(1, 2, onClick = { estimate = !estimate }, supporting = { T(tr("The amount is a guess"), Type.sm) }, trailing = { Toggle(estimate) { estimate = it } }) { T(tr("Estimate")) }
            }
        }
        item(key = "when") {
            Column {
                SectionTitle(tr("Taken at"))
                Block(index = 0, count = if (joins != null) 2 else 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AssistChip(
                            onClick = { pickingTime = true },
                            label = { T(whenLabel(time, now, chosen == null), Type.label.tabular) },
                            leadingIcon = { Glyph("clock", 18.dp) },
                        )
                        AssistChip(onClick = { pickingDay = true }, label = { T(tr("Another day"), Type.label) }, leadingIcon = { Glyph("calendar", 18.dp) })
                    }
                }
                // Whether it starts a new session hangs on when it was taken, so it's asked here, under the time.
                if (joins != null) {
                    val name = Journal.data.meta[joins.id]?.title?.takeIf { it.isNotBlank() } ?: sessionName(joins)
                    Segment(
                        1, 2,
                        onClick = { fresh = !fresh },
                        supporting = {
                            T(
                                if (joinsOver) (if (fresh) tr("{0} is over, so this starts a new one.", name) else tr("Added to {0}, which is over.", name))
                                else if (fresh) tr("This starts a new one, apart from {0}.", name) else tr("Added to {0}.", name),
                                Type.sm,
                            )
                        },
                        trailing = { Toggle(fresh) { fresh = it } },
                    ) { T(tr("Start a new session")) }
                }
            }
        }
        item(key = "note") {
            Column {
                SectionTitle(tr("Note"))
                Block { Field(note, { note = it }, tr("Note"), Modifier.fillMaxWidth(), placeholder = tr("Where you got it, how it felt…"), singleLine = false, minLines = 2) }
            }
        }
    }

    if (pickingTime) {
        val at = Calendar.getInstance().apply { timeInMillis = time }
        val clock = rememberTimePickerState(initialHour = at.get(Calendar.HOUR_OF_DAY), initialMinute = at.get(Calendar.MINUTE), is24Hour = true)
        TimePickerDialog(
            onDismissRequest = { pickingTime = false },
            title = { T(tr("Taken at"), Type.label, m.onSurfaceVariant) },
            confirmButton = {
                Btn(tr("Done"), kind = BtnKind.Text) {
                    val next = (at.clone() as Calendar).apply {
                        set(Calendar.HOUR_OF_DAY, clock.hour)
                        set(Calendar.MINUTE, clock.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    // A time more than an hour ahead was last night's, not tonight's.
                    chosen = if (next > System.currentTimeMillis() + 3_600_000L) next - DAY else next
                    pickingTime = false
                }
            },
            dismissButton = {
                Btn(tr("Now"), kind = BtnKind.Text) {
                    chosen = if (editing != null) System.currentTimeMillis() else null
                    pickingTime = false
                }
            },
        ) { TimePicker(clock) }
    }
    if (pickingDay) {
        // The picker counts days in UTC: the day shown is the local one, carried over as it is.
        val local = Calendar.getInstance().apply { timeInMillis = time }
        val asUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val days = rememberDatePickerState(
            initialSelectedDateMillis = asUtc,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis() + DAY
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDay = false },
            confirmButton = {
                Btn(tr("Done"), kind = BtnKind.Text) {
                    days.selectedDateMillis?.let { picked ->
                        val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = picked }
                        val next = (local.clone() as Calendar).apply { set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
                        if (abs(next - time) > 1000) chosen = next
                    }
                    pickingDay = false
                }
            },
            dismissButton = { Btn(tr("Cancel"), kind = BtnKind.Text) { pickingDay = false } },
        ) { DatePicker(days, showModeToggle = false) }
    }
    if (asking && editing != null) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { T("${nameOf(editing)} · ${doseText(editing.dose, editing.unit, editing.estimate)}", Type.titleMd) },
            text = { T(tr("This action can’t be undone."), Type.body) },
            confirmButton = {
                Btn(tr("Delete"), kind = BtnKind.Danger) {
                    asking = false
                    Journal.remove(listOf(editing.id))
                    nav.pop()
                }
            },
            dismissButton = { Btn(tr("Cancel"), kind = BtnKind.Text) { asking = false } },
        )
    }
}

/** In the dose form, once the substance is chosen: what was written the
 *  last night it was taken. The moment a note is of use is the next time. */
@Composable
private fun LastTimeNote(last: LastTime, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val amounts = last.doses.filter { it.dose != null }
    val units = amounts.map { it.unit }.toSet()
    val total = if (units.size == 1) "${fmtAmount(amounts.sumOf { it.dose!! })} ${unitText(units.first())}" else null
    Block(modifier) {
        T(listOfNotNull(tr("Last time, {0}", dayMonth(last.session.start)), total, last.rating).joinToString(tr(", ")), Type.caption, m.onSurfaceVariant)
        last.note?.let { T(it, Type.sm, modifier = Modifier.padding(top = 6.dp)) }
        for (n in last.doseNotes) T(n, Type.sm, modifier = Modifier.padding(top = 6.dp))
        Btn(tr("Open session"), Modifier.padding(top = 4.dp), BtnKind.Text, onClick = onOpen)
    }
}
