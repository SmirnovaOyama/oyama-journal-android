@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import uk.mahiro.journal.core.cnControlled
import uk.mahiro.journal.core.cnHidesDose
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.VERDICT
import uk.mahiro.journal.core.checkPair
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Course
import uk.mahiro.journal.core.Detail
import uk.mahiro.journal.core.DoseRow
import uk.mahiro.journal.core.DurationRow
import uk.mahiro.journal.core.Entry
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.MixRow
import uk.mahiro.journal.core.Quoted
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Translated
import uk.mahiro.journal.core.AiText
import uk.mahiro.journal.core.Wording
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.aliasList
import uk.mahiro.journal.core.clockAt
import uk.mahiro.journal.core.convertAmount
import uk.mahiro.journal.core.courseFor
import uk.mahiro.journal.core.courseOf
import uk.mahiro.journal.core.dataText
import uk.mahiro.journal.core.dayWord
import uk.mahiro.journal.core.describe
import uk.mahiro.journal.core.doseText
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.formatMinutes
import uk.mahiro.journal.core.formatSpan
import uk.mahiro.journal.core.historyOf
import uk.mahiro.journal.core.isPerKg
import uk.mahiro.journal.core.mixRows
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.nowRounded
import uk.mahiro.journal.core.parseSpan
import uk.mahiro.journal.core.rank
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.squash
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trNamed
import uk.mahiro.journal.core.two
import uk.mahiro.journal.core.wordingOf
import uk.mahiro.journal.gen.Palette
import uk.mahiro.journal.ui.Advice
import uk.mahiro.journal.ui.Advisories
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Cite
import uk.mahiro.journal.ui.CourseChart
import uk.mahiro.journal.ui.DoseRuler
import uk.mahiro.journal.ui.Facts
import uk.mahiro.journal.ui.Fold
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.IconBtn
import uk.mahiro.journal.ui.LinkLine
import uk.mahiro.journal.ui.Linked
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.roundToInt

/* A substance's page, in the site's order: what it is, what to know before
   anything else, how much, how long, what it mixes with, and the rest to
   read. */

class MixGroup(val title: String, val says: String, val verdicts: List<String>)

val MIX_GROUPS = listOf(
    MixGroup(title = "Don’t mix with", says = "Combinations that can cause serious harm.", verdicts = listOf("Dangerous", "Unsafe")),
    MixGroup(title = "Take care with", says = "Can feel bad or overwhelming. Lower both doses.", verdicts = listOf("Caution")),
    MixGroup(title = "Stronger together", says = "Low risk if you take less of each.", verdicts = listOf("Synergy")),
    MixGroup(title = "Low risk", says = "No harmful interaction known.", verdicts = listOf("Low risk", "Decrease")),
    MixGroup(title = "Not documented", says = "No source covers these. That doesn’t mean they’re safe.", verdicts = listOf("Unknown")),
)

fun verdictColor(p: Palette, verdict: String): Color = when (verdict) {
    "Dangerous" -> p.tierExtreme
    "Unsafe" -> p.tierHeavy
    "Caution" -> p.tierStrong
    "Synergy" -> p.tierCommon
    "Low risk", "Decrease" -> p.tierLight
    else -> p.tierThreshold
}

private val ACTS = mapOf(
    "agonist" to "Activates", "partial agonist" to "Partly activates", "activator" to "Activates", "positive modulator" to "Strengthens",
    "inhibitor" to "Inhibits", "antagonist" to "Blocks", "inverse agonist" to "Turns down", "negative modulator" to "Weakens",
    "blocker" to "Blocks", "modulator" to "Modulates", "ligand" to "Binds to",
)

private val BODY = mapOf(
    "absorbed" to "Gets into the blood", "onset" to "Starts working", "lasts" to "Lasts", "halfLife" to "Half-life",
    "brokenDown" to "Broken down", "turnsInto" to "Turns into", "leaves" to "Leaves the body",
)

private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

private val SENTENCE_END = Regex("[.!?][\"”’)]*(?=\\s+[\"“‘(]?[A-Z0-9]|\\s*$)")
private val NOT_AN_END = Regex("(?:\\b(?:e\\.g|i\\.e|vs|etc|approx|ca|cf|Dr|St|No|al)|\\b[A-Z])$")
private val HAN = Regex("[\\u3400-\\u9fff]")

/** Up to the first full stop that ends a sentence. */
fun firstSentence(s: String): String {
    val zhStop = s.indexOf('。')
    if (HAN.containsMatchIn(s.take(8)) && zhStop > 0) return s.substring(0, zhStop + 1)
    for (hit in SENTENCE_END.findAll(s)) {
        if (s[hit.range.first] == '.' && NOT_AN_END.containsMatchIn(s.substring(0, hit.range.first))) continue
        return s.substring(0, hit.range.last + 1).trim()
    }
    return s
}

private fun sentence(s: String): String {
    val t = s.trim()
    return if (t.isEmpty() || t.last() in ".!?。！？") t else t + (if (HAN.containsMatchIn(t)) "。" else ".")
}

private fun aiSays(t: AiText?): String = when {
    t == null -> ""
    !Words.isZh -> t.en
    Words.hans && !t.zhHans.isNullOrEmpty() -> t.zhHans
    else -> t.zh
}

private fun inZh(t: Translated?): String = if (t == null || !Words.isZh) "" else if (Words.hans && t.zhHans.isNotEmpty()) t.zhHans else t.zh

/** A passage in the reader's language: the catalogue's own words, else the translation, else as the source wrote it. */
private fun said(q: Quoted?): String {
    val text = q?.text ?: return ""
    return Words.dataWhole(text).ifEmpty { inZh(q.tr).ifEmpty { text } }
}

/** Comes as tablets, sprays or vials of a set strength: nothing to weigh, or to measure out as a liquid. */
private fun comesMeasured(d: Detail) = d.category == "Cardiovascular" || d.category == "Endocrine" || d.preMeasured == true

private fun citeNames(s: String?): List<Pair<String, String?>> = (s ?: "").split(Regex("\\s*[,;、]\\s*")).filter { it.isNotEmpty() }.map { it to null }

private fun routesOf(d: Detail): List<String> = (d.doseRows.map { it.roa } + d.durationRows.map { it.roa }).distinct()

private fun mixName(r: MixRow): String {
    r.entry?.let { return nameOf(it) }
    val t = tr(r.name)
    return if (t != r.name) t else dataText(r.name)
}

private fun absorbedText(a: uk.mahiro.journal.core.Absorbed): String {
    fun f(n: Double) = if (n % 1.0 != 0.0) String.format(java.util.Locale.ROOT, "%.1f", n) else n.toLong().toString()
    return if (a.min == 0.0) tr("up to {0}%", f(a.max)) else if (a.min == a.max) tr("about {0}%", f(a.min)) else "${f(a.min)}–${f(a.max)}%"
}

fun shareText(context: Context, text: String) {
    runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun SubstanceScreen(id: String) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val entry = Catalogue.byId[id]
    val loaded by produceState(Catalogue.cached(id)?.let { it to true } ?: (null to false), id) {
        if (!value.second) value = withContext(Dispatchers.IO) { Catalogue.detail(id) } to true
    }
    val detail = loaded.first
    LaunchedEffect(id) { if (entry != null) Store.looked(id) }
    val state = rememberLazyListState()
    val atTop by remember { derivedStateOf { state.firstVisibleItemIndex == 0 } }

    if (detail == null) {
        Page(title = entry?.let(::nameOf) ?: tr("Not found"), back = true) {
            item {
                if (!loaded.second) Box(Modifier.fillMaxWidth().padding(top = 96.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else Column(Modifier.padding(16.dp)) {
                    T(tr("We don’t have “{0}”", id), Type.heading)
                    T(tr("It may be spelled differently here. "), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 4.dp))
                }
            }
        }
        return
    }

    val routes = remember(detail) { routesOf(detail) }
    var route by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val roa = route?.takeIf { it in routes } ?: routes.firstOrNull() ?: ""
    var picked by remember(id, roa) { mutableStateOf<Double?>(null) }
    val dose = detail.doseRows.firstOrNull { it.roa == roa }
    val time = detail.durationRows.firstOrNull { it.roa == roa }
    val wording = wordingOf(detail)
    val saved = Store.isSaved(id)
    val dosed = detail.doseRows.isNotEmpty()
    val reference = (detail.source == "Wikidata" || detail.status == "Reference") && !dosed
    val learn = detail.learn == true
    val mix = remember(detail) {
        val self = entry ?: return@remember emptyList<MixRow>()
        mixRows(self, detail, Catalogue.matrix, Catalogue.byId, Catalogue::resolve)
    }
    val weight = Store.weightKg

    Page(
        title = nameOf(detail),
        back = true,
        state = state,
        actions = {
            IconBtn("share", tr("Share")) { shareText(context, "${nameOf(detail)}\nhttps://journal.mahiro.uk/s/${detail.id}?lang=${Words.lang.tag}") }
            FilledTonalIconToggleButton(checked = saved, onCheckedChange = { Store.toggleSaved(id) }, shapes = IconButtonDefaults.toggleableShapes()) {
                Glyph("heart", 22.dp, stroke = if (saved) 2.5f else 1.75f)
            }
            Spacer(Modifier.width(8.dp))
        },
        fab = if (learn) null else ({
            ExtendedFloatingActionButton(
                text = { T(tr("Log"), Type.label) },
                icon = { Glyph("plus", 24.dp, stroke = 2f) },
                onClick = {
                    val asMg = if (dose != null && picked != null && isPerKg(dose.unit) && weight != null) convertAmount(picked!!, dose.unit, "mg", weight) else null
                    nav.push(Screen.Log(substance = id, route = roa.ifEmpty { null }, dose = asMg?.let { Math.round(it).toDouble() } ?: picked, unit = if (asMg != null) "mg" else dose?.unit))
                },
                modifier = Modifier.semantics { contentDescription = tr("Log") },
                expanded = atTop,
                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
            )
        }),
    ) {
        item(key = "what") { Header(detail, entry) }
        item(key = "last") { LastLogged(detail) }
        advisories(detail)
        item(key = "with-medicines") { WithMedicines(detail.id) }
        if (reference) item(key = "reference") {
            T(
                if (detail.source != "Wikidata") tr("No doses are given for it here.")
                else tr("Reference entry from Wikidata and Wikipedia: what it is, how it works, what it’s used for and known interactions. No doses are given here. If it’s prescribed to you, follow your prescription."),
                Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        if (learn) item(key = "learn") {
            T(tr("Here to read about, not to log: there’s no dose of it to measure and no curve to draw."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
        // Controlled in mainland China: in Chinese, no doses and no measuring in a liquid
        // unless the reader has ticked the disclaimer (core/CnControlled.kt).
        val cnHidden = cnHidesDose(detail.id)
        if (!reference && !learn && cnHidden) item(key = "cn-hidden") {
            Column {
                SectionTitle(tr("How much"))
                Block {
                    T(tr("Doses aren’t shown for a controlled substance."), Type.sm)
                    CnDoseAsk(Modifier.padding(top = 12.dp))
                    Btn(tr("Check what it mixes with"), Modifier.padding(top = 12.dp), BtnKind.Tonal, icon = "mix") { nav.show(Screen.Mix(listOf(detail.id))) }
                }
            }
        }
        if (!reference && !learn && !cnHidden) {
            item(key = "how-much") {
                Column {
                    SectionTitle(tr("How much"))
                    if (routes.size > 1) Segmented(routes.map { it to roaName(it) }, roa, Modifier.padding(bottom = 8.dp)) { route = it }
                    Block {
                        if (dose != null) {
                            dose.note?.let { T(dataText(it), Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 16.dp)) }
                            DoseRuler(
                                row = dose,
                                label = if (routes.size > 1 || roa.isEmpty()) "" else roaName(roa),
                                wording = wording,
                                aside = { v -> weightAside(dose.unit, v, weight) },
                                onPick = { picked = it },
                                footer = { Btn(tr("Check what it mixes with"), kind = BtnKind.Tonal, icon = "mix") { nav.show(Screen.Mix(listOf(detail.id))) } },
                            )
                        } else T(tr("No dosage is documented for this route."), Type.sm, m.onSurfaceVariant)
                    }
                    DoseAdvice(detail, dose)
                }
            }
            if (dose != null && !comesMeasured(detail) && tooSmallToWeigh(dose)) item(key = "volumetric-${detail.id}-$roa") {
                Volumetric(dose, detail.id, nameOf(detail), Regex("benzodiazepine", RegexOption.IGNORE_CASE).containsMatchIn(detail.chemicalClass ?: ""))
            }
            if (detail.doseRows.any { it.absorbed != null }) item(key = "absorption") { Absorption(detail.doseRows, roa) { route = it } }
        }
        if (!learn) {
            item(key = "duration") { Duration(time, wording, "${detail.id}-$roa") }
            mixing(detail, mix, onOpen = { other -> nav.show(Screen.Mix(listOf(detail.id, other))) })
        }
        // What to keep in mind with it, whatever its doses.
        if (!reference && !learn) item(key = "safer-use") {
            Segment(0, 1, Modifier.padding(top = 12.dp), onClick = { nav.push(Screen.Guide()) }, leading = { Glyph("shield", 28.dp, m.primary, stroke = 1.6f) }, trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) }) { T(tr("Safer use")) }
        }
        more(detail, entry)
    }
}

/** The amount per kilogram of the reader's weight, or a per-kilogram dose as an amount. */
private fun weightAside(unit: String, v: Double, kg: Double?): String? {
    val mass = unit.split('/')[0].trim()
    if (mass !in setOf("g", "mg", "μg", "µg")) return null
    fun weightText(k: Double) = "${fmtAmount(k)} ${tr("kg")}"
    if (isPerKg(unit)) {
        if (kg == null) return tr("Set your body weight to see this as an amount")
        return tr("≈ {0} {1} at {2}", fmtAmount(v * kg), mass, weightText(kg))
    }
    if (kg == null) return null
    return tr("{0} {1}/kg at {2}", fmtAmount(v / kg), unit, weightText(kg))
}

@Composable
private fun Header(detail: Detail, entry: Entry?) {
    val context = LocalContext.current
    val drawing by produceState(Catalogue.drawingIfLoaded(detail.id), detail.id) { value = withContext(Dispatchers.IO) { Catalogue.drawing(detail.id) } }
    val aliases = remember(detail, Words.lang) {
        val own = aliasList(detail.aliases).filter { squash(it) != squash(detail.name) }
        // Controlled in mainland China: in Chinese, no street names, only the name it has in English.
        if (Words.isZh && cnControlled(detail.id)) listOfNotNull(detail.name.takeIf { squash(nameOf(detail)) != squash(it) })
        else if (Words.isZh && nameOf(detail) != detail.name) listOf(detail.name) + own else own
    }
    Block(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            // The drawing opens its own page, where it turns in space.
            val nav = LocalNav.current
            Surface(onClick = { nav.push(Screen.Structure(detail.id)) }, enabled = drawing != null, color = Color.Transparent, shape = RoundedCornerShape(16.dp)) {
                Molecule(detail.id, 88.dp)
            }
            Column(Modifier.weight(1f)) {
                T(describe(detail.category, detail.chemicalClass ?: entry?.chemicalClass ?: ""), Type.sm)
                if (aliases.isNotEmpty()) T(tr("Also called ") + aliases.take(6).joinToString(", "), Type.caption, m.onSurfaceVariant, Modifier.padding(top = 4.dp))
                detail.formula?.let { f ->
                    T(subscripted(f) + (detail.molarMass?.let { tr(", {0} g/mol", it) } ?: ""), Type.sm, modifier = Modifier.padding(top = 4.dp))
                }
                detail.cas?.let { cas ->
                    Surface(
                        onClick = {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("CAS", cas))
                        },
                        color = Color.Transparent,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) { T(tr("CAS {0}", cas), Type.caption.tabular, m.onSurfaceVariant) }
                }
                if (cnControlled(detail.id)) T(tr("Controlled in mainland China"), Type.caption, m.onSurface, Modifier.padding(top = 2.dp))
            }
        }
        val d = drawing
        val shown = when (d?.r) {
            "active" -> tr("Shown: its main active compound, {0}. ", d.n)
            "core" -> tr("Shown: the family’s parent structure, {0}. ", d.n)
            "example" -> tr("Shown: the family’s best-known member, {0}. ", d.n)
            "unit" -> tr("Shown: the unit its chains are built from, {0}. ", d.n)
            else -> null
        }
        if (shown != null) T(shown.trim(), Type.caption, m.onSurfaceVariant, Modifier.padding(top = 12.dp))
    }
}

private val SUBSCRIPTS = "₀₁₂₃₄₅₆₇₈₉"

/** C8H10N4O2 as chemists write it. */
private fun subscripted(formula: String) = formula.map { if (it.isDigit()) SUBSCRIPTS[it - '0'] else it }.joinToString("")

@Composable
private fun LastLogged(detail: Detail) {
    val last = historyOf(Journal.data.ingestions, detail.id).firstOrNull() ?: return
    val found = remember(last, detail) { courseFor(detail.durationRows, last.route) }
    val course = found?.course
    val now = System.currentTimeMillis()
    val since = max(1.0, ((now - last.t) / 60000.0)).roundToInt().toDouble()
    val still = course != null && since < course.over && last.t <= now
    val amount = if (last.dose != null) doseText(last.dose, last.unit, last.estimate) else tr("an unknown amount")
    val line = if (still) {
        if (course!!.fromHalfLife) tr("Probably still in your body: you took {0} {1} ago. By its half-life, it takes about {2} to mostly clear, an estimate.", amount, formatMinutes(since), formatMinutes(course.over))
        else if (found!!.exact) tr("Still active: you took {0} {1} ago, and it lasts about {2}.", amount, formatMinutes(since), formatMinutes(course.over))
        else tr("May still be active: you took {0} {1} ago. There’s no timing data for this route; by other routes, it lasts up to {2}.", amount, formatMinutes(since), formatMinutes(course.over))
    } else tr(
        "You last logged {0} {1}.", amount,
        if (since < 2880) tr("{0} ago", formatMinutes(since)) else tr("on {0}", DateFormat.getDateInstance(DateFormat.MEDIUM, Words.locale).format(Date(last.t))),
    )
    T(line, Type.sm, if (still) c.warning else m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
}

/** Under "doses aren't shown", the way to see them anyway (components/CnDoseAsk.tsx): a disclaimer
 *  to tick before the doses of controlled substances are shown on this device. */
@Composable
private fun CnDoseAsk(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        if (!open) Btn(tr("Show doses"), kind = BtnKind.Text) { open = true }
        uk.mahiro.journal.ui.Disclosure(open) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(tr("This substance is controlled in mainland China. The doses are compiled from published literature and harm reduction sources for scientific research only. They are not medical advice, and they do not mean that using it is lawful or safe."), Type.sm)
                T(tr("Individual differences, tolerance, interactions with other drugs and unknown purity can each change the actual risk considerably."), Type.sm)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(agreed, role = Role.Checkbox) { agreed = it }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = agreed, onCheckedChange = null)
                    T(tr("I have read this statement, understand the legal and health risks involved, and will use this information for scientific research only."), Type.sm, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn(tr("Show doses"), enabled = agreed) { Store.chooseCnDoses(true) }
                    Btn(tr("Cancel"), kind = BtnKind.Outlined) { open = false }
                }
            }
        }
    }
}

private val FROM = Regex("^(From\\s+(the\\s+)?|出自\\s*|資料來自\\s*|资料来自\\s*)", RegexOption.IGNORE_CASE)

private fun LazyListScope.advisories(detail: Detail) {
    val limited = detail.status == "Limited data"
    val unchecked = detail.doseRows.any { it.source == "FreeODwiki" }
    if (!limited && !unchecked && detail.advisory == null && detail.warnings.isNullOrEmpty()) return
    item(key = "advisories") {
        val lines = ArrayList<Advice>()
        if (limited) lines += Advice(tr("Little is known about this one. Treat any dose as stronger than you expect."))
        detail.advisory?.let { lines += Advice(dataText(it)) }
        if (unchecked) lines += Advice(tr("These doses and timings come from FreeODwiki, a community wiki, and no other source here confirms them. Treat them as rough guides and start lower."))
        for (w in detail.warnings ?: emptyList()) {
            lines += Advice(dataText(w.text), source = dataText(w.source).trim().replace(FROM, "").trimEnd('.', '。').ifEmpty { null }, url = w.url.ifEmpty { null })
        }
        Advisories(lines, Modifier.padding(top = 8.dp))
    }
}

private val NOTE = Regex("^Note:\\s*", RegexOption.IGNORE_CASE)

@Composable
private fun DoseAdvice(detail: Detail, dose: DoseRow?) {
    val tablets = comesMeasured(detail)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Said once: for some, the basis is the advisory at the top of the page, word for word.
        val basis = detail.doseBasis?.replace(NOTE, "")?.trim()
        if (!basis.isNullOrEmpty() && basis != detail.advisory?.replace(NOTE, "")?.trim()) Linked(sentence(dataText(basis)), Type.smStrong)
        if (!tablets && (dose == null || Regex("^(g|mg|μg|µg)\\b").containsMatchIn(dose.unit))) {
            Footnote(tr("Use a milligram scale. Eyeballing powder is how people get hurt. Start with a light dose, especially with a new batch."))
        }
        // A label's doses have named their sources already, with links.
        if (dose?.label == null) Cite(citeNames(dose?.source ?: "PsychonautWiki"), Modifier.padding(top = 0.dp))
    }
}

@Composable
private fun Absorption(rows: List<DoseRow>, roa: String, onPick: (String) -> Unit) {
    val known = rows.filter { it.absorbed != null }
    val cur = rows.firstOrNull { it.roa == roa }
    Column {
        SectionTitle(tr("Absorption"))
        Block {
            val a = cur?.absorbed
            if (a != null) {
                T(cap(absorbedText(a)) + Words.spaced(tr(" of a dose taken this way reaches the blood{0}.", a.note?.let { " (${dataText(it)})" } ?: "")), Type.sm)
            } else T(tr("Not known for this route."), Type.sm)
            if (known.size > 1) {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (r in known) {
                        val ab = r.absorbed!!
                        val chosen = r.roa == roa
                        val ink by animateColorAsState(if (chosen) m.primary else m.onSurfaceVariant.copy(alpha = 0.4f), Motion.effects(), label = "bar")
                        val track = m.surfaceContainerHigh
                        Surface(onClick = { onPick(r.roa) }, color = Color.Transparent, shape = RoundedCornerShape(8.dp)) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                T(roaName(r.roa), if (chosen) Type.xsStrong else Type.caption, if (chosen) m.onSurface else m.onSurfaceVariant, Modifier.width(92.dp), maxLines = 1)
                                androidx.compose.foundation.Canvas(Modifier.weight(1f).height(8.dp)) {
                                    val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                                    drawRoundRect(track, cornerRadius = radius)
                                    val left = (ab.min / 100).toFloat() * size.width
                                    val wide = max(6.dp.toPx(), ((ab.max - ab.min) / 100).toFloat() * size.width)
                                    drawRoundRect(ink, androidx.compose.ui.geometry.Offset(left.coerceAtMost(size.width - wide), 0f), androidx.compose.ui.geometry.Size(wide, size.height), radius)
                                }
                                T(absorbedText(ab), Type.caption.tabular, if (chosen) m.onSurface else m.onSurfaceVariant, Modifier.width(84.dp), maxLines = 1, align = TextAlign.End)
                            }
                        }
                    }
                }
            }
            if (known.size > 1 || rows.size > 1) Footnote(tr("So the same amount isn’t the same dose by another route. Use each route’s own doses. ").trim(), Modifier.padding(top = 12.dp))
            Cite(known.map { it.absorbed!! }.map { a -> if (a.source == "Wikipedia" && a.page != null) "Wikipedia" to "https://en.wikipedia.org/wiki/${a.page.replace(' ', '_')}" else (a.source ?: "PsychonautWiki") to null }.distinct())
        }
    }
}

private fun at(start: Int, m: Double): String {
    val clock = clockAt(start, m)
    return if (clock.dayOffset > 0) trNamed("{time} {day}", "time" to clock.time, "day" to dayWord(clock.dayOffset)) else clock.time
}

@Composable
private fun Duration(row: DurationRow?, wording: Wording, key: String) {
    var start by rememberSaveable(key) { mutableIntStateOf(nowRounded()) }
    var picking by remember { mutableStateOf(false) }
    val drawn = remember(row) { row?.let(::courseOf) }
    val course: Course? = drawn?.takeIf { !it.guessed }
    val relative = (drawn?.over ?: 60.0) < 60
    val absorb = wording == Wording.Absorb
    val sugar = wording == Wording.Sugar
    val level = wording == Wording.Level
    Column {
        SectionTitle(tr("Duration")) {
            if (course != null && !relative) {
                AssistChip(
                    onClick = { picking = true },
                    label = { T(tr(if (absorb) "Drunk at {0}" else "Taken at {0}", "${two(start / 60)}:${two(start % 60)}"), Type.label.tabular) },
                    leadingIcon = { Glyph("clock", 18.dp) },
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        }
        if (row == null) {
            Block { T(tr("No timing is documented for this route."), Type.sm, m.onSurfaceVariant) }
            return@Column
        }
        Block(padding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp)) {
            if (drawn != null) CourseChart(drawn, if (relative) 0 else start, relative, if (drawn.fromHalfLife) Wording.Level else wording)
            val inset = Modifier.padding(horizontal = 16.dp)
            if (drawn?.guessed == true) {
                Footnote(
                    if (drawn.fromHalfLife) tr("Estimated: the level in the body, worked out from the half-life, not how long it’s felt.")
                    else tr("Estimated: no source says when it peaks, so the shape is worked out from the times below."),
                    inset.padding(bottom = 4.dp),
                )
            }
            val total = parseSpan(row.total)
            val rows: List<Triple<String, String, String?>> = when {
                course == null && row.elapsed == true -> listOf(
                    "First effects" to row.onset, "Peak window" to row.peak, "Effects fading" to row.offset, "Residual effects window" to row.afterEffects, "Reported total" to row.total,
                ).mapNotNull { (k, v) -> parseSpan(v)?.let { Triple(tr(k), formatSpan(it), null) } }
                course == null && row.halfLife != null -> listOfNotNull(
                    parseSpan(row.peak)?.let { Triple(tr("Highest level after"), formatSpan(it), null) },
                    parseSpan(row.halfLife)?.let { Triple(tr("Half-life"), formatSpan(it), null) },
                )
                course == null -> listOf(
                    "First effects after" to row.onset, "Coming up for" to row.comeup, "Peak lasts" to row.peak, "Wears off over" to row.offset, "After-effects" to row.afterEffects, "In total" to row.total,
                ).mapNotNull { (k, v) -> parseSpan(v)?.let { Triple(tr(k), formatSpan(it), null) } }
                relative -> listOfNotNull(
                    Triple(tr("Onset"), course.onset?.let { tr("after {0}", formatSpan(it)) } ?: tr("at once"), null),
                    course.peak?.let { Triple(tr("Peak duration"), formatSpan(it), null) },
                    Triple(tr("Total duration"), total?.let(::formatSpan) ?: formatMinutes(course.over), null),
                    course.afterEffects?.let { Triple(tr("After-effects"), tr("{0} more", formatSpan(it)), null) },
                )
                else -> listOfNotNull(
                    Triple(
                        tr(if (absorb) "Starts to be absorbed" else if (sugar) "Blood sugar starts to rise" else if (level) "Starts acting" else "Onset"),
                        tr("around {0}", at(start, course.firstEffects)), course.onset?.let { tr("after {0}", formatSpan(it)) },
                    ),
                    Triple(
                        tr(if (absorb) "Absorbed most" else if (sugar) "Blood sugar highest" else if (level) "Highest level" else "Strongest"),
                        tr("{0} to {1}", at(start, course.peakStart), at(start, course.peakEnd)), course.peak?.let { tr("for {0}", formatSpan(it)) },
                    ),
                    Triple(
                        tr(if (absorb) "Mostly passed by" else if (sugar) "Mostly back down by" else if (level) "Mostly worn off by" else "Mostly over by"),
                        at(start, course.over), total?.let { tr("{0} in all", formatSpan(it)) },
                    ),
                    if (course.afterEnd != null && course.afterEffects != null) Triple(tr("After-effects can last until"), at(start, course.afterEnd), tr("{0} more", formatSpan(course.afterEffects))) else null,
                )
            }
            if (rows.isNotEmpty()) Facts(rows, inset)
            else if (drawn == null) T(tr("No reliable timing is documented."), Type.sm, m.onSurfaceVariant, inset)
            if (course != null) {
                Footnote(
                    if (relative) tr("It wears off within minutes, which makes it easy to keep redosing. Repeated doses add up, even though each one fades quickly.")
                    else if (absorb) tr("Times use the middle of each range: about {0} from start to finish. It may be faster or slower for you. Healthy kidneys pass about 0.8 to 1 litre an hour at most: drink more than that, hour after hour, and it builds up.", formatMinutes(course.over))
                    else if (sugar) tr("Times use the middle of each range: about {0} from start to finish, in someone without diabetes. With diabetes it rises higher and falls more slowly. For a low, take 15 to 20 g and check again after 15 minutes.", formatMinutes(course.over))
                    else if (level) tr("Times use the middle of each range: about {0} from start to finish. It may be faster or slower for you. Take the next dose at the interval you were given: taken early, doses add up.", formatMinutes(course.over))
                    else tr("Times use the middle of each range: about {0} from start to finish. It may be faster or slower for you. Redosing before the peak is a common way to take too much.", formatMinutes(course.over)),
                    inset.padding(top = 8.dp),
                )
            }
            row.source?.let { Cite(listOf(it.name to it.url.ifEmpty { null }), inset) }
        }
    }
    if (picking) {
        val clock = rememberTimePickerState(initialHour = start / 60 % 24, initialMinute = start % 60, is24Hour = true)
        TimePickerDialog(
            onDismissRequest = { picking = false },
            title = { T(tr(if (absorb) "Drunk at {0}" else "Taken at {0}", "").trim(), Type.label, m.onSurfaceVariant) },
            confirmButton = {
                Btn(tr("Done"), kind = BtnKind.Text) {
                    start = clock.hour * 60 + clock.minute
                    picking = false
                }
            },
            dismissButton = {
                Btn(tr("Now"), kind = BtnKind.Text) {
                    start = nowRounded()
                    picking = false
                }
            },
        ) { TimePicker(clock) }
    }
}

private fun LazyListScope.mixing(detail: Detail, mix: List<MixRow>, onOpen: (String) -> Unit) {
    item(key = "mixing") { SectionTitle(tr("Mixing")) }
    if (mix.isEmpty()) {
        item(key = "mixing-none") { Block { T(tr("No combinations are documented. That doesn’t mean any are safe."), Type.sm, m.onSurfaceVariant) } }
        return
    }
    val byName = java.text.Collator.getInstance(Words.locale)
    for (group in MIX_GROUPS) {
        val items = mix.filter { it.verdict in group.verdicts }.sortedWith(compareByDescending<MixRow> { rank(it.verdict) }.thenComparing({ mixName(it) }, byName))
        if (items.isEmpty()) continue
        item(key = "mix-" + group.title) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
                T(tr(group.title), Type.smStrong)
                T(tr(group.says), Type.caption, m.onSurfaceVariant)
            }
        }
        itemsIndexed(items, key = { _, r -> "mix-" + group.title + "-" + (r.entry?.id ?: r.name) }) { k, r ->
            val tone = verdictColor(c, r.verdict)
            Segment(
                k, items.size,
                onClick = r.entry?.let { e -> { onOpen(e.id) } },
                leading = r.entry?.let { e -> { Molecule(e.id, 40.dp) } },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (r.source == "AI") Box(Modifier.clip(CircleShape).background(m.surfaceContainerHigh).padding(horizontal = 6.dp, vertical = 1.dp)) { T("AI", Type.xsStrong, m.onSurfaceVariant) }
                        T(tr(r.verdict), Type.xsStrong, tone)
                    }
                },
            ) { T(mixName(r), Type.body, maxLines = 2) }
        }
    }
    item(key = "mixing-notes") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (mix.any { it.source == "AI" }) Footnote(tr("No source covers the pairs marked AI, so AI worked them out from what each one does in the body. They may be wrong."))
            if (mix.any { it.source == "Guess" }) Footnote(tr("Where no source covers a pair, some answers are cautious estimates from what kind of drug each one is."))
            Footnote(tr("A substance’s name opens the mix checker, which says where its answer comes from."))
            val from = detail.combinations.mapNotNull { it.from }.distinct()
            if (from.isNotEmpty()) Cite(from.map { it to null }, Modifier.padding(top = 0.dp))
        }
    }
}

private class FoldSpec(val title: String, val doodle: String?, val hint: String?, val content: @Composable () -> Unit)

private fun LazyListScope.more(detail: Detail, entry: Entry?) {
    val ai = detail.ai
    val hand = if (detail.summary.isNotEmpty()) Words.dataWhole(detail.summary) else ""
    val zh = if (hand.isEmpty() && Words.isZh) (if (Words.hans) detail.summaryZhHans ?: detail.summaryZh else detail.summaryZh) ?: "" else ""
    val translated = if (hand.isEmpty() && zh.isEmpty()) inZh(detail.summaryTr) else ""
    val aiSummary = if (zh.isEmpty() && detail.summary.isEmpty()) aiSays(ai?.summary) else ""
    val summary = hand.ifEmpty { zh.ifEmpty { translated.ifEmpty { detail.summary.ifEmpty { aiSummary } } } }
    val how = detail.pharmacology
    val uses = detail.uses
    val side = detail.sideEffects
    val aiHow = if (how?.text != null) "" else aiSays(ai?.pharmacology)
    val aiUses = if (uses?.text != null) "" else aiSays(ai?.uses)
    val aiSide = if (side?.text != null) "" else aiSays(ai?.sideEffects)
    val aiFact = aiSays(ai?.fact)
    val safety = listOfNotNull(
        detail.toxicity?.takeIf { it.isNotEmpty() }?.let { tr("Toxicity") to cap(it.joinToString(tr(". ")) { t -> dataText(t) }) },
        detail.addictionPotential?.let { tr("Addiction") to cap(dataText(it)) },
        detail.halfLife?.let { tr("Half-life") to dataText(it) },
        detail.marquis?.let { tr("Marquis reagent") to dataText(it) },
    )
    val byAi: @Composable () -> Unit = { Cite(listOf("AI" to null)) }
    val folds = ArrayList<FoldSpec>()

    if (summary.isNotEmpty()) folds += FoldSpec(tr("Introduction"), "molecule", firstSentence(summary).takeIf { it.length < summary.trim().length - 2 }) {
        Linked(summary, Type.sm)
        if (aiSummary.isNotEmpty() && summary == aiSummary) byAi()
        else if (zh.isNotEmpty()) Cite(listOf(tr("Chinese Wikipedia") to null))
        else Cite(citeNames(detail.summarySources).map { (name, _) -> dataText(name) to detail.helpfulLinks.firstOrNull { it.title == name }?.url })
    }
    if (aiFact.isNotEmpty()) folds += FoldSpec(tr("Trivia"), "flask", firstSentence(aiFact)) {
        T(aiFact, Type.sm)
        byAi()
    }
    if (how != null || aiHow.isNotEmpty()) folds += FoldSpec(
        tr("How it works"), "question",
        if (aiHow.isNotEmpty()) firstSentence(aiHow)
        else if (how?.text != null) firstSentence(said(how))
        else how?.acts?.joinToString("; ") { a -> "${tr(ACTS[a.how] ?: a.how)} ${a.on.take(3).joinToString(", ") { Words.termText(it) }}" }
            ?: how?.kind?.let { Words.termText(it) },
    ) {
        if (aiHow.isNotEmpty()) {
            T(aiHow, Type.sm)
            byAi()
        }
        if (how != null) {
            if (how.text != null) T(said(how), Type.sm)
            val facts = listOfNotNull(how.kind?.let { Triple(tr("Kind of drug"), Words.termText(it), null as String?) }) +
                (how.acts ?: emptyList()).map { a -> Triple(tr(ACTS[a.how] ?: a.how), a.on.joinToString(", ") { Words.termText(it) }, null) }
            if (facts.isNotEmpty()) Facts(facts, Modifier.padding(top = if (how.text != null) 8.dp else 0.dp))
            how.body?.takeIf { it.isNotEmpty() }?.let { steps ->
                T(tr("In the body"), Type.group, m.onSurfaceVariant, Modifier.padding(top = 16.dp, bottom = 4.dp))
                Facts(steps.map { Triple(tr(BODY[it.what] ?: it.what), Words.termText(it.says), null) })
            }
            QuotedFrom(how)
        }
    }
    if (uses != null || aiUses.isNotEmpty()) folds += FoldSpec(
        tr("What it’s used for"), "heart",
        if (aiUses.isNotEmpty()) firstSentence(aiUses)
        else if (uses?.text != null) firstSentence(said(uses))
        else uses?.treats?.let { cap(it.take(4).joinToString(tr(", ")) { t -> Words.termText(t) }) } ?: uses?.brands?.let { tr("Sold as {0}", it) },
    ) {
        if (aiUses.isNotEmpty()) {
            T(aiUses, Type.sm)
            byAi()
        }
        if (uses != null) {
            if (uses.text != null) T(said(uses), Type.sm)
            uses.recreational?.let { T(inZh(uses.recreationalTr).ifEmpty { it }, Type.sm, modifier = Modifier.padding(top = 8.dp)) }
            val facts = listOfNotNull(
                uses.treats?.let { Triple(tr("Listed as a treatment for"), cap(it.joinToString(tr(", ")) { t -> Words.termText(t) }), null as String?) },
                uses.brands?.let { Triple(tr("Sold as"), it, null) },
                uses.routes?.let { Triple(tr("Taken"), Words.termText(it), null) },
            )
            if (facts.isNotEmpty()) Facts(facts, Modifier.padding(top = if (uses.text != null) 8.dp else 0.dp))
            QuotedFrom(uses)
        }
    }
    if (side != null || aiSide.isNotEmpty()) folds += FoldSpec(
        tr("Side effects"), "caution",
        if (aiSide.isNotEmpty()) firstSentence(aiSide)
        else if (side?.text != null) firstSentence(said(side))
        else listOfNotNull(side?.addiction?.let { tr("Addiction: {0}", dataText(it)) }, side?.dependence?.let { tr("Dependence: {0}", dataText(it)) }).joinToString(tr(". ")).ifEmpty { null },
    ) {
        if (aiSide.isNotEmpty()) {
            T(aiSide, Type.sm)
            byAi()
        }
        if (side != null) {
            if (side.text != null) T(said(side), Type.sm)
            val facts = listOfNotNull(
                side.addiction?.let { Triple(tr("Addiction"), cap(dataText(it)), tr("how likely")) },
                side.dependence?.let { Triple(tr("Dependence"), cap(dataText(it)), tr("how likely")) },
            )
            if (facts.isNotEmpty()) Facts(facts, Modifier.padding(top = if (side.text != null) 8.dp else 0.dp))
            QuotedFrom(side)
        }
    }
    if (safety.isNotEmpty()) folds += FoldSpec(tr("Safety"), "shield", safety.joinToString(tr(". ")) { (k, v) -> tr("{0}: {1}", k, v.trimEnd().trimEnd('.', '。')) }) {
        Facts(safety.map { Triple(it.first, it.second, null) })
    }
    // What a medicine's own label warns of, in full (gabapentin's, from its leaflet).
    detail.labelWarnings?.takeIf { it.isNotEmpty() }?.let { label ->
        folds += FoldSpec(tr("Label"), "leaflet", firstSentence(dataText(label.first().text))) {
            Advisories(
                label.mapIndexed { i, w ->
                    // The source is said once, under the last of the lines it gave.
                    val last = i == label.lastIndex || label[i + 1].source != w.source
                    Advice(dataText(w.text), source = if (last) dataText(w.source).trim().replace(FROM, "").trimEnd('.', '。').ifEmpty { null } else null, url = w.url.ifEmpty { null })
                },
            )
        }
    }
    detail.availability?.takeIf { it.isNotEmpty() }?.let { places ->
        folds += FoldSpec(tr("Where it’s sold"), "house", places.joinToString(tr(", ")) { dataText(it.where) }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (a in places) Column {
                    T(dataText(a.where), Type.smStrong)
                    Linked(dataText(a.rule), Type.sm, modifier = Modifier.padding(top = 4.dp))
                    Cite(listOf(dataText(a.source) to a.url.ifEmpty { null }), Modifier.padding(top = 0.dp))
                }
            }
        }
    }
    detail.tolerance?.takeIf { it.buildUp != null || it.reset != null }?.let { t ->
        folds += FoldSpec(
            tr("Tolerance"), "chart",
            t.reset?.let { if (it.any(Char::isDigit)) tr("Back to normal after about {0}", dataText(it)) else dataText(it) },
        ) {
            Facts(
                listOfNotNull(
                    t.buildUp?.let { Triple(tr("Builds up"), cap(dataText(it)), null as String?) },
                    t.reset?.let { Triple(tr("Back to normal"), if (it.any(Char::isDigit)) tr("After about {0}", dataText(it)) else cap(dataText(it)), null) },
                ) + (t.crossTolerances ?: emptyList()).map { x -> Triple(tr("Cross-tolerance"), x.items.joinToString(tr(", ")) { dataText(it) }, null) },
            )
        }
    }
    if (detail.subjectiveEffects.isNotEmpty()) {
        fun name(e: uk.mahiro.journal.core.Effect) = if (Words.hans && e.zhHans != null) e.zhHans else if (Words.isZh && e.zh != null) e.zh else dataText(e.name)
        val shown = detail.subjectiveEffects.take(4).joinToString(tr(", ")) { name(it) }
        val rest = detail.subjectiveEffects.size - 4
        folds += FoldSpec(tr("Subjective effects"), "person", if (rest > 0) tr("{0} and {1} more", shown, rest) else shown) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (e in detail.subjectiveEffects) {
                    Surface(shape = CircleShape, color = m.surfaceContainerHigh) { T(name(e), Type.caption, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) }
                }
            }
            Cite(listOf("PsychonautWiki" to null))
        }
    }
    if (detail.citations.isNotEmpty() || detail.helpfulLinks.isNotEmpty()) folds += FoldSpec(tr("Sources and further reading"), "report", null) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (link in detail.helpfulLinks) Column {
                LinkLine(dataText(link.title), link.url, style = Type.sm)
                if (link.description.isNotEmpty()) T(dataText(link.description), Type.caption, m.onSurfaceVariant)
            }
            if (detail.citations.isNotEmpty()) {
                if (detail.helpfulLinks.isNotEmpty()) HorizontalDivider(color = m.outlineVariant)
                T(tr("Research"), Type.group, m.onSurfaceVariant)
                for (cite in detail.citations.take(40)) {
                    if (cite.url != null) LinkLine(cite.title, cite.url, style = Type.caption) else T(cite.title, Type.caption, m.onSurfaceVariant)
                }
            }
        }
    }

    if (folds.isEmpty()) return
    item(key = "more") { SectionTitle(tr("More about {0}", nameOf(detail))) }
    itemsIndexed(folds, key = { _, f -> "fold-" + f.title }) { k, f ->
        Fold(k, folds.size, f.title, hint = f.hint, doodle = f.doodle) { f.content() }
    }
}

/** Where a quoted passage is from. */
@Composable
private fun QuotedFrom(q: Quoted) {
    if (q.text == null && q.source == null) return
    val name = q.source ?: "Wikipedia"
    Cite(if (q.page != null) listOf((if (name == "PsychonautWiki") name else "Wikipedia") to q.url) else citeNames(name).map { (n, _) -> dataText(n) to q.url })
}

/** What this does with the medicines taken every day, where that's a caution or worse. */
@Composable
private fun WithMedicines(id: String) {
    val me = Catalogue.byId[id] ?: return
    val meds = Person.medicines.mapNotNull { Catalogue.byId[it.first] }.filter { it.id != id }
    // And what's taken without being logged, said the same way but for how it's known.
    val habits = uk.mahiro.journal.core.habitEntries().filter { h -> h.id != id && meds.none { it.id == h.id } }
    if (meds.isEmpty() && habits.isEmpty()) return
    val details = detailsOf(((meds + habits).map { it.id }.filter { it in Catalogue.byId } + id).distinct()) ?: return
    val unlogged = habits.map { it.id }.toSet()
    val pairs = (meds + habits).map { checkPair(me, it, details[id], details[it.id], Catalogue.matrix) }.filter { rank(it.verdict) >= rank("Caution") }.sortedByDescending { rank(it.verdict) }
    if (pairs.isEmpty()) return
    val danger = pairs.any { VERDICT.getValue(it.verdict).tone == "danger" }
    Advisories(
        // A medicine gets a line of its own; what's taken without logging is one line for each verdict, as in the dose form.
        pairs.filter { it.b.id !in unlogged }.map { p ->
            val v = VERDICT.getValue(p.verdict)
            Advice(tr("{0} with {1}, which you take every day. {2}", tr(v.label), nameOf(p.b), tr(v.meaning)))
        } + pairs.filter { it.b.id in unlogged }.groupBy { it.verdict }.map { (verdict, ps) ->
            val v = VERDICT.getValue(verdict)
            Advice(tr("{0} with {1}, which you take without logging. {2}", tr(v.label), uk.mahiro.journal.core.phraseList(ps.map { nameOf(it.b) }), tr(v.meaning)))
        },
        Modifier.padding(top = 8.dp),
        tone = if (danger) c.danger else c.warning,
    )
}
