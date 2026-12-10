package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.DoseRow
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Product
import uk.mahiro.journal.core.ProductPart
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.convertAmount
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.isPerKg
import uk.mahiro.journal.core.newId
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Cite
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Fold
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular
import kotlin.math.abs

/* A dose too small for a milligram scale, measured in a liquid
   (components/Volumetric.tsx, lib/volumetric.ts): how strong a liquid is
   from what was weighed and the liquid it went into, and how much of it
   each band of the dose is. The liquid can be kept as a product taken by
   the mL, so a dose of it is logged as so much of the substance. */

private const val SCALE_MG = 10.0
private const val SYRINGE_STEP_ML = 0.1
private val LIQUID = Regex("^(oral|sublingual|buccal|insufflated|rectal)\\b", RegexOption.IGNORE_CASE)
private const val SOURCE_NAME = "PsychonautWiki, Volumetric liquid dosing"
private const val SOURCE_URL = "https://psychonautwiki.org/wiki/Volumetric_liquid_dosing"

/** Where a dose of this, taken this way, is too small to weigh. */
fun tooSmallToWeigh(row: DoseRow?): Boolean {
    if (row == null || !LIQUID.containsMatchIn(row.roa) || isPerKg(row.unit)) return false
    val at = (row.seg("common") ?: row.seg("light"))?.first ?: return false
    val mg = convertAmount(at, row.unit, "mg") ?: return false
    return mg > 0 && mg < SCALE_MG
}

/** An amount in the unit it reads best in: 1,000 μg is "1 mg". */
fun massText(v: Double, unit: String): String {
    val ug = convertAmount(v, unit, "μg") ?: return "${fmtAmount(v)} ${unitText(unit)}"
    return when {
        ug >= 1e6 -> "${fmtAmount(ug / 1e6)} g"
        ug >= 1000 -> "${fmtAmount(ug / 1000)} mg"
        else -> "${fmtAmount(ug)} μg"
    }
}

private fun mlNum(v: Double) = if (v >= 0.1) fmtAmount(Math.round(v * 100) / 100.0) else fmtAmount(v)
private fun mlText(v: Double) = "${mlNum(v)} mL"
private fun num(s: String) = if (s.isBlank()) Double.NaN else s.replace(',', '.').toDoubleOrNull() ?: Double.NaN
private val DECIMAL = Regex("""^\d*[.,]?\d*$""")

@Composable
fun Volumetric(row: DoseRow, substance: String, name: String, benzo: Boolean) {
    if (!Features.on("volumetric")) return
    var weighedText by rememberSaveable(substance) { mutableStateOf("") }
    var weighedUnit by rememberSaveable(substance) { mutableStateOf("mg") }
    var mlIn by rememberSaveable(substance) { mutableStateOf("") }
    var doseIn by rememberSaveable(substance) { mutableStateOf("") }
    val unit = row.unit
    val weighed = num(weighedText)
    val ml = num(mlIn)
    val strength = if (weighed > 0 && ml > 0) convertAmount(weighed, weighedUnit, unit)?.div(ml) else null
    val dose = num(doseIn)
    val common = row.seg("common") ?: row.seg("light")
    val light = row.seg("light")
    val tooFine = strength != null && light != null && light.first / strength < SYRINGE_STEP_ML
    val kept = strength?.let { s ->
        Person.products.firstOrNull { p -> p.per == "mL" && p.parts.size == 1 && p.parts[0].substance == substance && p.parts[0].unit == unit && abs(p.parts[0].amount - s) <= s * 1e-5 }
    }
    val palette = c
    val bands = listOf(
        Triple("light", "Light", palette.tierLight),
        Triple("common", "Common", palette.tierCommon),
        Triple("strong", "Strong", palette.tierStrong),
        Triple("heavy", "Heavy", palette.tierHeavy),
    )
    Column {
        SectionTitle(tr("Volumetric dosing"))
        Block {
            T(
                if (common != null) tr("A milligram scale is only accurate to a few milligrams, and a common dose of this is {0}, too little to weigh. So you weigh out several doses, dissolve them in a measured amount of liquid, and measure each dose as liquid.", "${fmtAmount(common.first)}–${fmtAmount(common.second)} ${unitText(unit)}")
                else tr("A milligram scale is only accurate to a few milligrams, too coarse for a dose of this. So you weigh out several doses, dissolve them in a measured amount of liquid, and measure each dose as liquid."),
                Type.sm,
            )
            Gap(12.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(weighedText, { if (DECIMAL.matches(it)) weighedText = it }, tr("Weighed"), Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (u in listOf("mg", "μg")) Chip(u, on = weighedUnit == u) { weighedUnit = u } }
            }
            Gap(8.dp)
            Field(mlIn, { if (DECIMAL.matches(it)) mlIn = it }, tr("Dissolved in"), suffix = "mL", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            if (strength != null) {
                Gap(16.dp)
                val (before, after) = tr("{0} in each mL").split("{0}").let { it[0] to it.getOrElse(1) { "" } }
                Row(verticalAlignment = Alignment.Bottom) {
                    if (before.isNotEmpty()) T(before, Type.sm)
                    T(massText(strength, unit), Type.titleMd.tabular)
                    T(after, Type.sm)
                }
                Gap(8.dp)
                for ((id, label, tone) in bands) {
                    val s = row.seg(id) ?: continue
                    val a = s.first / strength
                    val z = s.second / strength
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        T(tr(label), Type.smStrong, tone, Modifier.width(72.dp))
                        T(
                            if (id == "heavy") tr("{0} or more", "${fmtAmount(s.first)} ${unitText(unit)}") else "${fmtAmount(s.first)}–${fmtAmount(s.second)} ${unitText(unit)}",
                            Type.sm.tabular, m.onSurfaceVariant, Modifier.weight(1f),
                        )
                        T(if (id == "heavy") tr("{0} or more", mlText(a)) else "${mlNum(a)}–${mlText(z)}", Type.smStrong.tabular)
                    }
                }
                if (tooFine) T(tr("At this strength, a light dose is under 0.1 mL, smaller than the marks on a 1 mL oral syringe. Using more liquid makes each mL weaker."), Type.sm, palette.warning, Modifier.padding(top = 8.dp))
                Gap(12.dp)
                Field(doseIn, { if (DECIMAL.matches(it)) doseIn = it }, tr("A dose of"), suffix = unitText(unit), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (dose > 0) {
                    val (b, a) = tr("is {0} of this liquid.").split("{0}").let { it[0] to it.getOrElse(1) { "" } }
                    Row(Modifier.padding(top = 8.dp)) {
                        T(b, Type.sm)
                        T(mlText(dose / strength), Type.smStrong.tabular)
                        T(a, Type.sm)
                    }
                }
                if (Features.on("products")) {
                    Gap(12.dp)
                    if (kept != null) T(tr("Saved to your journal as “{0}”. When you log {1}, you can enter it from this liquid in mL.", kept.name, name), Type.sm, m.onSurfaceVariant)
                    else Btn(tr("Save to journal"), kind = BtnKind.Tonal) {
                        Person.saveProduct(
                            Product(
                                id = newId(),
                                name = tr("{0}, {1} in each mL", name, massText(strength, unit)),
                                per = "mL",
                                parts = listOf(ProductPart(substance = substance, name = name, amount = "%.6g".format(java.util.Locale.ROOT, strength).toDouble(), unit = unit)),
                                route = row.roa,
                            ),
                        )
                    }
                }
            }
        }
        Gap(2.dp)
        Fold(0, 1, tr("How it’s made")) {
            val lines = listOf(
                tr("What counts is the weight on your scale, not the amount on the bag: a seller may send more than it says, which makes the liquid stronger."),
                tr("What to dissolve it in depends on the substance: water, alcohol (such as vodka), propylene glycol or glycerine.") +
                    if (benzo) (if (Words.lang == uk.mahiro.journal.core.Lang.En) " " else "") + tr("Benzodiazepines barely dissolve in water but do dissolve in the other three.") else "",
                tr("It’s fully dissolved when nothing is floating or settled at the bottom. Warm water helps, but boiling can break some compounds down. If anything has settled, the doses won’t be even."),
                tr("It’s shaken before each dose and measured with an oral syringe, which is the most accurate."),
                tr("The bottle is labelled with what’s in it and how strong it is, and kept away from light, heat and children: one bottle holds many doses."),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (l in lines) T(l, Type.sm) }
            Cite(listOf(SOURCE_NAME to SOURCE_URL))
        }
    }
}
