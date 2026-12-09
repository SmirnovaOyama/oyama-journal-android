package uk.mahiro.journal.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Ester
import uk.mahiro.journal.core.Extra
import uk.mahiro.journal.core.Hrt
import uk.mahiro.journal.core.HrtDose
import uk.mahiro.journal.core.HrtLab
import uk.mahiro.journal.core.Route
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.num
import uk.mahiro.journal.core.simulateHrt
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.dayMonth
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.rememberScrub
import uk.mahiro.journal.ui.scrubbing
import uk.mahiro.journal.ui.tabular
import kotlin.math.max
import kotlin.math.roundToInt

/* HRT inside the journal (components/HrtLog.tsx): the estimated estradiol
   level now and over time, on the Tracker's own model (core/HrtModel.kt),
   blood tests beside it, and every dose listed to change or delete. The
   model's level is drawn as the model has it; a blood test is what's
   measured. */

private const val H = 3_600_000.0
/** With no body weight in Settings, the Tracker's own starting weight. */
private const val DEFAULT_KG = 70.0
private const val CPA_MIN_NGML = 0.1

/** What can be logged, in the site's words. */
private val DRUGS = listOf(
    Ester.E2 to "Estradiol",
    Ester.EV to "Estradiol valerate",
    Ester.EC to "Estradiol cypionate",
    Ester.EB to "Estradiol benzoate",
    Ester.EN to "Estradiol enanthate",
    Ester.EU to "Estradiol undecylate",
    Ester.CPA to "Cyproterone acetate",
)

private fun routesFor(ester: String) = when (ester) {
    Ester.E2 -> listOf(Route.oral, Route.sublingual, Route.gel, Route.patchApply, Route.injection)
    Ester.EV -> listOf(Route.injection, Route.oral, Route.sublingual)
    Ester.CPA -> listOf(Route.oral)
    else -> listOf(Route.injection)
}

private fun routeName(r: String) = when (r) {
    Route.oral -> tr("Oral")
    Route.sublingual -> tr("Sublingual")
    Route.gel -> tr("Gel")
    Route.patchApply -> tr("Patch")
    Route.injection -> tr("Injection")
    else -> r
}

private fun drugName(ester: String) = tr(DRUGS.firstOrNull { it.first == ester }?.second ?: ester)

/** Where the level now falls (HrtLog.tsx), estradiol in pg/mL. */
private fun standing(pg: Double) = when {
    pg > 300 -> tr("Above reference range")
    pg in 100.0..200.0 -> tr("In GAHT target range")
    pg >= 70 -> tr("Luteal-phase level")
    pg >= 30 -> tr("Follicular-phase level")
    pg >= 8 -> tr("In male range")
    else -> tr("Below reference range")
}

private fun doseLine(d: HrtDose): String = when {
    d.route == Route.patchApply && (d.extras[Extra.releaseRateUGPerDay] ?: 0.0) > 0 -> "${num(d.extras.getValue(Extra.releaseRateUGPerDay))} μg/${tr("day")}"
    else -> "${num(d.doseMG)} mg"
} + " · " + routeName(d.route)

@Composable
fun HrtPanel(adding: Boolean, onAdding: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val doses = Hrt.doses
    val labs = Hrt.labs
    var editing by remember { mutableStateOf<HrtDose?>(null) }
    var lab by remember { mutableStateOf<HrtLab?>(null) }
    var addingLab by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    val nowH = remember(doses) { System.currentTimeMillis() / H }
    val kg = Store.weightKg ?: DEFAULT_KG
    val curve = remember(doses, kg) { simulateHrt(doses.map { it.event }, kg, Hrt.birthYear, nowH) }
    Column(modifier) {
        if (doses.isEmpty() && labs.isEmpty()) {
            Empty("notebook", tr("No HRT logged yet"), tr("The same model as Oyama’s HRT Tracker"))
            Btn(trSense("Add lab result", "hrt"), Modifier.align(Alignment.CenterHorizontally), BtnKind.Text, icon = "plus") { addingLab = true }
        } else {
        if (curve != null) {
            val now = curve.e2At(nowH)
            val cpa = curve.cpaAt(nowH)
            val shown by animateFloatAsState(now.toFloat(), Motion.settle(), label = "level")
            Block {
                T(tr("Estimated estradiol"), Type.sm, m.onSurfaceVariant)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(if (now > 0) "%.1f".format(Words.locale, shown) else "--", Type.display.tabular)
                    T("pg/mL", Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    if (cpa >= CPA_MIN_NGML) T("CPA ${"%.1f".format(Words.locale, cpa)} ng/mL", Type.sm.tabular, m.onSurfaceVariant, Modifier.padding(bottom = 6.dp))
                }
                if (now > 0) T(standing(now), Type.sm, modifier = Modifier.padding(top = 4.dp))
                HrtChart(curve, labs, nowH, Modifier.padding(top = 16.dp))
            }
            Footnote(tr("The estimate could be off: a blood test is the way to know."), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }

        if (doses.isNotEmpty()) {
            SectionTitle(tr("Doses"))
            val newest = doses.asReversed().let { if (all) it else it.take(12) }
            newest.forEachIndexed { k, d ->
                val t = (d.timeH * H).toLong()
                Segment(
                    k, newest.size,
                    onClick = { editing = d },
                    supporting = { T(doseLine(d), Type.sm, m.onSurfaceVariant) },
                    trailing = { T("${dayMonth(t, year = true)}, ${clockOf(t)}", Type.caption.tabular, m.onSurfaceVariant) },
                ) { T(drugName(d.ester)) }
            }
            if (doses.size > 12) MoreToggle(if (all) tr("Show fewer") else tr("Show all {0}", doses.size), all, Modifier.padding(top = 4.dp)) { all = !all }
        }

        if (labs.isNotEmpty()) SectionTitle(trSense("Lab results", "hrt"))
        labs.asReversed().forEachIndexed { k, l ->
            val t = (l.timeH * H).toLong()
            val model = curve?.e2At(l.timeH)
            Segment(
                k, labs.size,
                onClick = { lab = l },
                supporting = model?.takeIf { it > 0 }?.let { p -> { T("${tr("Estimated estradiol")} ${p.roundToInt()} pg/mL", Type.sm.tabular, m.onSurfaceVariant) } },
                trailing = { T("${dayMonth(t, year = true)}, ${clockOf(t)}", Type.caption.tabular, m.onSurfaceVariant) },
            ) { T("${num(l.concValue)} ${if (l.unit == "pmol/l") "pmol/L" else "pg/mL"}", Type.body.tabular) }
        }
        Btn(trSense("Add lab result", "hrt"), Modifier.padding(top = 4.dp), BtnKind.Text, icon = "plus") { addingLab = true }
        Footnote(tr("The same model as Oyama’s HRT Tracker"), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
    if (adding || editing != null) DoseSheet(editing) {
        editing = null
        onAdding(false)
    }
    if (addingLab || lab != null) LabSheet(lab) {
        lab = null
        addingLab = false
    }
}

/** The level over the last weeks and the week ahead, with each blood test where it was drawn. Read by sliding along it. */
@Composable
private fun HrtChart(curve: uk.mahiro.journal.core.HrtCurve, labs: List<HrtLab>, nowH: Double, modifier: Modifier = Modifier) {
    var days by rememberSaveable { mutableStateOf(30) }
    val t0 = nowH - days * 24
    val t1 = nowH + max(3, days / 4) * 24
    // The model's own points (hourly, and close around each dose), so a short peak isn't stepped over.
    val pts = remember(curve, days) {
        buildList {
            add(t0 to curve.e2At(t0))
            for (i in curve.timeH.indices) if (curve.timeH[i] > t0 && curve.timeH[i] < t1) add(curve.timeH[i] to curve.e2[i])
            add(t1 to curve.e2At(t1))
        }
    }
    val inView = labs.filter { it.timeH in t0..t1 }
    val top = max(250.0, (pts.maxOf { it.second }.coerceAtLeast(inView.maxOfOrNull { it.pgMl } ?: 0.0)) * 1.12)
    val ceiling by animateFloatAsState(top.toFloat(), Motion.settle(), label = "ceiling")
    val scrub = rememberScrub()
    val measurer = rememberTextMeasurer()
    val line = m.primary
    val faint = m.outlineVariant
    val band = m.primary.copy(alpha = 0.08f)
    val ink = m.onSurfaceVariant
    val labInk = m.onSurface
    val caption = Type.caption.copy(color = ink)
    Column(modifier) {
        T(tr("Level over time (predicted)"), Type.caption, m.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp).scrubbing(scrub)) {
            val w = size.width
            val h = size.height - 18.dp.toPx()
            fun x(t: Double) = ((t - t0) / (t1 - t0) * w).toFloat()
            fun y(v: Double) = (h - v / ceiling * h).toFloat()
            // The target range, 100 to 200 pg/mL.
            drawRect(band, Offset(0f, y(200.0)), Size(w, y(100.0) - y(200.0)))
            for (v in listOf(100.0, 200.0)) drawLine(faint, Offset(0f, y(v)), Offset(w, y(v)), 1.dp.toPx())
            // Each edge named while there's room, else the band once.
            if (y(100.0) - y(200.0) >= 18.dp.toPx()) for (v in listOf(100.0, 200.0)) drawText(measurer, v.roundToInt().toString(), Offset(4.dp.toPx(), y(v) - 16.dp.toPx()), caption)
            else drawText(measurer, "100–200", Offset(4.dp.toPx(), y(200.0) - 16.dp.toPx()), caption)
            clipRect(0f, 0f, w, h) {
            val past = Path()
            val ahead = Path()
            var startedAhead = false
            pts.forEachIndexed { k, (t, v) ->
                val p = Offset(x(t), y(v))
                if (t <= nowH) { if (k == 0) past.moveTo(p.x, p.y) else past.lineTo(p.x, p.y) }
                else {
                    if (!startedAhead) {
                        ahead.moveTo(x(nowH), y(curve.e2At(nowH)))
                        startedAhead = true
                    }
                    ahead.lineTo(p.x, p.y)
                }
            }
            drawPath(past, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(ahead, line.copy(alpha = 0.55f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
            drawLine(ink, Offset(x(nowH), 0f), Offset(x(nowH), h), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())))
            for (l in inView) {
                drawCircle(labInk, 4.dp.toPx(), Offset(x(l.timeH), y(l.pgMl)))
            }
            }
            // Dates along the bottom.
            val ticks = 4
            for (k in 0..ticks) {
                val t = t0 + (t1 - t0) * k / ticks
                val label = dayMonth((t * H).toLong())
                val layout = measurer.measure(label, caption)
                val lx = (x(t) - layout.size.width / 2f).coerceIn(0f, w - layout.size.width)
                drawText(layout, topLeft = Offset(lx, h + 4.dp.toPx()))
            }
            scrub.x?.let { sx ->
                val t = t0 + (sx / w).coerceIn(0f, 1f) * (t1 - t0)
                val v = curve.e2At(t)
                drawLine(ink, Offset(x(t), 0f), Offset(x(t), h), 1.dp.toPx())
                drawCircle(line, 4.dp.toPx(), Offset(x(t), y(v)))
                val ms = (t * H).toLong()
                val said = "${dayMonth(ms)}, ${clockOf(ms)} · ${v.roundToInt()} pg/mL"
                val layout = measurer.measure(said, TextStyle(color = labInk, fontSize = caption.fontSize))
                val lx = (x(t) - layout.size.width / 2f).coerceIn(0f, w - layout.size.width)
                drawText(layout, topLeft = Offset(lx, 0f))
            }
        }
        Segmented(listOf(14 to tr("{0} days", 14), 30 to tr("{0} days", 30), 90 to tr("{0} days", 90)), days, Modifier.padding(top = 12.dp)) { days = it }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DoseSheet(editing: HrtDose?, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // A new dose starts as the last one was, so the usual one is a tap away.
    val last = editing ?: Hrt.doses.lastOrNull()
    var ester by remember { mutableStateOf(last?.ester?.takeIf { e -> DRUGS.any { it.first == e } } ?: Ester.E2) }
    var route by remember { mutableStateOf(last?.route?.takeIf { it in routesFor(ester) } ?: routesFor(ester).first()) }
    val patch = route == Route.patchApply
    var amount by remember {
        mutableStateOf(
            last?.let { if (it.route == Route.patchApply) it.extras[Extra.releaseRateUGPerDay]?.let(::num) ?: "" else num(it.doseMG) }?.replace(',', '.') ?: "",
        )
    }
    var tier by remember { mutableStateOf((last?.extras?.get(Extra.sublingualTier) ?: 2.0).roundToInt()) }
    var site by remember { mutableStateOf((last?.extras?.get(Extra.gelSite) ?: 0.0).roundToInt()) }
    var wear by remember { mutableStateOf(last?.extras?.get(Extra.patchWearH)?.let { num(it / 24) } ?: "3.5") }
    var time by remember { mutableLongStateOf(editing?.let { (it.timeH * H).toLong() } ?: System.currentTimeMillis()) }
    val n = amount.replace(',', '.').toDoubleOrNull()
    val wearDays = wear.replace(',', '.').toDoubleOrNull()
    val ok = n != null && n > 0 && n <= 10000 && (!patch || (wearDays != null && wearDays > 0))
    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = m.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(if (editing != null) drugName(editing.ester) else tr("Log a dose"), Type.titleMd)
            T(tr("What"), Type.caption, m.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((e, name) in DRUGS) Chip(tr(name), on = ester == e) {
                    if (ester == e) return@Chip
                    ester = e
                    // As this drug was last taken, or blank.
                    val before = Hrt.doses.lastOrNull { it.ester == e }
                    route = before?.route?.takeIf { it in routesFor(e) } ?: routesFor(e).first()
                    amount = before?.let { if (it.route == Route.patchApply) it.extras[Extra.releaseRateUGPerDay]?.let(::num) ?: "" else num(it.doseMG) }?.replace(',', '.') ?: ""
                }
            }
            if (routesFor(ester).size > 1) {
                T(tr("How"), Type.caption, m.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in routesFor(ester)) Chip(routeName(r), on = route == r) { route = r }
                }
            }
            Field(
                amount,
                { v -> if (Regex("""^\d*[.,]?\d*$""").matches(v)) amount = v },
                if (patch) tr("Release rate") else tr("Amount"),
                suffix = if (patch) "μg/${tr("day")}" else "mg",
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            if (route == Route.sublingual) {
                T(tr("Held under the tongue"), Type.caption, m.onSurfaceVariant)
                Segmented(listOf(2, 5, 10, 15).mapIndexed { k, min -> k to "$min min" }, tier) { tier = it }
            }
            if (route == Route.gel) {
                T(tr("Where it’s applied"), Type.caption, m.onSurfaceVariant)
                Segmented(listOf(0 to tr("Arm"), 1 to tr("Thigh"), 2 to tr("Scrotum")), site) { site = it }
            }
            if (patch) Field(
                wear,
                { v -> if (Regex("""^\d*[.,]?\d*$""").matches(v)) wear = v },
                tr("Wear time"),
                suffix = tr("days"),
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            T(tr("Taken at"), Type.caption, m.onSurfaceVariant)
            uk.mahiro.journal.ui.WhenRow(time, { time = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (editing != null) tr("Save") else tr("Log it"), enabled = ok) {
                    val extras = buildMap {
                        if (route == Route.sublingual) put(Extra.sublingualTier, tier.toDouble())
                        if (route == Route.gel) put(Extra.gelSite, site.toDouble())
                        if (patch) {
                            put(Extra.releaseRateUGPerDay, n!!)
                            put(Extra.patchWearH, wearDays!! * 24)
                        }
                    }
                    Hrt.saveDose(HrtDose(editing?.id ?: newId(), route, time / H, if (patch) 0.0 else n!!, ester, extras))
                    onDone()
                }
                Btn(tr("Cancel"), kind = BtnKind.Tonal) { onDone() }
                Spacer(Modifier.weight(1f))
                if (editing != null) Btn(tr("Delete"), kind = BtnKind.Text, icon = "trash") {
                    Hrt.remove(editing.id)
                    onDone()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LabSheet(editing: HrtLab?, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var value by remember { mutableStateOf(editing?.concValue?.let(::num)?.replace(',', '.') ?: "") }
    var unit by remember { mutableStateOf(editing?.unit ?: Hrt.labs.lastOrNull()?.unit ?: "pg/ml") }
    var time by remember { mutableLongStateOf(editing?.let { (it.timeH * H).toLong() } ?: System.currentTimeMillis()) }
    val n = value.replace(',', '.').toDoubleOrNull()
    val ok = n != null && n > 0 && n < 100000
    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = m.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(trSense("Add lab result", "hrt"), Type.titleMd)
            T("${tr("What was measured")}: ${tr("Estradiol")}", Type.sm, m.onSurfaceVariant)
            Field(
                value,
                { v -> if (Regex("""^\d*[.,]?\d*$""").matches(v)) value = v },
                tr("Result"),
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Segmented(listOf("pg/ml" to "pg/mL", "pmol/l" to "pmol/L"), unit) { unit = it }
            T(tr("Blood drawn at"), Type.caption, m.onSurfaceVariant)
            uk.mahiro.journal.ui.WhenRow(time, { time = it })
            Gap(4.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(tr("Save"), enabled = ok) {
                    Hrt.saveLab(HrtLab(editing?.id ?: newId(), time / H, n!!, unit))
                    onDone()
                }
                Btn(tr("Cancel"), kind = BtnKind.Tonal) { onDone() }
                Spacer(Modifier.weight(1f))
                if (editing != null) Btn(tr("Delete"), kind = BtnKind.Text, icon = "trash") {
                    Hrt.remove(editing.id)
                    onDone()
                }
            }
        }
    }
}
