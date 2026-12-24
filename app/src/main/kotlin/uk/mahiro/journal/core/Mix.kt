package uk.mahiro.journal.core

import uk.mahiro.journal.gen.AI_TRAITS
import uk.mahiro.journal.gen.CAUSES
import uk.mahiro.journal.gen.MECHANISMS
import uk.mahiro.journal.gen.MIX_RULES
import uk.mahiro.journal.gen.Mechanism
import java.util.Locale

/* The mix checker, as the site's lib/mix.ts and lib/traits.ts have it: what
   each substance's own sources say of the other, TripSit's chart, and where
   neither speaks, a cautious estimate from what each one does. The rules
   themselves are read from the site's source (gen/MixRules.kt). */

val RANK = mapOf("Dangerous" to 6, "Unsafe" to 5, "Caution" to 4, "Unknown" to 3, "Synergy" to 2, "Low risk" to 1, "Decrease" to 1)
fun rank(verdict: String) = RANK[verdict] ?: 3

class VerdictWords(val label: String, val tone: String, val meaning: String)

val VERDICT = mapOf(
    "Dangerous" to VerdictWords(label = "Dangerous", tone = "danger", meaning = "Can cause serious harm or death. Don’t combine these."),
    "Unsafe" to VerdictWords(label = "Unsafe", tone = "danger", meaning = "A real risk of physical harm. Avoid this combination."),
    "Caution" to VerdictWords(label = "Caution", tone = "warning", meaning = "Not usually harmful in itself, but it can feel bad or overwhelming. Lower both doses."),
    "Synergy" to VerdictWords(label = "Stronger together", tone = "info", meaning = "Each makes the other stronger. Low risk if you take less of both."),
    "Low risk" to VerdictWords(label = "Low risk", tone = "positive", meaning = "No harmful interaction is known. The effects simply add up."),
    "Decrease" to VerdictWords(label = "Weaker together", tone = "positive", meaning = "One dulls the other. Don’t take more to make up for it."),
    "Unknown" to VerdictWords(label = "Not documented", tone = "neutral", meaning = "No source covers this combination. That doesn’t mean it’s safe: start low and don’t use alone."),
)

private val SSRIS = setOf("citalopram", "escitalopram", "fluoxetine", "fluvoxamine", "paroxetine", "sertraline", "dapoxetine")
private val MAOIS = setOf("moclobemide", "tetrahydroharmine", "peganum-harmala", "banisteriopsis-caapi", "ayahuasca")
private val GROUP = mapOf(
    "Stimulant" to "stimulants", "Depressant" to "depressants", "Dissociative" to "dissociatives",
    "Psychedelic" to "psychedelics", "Opioid" to "opioids", "Deliriant" to "deliriants",
)
private val DOX = Regex("^do[a-z]{1,2}$")

/** Every name a combination list might use for this substance. */
fun namesFor(e: Entry): Set<String> {
    val keys = HashSet<String>()
    fun add(s: String) {
        if (s.isNotEmpty()) keys += squash(s)
    }
    add(e.id)
    add(e.name)
    aliasList(e.aliases).forEach(::add)

    // An antidote or blocker is filed with what it blocks (naloxone as an opioid), but a list's rows for
    // those families are about the drugs themselves: it answers to its own names alone, and what it meets
    // is left to the rules.
    if (isBlocker(e)) return keys

    val id = e.id.lowercase(Locale.ROOT)
    val chem = e.chemicalClass.lowercase(Locale.ROOT)
    GROUP[e.category]?.let(::add)
    e.groups?.forEach(::add)
    if (chem.contains("benzodiazepine") || chem.contains("thienodiazepine")) add("benzodiazepines")
    if (chem.contains("barbiturate")) add("barbiturates")
    if (chem.contains("amphetamine") || id.contains("amphetamine")) add("amphetamines")
    if (id.startsWith("2c-t-")) add("2c-t-x") else if (id.startsWith("2c-")) add("2c-x")
    if (id.startsWith("5-meo-")) add("5-meo-xxt")
    if (id.contains("nbome")) listOf("nbomes", "nbome", "25x-nbome").forEach(::add)
    if (id.contains("nboh")) add("25x-nboh")
    if (DOX.matches(id) && e.category == "Psychedelic") add("dox")
    if (id == "ghb" || id == "gbl") add("ghb/gbl")
    if (id == "dxm" || id == "dextromethorphan") listOf("dxm", "dextromethorphan").forEach(::add)
    if (id == "mxe" || id == "methoxetamine") listOf("mxe", "methoxetamine").forEach(::add)
    if (id == "amt") listOf("amt", "αmt").forEach(::add)
    if (id == "nitrous" || id == "nitrous-oxide") add("nitrous")
    if (id.contains("mushroom") || id == "psilocybin" || id == "psilocin") add("mushrooms")
    if (id == "diphenhydramine") add("dph")
    if (id in SSRIS) add("ssris")
    if (id in MAOIS) add("maois")
    return keys
}

private val SEROTONERGIC_CLASSES = setOf("snris", "tricyclic antidepressants")
private fun borrowed(e: Entry): Set<String> =
    if (e.chemicalClass.lowercase(Locale.ROOT) in SEROTONERGIC_CLASSES && "ssris" !in namesFor(e)) setOf("ssris") else emptySet()

private fun fromMatrix(raw: String): String {
    val s = raw.lowercase(Locale.ROOT)
    return when {
        s.contains("dangerous") -> "Dangerous"
        s.contains("unsafe") -> "Unsafe"
        s.contains("caution") -> "Caution"
        s.contains("decrease") -> "Decrease"
        s.contains("no synergy") -> "Low risk"
        s.contains("synergy") -> "Synergy"
        else -> "Low risk"
    }
}

private val BOILERPLATE = Regex("^(documented .* interaction on|tripsit classification|listed as a significant drug interaction on wikidata)", RegexOption.IGNORE_CASE)
private fun isBoilerplate(note: String?) = note.isNullOrEmpty() || BOILERPLATE.containsMatchIn(note)

/** A verdict on two substances. `note` is in English: a key for `tr`, or a source's own words. */
data class PairResult(val a: Entry, val b: Entry, val verdict: String, val note: String? = null, val source: String? = null) {
    /** The note in the reader's language: a rule's own line is among the app's words, a source's among the catalogue's. */
    val says: String? get() = note?.let { n -> tr(n).takeIf { it != n } ?: dataText(n) }
}

private fun guess(a: Entry, b: Entry): PairResult? {
    // A blocker's kind says the opposite of what it does: what it meets is left to the rules.
    if (isBlocker(a) || isBlocker(b)) return null
    fun has(c: String) = a.category == c || b.category == c
    fun both(cs: List<String>) = a.category in cs && b.category in cs
    if (both(listOf("Depressant", "Opioid")))
        return PairResult(a, b, "Dangerous", "Both slow your breathing. Together they can stop it, and this is how most overdoses happen.", "Guess")
    if (has("Dissociative") && (has("Depressant") || has("Opioid")))
        return PairResult(a, b, "Dangerous", "Risk of passing out and vomiting while unable to protect your airway.", "Guess")
    if (both(listOf("Stimulant", "Empathogen")))
        return PairResult(a, b, "Caution", "Both push heart rate, blood pressure and body temperature up.", "Guess")
    return null
}

private val RESPIRATORY = Regex("benzodiazepine|thienodiazepine|barbiturate|gabapentinoid", RegexOption.IGNORE_CASE)
private val BENZO = Regex("benzodiazepine|thienodiazepine", RegexOption.IGNORE_CASE)
private val ADRENERGIC = setOf("cocaine", "ephedrine", "pseudoephedrine", "methylphenidate")
private val HOT = Regex("MDxx|amphetamine|cathinone", RegexOption.IGNORE_CASE)
private val TROPANE = Regex("tropane|phenidate", RegexOption.IGNORE_CASE)

/* Antidotes and blockers. Each sits on a receptor without switching it on, so it doesn't sedate or slow
   breathing, and with the drug it blocks it undoes the effect instead of adding to it. The catalogue files
   them with what they block, which is why their kind can't answer for them. Only the ones that do nothing
   but block are here; a mixed agonist antagonist (nalorphine, levallorphan, eptazocine) still sedates and
   is left to its kind. */
private val BLOCKS: Map<String, String> = mapOf("flumazenil" to "benzoblocker") + listOf(
    "naloxone", "naltrexone", "nalmefene", "naloxegol", "samidorphan", "alvimopan", "methylnaltrexone-bromide", "methocinnamox",
    "cyprodime", "naltrindole", "norbinaltorphimine", "naloxazone", "naloxonazine", "nalodeine", "6a-6-naloxol", "6b-naltrexol",
    "b-funaltrexamine", "chlornaltrexamine", "5-guanidinonaltrindole", "gemazocine", "ly-255-582", "quadazocine",
).associateWith { "opioidblocker" }

private fun isBlocker(e: Entry) = e.id in BLOCKS

/** What a substance does in the body, for the pairs no source covers (lib/traits.ts). */
fun traitsOf(e: Entry): Set<String> {
    // A blocker keeps what AI judged of it (flumazenil brings on seizures), and takes nothing from the kind it is filed under.
    BLOCKS[e.id]?.let { return (e.traits ?: emptyList()).toSet() + it }
    AI_TRAITS[e.id]?.let { return it.toSet() }
    val out = HashSet<String>(e.traits ?: emptyList())
    val groups = e.groups ?: emptyList()
    if (e.src == "wd" && e.traits != null) {
        if ("maois" in groups) out += "maoi"
        if ("ssris" in groups) out += "serotonin"
        if ("opioids" in groups) out += "opioid"
        if ("benzodiazepines" in groups) out += "benzo"
        return out
    }
    when (e.category) {
        "Opioid" -> out += listOf("opioid", "sedating", "breathing")
        "Depressant" -> {
            out += "sedating"
            if (RESPIRATORY.containsMatchIn(e.chemicalClass) || "benzodiazepines" in groups || "barbiturates" in groups || e.id in listOf("ghb", "gbl", "1-4-butanediol")) out += "breathing"
        }
        "Stimulant" -> out += "stimulant"
        "Empathogen" -> out += listOf("stimulant", "serotonin")
        "Deliriant" -> out += listOf("anticholinergic", "sedating")
        "Dissociative" -> out += listOf("dizzy", "dissociative")
        "Psychedelic" -> out += "psychedelic"
        "Cannabinoid" -> out += "cannabinoid"
    }
    if (BENZO.containsMatchIn(e.chemicalClass) || "benzodiazepines" in groups) out += "benzo"
    if ("maois" in groups || e.chemicalClass.contains("MAOI")) out += "maoi"
    if (e.chemicalClass.contains("SSRI")) out += listOf("serotonin", "bleeding")
    if (e.chemicalClass.contains("Tricyclic")) out += listOf("serotonin", "anticholinergic", "qt", "seizure")
    if (e.chemicalClass.contains("Phenothiazine")) out += listOf("antidopamine", "sedating")
    if (e.category == "Empathogen" || HOT.containsMatchIn(e.chemicalClass)) out += "overheat"
    if ("overheat" in out || ("stimulant" in out && (TROPANE.containsMatchIn(e.chemicalClass) || e.id in ADRENERGIC))) out += "adrenergic"
    if (e.id == "cocaine") out += "cocaine"
    return out
}

fun inferred(a: Entry, b: Entry): PairResult? {
    if (a.id == b.id) return null
    val x = traitsOf(a)
    val y = traitsOf(b)
    val rule = MIX_RULES.firstOrNull { it.applies(x, y) } ?: return null
    return PairResult(a, b, rule.verdict, rule.note, "AI")
}

fun checkPair(a: Entry, b: Entry, detailA: Detail?, detailB: Detail?, matrix: ComboMatrix?): PairResult {
    val found = ArrayList<PairResult>()
    val keysA = namesFor(a)
    val keysB = namesFor(b)

    fun scan(d: Detail?, other: Set<String>) {
        for (c in d?.combinations ?: emptyList()) {
            if (squash(c.substance) !in other) continue
            val source = when {
                c.ai == true -> "AI"
                !c.from.isNullOrEmpty() -> c.from
                c.note?.startsWith("TripSit") == true -> "TripSit"
                c.note?.contains("on Wikidata") == true -> "Wikidata"
                else -> "PsychonautWiki"
            }
            found += PairResult(a, b, c.status, if (isBoilerplate(c.note)) null else c.note, source)
        }
    }
    scan(detailA, keysB)
    scan(detailB, keysA)

    if (matrix != null) {
        val lentA = borrowed(a)
        val lentB = borrowed(b)
        for ((rk, row) in matrix) {
            val r = squash(rk)
            if (r !in keysA && r !in lentA) continue
            for ((ck, cell) in row) {
                val c = squash(ck)
                if (c !in keysB && c !in lentB) continue
                val verdict = fromMatrix(cell.status)
                val lent = r !in keysA || c !in keysB
                if (lent && rank(verdict) < rank("Unsafe")) continue
                found += PairResult(a, b, verdict, cell.note, "TripSit")
            }
        }
    }

    // Wikidata says only that two drugs interact, not how badly. Where that
    // is all a source has, what the two are known to do may say worse.
    if (found.isNotEmpty() && found.all { it.source == "Wikidata" }) {
        val said = found.maxOf { rank(it.verdict) }
        val worse = listOfNotNull(guess(a, b), inferred(a, b)).filter { rank(it.verdict) > said }.maxByOrNull { rank(it.verdict) }
        if (worse != null) return worse
    }

    if (found.isNotEmpty()) {
        val sorted = found.sortedWith(compareByDescending<PairResult> { rank(it.verdict) }.thenBy { if (it.note.isNullOrEmpty()) 1 else 0 })
        val top = sorted[0]
        val note = top.note?.takeIf { it.isNotEmpty() } ?: sorted.firstOrNull { it.verdict == top.verdict && !it.note.isNullOrEmpty() }?.note
        return top.copy(note = note)
    }
    val g = guess(a, b)
    val i = inferred(a, b)
    if (g != null && (i == null || rank(g.verdict) >= rank(i.verdict))) return g
    return i ?: PairResult(a, b, "Unknown")
}

fun worst(results: List<PairResult>): PairResult? = results.maxByOrNull { rank(it.verdict) }

/** Why a pair is dangerous, at length, for a caution or worse (lib/mechanisms.ts): found by what the two do
 *  in the body, whoever gave the verdict. None where no rule fits. */
fun mechanismFor(a: Entry, b: Entry, verdict: String): Mechanism? {
    if (rank(verdict) < rank("Caution")) return null
    val x = traitsOf(a)
    val y = traitsOf(b)
    return CAUSES.firstOrNull { it.applies(x, y) }?.let { MECHANISMS[it.id] }
}

private class Family(val name: String, val category: String, val chemicalClass: String)

private val FAMILIES = mapOf(
    "opioids" to Family(name = "Opioids", category = "Opioid", chemicalClass = ""),
    "benzodiazepines" to Family(name = "Benzodiazepines", category = "Depressant", chemicalClass = "Benzodiazepine"),
    "amphetamines" to Family(name = "Amphetamines", category = "Stimulant", chemicalClass = "Substituted amphetamines"),
    "ssris" to Family(name = "SSRIs", category = "Antidepressant", chemicalClass = "SSRI"),
    "maois" to Family(name = "MAOIs", category = "Antidepressant", chemicalClass = "MAOI"),
    "2c-x" to Family(name = "2C-x", category = "Psychedelic", chemicalClass = "Phenethylamine"),
    "2c-t-x" to Family(name = "2C-T-x", category = "Psychedelic", chemicalClass = "Phenethylamine"),
    "5-meo-xxt" to Family(name = "5-MeO-xxT", category = "Psychedelic", chemicalClass = "Tryptamine"),
    "dox" to Family(name = "DOx", category = "Psychedelic", chemicalClass = "Phenethylamine"),
    "nbomes" to Family(name = "NBOMes", category = "Psychedelic", chemicalClass = "Phenethylamine"),
)
private val CHART_ID = mapOf("ghb/gbl" to "ghb")

private fun family(key: String): Entry? {
    val f = FAMILIES[key] ?: return null
    return Entry(id = key, name = f.name, category = f.category, chemicalClass = f.chemicalClass, form = "pill", groups = listOf(key))
}

/* Things the sources warn about by kind, that have no page of their own: a
   fruit, the pill, a class of medicine. Each is checked as an entry that
   answers to its kind's name, with what the kind is known to do. */
private class KindOf(val name: String, val zh: String, val zhHans: String, val chemicalClass: String = "", val traits: List<String>? = null)

private val KINDS = mapOf(
    "grapefruit" to KindOf("Grapefruit", "葡萄柚", "西柚"),
    "hormonal-birth-control" to KindOf("Hormonal birth control", "荷爾蒙避孕藥", "激素避孕药"),
    "snris" to KindOf("SNRIs", "SNRI 類藥物", "SNRI 类药物", chemicalClass = "SNRIs", traits = listOf("serotonin")),
    "tricyclic-antidepressants" to KindOf("Tricyclic antidepressants", "三環類抗憂鬱藥", "三环类抗抑郁药", chemicalClass = "Tricyclic antidepressants"),
    "antihistamines" to KindOf("Antihistamines", "抗組織胺藥", "抗组胺药"),
)

/** A kind as an entry a pair can be checked with: one of the chart's families, or one of the kinds above. */
fun kindEntry(key: String): Entry? = family(key) ?: KINDS[key]?.let {
    Entry(id = key, name = it.name, zh = it.zh, zhHans = it.zhHans, category = if (it.chemicalClass.isEmpty()) "Other" else "Antidepressant", chemicalClass = it.chemicalClass, form = "pill", groups = listOf(key), traits = it.traits)
}

/** One line of what a substance mixes with: a substance, or a family ("Opioids"). */
data class MixRow(val entry: Entry?, val name: String, val verdict: String, val source: String?)

/** What a substance does with each thing people most often take it with
 *  (every row of TripSit's chart), and with whatever else its own sources name. */
fun mixRows(self: Entry, detail: Detail, matrix: ComboMatrix, byId: Map<String, Entry>, resolve: (String) -> Entry?): List<MixRow> {
    val rows = LinkedHashMap<String, MixRow>()
    val named = HashMap<String, String>()
    fun put(key: String, row: MixRow, names: List<String>) {
        rows[key] = row
        for (n in names) if (n.isNotEmpty()) named[squash(n)] = key
    }
    for (k in matrix.keys) {
        val fam = family(k)
        val real = if (fam != null) null else byId[CHART_ID[k] ?: k]
        val other = fam ?: real ?: continue
        if (other.id == self.id || other.learn == true) continue
        val r = checkPair(self, other, detail, null, matrix)
        put(other.id, MixRow(real, other.name, r.verdict, r.source), listOf(k, other.id, other.name) + aliasList(other.aliases))
    }
    for (c in detail.combinations) {
        val other = resolve(c.substance)
        if (other?.id == self.id) continue
        val source = if (c.ai == true) "AI" else c.from
        val at = named[squash(c.substance)] ?: other?.let { named[squash(it.id)] }
        if (at != null) {
            val prev = rows.getValue(at)
            if (prev.verdict == "Unknown" || rank(c.status) > rank(prev.verdict)) rows[at] = prev.copy(verdict = c.status, source = source)
            continue
        }
        put(other?.id ?: squash(c.substance), MixRow(other, other?.name ?: c.substance, c.status, source), listOf(c.substance, other?.id ?: ""))
    }
    return rows.values.toList()
}
