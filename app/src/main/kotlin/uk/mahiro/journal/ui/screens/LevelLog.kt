@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.LEVEL_DRUGS
import uk.mahiro.journal.core.LEVEL_SOURCE
import uk.mahiro.journal.core.LevelDrug
import uk.mahiro.journal.core.LevelEntry
import uk.mahiro.journal.core.LevelGroup
import uk.mahiro.journal.core.LevelStatus
import uk.mahiro.journal.core.OTHER_DRUG
import uk.mahiro.journal.core.afterDose
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.drugKey
import uk.mahiro.journal.core.fmtLevel
import uk.mahiro.journal.core.lastDoseBefore
import uk.mahiro.journal.core.levelDrug
import uk.mahiro.journal.core.nameOfLevel
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.parseLevel
import uk.mahiro.journal.core.rangeText
import uk.mahiro.journal.core.said
import uk.mahiro.journal.core.statusColor
import uk.mahiro.journal.core.statusOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.unitOfLevel
import uk.mahiro.journal.core.zonesOf
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Cite
import uk.mahiro.journal.ui.Disclosure
import uk.mahiro.journal.ui.Facts
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LevelRail
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Odometer
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.WhenRow
import uk.mahiro.journal.ui.Zone
import uk.mahiro.journal.ui.arrives
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.dayMonth
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.rememberScrub
import uk.mahiro.journal.ui.scrubbing
import uk.mahiro.journal.ui.tabular
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/* The journal's Drug levels tab (the site's components/LevelLog.tsx): blood
   levels of psychiatric medicines, as a laboratory measured them. Each
   drug's latest result against its reference range (core/DrugLevels.kt),
   every result of it over time, and the list of results to change or
   delete. Kept in the journal, so it exports with it. */

private const val DAY = 86_400_000L

private val GROUPS = listOf(
    LevelGroup.Mood to "Mood stabilisers and anticonvulsants",
    LevelGroup.Antipsychotic to "Antipsychotics",
    LevelGroup.Antidepressant to "Antidepressants",
)

private fun statusText(s: LevelStatus) = tr(
    when (s) {
        LevelStatus.Below -> "Below the reference range"
        LevelStatus.Within -> "Within the reference range"
        LevelStatus.Above -> "Above the reference range"
        LevelStatus.Alert -> "At or above the alert level"
    },
)

private fun statusShort(s: LevelStatus) = tr(
    when (s) {
        LevelStatus.Below -> "Below range"
        LevelStatus.Within -> "In range"
        LevelStatus.Above -> "Above range"
        LevelStatus.Alert -> "Alert level"
    },
)

private val GRADE_TEXT = listOf("", "Strongly recommended", "Recommended", "Useful", "Potentially useful")

private fun dateOf(t: Double) = dayMonth(t.toLong(), year = true)

/** Every reading of one drug, oldest first. */
private class Measured(val key: String, val list: List<LevelEntry>) {
    val last get() = list.last()
}

@Composable
fun LevelsPanel(adding: Boolean, onAdding: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val levels = Journal.data.levels
    var changing by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = levels.firstOrNull { it.id == changing }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    // One row per drug measured, the latest measured first.
    val drugs = remember(levels) { levels.groupBy(::drugKey).map { (k, list) -> Measured(k, list) }.sortedByDescending { it.last.time } }
    val cur = drugs.firstOrNull { it.key == picked } ?: drugs.firstOrNull()
    val palette = c
    Column(modifier) {
        if (cur == null) {
            Empty("notebook", tr("No drug levels logged yet"), tr("Enter the results of blood level tests from the laboratory report to see each one against its reference range."))
            return@Column
        }
        val d = levelDrug(cur.last.drug)
        val unit = unitOfLevel(cur.last)
        val v = cur.last.value
        val status = d?.let { statusOf(it, v) }

        if (drugs.size > 1) {
            Block {
                drugs.forEach { x ->
                    key(x.key) {
                        val sel = x.key == cur.key
                        val xd = levelDrug(x.last.drug)
                        val tone = xd?.let { statusColor(palette, statusOf(it, x.last.value)) } ?: m.onSurface
                        val lit by animateFloatAsState(if (sel) 1f else 0.6f, Motion.effects(), label = "lit")
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).selectable(selected = sel, role = Role.Tab) { picked = x.key }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            T(nameOfLevel(x.last), if (sel) Type.smStrong else Type.sm, if (sel) m.onSurface else m.onSurfaceVariant, Modifier.width(96.dp), maxLines = 1)
                            MiniRange(xd, x.last.value, sel, Modifier.weight(1f))
                            T("${fmtLevel(x.last.value)} ${unitOfLevel(x.last)}", Type.sm.tabular, tone, Modifier.width(96.dp).alpha(lit), maxLines = 1, align = TextAlign.End)
                        }
                    }
                }
            }
            Gap(12.dp)
        }

        Block {
            T(nameOfLevel(cur.last), Type.sm, m.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Odometer(v, fmtLevel(v).substringAfter('.', "").length, Type.display.tabular)
                T(unit, Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.weight(1f))
                T(dateOf(cur.last.time), Type.sm.tabular, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
            }
            if (d != null && status != null) {
                // Log-spaced, from under the range to past the alert level, and further either way for a reading beyond them.
                val lo = min(d.low / 3, max(v, d.low / 20) * 0.8)
                val hi = max(d.alert * 1.4, v * 1.15)
                // A rail of its own for each drug: another drug's scale is another scale, not this one moved.
                key(cur.key) {
                    LevelRail(
                        value = v,
                        band = d.low to d.high,
                        domain = lo to hi,
                        label = statusText(status),
                        tone = statusColor(palette, status),
                        zones = zonesOf(d).map { Zone(if (it.from == 0.0) lo else it.from, statusColor(palette, it.status)) },
                        breakFrom = null,
                        follow = false,
                        modifier = Modifier.padding(top = 16.dp),
                        said = statusText(status),
                        marks = fmtLevel(d.low) to fmtLevel(d.high),
                        touch = false,
                        onPress = {},
                        onCarry = {},
                        onLift = {},
                    )
                }
            }
        }

        SectionTitle(tr("Results over time"))
        Block { LevelsChart(cur.key, cur.list, d, unit) }

        if (d != null) {
            SectionTitle(tr("Reference"))
            Block(Modifier.arrives(cur.key), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Facts(
                    listOfNotNull(
                        Triple(tr("Reference range"), rangeText(d.low, d.high, d.unit), null),
                        d.also?.let { Triple(said(it.label), rangeText(it.low, it.high, d.unit), null) },
                        Triple(tr("Laboratory alert level"), "${fmtLevel(d.alert)} ${d.unit}", null),
                        d.measured?.let { Triple(tr("Measured as"), said(it), null) },
                        Triple(tr("Level of recommendation for monitoring"), tr("{0}, {1}", tr("Grade {0}", d.grade), tr(GRADE_TEXT[d.grade])), null),
                        Triple(tr("Sampling time"), tr("Trough level at steady state, before the next dose"), null),
                    ),
                )
            }
            Cite(listOf(tr(LEVEL_SOURCE.short) to LEVEL_SOURCE.url), Modifier.padding(horizontal = 16.dp))
        }

        SectionTitle(if (cur.list.size == 1) tr("1 result") else tr("{0} results", cur.list.size))
        val newest = cur.list.asReversed()
        Column(Modifier.arrives(cur.key)) {
            newest.forEachIndexed { k, e ->
                key(e.id) {
                    val s = d?.let { statusOf(it, e.value) }
                    val sub = listOfNotNull(afterDose(e), e.note).joinToString(tr(", "))
                    Segment(
                        k, newest.size,
                        onClick = { changing = e.id },
                        supporting = if (sub.isEmpty()) null else ({ T(sub, Type.sm.tabular, maxLines = 1) }),
                        trailing = { T(dateOf(e.time), Type.caption.tabular, m.onSurfaceVariant) },
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            T("${fmtLevel(e.value)} ${unitOfLevel(e)}", Type.body.tabular, modifier = Modifier.alignByBaseline(), maxLines = 1)
                            if (s != null) T(statusShort(s), Type.caption, statusColor(palette, s), Modifier.alignByBaseline(), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    if (adding || editing != null) {
        LevelSheet(
            editing,
            // Another result of the drug being looked at is the likeliest to be logged.
            initialDrug = cur?.last?.drug?.takeIf { it != OTHER_DRUG },
            onAdded = { picked = drugKey(it) },
            onDone = {
                changing = null
                onAdding(false)
            },
        )
    }
}

/* Where one reading sits on its drug's range, as a short bar: the range
   tinted, the reading a tick that slides along it. Log-spaced like the
   rail under it, so a low range isn't squashed against the left. */
@Composable
private fun MiniRange(drug: LevelDrug?, value: Double, sel: Boolean, modifier: Modifier = Modifier) {
    if (drug == null) {
        Spacer(modifier.height(10.dp))
        return
    }
    val lo = log10(drug.low / 3)
    val hi = log10(drug.alert * 1.4)
    fun at(v: Double) = ((log10(max(v, drug.low / 3)) - lo) / (hi - lo)).coerceIn(0.0, 1.0).toFloat()
    val tick by animateFloatAsState(at(value), Motion.settle(), label = "tick")
    val lit by animateFloatAsState(if (sel) 1f else 0f, Motion.effects(), label = "lit")
    val track = c.surfaceMuted
    val within = statusColor(c, LevelStatus.Within)
    val tone = statusColor(c, statusOf(drug, value))
    Canvas(modifier.height(10.dp).clip(RoundedCornerShape(50))) {
        val w = size.width
        val h = size.height
        drawRect(track)
        drawRoundRect(within.copy(alpha = 0.18f + 0.12f * lit), Offset(at(drug.low) * w, 0f), Size((at(drug.high) - at(drug.low)) * w, h), CornerRadius(h / 2))
        drawRoundRect(tone.copy(alpha = 0.6f + 0.4f * lit), Offset(tick * w - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), h), CornerRadius(1.5.dp.toPx()))
    }
}

/* ── the form ───────────────────────────────────────────────────────── */

/** A result to log, or one to change or delete: the medicine, what was measured, when the blood was drawn and when the dose before it was. */
@Composable
private fun LevelSheet(editing: LevelEntry?, initialDrug: String?, onAdded: (LevelEntry) -> Unit, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var drug by rememberSaveable { mutableStateOf(editing?.drug ?: initialDrug ?: "") }
    var choosing by rememberSaveable { mutableStateOf(drug.isEmpty()) }
    var name by rememberSaveable { mutableStateOf(editing?.name ?: "") }
    var unit by rememberSaveable { mutableStateOf(editing?.unit ?: "") }
    val written = remember { editing?.let { fmtLevel(it.value) } ?: "" }
    var text by rememberSaveable { mutableStateOf(written) }
    var time by rememberSaveable { mutableLongStateOf(editing?.time?.toLong() ?: System.currentTimeMillis()) }
    // The last dose is filled in from the journal until it is changed here.
    var typed by rememberSaveable { mutableStateOf(editing?.lastDose?.toLong()) }
    var touched by rememberSaveable { mutableStateOf(editing != null) }
    var note by rememberSaveable { mutableStateOf(editing?.note ?: "") }
    val doses = Journal.data.ingestions
    val dose = if (touched) typed else remember(doses, drug, time) { lastDoseBefore(doses, drug, time.toDouble())?.toLong() }

    val d = levelDrug(drug)
    val other = drug == OTHER_DRUG
    // A result left as it was written keeps every place it was logged with, not only those shown.
    val n = if (editing != null && text == written) editing.value else parseLevel(text)
    val ok = drug.isNotEmpty() && n != null && (!other || (name.isNotBlank() && unit.isNotBlank()))
    val after = dose?.let { afterDose(time.toDouble(), it.toDouble()) }
    val turn by animateFloatAsState(if (choosing) 180f else 0f, Motion.spatial(), label = "chev")
    val inked by animateFloatAsState(if (drug.isNotEmpty()) 1f else 0f, Motion.ink(), label = "ink")
    val rule = c.inkRuleColor
    val ink = c.inkRunColor

    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = m.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(if (editing != null) tr("Result") else tr("Log a result"), Type.titleMd)
            Column {
                // The medicine, written as a field is; pressed, the list to choose from unfolds under it.
                T(tr("Medicine"), Type.caption, m.onSurfaceVariant)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.DropdownList) { choosing = !choosing }.drawBehind {
                        drawRect(rule, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 1.dp.toPx()))
                        if (inked > 0f) drawRect(ink, Offset(0f, size.height - 3.5.dp.toPx()), Size(size.width * inked, 1.5.dp.toPx()))
                    }.padding(top = 10.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T(
                        if (d != null) said(d.name) else if (other) tr("Other") else tr("Choose a medicine"),
                        Type.body, if (drug.isEmpty()) c.textMuted else m.onSurface, Modifier.weight(1f), maxLines = 1,
                    )
                    Glyph("chevron-down", 16.dp, m.onSurfaceVariant, Modifier.graphicsLayer { rotationZ = turn })
                }
                Disclosure(choosing) {
                    Column(Modifier.padding(top = 4.dp)) {
                        for ((group, label) in GROUPS) {
                            T(tr(label), Type.caption, m.onSurfaceVariant, Modifier.padding(top = 8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (x in LEVEL_DRUGS) if (x.group == group) Chip(said(x.name), on = x.id == drug) {
                                    drug = x.id
                                    choosing = false
                                }
                            }
                        }
                        // A drug the guideline gives no range for: named and given its unit by hand, and drawn without one.
                        Chip(tr("Other"), on = other, modifier = Modifier.padding(top = 8.dp)) {
                            drug = OTHER_DRUG
                            choosing = false
                        }
                    }
                }
                Disclosure(other) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Field(name, { name = it }, tr("Name"), Modifier.weight(1f))
                        Field(unit, { unit = it }, tr("Unit"), Modifier.width(112.dp), placeholder = "ng/mL")
                    }
                }
            }
            Field(
                text,
                { v -> if (Regex("""^\d*[.,]?\d*$""").matches(v)) text = v },
                tr("Concentration"),
                placeholder = d?.let { fmtLevel((it.low + it.high) / 2) },
                suffix = (d?.unit ?: unit.trim()).ifEmpty { null },
                supporting = d?.let { tr("Reference range {0}", rangeText(it.low, it.high, it.unit)) },
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            T(tr("Blood drawn at"), Type.caption, m.onSurfaceVariant)
            WhenRow(time, { time = it })
            T(tr("Last dose before it"), Type.caption, m.onSurfaceVariant)
            if (dose != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WhenRow(dose, {
                        touched = true
                        typed = it
                    })
                    Chip(tr("Clear"), on = false) {
                        touched = true
                        typed = null
                    }
                }
            } else {
                // None known: it starts from the draw itself, and is set back from there.
                Row {
                    Chip(tr("Add"), on = false) {
                        touched = true
                        typed = time
                    }
                }
            }
            if (after != null) T(after, Type.caption.tabular, m.onSurfaceVariant)
            Field(note, { note = it }, tr("Note"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (editing != null) tr("Save") else tr("Log it"), enabled = ok) {
                    val e = LevelEntry(
                        id = editing?.id ?: newId(),
                        drug = drug,
                        name = if (other) name.trim() else null,
                        unit = if (other) unit.trim() else null,
                        value = n!!,
                        time = time.toDouble(),
                        // A dose after the draw isn't the one before it.
                        lastDose = dose?.takeIf { it <= time }?.toDouble(),
                        note = note.trim().ifEmpty { null },
                    )
                    Journal.saveLevel(e)
                    if (editing == null) onAdded(e)
                    onDone()
                }
                Btn(tr("Cancel"), kind = BtnKind.Tonal) { onDone() }
                Spacer(Modifier.weight(1f))
                if (editing != null) Btn(tr("Delete"), kind = BtnKind.Text, icon = "trash") {
                    Journal.removeLevel(editing.id)
                    onDone()
                }
            }
        }
    }
}

/* ── the chart ──────────────────────────────────────────────────────── */

/** What the chart draws, as shares of the plot: each point across and up it and its colour, the four status
 *  bands (below to alert) from and to, the alert line, and how strongly the bands are washed in. A band a drug
 *  hasn't got (lithium has no "above") has no height. */
private class Geo(val pts: List<Offset>, val inks: List<Color>, val bands: List<Pair<Float, Float>>, val alert: Float?, val wash: Float)

private fun lerpGeo(a: Geo, b: Geo, e: Float): Geo {
    fun mix(p: Float, q: Float) = p + (q - p) * e
    val n = b.pts.size
    // Each new point starts from the old point at the same share along.
    fun old(i: Int) = if (a.pts.isEmpty()) -1 else (i * (a.pts.size - 1f) / max(1, n - 1)).roundToInt()
    return Geo(
        pts = b.pts.mapIndexed { i, q -> (a.pts.getOrNull(old(i)) ?: q).let { p -> Offset(mix(p.x, q.x), mix(p.y, q.y)) } },
        inks = b.inks.mapIndexed { i, q -> lerp(a.inks.getOrNull(old(i)) ?: q, q, e) },
        bands = b.bands.mapIndexed { i, q -> mix(a.bands[i].first, q.first) to mix(a.bands[i].second, q.second) },
        alert = b.alert?.let { q -> a.alert?.let { mix(it, q) } ?: q },
        wash = mix(a.wash, b.wash),
    )
}

/** What the chart last drew and for which drug, kept from one drawing to the next so another drug's can set out from it. */
private class Drawn(var id: String, var geo: Geo) {
    var from = geo
    var settled = false
}

/* Every result of one drug as a point where it was measured, joined by a
   thin straight line (nothing is known between two draws), over its
   status bands. Read by sliding along it.

   Switching to another drug doesn't redraw it: every point, the line and
   the bands spring from where they were to where the new drug puts them
   (critically damped, no overshoot), and the scale's numbers fade over. */
@Composable
private fun LevelsChart(id: String, entries: List<LevelEntry>, drug: LevelDrug?, unit: String, modifier: Modifier = Modifier) {
    val now = remember { System.currentTimeMillis() }
    val palette = c
    val accent = c.accent
    val first = entries.first().time
    val t1 = max(now.toDouble(), entries.last().time)
    val t0 = min(first - max((t1 - first) * 0.06, 2.0 * DAY), t1 - 30.0 * DAY)
    // Room above the range and the alert level, and above the highest result; a scale of nothing but zeros still needs a top.
    val peak = listOf(entries.maxOf { it.value }, (drug?.high ?: 0.0) * 1.15, drug?.takeIf { it.alert > it.high }?.let { it.alert * 1.05 } ?: 0.0).max().takeIf { it > 0 } ?: 1.0
    val step = niceStep(peak / 4)
    val top = ceil(peak / step) * step
    val grid = generateSequence(0.0) { it + step }.takeWhile { it <= top + step / 1000 }.map { Math.round(it * 1000) / 1000.0 }.toList()

    val target = remember(entries, drug, palette, top, t0, t1) {
        fun up(v: Double) = (min(v, top) / top).toFloat()
        val starts = drug?.let { listOf(0.0, it.low, if (it.alert > it.high) it.high else it.alert, it.alert) }
        Geo(
            pts = entries.map { Offset(((it.time - t0) / (t1 - t0)).toFloat(), up(it.value)) },
            inks = entries.map { e -> drug?.let { statusColor(palette, statusOf(it, e.value)) } ?: accent },
            bands = List(4) { i ->
                if (starts == null) 0f to 0f
                else {
                    val lo = min(starts[i], top)
                    up(lo) to up(max(lo, if (i < 3) starts[i + 1] else top))
                }
            },
            alert = drug?.takeIf { it.alert < top }?.let { up(it.alert) },
            wash = if (drug != null) 0.08f else 0f,
        )
    }
    // Another drug's chart sets out from this one's; a new result of the same drug is followed at once.
    val drawn = remember { Drawn(id, target) }
    if (drawn.id != id) {
        drawn.from = drawn.geo
        drawn.id = id
    }
    val glide = remember(id) { Animatable(if (drawn.settled) 0f else 1f) }
    LaunchedEffect(id) { glide.animateTo(1f, Motion.settle()) }
    val geo = if (glide.value >= 1f) target else lerpGeo(drawn.from, target, glide.value)
    // The scale's lines and numbers fade in over a new scale.
    val fade = Motion.effects<Float>()
    val appear = remember(id, top) { Animatable(if (drawn.settled) 0f else 1f) }
    LaunchedEffect(id, top) { appear.animateTo(1f, fade) }
    SideEffect {
        drawn.geo = geo
        drawn.settled = true
    }
    // The line draws on from the left once, when the chart is first shown.
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, Motion.ink(Tok.durationSweep)) }

    val measurer = rememberTextMeasurer()
    val scrub = rememberScrub()
    val bandInks = LevelStatus.entries.map { statusColor(palette, it) }
    val gridInk = c.chartGrid
    val axis = c.chartAxis
    val ink = m.onSurface
    val muted = m.onSurfaceVariant
    val ground = m.surface
    val edge = m.outlineVariant
    val small = Type.caption
    val label = tr("Measured levels over time; press and slide along it to read each result")
    Canvas(modifier.fillMaxWidth().height(210.dp).semantics { contentDescription = label }.scrubbing(scrub)) {
        val s = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val left = 40 * s
        val right = 12 * s
        val topY = 14 * s
        val base = h - 26 * s
        val plotW = w - left - right
        fun y(share: Float) = base - share * (base - topY)
        fun at(p: Offset) = Offset(left + p.x * plotW, y(p.y))

        geo.bands.forEachIndexed { i, (lo, hi) ->
            if (hi > lo && geo.wash > 0f) drawRect(bandInks[i].copy(alpha = geo.wash), Offset(left, y(hi)), Size(plotW, y(lo) - y(hi)))
        }
        geo.alert?.let {
            drawLine(bandInks.last().copy(alpha = 0.7f), Offset(left, y(it)), Offset(left + plotW, y(it)), 1 * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * s, 4 * s)))
        }
        val shown = appear.value
        for (g in grid) {
            val gy = y((g / top).toFloat())
            drawLine(gridInk.copy(alpha = (if (g == 0.0) 1f else 0.55f) * shown), Offset(left, gy), Offset(left + plotW, gy), 1 * s)
            val l = measurer.measure(fmtLevel(g), small.tabular.copy(color = axis))
            drawText(l, topLeft = Offset(left - 6 * s - l.size.width, gy - l.size.height / 2f), alpha = shown)
        }
        val a = measurer.measure(dayMonth(t0.toLong()), small.tabular.copy(color = axis))
        drawText(a, topLeft = Offset(left, h - 4 * s - a.size.height), alpha = shown)
        val b = measurer.measure(dayMonth(t1.toLong()), small.tabular.copy(color = axis))
        drawText(b, topLeft = Offset(left + plotW - b.size.width, h - 4 * s - b.size.height), alpha = shown)

        // The result nearest the finger, by where it will stand once the chart has settled.
        val reading = scrub.x?.coerceIn(left, left + plotW)
        val near = if (reading == null) -1 else target.pts.indices.minByOrNull { abs(at(target.pts[it]).x - reading) } ?: -1

        val pts = geo.pts.map(::at)
        clipRect(left = left - 8 * s, top = 0f, right = left - 8 * s + (plotW + 16 * s) * reveal.value, bottom = h) {
            if (pts.size > 1) {
                val line = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                drawPath(line, muted.copy(alpha = 0.6f), style = Stroke(1.25f * s, join = StrokeJoin.Round))
            }
            pts.forEachIndexed { i, p ->
                val r = 4.5f * s * (if (i == near) 1.35f else 1f)
                rotate(45f, p) {
                    drawRect(geo.inks[i], Offset(p.x - r, p.y - r), Size(2 * r, 2 * r))
                    drawRect(ground, Offset(p.x - r, p.y - r), Size(2 * r, 2 * r), style = Stroke(1.5f * s))
                }
            }
        }
        if (near >= 0) {
            val hit = entries[near]
            val hx = at(target.pts[near]).x
            drawLine(ink.copy(alpha = 0.5f), Offset(hx, topY), Offset(hx, base), 1 * s)
            val lines = listOfNotNull(
                measurer.measure("${fmtLevel(hit.value)} $unit".trim(), small.tabular.copy(color = ink, fontWeight = FontWeight.Medium)),
                drug?.let { statusOf(it, hit.value) }?.let { measurer.measure(statusShort(it), small.copy(color = statusColor(palette, it))) },
                measurer.measure("${dateOf(hit.time)}, ${clockOf(hit.time.toLong())}", small.tabular.copy(color = muted)),
                afterDose(hit)?.let { measurer.measure(it, small.tabular.copy(color = muted)) },
            )
            val bw = lines.maxOf { it.size.width } + 20 * s
            val bh = lines.sumOf { it.size.height } + 12 * s
            val bx = (if (hx < w / 2) hx + 10 * s else hx - 10 * s - bw).coerceIn(0f, max(0f, w - bw))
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
