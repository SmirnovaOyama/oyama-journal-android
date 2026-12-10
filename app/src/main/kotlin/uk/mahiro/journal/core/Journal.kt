package uk.mahiro.journal.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import uk.mahiro.journal.gen.Tok
import java.io.File
import java.util.UUID

/* The journal, as the site's lib/journal.ts keeps it, in the same shape: a
   file exported here opens on the site and the other way round. Ingestions
   are the record; sessions are read from them (doses within twelve hours of
   the one before, unless logged as the start of a new one). It lives in
   the app's own storage and goes nowhere. */

@Serializable
data class Ingestion(
    val id: String,
    val substance: String,
    val name: String = "",
    val route: String = "",
    val dose: Double? = null,
    val unit: String = "",
    val estimate: Boolean = false,
    val time: Double,
    val note: String? = null,
    val fresh: Boolean? = null,
    val at: Double? = null,
    /** When it was finished, for a dose taken over a while: a drink, a joint passed round. */
    val end: Double? = null,
    /** How far off an estimate may be, either way, in `unit`. */
    val sd: Double? = null,
    /** Who took it, when it wasn't the reader. Their doses are kept beside the reader's, never among them. */
    val who: String? = null,
    /** How it was counted, in a unit of the reader's own (core/Person.kt, OwnUnit): so many of `per`.
     *  `dose` and `unit` still say what that comes to, so everything that reads an amount reads this one too. */
    val count: Double? = null,
    val per: String? = null,
    /** How full the stomach was, for a dose swallowed: one of STOMACHS. */
    val stomach: String? = null,
) {
    val t: Long get() = time.toLong()
    /** When the last of it was taken. */
    val last: Long get() = (end ?: time).toLong()
}

/** What's said of a session as a whole. `place` is where it was, in the reader's own words;
 *  `lat` and `lon` only ever come from a file that carried them. */
@Serializable
data class SessionMeta(
    val title: String? = null,
    val note: String? = null,
    val favorite: Boolean? = null,
    val rating: String? = null,
    val at: Double? = null,
    val place: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
)

/** How full a stomach was, emptiest first, and how many minutes longer something swallowed takes to be felt
 *  (PsychonautWiki Journal's figures). */
val STOMACHS = listOf("empty" to 0.0, "quarter" to 45.0, "half" to 90.0, "full" to 180.0, "very full" to 240.0)

fun stomachDelay(i: Ingestion): Double = if (i.route == "Oral") STOMACHS.firstOrNull { it.first == i.stomach }?.second ?: 0.0 else 0.0

/** The reader's own doses: what tolerance, limits, warnings and totals are worked out over. */
fun List<Ingestion>.own(): List<Ingestion> = if (none { it.who != null }) this else filter { it.who == null }

/** One person's doses: the reader's for null, someone else's by name. */
fun List<Ingestion>.takenBy(who: String?): List<Ingestion> = if (who == null) own() else filter { it.who == who }

@Serializable
data class JournalData(
    val v: Int = 1,
    val ingestions: List<Ingestion> = emptyList(),
    val colors: Map<String, String> = emptyMap(),
    val meta: Map<String, SessionMeta> = emptyMap(),
    val gone: Map<String, Double> = emptyMap(),
    val weights: List<WeightEntry> = emptyList(),
    // The HRT tracker's record, kept as it came so an import loses nothing.
    val hrt: JsonElement? = null,
    val feels: List<Feeling> = emptyList(),
)

/** A weighing, kept in kg. */
@Serializable
data class WeightEntry(val id: String, val kg: Double, val time: Double, val note: String? = null, val at: Double? = null)

/** How someone felt at a moment: a rating, a few words, or both. */
@Serializable
data class Feeling(val id: String, val time: Double, val rating: String? = null, val note: String? = null, val at: Double? = null)

class Session(val id: String, val start: Long, var end: Long, val ingestions: MutableList<Ingestion>)

val RATINGS = listOf("-", "±", "+", "++", "+++", "++++")
const val SESSION_GAP = 12 * 3_600_000L

val JournalJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

/** Newest first. */
fun sessionsOf(list: List<Ingestion>): List<Session> {
    val out = ArrayList<Session>()
    for (i in list.sortedBy { it.time }) {
        val cur = out.lastOrNull()
        if (cur != null && i.fresh != true && i.t - cur.end <= SESSION_GAP) {
            cur.ingestions += i
            cur.end = maxOf(cur.end, i.last)
        } else out += Session(i.id, i.t, i.last, mutableListOf(i))
    }
    return out.asReversed()
}

/** The sessions with the reader's own doses in them, each holding only those: what the reader's figures count. A session keeps its id. */
fun ownSessions(list: List<Ingestion>): List<Session> =
    sessionsOf(list).mapNotNull { s -> s.ingestions.filter { it.who == null }.takeIf { it.isNotEmpty() }?.let { Session(s.id, s.start, s.end, it.toMutableList()) } }

fun historyOf(list: List<Ingestion>, substance: String): List<Ingestion> = list.own().filter { it.substance == substance }.sortedByDescending { it.time }

/** The journal without these doses. A session keeps its name and notes while any dose of it is left. */
fun withoutDoses(d: JournalData, ids: Collection<String>, now: Long = System.currentTimeMillis()): JournalData {
    val drop = ids.toSet()
    val gone = d.gone + drop.associateWith { now.toDouble() }
    val meta = d.meta.toMutableMap()
    val fresh = HashSet<String>()
    for (s in sessionsOf(d.ingestions)) {
        val left = s.ingestions.filter { it.id !in drop }
        if (left.size == s.ingestions.size) continue
        val said = meta[s.id]
        if (left.isEmpty()) {
            if (said != null) meta[s.id] = SessionMeta(at = now.toDouble())
            continue
        }
        val head = left.first()
        if (head.id != s.id) {
            // Its first dose went: what was said of the session moves to the next, which still begins it.
            if (said != null) {
                meta[head.id] = said.copy(at = now.toDouble())
                meta[s.id] = SessionMeta(at = now.toDouble())
            }
            if (s.ingestions.first().fresh == true) fresh += head.id
        }
    }
    return d.copy(
        ingestions = d.ingestions.filter { it.id !in drop }.map { if (it.id in fresh) it.copy(fresh = true, at = now.toDouble()) else it },
        meta = meta,
        gone = gone,
    )
}

private fun withColor(d: JournalData, substance: String): Map<String, String> {
    if (d.colors.containsKey(substance)) return d.colors
    val used = d.colors.values.toSet()
    val color = Tok.curveNames.firstOrNull { it !in used } ?: Tok.curveNames[d.colors.size % Tok.curveNames.size]
    return d.colors + (substance to color)
}

fun newId(): String = UUID.randomUUID().toString()

object Journal {
    var data by mutableStateOf(JournalData())
        private set
    private var file: File? = null

    fun open(dir: File) {
        file = File(dir, "journal.json")
        val text = runCatching { file!!.readText() }.getOrNull()
        val opened = Vault.unseal(text)
        // A sealed journal that won't open is never written over: it's left alone, closed.
        if (text != null && opened == null) {
            file = null
            data = JournalData()
            return
        }
        data = runCatching { JournalJson.decodeFromString<JournalData>(opened!!) }.getOrDefault(JournalData())
    }

    /** Lets go of what was read, when the lock closes. */
    fun close() {
        file = null
        data = JournalData()
    }

    /** Writes it again, sealed or not as the lock now says. */
    fun resave() {
        if (file != null) commit(data)
    }

    private fun commit(next: JournalData) {
        data = next
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(Vault.seal(JournalJson.encodeToString(JournalData.serializer(), next)))
            tmp.renameTo(f)
        }
    }

    fun add(i: Ingestion): Ingestion {
        val entry = i.copy(at = System.currentTimeMillis().toDouble())
        commit(data.copy(ingestions = data.ingestions + entry, colors = withColor(data, entry.substance)))
        return entry
    }

    fun update(i: Ingestion) {
        val next = i.copy(at = System.currentTimeMillis().toDouble())
        commit(data.copy(ingestions = data.ingestions.map { if (it.id == i.id) next else it }, colors = withColor(data, i.substance)))
    }

    fun remove(ids: Collection<String>) = commit(withoutDoses(data, ids))

    /** The journal as syncing merged it. */
    fun applyMerged(next: JournalData) = commit(next)

    private fun stamp() = System.currentTimeMillis().toDouble()

    fun addWeight(kg: Double, time: Long, note: String?) =
        commit(data.copy(weights = (data.weights + WeightEntry(newId(), kg, time.toDouble(), note, stamp())).sortedBy { it.time }))

    fun updateWeight(w: WeightEntry) = commit(data.copy(weights = data.weights.map { if (it.id == w.id) w.copy(at = stamp()) else it }.sortedBy { it.time }))

    fun removeWeight(id: String) = commit(data.copy(weights = data.weights.filter { it.id != id }, gone = data.gone + (id to stamp())))

    fun saveFeeling(f: Feeling) {
        val next = f.copy(at = stamp())
        val list = if (data.feels.any { it.id == f.id }) data.feels.map { if (it.id == f.id) next else it } else data.feels + next
        commit(data.copy(feels = list.sortedBy { it.time }))
    }

    /** The HRT record, as core/Hrt.kt writes it; with `gone`, an id deleted from it. */
    fun setHrt(hrt: JsonElement, gone: String? = null) =
        commit(data.copy(hrt = hrt, gone = if (gone != null) data.gone + (gone to stamp()) else data.gone))

    fun removeFeeling(id: String) = commit(data.copy(feels = data.feels.filter { it.id != id }, gone = data.gone + (id to stamp())))

    fun setMeta(session: String, change: (SessionMeta) -> SessionMeta) {
        val next = change(data.meta[session] ?: SessionMeta()).copy(at = System.currentTimeMillis().toDouble())
        commit(data.copy(meta = data.meta + (session to next)))
    }

    fun clear() {
        val t = System.currentTimeMillis().toDouble()
        commit(
            data.copy(
                ingestions = emptyList(),
                gone = data.gone + data.ingestions.associate { it.id to t },
                meta = data.meta.mapValues { SessionMeta(at = t) },
            ),
        )
    }

    /** Everyone else a dose has been logged for, the latest first. */
    val people: List<String> get() = data.ingestions.filter { it.who != null }.sortedByDescending { it.time }.map { it.who!! }.distinct()

    /** A curve's colour, chosen by hand: one of the site's ten. */
    fun setColor(substance: String, name: String) {
        if (name in Tok.curveNames && data.colors[substance] != name) commit(data.copy(colors = data.colors + (substance to name)))
    }

    /** The colour of a substance's curve: one of the site's ten, handed out in order. */
    fun colorIndex(substance: String): Int = Tok.curveNames.indexOf(data.colors[substance]).coerceAtLeast(0)
    fun color(substance: String): Color = Tok.curves[colorIndex(substance)]

    /** The file the site writes: `{ app, exported, …the journal }`. */
    fun exportText(): String {
        val body = JournalJson.encodeToJsonElement(data).jsonObject
        val out = LinkedHashMap<String, JsonElement>()
        out["app"] = JsonPrimitive("journal.mahiro.uk")
        out["exported"] = JsonPrimitive(java.time.Instant.now().toString())
        out.putAll(body)
        // The medicines, limits and products, beside it, as the site writes them.
        out["person"] = JournalJson.encodeToJsonElement(PersonData.serializer(), Person.data)
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), JsonObject(out))
    }

    /** Adds a file's doses to the journal: one exported from here or the site, or from
     *  PsychonautWiki Journal. Returns how many were new, or null if the file is neither. */
    fun import(text: String, resolve: (String) -> Pair<String, String>? = { null }): Int? {
        val ours = runCatching { JournalJson.decodeFromString<JournalData>(text) }.getOrNull()?.takeIf { text.contains("\"ingestions\"") && !text.contains("\"experiences\"") }
        val theirs = if (ours == null) parsePsychonautWiki(text, resolve) ?: return null else null
        val incoming = ours ?: theirs!!.journal
        // What the file says of the person: the medicines, limits and products beside our own, or the units and substances its reader made.
        if (ours != null) runCatching {
            JournalJson.parseToJsonElement(text).jsonObject["person"]?.let { Person.import(JournalJson.decodeFromJsonElement(PersonData.serializer(), it)) }
        }
        if (theirs != null && (theirs.person.units.isNotEmpty() || theirs.person.substances.isNotEmpty())) Person.import(theirs.person)
        val have = data.ingestions.associateBy { it.id }
        // A dose already here (same substance, same minute, same amount) isn't added twice.
        fun same(i: Ingestion) = "${i.substance}|${Math.round(i.time / 60000)}|${i.dose}|${i.who ?: ""}"
        val known = data.ingestions.map(::same).toMutableSet()
        val fresh = incoming.ingestions.filter { it.id !in have && it.id !in data.gone && known.add(same(it)) }
        // Weighings: one at the same minute and weight is the same one.
        fun key(w: WeightEntry) = "${Math.round(w.time / 60000)}|${Math.round(w.kg * 100)}"
        val seen = data.weights.map(::key).toSet()
        val ids = data.weights.map { it.id }.toSet()
        val weights = incoming.weights.filter { it.id !in ids && it.id !in data.gone && key(it) !in seen }
        val feelIds = data.feels.map { it.id }.toSet()
        fun feel(f: Feeling) = "${Math.round(f.time / 60000)}|${f.rating ?: ""}|${f.note ?: ""}"
        val felt = data.feels.map(::feel).toMutableSet()
        val feels = incoming.feels.filter { it.id !in feelIds && it.id !in data.gone && felt.add(feel(it)) }
        if (fresh.isEmpty() && weights.isEmpty() && feels.isEmpty()) return 0
        var next = data.copy(
            ingestions = data.ingestions + fresh,
            meta = incoming.meta + data.meta,
            weights = (data.weights + weights).sortedBy { it.time },
            feels = (data.feels + feels).sortedBy { it.time },
            hrt = data.hrt ?: incoming.hrt,
        )
        for (i in fresh) {
            val theirs = incoming.colors[i.substance]
            next = next.copy(colors = if (theirs != null && !next.colors.containsKey(i.substance) && theirs in Tok.curveNames) next.colors + (i.substance to theirs) else withColor(next, i.substance))
        }
        commit(next)
        return fresh.size + weights.size
    }
}

/* ── what else is remembered (lib/store.ts) ───────────────────────────── */

@Serializable
data class SavedMark(val on: Boolean = true, val at: Double = 0.0)

object Store {
    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true }

    var onboarded by mutableStateOf(false)
        private set
    /** "system", "light" or "dark". */
    var theme by mutableStateOf("system")
        private set
    var saved by mutableStateOf<Map<String, SavedMark>>(emptyMap())
        private set
    var recent by mutableStateOf<List<String>>(emptyList())
        private set
    var weightKg by mutableStateOf<Double?>(null)
        private set
    /** "kg" or "lb". */
    var weightUnit by mutableStateOf("kg")
        private set
    var langTag: String? = null
        private set
    /** How a session's doses are timed: "clock", "ago", "start" (since the first) or "apart" (since the one before). */
    var timeShow by mutableStateOf("clock")
        private set
    /** When the weight or its unit was last set, for syncing. */
    private var weightAt = 0.0

    fun open(context: Context) {
        prefs = context.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        onboarded = prefs.getBoolean("onboarded", false)
        theme = prefs.getString("theme", "system") ?: "system"
        timeShow = prefs.getString("timeShow", "clock") ?: "clock"
        langTag = prefs.getString("lang", null)
        // Kept exactly, as text; before that as a float, read as its shortest decimal (61.2, not 61.200000762…).
        weightKg = prefs.getString("weightKgExact", null)?.toDoubleOrNull() ?: prefs.getFloat("weightKg", 0f).takeIf { it > 0 }?.toString()?.toDouble()
        weightUnit = prefs.getString("weightUnit", "kg") ?: "kg"
        weightAt = prefs.getLong("weightAt", 0L).toDouble()
    }

    private fun stampWeight() {
        weightAt = System.currentTimeMillis().toDouble()
        prefs.edit().putLong("weightAt", weightAt.toLong()).apply()
    }

    /** The saved list and what was looked at lately: sealed with the lock, so read once it's open. */
    private var sealedOpen = false

    fun openSealed() {
        val s = Vault.unseal(prefs.getString("saved", "{}"))
        val r = Vault.unseal(prefs.getString("recent", "[]"))
        if (s == null || r == null) return
        saved = runCatching { json.decodeFromString<Map<String, SavedMark>>(s) }.getOrDefault(emptyMap())
        recent = runCatching { json.decodeFromString(ListSerializer(String.serializer()), r) }.getOrDefault(emptyList())
        sealedOpen = true
    }

    fun closeSealed() {
        sealedOpen = false
        saved = emptyMap()
        recent = emptyList()
    }

    fun resaveSealed() {
        if (!sealedOpen) return
        writeSaved()
        writeRecent()
    }

    private fun writeSaved() {
        if (sealedOpen) prefs.edit().putString("saved", Vault.seal(json.encodeToString(saved))).apply()
    }

    private fun writeRecent() {
        if (sealedOpen) prefs.edit().putString("recent", Vault.seal(json.encodeToString(ListSerializer(String.serializer()), recent))).apply()
    }

    fun markOnboarded(v: Boolean) {
        onboarded = v
        prefs.edit().putBoolean("onboarded", v).apply()
    }

    fun chooseTheme(v: String) {
        theme = v
        prefs.edit().putString("theme", v).apply()
    }

    fun chooseTimeShow(v: String) {
        timeShow = v
        prefs.edit().putString("timeShow", v).apply()
    }

    fun chooseLang(tag: String) {
        langTag = tag
        prefs.edit().putString("lang", tag).apply()
    }

    fun chooseWeightUnit(u: String) {
        weightUnit = u
        prefs.edit().putString("weightUnit", u).apply()
        stampWeight()
    }

    fun chooseWeight(kg: Double?) {
        weightKg = kg?.takeIf { it in 20.0..400.0 }
        prefs.edit().putFloat("weightKg", (weightKg ?: 0.0).toFloat()).putString("weightKgExact", weightKg?.toString()).apply()
        stampWeight()
    }

    fun isSaved(id: String) = saved[id]?.on == true
    val savedIds: List<String> get() = saved.filter { it.value.on }.entries.sortedByDescending { it.value.at }.map { it.key }

    fun toggleSaved(id: String) {
        saved = saved + (id to SavedMark(on = !isSaved(id), at = System.currentTimeMillis().toDouble()))
        writeSaved()
    }

    fun clearSaved() {
        saved = emptyMap()
        writeSaved()
    }

    fun looked(id: String) {
        recent = (listOf(id) + recent.filter { it != id }).take(8)
        writeRecent()
    }

    fun clearRecent() {
        recent = emptyList()
        writeRecent()
    }
}

private val PW_ROUTES = mapOf(
    "ORAL" to "Oral", "SUBLINGUAL" to "Sublingual", "BUCCAL" to "Buccal", "INSUFFLATED" to "Insufflated", "RECTAL" to "Rectal",
    "TRANSDERMAL" to "Transdermal", "SUBCUTANEOUS" to "Subcutaneous", "INTRAMUSCULAR" to "Intramuscular", "INTRAVENOUS" to "Intravenous",
    "SMOKED" to "Smoked", "INHALED" to "Inhaled",
)
private val SHULGIN = mapOf("MINUS" to "-", "PLUS_MINUS" to "±", "PLUS" to "+", "TWO_PLUS" to "++", "THREE_PLUS" to "+++", "FOUR_PLUS" to "++++")

private val PW_STOMACHS = mapOf("EMPTY" to "empty", "QUARTERFULL" to "quarter", "HALFFULL" to "half", "FULL" to "full", "VERYFULL" to "very full")

/** PsychonautWiki Journal's colours, each as the nearest of the site's ten curves. */
private val PW_COLOURS: Map<String, Int> = listOf(
    0 to "CORAL RUST ORANGE_RED AUBURN SADDLE_BROWN BROWN",
    1 to "BLUE DODGER_BLUE ROYAL_BLUE",
    2 to "GREEN FOREST_GREEN SEA_GREEN JUNGLE_GREEN MINT",
    3 to "YELLOW DARK_GOLD GOLD KHAKI",
    4 to "PINK MAGENTA DARK_MAGENTA FUCHSIA DEEP_PINK GRAYISH_MAGENTA HOT_PINK JAZZBERRY_JAM BYZANTIUM",
    5 to "TEAL CYAN LIGHT_SEA_GREEN DARK_TURQUOISE",
    6 to "RED FIRE_ENGINE_RED TOMATO CINNABAR MAROON",
    7 to "OLIVE OLIVE_DRAB DARK_OLIVE_GREEN MOSS_GREEN LIME LIME_GREEN",
    8 to "INDIGO DEEP_LAVENDER BLUE_VIOLET DARK_VIOLET PURPLE HELIOTROPE",
    9 to "ORANGE DARK_ORANGE BRONZE",
).flatMap { (k, names) -> names.split(' ').map { it to k } }.toMap()

private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }
private fun JsonElement?.yes(): Boolean = (this as? JsonPrimitive)?.content == "true"
private fun JsonElement?.objects(): List<JsonObject> = (this as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
private fun JsonElement?.moment(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (!p.isString) return p.content.toDoubleOrNull()
    return runCatching { java.time.Instant.parse(p.content).toEpochMilli().toDouble() }.getOrNull()
}

/** What a file from elsewhere comes to: the journal, and what it says of the person beside it. */
class Imported(val journal: JournalData, val person: PersonData = PersonData())

/* A file from PsychonautWiki Journal: experiences, each with its ingestions,
   ratings and timed notes; beside them the units and substances its reader
   made, and the colours they chose. Nothing it carries is left behind.

   Each dose is matched to the catalogue by name. A rating or note given at a
   time is a feeling at that time. An experience is a session: its first dose
   opens one of its own, however soon after the last, and carries its title,
   words, overall rating, heart and place.

   A dose counted in a unit of the reader's own (2 capsules of 40 mg) keeps
   its count and its unit, and says what that comes to. A dose logged for
   someone else stays theirs. A dose taken over a while keeps when it ended. */
fun parsePsychonautWiki(text: String, resolve: (String) -> Pair<String, String>?): Imported? {
    val root = runCatching { JournalJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
    val experiences = (root["experiences"] as? kotlinx.serialization.json.JsonArray) ?: return null
    val stamp = System.currentTimeMillis().toDouble()
    /** What a name is logged under here, and shown as. */
    fun known(named: String): Pair<String, String> = resolve(named) ?: (named to named)

    // The units of their own, by the number the file knows them by.
    val units = HashMap<Long, OwnUnit>()
    for (u in root["customUnits"].objects()) {
        val n = u["id"].number()?.toLong() ?: continue
        val named = u["substanceName"].str().trim()
        if (named.isEmpty()) continue
        val (id, name) = known(named)
        val word = u["unit"].str().trim().ifEmpty { "pill" }
        val each = u["dose"].number()?.takeIf { it > 0 }
        units[n] = OwnUnit(
            // The same unit read from the same file twice is one unit.
            id = "pw:" + listOf(n.toString(), id, u["name"].str().trim(), word).joinToString("|"),
            substance = id,
            name = name,
            label = u["name"].str().trim(),
            unit = word,
            plural = u["unitPlural"].str().trim().ifEmpty { null },
            route = PW_ROUTES[u["administrationRoute"].str().uppercase()] ?: "Oral",
            each = each,
            of = u["originalUnit"].str().trim().ifEmpty { "mg" },
            estimate = u["isEstimate"].yes() && each != null,
            sd = u["estimatedDoseStandardDeviation"].number()?.takeIf { it > 0 && each != null },
            note = u["note"].str().trim(),
            archived = u["isArchived"].yes(),
            at = stamp,
        )
    }
    val described = root["customSubstances"].objects().mapNotNull { o ->
        val name = o["name"].str().trim().ifEmpty { return@mapNotNull null }
        name.lowercase() to OwnSubstance(name = name, unit = o["units"].str().trim().ifEmpty { "mg" }, says = o["description"].str().trim(), at = stamp)
    }.toMap()
    val colors = HashMap<String, String>()
    for (c in root["substanceCompanions"].objects()) {
        val named = c["substanceName"].str().trim()
        val k = PW_COLOURS[c["color"].str().uppercase()] ?: continue
        if (named.isNotEmpty()) colors[known(named).first] = Tok.curveNames[k]
    }

    val ingestions = mutableListOf<Ingestion>()
    val meta = mutableMapOf<String, SessionMeta>()
    val feels = mutableListOf<Feeling>()
    for (e in experiences.mapNotNull { it as? JsonObject }) {
        val title = e["title"].str().trim()
        val words = e["text"].str().trim()
        val ratings = e["ratings"].objects()
        // Its overall rating is the session's; without one, the last given along the way is.
        val overall = ratings.firstOrNull { it["time"].moment() == null } ?: ratings.lastOrNull()
        val rating = overall?.let { SHULGIN[it["option"].str()] }
        for (x in ratings) {
            val time = x["time"].moment() ?: continue
            val mark = SHULGIN[x["option"].str()] ?: continue
            feels += Feeling(newId(), time, rating = mark)
        }
        for (x in e["timedNotes"].objects()) {
            val time = x["time"].moment() ?: continue
            val note = x["note"].str().trim().ifEmpty { null } ?: continue
            feels += Feeling(newId(), time, note = note)
        }
        val taken = mutableListOf<Ingestion>()
        for (x in e["ingestions"].objects()) {
            val named = x["substanceName"].str().trim()
            val time = x["time"].moment()
            if (named.isEmpty() || time == null) continue
            val (id, name) = known(named)
            val written = x["dose"].number()
            val own = x["customUnitId"].number()?.let { units[it.toLong()] }
            val spread = x["estimatedDoseStandardDeviation"].number()?.takeIf { it > 0 }
            // Counted in a unit of their own, what's written is how many: the amount is that many of what one holds.
            val dose = if (own == null) written else if (written != null && own.each != null) written * own.each else null
            taken += Ingestion(
                id = newId(),
                substance = id,
                name = name,
                route = PW_ROUTES[x["administrationRoute"].str().uppercase()] ?: "Oral",
                dose = dose,
                unit = own?.of ?: x["units"].str().ifEmpty { "mg" },
                estimate = x["isDoseAnEstimate"].yes() || (own?.estimate == true && dose != null),
                time = time,
                note = x["notes"].str().trim().ifEmpty { null },
                end = x["endTime"].moment()?.takeIf { it > time },
                sd = if (dose == null) null else if (own == null) spread else (own.sd?.let { it * written!! } ?: spread?.let { it * own.each!! }),
                who = x["consumerName"].str().trim().ifEmpty { null },
                count = written.takeIf { own != null },
                per = own?.id,
                stomach = PW_STOMACHS[x["stomachFullness"].str().uppercase()],
            )
        }
        // The experience is a session of its own: its first dose opens one, whoever took it.
        val first = taken.minByOrNull { it.time }
        if (first != null) {
            val at = taken.indexOf(first)
            taken[at] = first.copy(fresh = true)
            val place = e["location"] as? JsonObject
            val where = place?.get("name").str().trim().ifEmpty { null }
            val favorite = e["isFavorite"].yes()
            if (title.isNotEmpty() || words.isNotEmpty() || rating != null || favorite || where != null) meta[first.id] = SessionMeta(
                title = title.ifEmpty { null },
                note = words.ifEmpty { null },
                favorite = true.takeIf { favorite },
                rating = rating,
                place = where,
                lat = place?.get("latitude").number().takeIf { where != null },
                lon = place?.get("longitude").number().takeIf { where != null },
            )
        }
        ingestions += taken
    }
    // Only the units a dose was counted in, or that are still in use, and only what was described.
    val used = ingestions.mapNotNull { it.per }.toSet()
    return Imported(
        JournalData(ingestions = ingestions, colors = colors, meta = meta, feels = feels.sortedBy { it.time }),
        PersonData(units = units.values.filter { it.id in used || !it.archived }.associateBy { it.id }, substances = described),
    )
}
