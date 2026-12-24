package uk.mahiro.journal.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/* The catalogue, as the site's lib/data.ts reads it: the same files
   (public/data, copied into the app by tools/sync.mjs), the same search,
   the same way of saying an amount. All of it is on the device. */

@Serializable
data class DoseBand(val low: Double = 0.0, val high: Double = 0.0, val unit: String = "", val roa: String = "")

@Serializable
data class PrimaryDuration(val onset: String = "", val peak: String = "", val offset: String = "", val total: String = "")

@Serializable
data class Entry(
    val id: String,
    val name: String,
    val aliases: String = "",
    val zh: String? = null,
    val zhHans: String? = null,
    val zhAliases: String? = null,
    val cas: String? = null,
    val category: String = "Other",
    val form: String = "",
    val status: String = "",
    val chemicalClass: String = "",
    val primaryBand: DoseBand? = null,
    val primaryDuration: PrimaryDuration? = null,
    val richness: Double = 0.0,
    val groups: List<String>? = null,
    val src: String? = null,
    val says: String? = null,
    val learn: Boolean? = null,
    val traits: List<String>? = null,
)

@Serializable
data class Absorbed(val min: Double = 0.0, val max: Double = 0.0, val source: String? = null, val page: String? = null, val note: String? = null)

@Serializable
data class Prescribed(val single: Double? = null, val daily: Double? = null, val otc: Boolean? = null, val note: String? = null, val source: String = "", val url: String = "")

/** One of a label's doses: what it is for or how it is sold, the amount at one time, and what the label says of it. */
@Serializable
data class LabelUse(val name: String = "", val dose: List<Double> = emptyList(), val says: String = "") {
    val low get() = dose.firstOrNull() ?: 0.0
    val high get() = dose.lastOrNull() ?: 0.0
}

/** A medicine's label's own doses, for one nobody takes for a high. `single` is the most the label gives at one time, left out where it sets none (naloxone). */
@Serializable
data class LabelDoses(val single: Double? = null, val uses: List<LabelUse> = emptyList(), val note: String? = null, val sources: List<NamedLink> = emptyList())

@Serializable
data class DoseRow(
    val roa: String = "",
    val absorbed: Absorbed? = null,
    val note: String? = null,
    val says: Map<String, String>? = null,
    val source: String? = null,
    val prescribed: Prescribed? = null,
    val unit: String = "",
    /** Such a row has no levels: `common` is the ordinary amount. */
    val label: LabelDoses? = null,
    /** The levels its source has no amount for, worked out from the ones it has. */
    val filled: List<String>? = null,
    val threshold: String? = null,
    val light: String? = null,
    val common: String? = null,
    val strong: String? = null,
    val heavy: String? = null,
    val commonEstimate: Double? = null,
    val domain: List<Double>? = null,
    val segments: Map<String, List<Double>>? = null,
) {
    fun seg(band: String): Pair<Double, Double>? = segments?.get(band)?.takeIf { it.size >= 2 }?.let { it[0] to it[1] }
}

@Serializable
data class NamedLink(val name: String = "", val url: String = "")

@Serializable
data class DurationRow(
    val roa: String = "",
    val onset: String? = null,
    val comeup: String? = null,
    val peak: String? = null,
    val offset: String? = null,
    val afterEffects: String? = null,
    val total: String? = null,
    val elapsed: Boolean? = null,
    val source: NamedLink? = null,
    val halfLife: String? = null,
)

@Serializable
data class Combination(val substance: String = "", val status: String = "Caution", val note: String? = null, val ai: Boolean? = null, val from: String? = null)

@Serializable
data class Translated(val zh: String = "", val zhHans: String = "")

@Serializable
data class Act(val how: String = "", val on: List<String> = emptyList())

@Serializable
data class BodyStep(val what: String = "", val says: String = "")

/** A passage quoted from a source, with whatever facts its section also carries. */
@Serializable
data class Quoted(
    val text: String? = null,
    val source: String? = null,
    val page: String? = null,
    val url: String? = null,
    val tr: Translated? = null,
    val kind: String? = null,
    val acts: List<Act>? = null,
    val body: List<BodyStep>? = null,
    val recreational: String? = null,
    val recreationalTr: Translated? = null,
    val treats: List<String>? = null,
    val brands: String? = null,
    val routes: String? = null,
    val addiction: String? = null,
    val dependence: String? = null,
)

@Serializable
data class AiText(val en: String = "", val zh: String = "", val zhHans: String? = null)

@Serializable
data class AiWritten(
    val by: String = "",
    val date: String = "",
    val summary: AiText? = null,
    val pharmacology: AiText? = null,
    val uses: AiText? = null,
    val sideEffects: AiText? = null,
    val fact: AiText? = null,
)

@Serializable
data class Warning(val text: String = "", val source: String = "", val url: String = "")

@Serializable
data class Availability(val where: String = "", val rule: String = "", val source: String = "", val url: String = "")

@Serializable
data class CrossTolerance(val group: String = "", val items: List<String> = emptyList())

@Serializable
data class Milestone(val label: String = "", val value: String = "", val tone: String? = null)

@Serializable
data class Tolerance(val buildUp: String? = null, val reset: String? = null, val milestones: List<Milestone>? = null, val crossTolerances: List<CrossTolerance>? = null)

@Serializable
data class Effect(val name: String = "", val zh: String? = null, val zhHans: String? = null, val url: String? = null)

@Serializable
data class Citation(val title: String = "", val url: String? = null)

@Serializable
data class HelpfulLink(val title: String = "", val description: String = "", val url: String = "")

@Serializable
data class Detail(
    val id: String,
    val name: String,
    val source: String? = null,
    val groups: List<String>? = null,
    val form: String = "",
    val status: String = "",
    val aliases: String = "",
    val category: String = "Other",
    val chemicalClass: String? = null,
    val psychoactiveClass: String? = null,
    val halfLife: String? = null,
    val marquis: String? = null,
    val addictionPotential: String? = null,
    val toxicity: List<String>? = null,
    val formula: String? = null,
    val molarMass: Double? = null,
    val cas: String? = null,
    val summarySources: String? = null,
    val summary: String = "",
    val zh: String? = null,
    val zhHans: String? = null,
    val summaryZh: String? = null,
    val summaryZhHans: String? = null,
    val summaryTr: Translated? = null,
    val pharmacology: Quoted? = null,
    val uses: Quoted? = null,
    val sideEffects: Quoted? = null,
    val ai: AiWritten? = null,
    val advisory: String? = null,
    val advisorySource: String? = null,
    val warnings: List<Warning>? = null,
    /** What a medicine's own label warns of, in full. */
    val labelWarnings: List<Warning>? = null,
    val availability: List<Availability>? = null,
    val doseUnit: String = "",
    val doseRows: List<DoseRow> = emptyList(),
    val durationRows: List<DurationRow> = emptyList(),
    val tolerance: Tolerance? = null,
    val subjectiveEffects: List<Effect> = emptyList(),
    val combinations: List<Combination> = emptyList(),
    val citations: List<Citation> = emptyList(),
    val helpfulLinks: List<HelpfulLink> = emptyList(),
    val learn: Boolean? = null,
    val doseBasis: String? = null,
    val preMeasured: Boolean? = null,
)

@Serializable
data class MatrixCell(val status: String = "", val note: String? = null)

typealias ComboMatrix = Map<String, Map<String, MatrixCell>>

val CatalogueJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** The 14 kinds, in the order the site lists them. */
class Kind(val id: String, val plural: String, val blurb: String)

val CATEGORIES = listOf(
    Kind(id = "Psychedelic", plural = "Psychedelics", blurb = "Change how you see, feel and think"),
    Kind(id = "Stimulant", plural = "Stimulants", blurb = "Speed body and mind up"),
    Kind(id = "Depressant", plural = "Depressants", blurb = "Slow body and mind down"),
    Kind(id = "Empathogen", plural = "Empathogens", blurb = "Bring warmth and closeness"),
    Kind(id = "Dissociative", plural = "Dissociatives", blurb = "Detach you from body and surroundings"),
    Kind(id = "Opioid", plural = "Opioids", blurb = "Relieve pain, with a high risk of overdose"),
    Kind(id = "Cannabinoid", plural = "Cannabinoids", blurb = "Act like cannabis"),
    Kind(id = "Deliriant", plural = "Deliriants", blurb = "Cause confusion and hallucinations that seem real"),
    Kind(id = "Nootropic", plural = "Nootropics", blurb = "Taken for focus and memory"),
    Kind(id = "Antidepressant", plural = "Antidepressants", blurb = "Prescribed for depression and anxiety"),
    Kind(id = "Antipsychotic", plural = "Antipsychotics", blurb = "Prescribed for psychosis, mania and agitation"),
    Kind(id = "Cardiovascular", plural = "Heart and blood pressure", blurb = "Lower blood pressure or slow the heart"),
    Kind(id = "Endocrine", plural = "Hormones", blurb = "Hormones and what acts on them"),
    Kind(id = "Other", plural = "Everything else", blurb = "Substances that fit no group above"),
)

fun categoryInfo(id: String) = CATEGORIES.firstOrNull { it.id == id } ?: CATEGORIES.last()

private val NOT_NAME = Regex("[^a-z0-9À-￿]+")
fun squash(s: String): String = s.lowercase(Locale.ROOT).replace(NOT_NAME, "")

fun nameOf(e: Entry): String {
    if (!Words.isZh) return e.name
    return (if (Words.hans) e.zhHans ?: e.zh else e.zh)?.takeIf { it.isNotEmpty() } ?: e.name
}

fun nameOf(d: Detail): String {
    if (!Words.isZh) return d.name
    return (if (Words.hans) d.zhHans ?: d.zh else d.zh)?.takeIf { it.isNotEmpty() } ?: d.name
}

private fun zhNames(e: Entry): List<String> =
    (listOf(e.zh, e.zhHans) + (e.zhAliases?.split(',') ?: emptyList())).map { (it ?: "").trim() }.filter { it.isNotEmpty() }

private val ALIAS_SPLIT = Regex(",(?:\\s+|$)")
fun aliasList(aliases: String): List<String> = aliases.split(ALIAS_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }

class Hit(val entry: Entry, val via: String? = null, val cas: String? = null)

private val CAS_QUERY = Regex("^\\d{5,10}$")
private val HAN = Regex("[\\u3400-\\u9fff]")

fun search(index: List<Entry>, query: String, limit: Int = 50): List<Hit> {
    val q = squash(query)
    if (q.isEmpty()) return emptyList()
    val scored = ArrayList<Pair<Hit, Double>>()
    for (entry in index) {
        val name = squash(entry.name)
        var score = 0
        var via: String? = null
        var cas: String? = null
        if (name == q) score = 100
        else if (name.startsWith(q)) score = 80
        else if (entry.cas != null && CAS_QUERY.matches(q) && squash(entry.cas) == q) {
            score = 95
            cas = entry.cas
        } else {
            for (a in aliasList(entry.aliases)) {
                val sa = squash(a)
                if (sa == q) {
                    score = 70
                    via = a
                    break
                }
                if (sa.startsWith(q) && score < 55) {
                    score = 55
                    via = a
                }
            }
            if (score == 0 && HAN.containsMatchIn(q)) {
                for (a in zhNames(entry)) {
                    val sa = squash(a)
                    val s = if (sa == q) 90 else if (sa.startsWith(q)) 75 else if (sa.contains(q)) 45 else 0
                    if (s > score) {
                        score = s
                        via = if (a == entry.zh) null else a
                    }
                }
            }
            if (score == 0 && name.contains(q)) score = 40
            if (score == 0 && q.length >= 3 && squash(entry.chemicalClass).contains(q)) score = 15
        }
        if (score > 0) scored += Hit(entry, via, cas) to score + entry.richness / 100
    }
    val byName = java.text.Collator.getInstance(Locale.ENGLISH)
    scored.sortWith(compareByDescending<Pair<Hit, Double>> { it.second }.thenComparing { x, y -> byName.compare(x.first.entry.name, y.first.entry.name) })
    return scored.take(limit).map { it.first }
}

fun resolveName(index: List<Entry>, name: String): Entry? {
    val q = squash(name)
    val id = name.lowercase(Locale.ROOT)
    return index.firstOrNull { it.id == id }
        ?: index.firstOrNull { squash(it.name) == q }
        ?: index.firstOrNull { e -> aliasList(e.aliases).any { squash(it) == q } }
        ?: index.firstOrNull { e -> zhNames(e).any { squash(it) == q } }
}

private val ACRONYM = Regex("^[A-Z]{2,}s?$")
private val LONG_ACRONYM = Regex("^[A-Z]{3,}s?$")

/** "A dissociative in the arylcyclohexylamine family." */
fun describe(category: String, chemicalClass: String): String {
    val fams = chemicalClass.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val fam = fams.firstOrNull { it.startsWith("substituted ", ignoreCase = true) } ?: fams.firstOrNull() ?: ""
    val family = fam.replace(Regex("s$", RegexOption.IGNORE_CASE), "").split(' ').joinToString(" ") { if (ACRONYM.matches(it)) it else it.lowercase(Locale.ROOT) }
    var familyText = if (LONG_ACRONYM.matches(fam)) fam.replace(Regex("s$"), "") else family
    if (Words.isZh && fam.isNotEmpty()) {
        val zh = dataText(fam)
        if (zh != fam) familyText = zh
    }
    val word = category.lowercase(Locale.ROOT)
    val kind = when {
        category == "Other" -> tr("A substance")
        category == "Cardiovascular" -> tr("A cardiovascular medicine")
        Words.isZh -> tr(category)
        else -> "${if (word.first() in "aeiou") "An" else "A"} $word"
    }
    if (family.isEmpty()) return trNamed("{kind}.", "kind" to kind)
    return trNamed("{kind} in the {family} family.", "kind" to kind, "family" to familyText)
}

private val MASS = mapOf("g" to 1e6, "mg" to 1e3, "μg" to 1.0, "ug" to 1.0, "mcg" to 1.0, "ng" to 1e-3)
private val PER_KG = Regex("/\\s*kg\\b|kg of body weight", RegexOption.IGNORE_CASE)
fun isPerKg(unit: String) = PER_KG.containsMatchIn(unit)
private fun massOf(unit: String) = unit.split('/')[0].trim()

fun convertAmount(value: Double, from: String, to: String, kg: Double? = null): Double? {
    val a = from.trim().replace('µ', 'μ')
    val b = to.trim().replace('µ', 'μ')
    if (a == b) return value
    if (isPerKg(a) || isPerKg(b)) {
        if (isPerKg(a) && isPerKg(b)) return convertAmount(value, massOf(a), massOf(b))
        if (kg == null || kg == 0.0) return null
        if (isPerKg(b)) return convertAmount(value, a, massOf(b))?.let { it / kg }
        return convertAmount(value * kg, massOf(a), b)
    }
    val f = MASS[a]
    val t = MASS[b]
    return if (f != null && t != null) value * f / t else null
}

/** A number as JavaScript would write it: no trailing ".0". */
fun num(v: Double): String {
    if (v.isNaN() || v.isInfinite()) return "–"
    if (v % 1.0 == 0.0 && abs(v) < 1e15) return v.toLong().toString()
    return java.math.BigDecimal(v).round(java.math.MathContext(12)).stripTrailingZeros().toPlainString()
}

fun fmtDose(n: Double): String {
    val places = if (n >= 100) 0 else if (n >= 1) 1 else 2
    val f = 10.0.pow(places)
    return num((n * f).roundToLong() / f)
}

class Amount(val dose: Double?, val unit: String, val estimate: Boolean = false)

fun doseText(dose: Double?, unit: String, estimate: Boolean = false): String =
    if (dose == null) tr("amount unknown") else "${if (estimate) "~" else ""}${fmtDose(dose)} ${unitText(unit)}"

/** An amount on a dose scale: 1,200 · 12.5 · 1.25 · 0.05. */
fun fmtAmount(v: Double): String = when {
    v >= 100 -> NumberFormat.getIntegerInstance(Words.locale).format(Math.round(v))
    v >= 10 -> num(Math.round(v * 10) / 10.0)
    v >= 1 -> num(Math.round(v * 100) / 100.0)
    else -> num(java.math.BigDecimal(v).round(java.math.MathContext(2)).toDouble())
}

/** One structure, already drawn by the site's lib/molsvg.ts: what's left is ink. */
@Serializable
data class Drawing(
    /** The frame: x, y, width, height. */
    val v: List<Float>,
    /** Bonds: x1, y1, x2, y2, and again. */
    val l: List<Float> = emptyList(),
    /** Wedges: three corners each. */
    val p: List<List<Float>> = emptyList(),
    /** Letters: x, y, anchor (0 start, 1 middle, 2 end), size (0 for the usual), text, subscript. */
    val t: List<List<kotlinx.serialization.json.JsonElement>> = emptyList(),
    val n: String = "",
    val r: String = "self",
    val c: Long? = null,
)

/** Where the catalogue is read from. Everything is in the app's assets. */
object Catalogue {
    private var read: (String) -> String = { error("Catalogue.open() first") }
    var index: List<Entry> = emptyList()
        private set
    var byId: Map<String, Entry> = emptyMap()
        private set
    var matrix: ComboMatrix = emptyMap()
        private set
    private val details = ConcurrentHashMap<String, Detail>()
    private val shards = ConcurrentHashMap<String, Map<String, Drawing>>()

    val ready get() = index.isNotEmpty()

    /** Reads the index and the mixing chart. Call off the main thread. */
    fun open(reader: (String) -> String) {
        read = reader
        index = CatalogueJson.decodeFromString<List<Entry>>(reader("data/index.json"))
        byId = index.associateBy { it.id }
        matrix = CatalogueJson.decodeFromString<ComboMatrix>(reader("data/combos.json"))
    }

    /** A substance's page of data, or null if there's none. Blocking: call off the main thread. */
    fun detail(id: String): Detail? {
        details[id]?.let { return it }
        return runCatching { CatalogueJson.decodeFromString<Detail>(read("data/substances/$id.json")) }.getOrNull()?.also { details[id] = it }
    }

    fun cached(id: String): Detail? = details[id]

    /** Any other file among the app's assets, as text. Blocking. */
    fun asset(path: String): String = read(path)

    private fun shardOf(id: String) = if (id.isNotEmpty() && (id[0] in 'a'..'z' || id[0] in '0'..'9')) id.substring(0, 1) else "_"

    /** A substance's structure drawing, or null if it has none. Blocking. */
    fun drawing(id: String): Drawing? {
        val k = shardOf(id)
        val shard = shards.getOrPut(k) {
            runCatching { CatalogueJson.decodeFromString<Map<String, Drawing>>(read("mol/$k.json")) }.getOrDefault(emptyMap())
        }
        return shard[id]
    }

    fun drawingIfLoaded(id: String): Drawing? = shards[shardOf(id)]?.get(id)
    fun drawingKnown(id: String): Boolean = shards.containsKey(shardOf(id))

    fun resolve(name: String): Entry? = resolveName(index, name)
}
