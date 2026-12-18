package uk.mahiro.journal.core

import androidx.compose.ui.graphics.Color
import uk.mahiro.journal.gen.Palette

/* Blood levels of psychiatric drugs (therapeutic drug monitoring), as the
   site's lib/drugLevels.ts has them: the drugs a doctor has measured, and
   what each measurement is read against.

   Every range below is the therapeutic reference range and laboratory alert
   level of the AGNP consensus guidelines (Hiemke C et al., Consensus
   Guidelines for Therapeutic Drug Monitoring in Neuropsychopharmacology:
   Update 2017, Pharmacopsychiatry 2018;51:9–62, doi:10.1055/s-0043-116492),
   copied from its tables as printed. No range here is estimated; a drug the
   guideline gives no range for isn't listed, and can be logged as Other,
   which is drawn without one.

   The reference range is for a trough level at steady state (just before
   the next dose, after at least five half-lives on the same dose), which is
   why each reading may carry when the last dose was.

   The reading itself, LevelEntry, is kept with the journal (core/Journal.kt). */

/** English, 正體, 简体. */
typealias Names = Triple<String, String, String>

enum class LevelGroup { Mood, Antipsychotic, Antidepressant }

/** A narrower range the guideline gives for a particular use. */
class LevelAlso(val label: Names, val low: Double, val high: Double)

class LevelDrug(
    val id: String,
    val group: LevelGroup,
    val name: Names,
    /** mmol/L, µg/mL or ng/mL. */
    val unit: String,
    /** Therapeutic reference range. */
    val low: Double,
    val high: Double,
    /** Laboratory alert level. */
    val alert: Double,
    /** The guideline's level of recommendation to use TDM, 1 (strongly recommended) to 4 (potentially useful). */
    val grade: Int,
    /** Catalogue ids whose doses in the journal count as this drug's, to find when the last dose before a blood draw was. */
    val ids: List<String>,
    /** What the laboratory measures, where it is more than the drug itself. */
    val measured: Names? = null,
    val also: LevelAlso? = null,
)

class LevelSource(val title: String, val short: String, val url: String)

val LEVEL_SOURCE = LevelSource(
    title = "Hiemke C, et al. Consensus Guidelines for Therapeutic Drug Monitoring in Neuropsychopharmacology: Update 2017. Pharmacopsychiatry 2018;51:9–62",
    short = "AGNP TDM consensus guidelines, 2017",
    url = "https://doi.org/10.1055/s-0043-116492",
)

private const val MMOL = "mmol/L"
private const val UG = "µg/mL"
private const val NG = "ng/mL"

private fun drug(
    id: String, group: LevelGroup, en: String, hant: String, hans: String, unit: String,
    low: Double, high: Double, alert: Double, grade: Int, ids: List<String>,
    measured: Names? = null, also: LevelAlso? = null,
) = LevelDrug(id, group, Names(en, hant, hans), unit, low, high, alert, grade, ids, measured, also)

val LEVEL_DRUGS: List<LevelDrug> = listOf(
    // Mood stabilisers and anticonvulsants
    drug(
        "lithium", LevelGroup.Mood, "Lithium", "鋰鹽", "锂盐", MMOL, 0.5, 1.2, 1.2, 1, listOf("lithium", "lithium-carbonate"),
        also = LevelAlso(Names("Long-term treatment", "長期治療", "长期治疗"), 0.5, 0.8),
    ),
    drug("valproic-acid", LevelGroup.Mood, "Valproic acid", "丙戊酸", "丙戊酸", UG, 50.0, 100.0, 120.0, 1, listOf("valproic-acid", "valpromide")),
    drug("carbamazepine", LevelGroup.Mood, "Carbamazepine", "卡馬西平", "卡马西平", UG, 4.0, 10.0, 20.0, 1, listOf("carbamazepin")),
    drug(
        "lamotrigine", LevelGroup.Mood, "Lamotrigine", "拉莫三嗪", "拉莫三嗪", UG, 1.0, 6.0, 20.0, 2, listOf("lamotrigine"),
        also = LevelAlso(Names("As an anticonvulsant", "用於抗癲癇", "用于抗癫痫"), 3.0, 15.0),
    ),
    drug(
        "oxcarbazepine", LevelGroup.Mood, "Oxcarbazepine", "奧卡西平", "奥卡西平", UG, 10.0, 35.0, 40.0, 2, listOf("oxcarbazepine", "licarbazepine"),
        measured = Names("10-Hydroxycarbazepine", "10-羥基卡馬西平", "10-羟基卡马西平"),
    ),
    drug("topiramate", LevelGroup.Mood, "Topiramate", "托吡酯", "托吡酯", UG, 2.0, 10.0, 16.0, 3, listOf("topiramate")),
    drug("pregabalin", LevelGroup.Mood, "Pregabalin", "普瑞巴林", "普瑞巴林", UG, 2.0, 5.0, 10.0, 3, listOf("pregabalin")),
    drug("gabapentin", LevelGroup.Mood, "Gabapentin", "加巴噴丁", "加巴喷丁", UG, 2.0, 20.0, 25.0, 3, listOf("gabapentin", "gabapentin-enacarbil")),

    // Antipsychotics
    drug("clozapine", LevelGroup.Antipsychotic, "Clozapine", "氯氮平", "氯氮平", NG, 350.0, 600.0, 1000.0, 1, listOf("clozapine")),
    drug("olanzapine", LevelGroup.Antipsychotic, "Olanzapine", "奧氮平", "奥氮平", NG, 20.0, 80.0, 100.0, 1, listOf("olanzapine")),
    drug("quetiapine", LevelGroup.Antipsychotic, "Quetiapine", "喹硫平", "喹硫平", NG, 100.0, 500.0, 1000.0, 2, listOf("quetiapine")),
    drug(
        "risperidone", LevelGroup.Antipsychotic, "Risperidone", "利培酮", "利培酮", NG, 20.0, 60.0, 120.0, 2, listOf("risperidone"),
        measured = Names("Risperidone + 9-hydroxyrisperidone", "利培酮＋9-羥基利培酮", "利培酮＋9-羟基利培酮"),
    ),
    drug("paliperidone", LevelGroup.Antipsychotic, "Paliperidone", "帕利哌酮", "帕利哌酮", NG, 20.0, 60.0, 120.0, 2, listOf("paliperidone-palmitate")),
    drug(
        "aripiprazole", LevelGroup.Antipsychotic, "Aripiprazole", "阿立哌唑", "阿立哌唑", NG, 100.0, 350.0, 1000.0, 2, listOf("aripiprazole", "aripiprazole-lauroxil"),
        also = LevelAlso(Names("With dehydroaripiprazole", "含脫氫阿立哌唑", "含脱氢阿立哌唑"), 150.0, 500.0),
    ),
    drug("amisulpride", LevelGroup.Antipsychotic, "Amisulpride", "氨磺必利", "氨磺必利", NG, 100.0, 320.0, 640.0, 1, listOf("amisulpride")),
    drug("haloperidol", LevelGroup.Antipsychotic, "Haloperidol", "氟哌啶醇", "氟哌啶醇", NG, 1.0, 10.0, 15.0, 1, listOf("haloperidol", "haloperidol-decanoate")),
    drug("ziprasidone", LevelGroup.Antipsychotic, "Ziprasidone", "齊拉西酮", "齐拉西酮", NG, 50.0, 200.0, 400.0, 2, listOf("ziprasidone")),
    drug("lurasidone", LevelGroup.Antipsychotic, "Lurasidone", "魯拉西酮", "鲁拉西酮", NG, 15.0, 40.0, 120.0, 3, listOf("lurasidone")),
    drug("chlorpromazine", LevelGroup.Antipsychotic, "Chlorpromazine", "氯丙嗪", "氯丙嗪", NG, 30.0, 300.0, 600.0, 2, listOf("chlorpromazine")),
    drug("perphenazine", LevelGroup.Antipsychotic, "Perphenazine", "奮乃靜", "奋乃静", NG, 0.6, 2.4, 5.0, 1, listOf("perphenazine", "perphenazine-enantate")),
    drug("sulpiride", LevelGroup.Antipsychotic, "Sulpiride", "舒必利", "舒必利", NG, 200.0, 1000.0, 1000.0, 2, listOf("sulpiride", "levosulpiride")),

    // Antidepressants
    drug("sertraline", LevelGroup.Antidepressant, "Sertraline", "舍曲林", "舍曲林", NG, 10.0, 150.0, 300.0, 2, listOf("sertraline")),
    drug("escitalopram", LevelGroup.Antidepressant, "Escitalopram", "艾司西酞普蘭", "艾司西酞普兰", NG, 15.0, 80.0, 160.0, 2, listOf("escitalopram")),
    drug("citalopram", LevelGroup.Antidepressant, "Citalopram", "西酞普蘭", "西酞普兰", NG, 50.0, 110.0, 220.0, 1, listOf("citalopram")),
    drug(
        "fluoxetine", LevelGroup.Antidepressant, "Fluoxetine", "氟西汀", "氟西汀", NG, 120.0, 500.0, 1000.0, 3, listOf("fluoxetine"),
        measured = Names("Fluoxetine + norfluoxetine", "氟西汀＋去甲氟西汀", "氟西汀＋去甲氟西汀"),
    ),
    drug("paroxetine", LevelGroup.Antidepressant, "Paroxetine", "帕羅西汀", "帕罗西汀", NG, 20.0, 65.0, 120.0, 3, listOf("paroxetine")),
    drug("fluvoxamine", LevelGroup.Antidepressant, "Fluvoxamine", "氟伏沙明", "氟伏沙明", NG, 60.0, 230.0, 500.0, 2, listOf("fluvoxamine")),
    drug(
        "venlafaxine", LevelGroup.Antidepressant, "Venlafaxine", "文拉法辛", "文拉法辛", NG, 100.0, 400.0, 800.0, 2, listOf("venlafaxine", "desvenlafaxine"),
        measured = Names("Venlafaxine + O-desmethylvenlafaxine", "文拉法辛＋O-去甲基文拉法辛", "文拉法辛＋O-去甲基文拉法辛"),
    ),
    drug("duloxetine", LevelGroup.Antidepressant, "Duloxetine", "度洛西汀", "度洛西汀", NG, 30.0, 120.0, 240.0, 2, listOf("duloxetine")),
    drug("mirtazapine", LevelGroup.Antidepressant, "Mirtazapine", "米氮平", "米氮平", NG, 30.0, 80.0, 160.0, 2, listOf("mirtazapine")),
    drug(
        "bupropion", LevelGroup.Antidepressant, "Bupropion", "安非他酮", "安非他酮", NG, 850.0, 1500.0, 2000.0, 2, listOf("bupropion"),
        measured = Names("Bupropion + hydroxybupropion", "安非他酮＋羥基安非他酮", "安非他酮＋羟基安非他酮"),
    ),
    drug(
        "amitriptyline", LevelGroup.Antidepressant, "Amitriptyline", "阿米替林", "阿米替林", NG, 80.0, 200.0, 300.0, 1, listOf("amitriptyline"),
        measured = Names("Amitriptyline + nortriptyline", "阿米替林＋去甲替林", "阿米替林＋去甲替林"),
    ),
    drug(
        "clomipramine", LevelGroup.Antidepressant, "Clomipramine", "氯米帕明", "氯米帕明", NG, 230.0, 450.0, 450.0, 1, listOf("clomipramine"),
        measured = Names("Clomipramine + N-desmethylclomipramine", "氯米帕明＋N-去甲基氯米帕明", "氯米帕明＋N-去甲基氯米帕明"),
    ),
    drug("trazodone", LevelGroup.Antidepressant, "Trazodone", "曲唑酮", "曲唑酮", NG, 700.0, 1000.0, 1200.0, 2, listOf("trazodone")),
    drug("vortioxetine", LevelGroup.Antidepressant, "Vortioxetine", "伏硫西汀", "伏硫西汀", NG, 10.0, 40.0, 80.0, 2, listOf("vortioxetine")),
)

const val OTHER_DRUG = "other"

private val BY_ID = LEVEL_DRUGS.associateBy { it.id }
fun levelDrug(id: String): LevelDrug? = BY_ID[id]

/** One of the three, in the language being read. */
fun said(t: Names): String = when (Words.lang) {
    Lang.En -> t.first
    Lang.Hant -> t.second
    Lang.Hans -> t.third
}

/** Which drug a reading is of: the same for every reading of one drug, so
 *  readings of an Other drug typed the same way are drawn together. */
fun drugKey(drug: String, name: String?, unit: String?): String =
    if (drug == OTHER_DRUG) "$OTHER_DRUG:${(name ?: "").trim().lowercase()}|${(unit ?: "").trim()}" else drug

fun drugKey(e: LevelEntry): String = drugKey(e.drug, e.name, e.unit)

fun nameOfLevel(e: LevelEntry): String = levelDrug(e.drug)?.let { said(it.name) } ?: (e.name ?: "").trim()
fun unitOfLevel(e: LevelEntry): String = levelDrug(e.drug)?.unit ?: (e.unit ?: "").trim()

enum class LevelStatus { Below, Within, Above, Alert }

/** Where a reading falls against its drug's range. At or over the alert
 *  level counts as the alert, even where that is the range's top. */
fun statusOf(d: LevelDrug, v: Double): LevelStatus = when {
    v >= d.alert -> LevelStatus.Alert
    v > d.high -> LevelStatus.Above
    v < d.low -> LevelStatus.Below
    else -> LevelStatus.Within
}

/** A status in the dose levels' colours, as the site's STATUS_COLOR has them. */
fun statusColor(p: Palette, s: LevelStatus): Color = when (s) {
    LevelStatus.Below -> p.tierThreshold
    LevelStatus.Within -> p.tierLight
    LevelStatus.Above -> p.tierStrong
    LevelStatus.Alert -> p.tierHeavy
}

/** A stretch of a drug's scale, from a value up to where the next begins. */
class LevelZone(val from: Double, val status: LevelStatus)

/** The stretches of the scale by their status, from zero up; each is drawn in its status colour. */
fun zonesOf(d: LevelDrug): List<LevelZone> = buildList {
    add(LevelZone(0.0, LevelStatus.Below))
    add(LevelZone(d.low, LevelStatus.Within))
    if (d.alert > d.high) add(LevelZone(d.high, LevelStatus.Above))
    add(LevelZone(d.alert, LevelStatus.Alert))
}

/** A number as a laboratory would write it: no more places than it needs. */
fun fmtLevel(v: Double): String = when {
    v >= 100 -> Math.round(v).toString()
    v >= 10 -> num(Math.round(v * 10) / 10.0)
    else -> num(Math.round(v * 100) / 100.0)
}

/** A range as it's written: "0.5–1.2 mmol/L". */
fun rangeText(low: Double, high: Double, unit: String): String = "${fmtLevel(low)}–${fmtLevel(high)} $unit"

/** What's typed as a concentration, with a comma or a point: a number of zero or more, or null. */
fun parseLevel(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

private const val HOUR = 3_600_000.0

/** How long after the dose the blood was drawn, to the half hour; null when no dose is known or it came after the draw. */
fun afterDose(time: Double, lastDose: Double?): String? {
    if (lastDose == null || lastDose > time) return null
    val h = Math.round((time - lastDose) / HOUR * 2) / 2.0
    return if (h == 1.0) tr("1 hour after the last dose") else tr("{0} hours after the last dose", h)
}

fun afterDose(e: LevelEntry): String? = afterDose(e.time, e.lastDose)

/** The last dose of the drug logged in the journal at or before a time: the reader's own, by any of the
 *  catalogue ids that count as the drug. Null for a drug with no such ids (Other) or none logged. */
fun lastDoseBefore(ingestions: List<Ingestion>, drug: String, t: Double): Double? {
    val ids = levelDrug(drug)?.ids ?: return null
    return ingestions.own().filter { it.substance in ids && it.time <= t }.maxOfOrNull { it.time }
}
