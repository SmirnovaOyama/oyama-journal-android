package uk.mahiro.journal.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/* What the journal knows of the person besides their doses, as the site's
   lib/person.ts keeps it and in its shape: the medicines taken every day,
   the limits set while sober, and products of several ingredients read off
   the box. Each entry carries when it last changed; one taken away stays as
   a mark that it was, so two copies merge to the later of the two. */

@Serializable
data class Medicine(val on: Boolean = false, val at: Double = 0.0, val name: String = "")

@Serializable
data class Limit(val max: Double? = null, val unit: String? = null, val gap: Int? = null, val at: Double = 0.0)

@Serializable
data class ProductPart(val substance: String, val name: String, val amount: Double, val unit: String)

@Serializable
data class Product(
    val id: String,
    val name: String,
    /** What one of it is: tablet, capsule, mL, sachet. */
    val per: String = "tablet",
    val parts: List<ProductPart> = emptyList(),
    val route: String? = null,
    val at: Double = 0.0,
    val gone: Boolean? = null,
)

/** A unit of the reader's own: a capsule they filled, a pill with a name, a line, a spray.
 *  `each` is how much of the substance one holds, in `of`; null where that isn't known. */
@Serializable
data class OwnUnit(
    val id: String,
    val substance: String,
    /** The substance's name, as it was when the unit was made. */
    val name: String = "",
    /** What this one is called: "Blue", "From March". */
    val label: String = "",
    /** The word it's counted in: capsule, pill, line. */
    val unit: String = "pill",
    val plural: String? = null,
    val route: String = "Oral",
    val each: Double? = null,
    val of: String = "mg",
    val estimate: Boolean = false,
    val sd: Double? = null,
    val note: String = "",
    /** Used up: kept for the doses counted in it, no longer offered. */
    val archived: Boolean = false,
    val at: Double = 0.0,
    val gone: Boolean? = null,
) {
    /** "capsule" for one, "capsules" for more. */
    fun word(n: Double): String = if (n == 1.0) unit else plural?.takeIf { it.isNotBlank() } ?: pluralOf(unit)
}

private val NO_PLURAL = setOf("mg", "g", "ml")
private val ENGLISH_WORD = Regex("^[A-Za-z]+$")

/** More than one of a unit, where its word is an English one that takes an s: a word in another script is left as it is. */
fun pluralOf(unit: String): String = if (!ENGLISH_WORD.matches(unit) || unit.lowercase() in NO_PLURAL || unit.endsWith("s")) unit else unit + "s"

/** Something the catalogue doesn't have, described once by the reader: what it's measured in, and what it is. */
@Serializable
data class OwnSubstance(val name: String, val unit: String = "mg", val says: String = "", val at: Double = 0.0, val gone: Boolean? = null)

@Serializable
data class PersonData(
    val v: Int = 1,
    val medicines: Map<String, Medicine> = emptyMap(),
    val limits: Map<String, Limit> = emptyMap(),
    val products: Map<String, Product> = emptyMap(),
    val units: Map<String, OwnUnit> = emptyMap(),
    val substances: Map<String, OwnSubstance> = emptyMap(),
    /** What's taken without being logged, and warned about all the same: by HABITS' ids. */
    val habits: Map<String, Medicine> = emptyMap(),
)

/* What can be taken without being logged: the everyday things, and the kinds
   of medicine the sources warn about. Turned on, each is checked against
   every dose as if it had been logged. A named medicine belongs under the
   daily medicines, where it is checked as itself; these are for the rest:
   the drink, the coffee, the pill whose name isn't in the catalogue. */
class Habit(val id: String, val group: String)

val HABITS = listOf(
    Habit("alcohol", "Everyday"), Habit("caffeine", "Everyday"), Habit("cannabis", "Everyday"), Habit("nicotine", "Everyday"), Habit("grapefruit", "Everyday"),
    Habit("hormonal-birth-control", "Medicines"), Habit("lithium", "Medicines"), Habit("maois", "Medicines"), Habit("ssris", "Medicines"), Habit("snris", "Medicines"),
    Habit("tricyclic-antidepressants", "Medicines"), Habit("antihistamines", "Medicines"), Habit("5-htp", "Medicines"),
)

/** What a habit is checked as: its kind, or the catalogue's own entry. */
fun habitEntry(id: String): Entry? = kindEntry(id) ?: Catalogue.byId[id]

/** The habits turned on, as entries to check a dose with: without what a daily medicine already stands for. */
fun habitEntries(): List<Entry> {
    val meds = Person.medicines.mapNotNull { Catalogue.byId[it.first] }
    val covered = meds.flatMap { namesFor(it) }.toSet()
    return Person.habits.mapNotNull { habitEntry(it) }.filter { squash(it.id) !in covered }
}

private fun <T> later(local: Map<String, T>, remote: Map<String, T>, at: (T) -> Double): Map<String, T> {
    val out = remote.toMutableMap()
    for ((id, e) in local) if (out[id] == null || at(e) > at(out[id]!!)) out[id] = e
    return out
}

fun mergePerson(local: PersonData, remote: PersonData) = PersonData(
    medicines = later(local.medicines, remote.medicines) { it.at },
    limits = later(local.limits, remote.limits) { it.at },
    products = later(local.products, remote.products) { it.at },
    units = later(local.units, remote.units) { it.at },
    substances = later(local.substances, remote.substances) { it.at },
    habits = later(local.habits, remote.habits) { it.at },
)

object Person {
    var data by mutableStateOf(PersonData())
        private set
    private var prefs: SharedPreferences? = null

    fun open(context: Context) {
        prefs = context.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        val opened = Vault.unseal(prefs!!.getString("person", "{}"))
        // Sealed and not opened: nothing is read, and nothing will be written over it.
        if (opened == null) {
            prefs = null
            return
        }
        data = runCatching { JournalJson.decodeFromString<PersonData>(opened) }.getOrDefault(PersonData())
    }

    /** Lets go of what was read, when the lock closes. */
    fun close() {
        prefs = null
        data = PersonData()
    }

    /** Writes it again, sealed or not as the lock now says. */
    fun resave() {
        if (prefs != null) commit(data)
    }

    private fun commit(next: PersonData) {
        data = next
        prefs?.edit()?.putString("person", Vault.seal(JournalJson.encodeToString(PersonData.serializer(), next)))?.apply()
    }

    private fun now() = System.currentTimeMillis().toDouble()

    /** Two devices' copies as one, from syncing. */
    fun applyMerged(p: PersonData) = commit(p)

    /** The medicines taken every day, newest first. */
    val medicines: List<Pair<String, String>>
        get() = if (!Features.on("medicines")) emptyList() else data.medicines.filter { it.value.on }.entries.sortedByDescending { it.value.at }.map { it.key to it.value.name }

    fun isMedicine(id: String) = data.medicines[id]?.on == true

    /** What's taken without being logged, in the order it's listed. */
    val habits: List<String>
        get() = if (!Features.on("habits")) emptyList() else HABITS.map { it.id }.filter { data.habits[it]?.on == true }

    fun isHabit(id: String) = data.habits[id]?.on == true

    fun setHabit(id: String, on: Boolean) = commit(data.copy(habits = data.habits + (id to Medicine(on, now(), id))))

    fun setMedicine(id: String, name: String, on: Boolean) = commit(data.copy(medicines = data.medicines + (id to Medicine(on, now(), name))))

    fun limit(id: String): Limit? = if (Features.on("limits")) data.limits[id]?.takeIf { it.max != null || it.gap != null } else null

    fun setLimit(id: String, max: Double?, unit: String?, gap: Int?) {
        val l = Limit(max = max?.takeIf { it > 0 && unit != null }, unit = unit.takeIf { max != null && max > 0 }, gap = gap?.takeIf { it > 0 }, at = now())
        val old = data.limits[id]
        if (old != null && old.max == l.max && old.gap == l.gap && (l.max == null || old.unit == l.unit)) return
        commit(data.copy(limits = data.limits + (id to l)))
    }

    /** The products kept, by name. */
    val products: List<Product> get() = data.products.values.filter { it.gone != true }.sortedBy { it.name.lowercase() }

    fun saveProduct(p: Product) = commit(data.copy(products = data.products + (p.id to p.copy(at = now()))))

    fun removeProduct(id: String) {
        val p = data.products[id] ?: return
        commit(data.copy(products = data.products + (id to p.copy(parts = emptyList(), gone = true, at = now()))))
    }

    fun import(from: PersonData) = commit(mergePerson(from, data))

    /** Every unit kept, the ones in use first, each kind by name. */
    val units: List<OwnUnit> get() = data.units.values.filter { it.gone != true }.sortedWith(compareBy<OwnUnit> { it.archived }.thenBy { it.name.lowercase() }.thenBy { it.label.lowercase() })

    fun unit(id: String?): OwnUnit? = id?.let { data.units[it] }?.takeIf { it.gone != true }

    /** The units a dose of this, by this route, can be counted in. */
    fun unitsFor(substance: String, route: String): List<OwnUnit> = units.filter { !it.archived && it.substance == substance && (route.isEmpty() || it.route == route) }

    fun saveUnit(u: OwnUnit) = commit(data.copy(units = data.units + (u.id to u.copy(at = now()))))

    fun removeUnit(id: String) {
        val u = data.units[id] ?: return
        commit(data.copy(units = data.units + (id to u.copy(gone = true, at = now()))))
    }

    /** What the reader has described themself, by name. */
    val substances: List<OwnSubstance> get() = data.substances.values.filter { it.gone != true }.sortedBy { it.name.lowercase() }

    fun substance(name: String): OwnSubstance? = data.substances[name.trim().lowercase()]?.takeIf { it.gone != true }

    fun saveSubstance(s: OwnSubstance) = commit(data.copy(substances = data.substances + (s.name.trim().lowercase() to s.copy(name = s.name.trim(), at = now()))))

    fun removeSubstance(name: String) {
        val k = name.trim().lowercase()
        val s = data.substances[k] ?: return
        commit(data.copy(substances = data.substances + (k to s.copy(gone = true, at = now()))))
    }
}

/** A dose as it was counted: "2 capsules (Blue)". Null when it was weighed and not counted. */
fun countedText(i: Ingestion): String? {
    val n = i.count ?: return null
    val u = Person.data.units[i.per] ?: return null
    // One of the words offered when the unit was made is said in the reader's language; their own word, as they wrote it.
    val counted = "${fmtDose(n)} ${tr(u.unit).takeIf { it != u.unit } ?: u.word(n)}"
    return if (u.label.isBlank() || u.label.equals(u.unit, ignoreCase = true)) counted else "$counted (${u.label})"
}

/* ── what can be turned off (lib/features.ts) ─────────────────────────── */

data class FeatureItem(val id: String, val label: String, val says: String)
data class FeatureGroup(val group: String, val items: List<FeatureItem>)

/** Each thing the journal does beyond keeping doses, as Settings lists them, with what its switch says. */
val FEATURES: List<FeatureGroup> = listOf(
    FeatureGroup(
        group = "Dose form",
        items = listOf(
            FeatureItem(id = "lastTime", label = "Notes from last time", says = "Before you log a substance again, your notes from the last time are shown."),
            FeatureItem(id = "limits", label = "Limits", says = "A maximum per session and a minimum gap between sessions, set for each substance. The dose form warns you when a dose would go over."),
            FeatureItem(id = "medicines", label = "Daily medicines", says = "They’re treated as already taken in the mix checker, on substance pages and in the dose form."),
            FeatureItem(id = "habits", label = "Combination alerts", says = "What you take without logging it, such as a drink, coffee or a kind of medicine, is checked against every dose all the same."),
            FeatureItem(id = "lingering", label = "Drugs still active", says = "A dose from a few days ago is still checked against new doses while it’s in your body."),
            FeatureItem(id = "products", label = "Products with several ingredients", says = "A product’s ingredients are entered once from the box. After that, logging how many you took counts each ingredient."),
            FeatureItem(id = "paracetamol", label = "Paracetamol’s total", says = "Paracetamol is added up over 24 hours, with a warning past 4 g."),
        ),
    ),
    FeatureGroup(
        group = "Journal",
        items = listOf(
            FeatureItem(id = "patterns", label = "Days in a row", says = "Drugs that shouldn’t be stopped suddenly get a note after seven days in a row."),
            FeatureItem(id = "liveUpdate", label = "Session in a notification", says = "While a session is going on, a notification shows where each substance is and counts down to when it ends, with a way to log a dose and what to do in an emergency. On Android 16 it stays at the top of the status bar. With the lock on, it doesn’t say what was taken."),
            FeatureItem(id = "levels", label = "Drug levels", says = "A tab in the journal for blood levels of psychiatric medicines measured by a laboratory, such as lithium, valproic acid or clozapine. Each result is shown against the therapeutic reference range of the AGNP consensus guidelines."),
        ),
    ),
    FeatureGroup(
        group = "Emergency page",
        items = listOf(
            FeatureItem(id = "crewCard", label = "Doses taken", says = "Shows paramedics your doses from the last 24 hours, your daily medicines and your body weight."),
            FeatureItem(id = "emergencyTools", label = "The beat, reading aloud and position", says = "A beat for chest compressions, steps read aloud, and your location."),
        ),
    ),
    FeatureGroup(
        group = "Substance page",
        items = listOf(
            FeatureItem(id = "volumetric", label = "Volumetric dosing", says = "When a dose is too small to weigh, the substance page works out the liquid’s strength and how much liquid each dose is."),
        ),
    ),
    FeatureGroup(
        group = "Images",
        items = listOf(
            FeatureItem(id = "picture", label = "Save as image", says = "Save a session from your journal as an image in one tap, as a timeline or a clock. It’s made on your device and isn’t uploaded."),
        ),
    ),
)

object Features {
    /** Off until turned on. */
    private val DEFAULT_OFF = setOf("together", "levels", "liveUpdate")
    /** What was chosen: true turned off, false turned on (for one off by default). */
    var off by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    private var prefs: SharedPreferences? = null
    private val ser = MapSerializer(String.serializer(), Boolean.serializer())

    fun open(context: Context) {
        prefs = context.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        off = runCatching { JournalJson.decodeFromString(ser, prefs!!.getString("features", "{}")!!) }.getOrDefault(emptyMap())
    }

    fun on(f: String) = !(off[f] ?: (f in DEFAULT_OFF))

    fun set(f: String, on: Boolean) {
        val next = off.toMutableMap()
        if (on == (f !in DEFAULT_OFF)) next.remove(f) else next[f] = !on
        off = next
        prefs?.edit()?.putString("features", JournalJson.encodeToString(ser, next))?.apply()
    }
}
