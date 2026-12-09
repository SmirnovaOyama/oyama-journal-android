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
) {
    val t: Long get() = time.toLong()
}

@Serializable
data class SessionMeta(val title: String? = null, val note: String? = null, val favorite: Boolean? = null, val rating: String? = null, val at: Double? = null)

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
            cur.end = i.t
        } else out += Session(i.id, i.t, i.t, mutableListOf(i))
    }
    return out.asReversed()
}

fun historyOf(list: List<Ingestion>, substance: String): List<Ingestion> = list.filter { it.substance == substance }.sortedByDescending { it.time }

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
        val ours = runCatching { JournalJson.decodeFromString<JournalData>(text) }.getOrNull()?.takeIf { text.contains("\"ingestions\"") }
        val incoming = ours ?: parsePsychonautWiki(text, resolve) ?: return null
        if (ours != null) runCatching {
            JournalJson.parseToJsonElement(text).jsonObject["person"]?.let { Person.import(JournalJson.decodeFromJsonElement(PersonData.serializer(), it)) }
        }
        val have = data.ingestions.associateBy { it.id }
        // A dose already here (same substance, same minute, same amount) isn't added twice.
        fun same(i: Ingestion) = "${i.substance}|${Math.round(i.time / 60000)}|${i.dose}"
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
    /** When the weight or its unit was last set, for syncing. */
    private var weightAt = 0.0

    fun open(context: Context) {
        prefs = context.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        onboarded = prefs.getBoolean("onboarded", false)
        theme = prefs.getString("theme", "system") ?: "system"
        langTag = prefs.getString("lang", null)
        // Kept exactly, as text; before that as a float, read as its shortest decimal (61.2, not 61.200000762…).
        weightKg = prefs.getString("weightKgExact", null)?.toDoubleOrNull() ?: prefs.getFloat("weightKg", 0f).takeIf { it > 0 }?.toString()?.toDouble()
        weightUnit = prefs.getString("weightUnit", "kg") ?: "kg"
        weightAt = prefs.getLong("weightAt", 0L).toDouble()
    }

    /** The weight as the site keeps it, or none if it was never set. */
    fun bodyWeight(): BodyWeight? = if (weightAt == 0.0 && weightKg == null) null else BodyWeight(weightKg, weightUnit, weightAt)

    /** From syncing: the weight another device set last. */
    fun applyWeight(w: BodyWeight?) {
        weightKg = w?.kg?.takeIf { it in 20.0..400.0 }
        weightUnit = if (w?.unit == "lb") "lb" else "kg"
        weightAt = w?.at ?: 0.0
        prefs.edit().putFloat("weightKg", (weightKg ?: 0.0).toFloat()).putString("weightKgExact", weightKg?.toString()).putString("weightUnit", weightUnit).putLong("weightAt", weightAt.toLong()).apply()
    }

    /** From syncing: the saved list merged with another device's. */
    fun applySaved(next: Map<String, SavedMark>) {
        saved = next
        writeSaved()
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

/* A file from PsychonautWiki Journal (lib/journal.ts, parseImport): experiences,
   each with its ingestions, ratings and timed notes. Each dose is matched to the
   catalogue by name; a rating or note given at a time is a feeling at that time;
   the experience's title, words and overall rating go on the session its first
   dose opens. */
fun parsePsychonautWiki(text: String, resolve: (String) -> Pair<String, String>?): JournalData? {
    val root = runCatching { JournalJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
    val experiences = (root["experiences"] as? kotlinx.serialization.json.JsonArray) ?: return null
    fun JsonElement?.str(): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
    fun JsonElement?.when_(): Double? {
        val p = this as? JsonPrimitive ?: return null
        if (!p.isString) return p.content.toDoubleOrNull()
        return runCatching { java.time.Instant.parse(p.content).toEpochMilli().toDouble() }.getOrNull()
    }
    fun JsonElement?.objects(): List<JsonObject> = (this as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
    val ingestions = mutableListOf<Ingestion>()
    val meta = mutableMapOf<String, SessionMeta>()
    val feels = mutableListOf<Feeling>()
    for (e in experiences.mapNotNull { it as? JsonObject }) {
        val title = e["title"].str().trim()
        val words = e["text"].str().trim()
        val ratings = e["ratings"].objects()
        // Its overall rating is the session's; without one, the last given along the way is.
        val overall = ratings.firstOrNull { it["time"].when_() == null } ?: ratings.lastOrNull()
        val rating = overall?.let { SHULGIN[it["option"].str()] }
        for (x in ratings) {
            val time = x["time"].when_() ?: continue
            val mark = SHULGIN[x["option"].str()] ?: continue
            feels += Feeling(newId(), time, rating = mark)
        }
        for (x in e["timedNotes"].objects()) {
            val time = x["time"].when_() ?: continue
            val note = x["note"].str().trim().ifEmpty { null } ?: continue
            feels += Feeling(newId(), time, note = note)
        }
        val mine = mutableListOf<Ingestion>()
        for (x in e["ingestions"].objects()) {
            val named = x["substanceName"].str().trim()
            val time = x["time"].when_()
            if (named.isEmpty() || time == null) continue
            val hit = resolve(named)
            val dose = (x["dose"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }
            mine += Ingestion(
                id = newId(),
                substance = hit?.first ?: named,
                name = hit?.second ?: named,
                route = PW_ROUTES[x["administrationRoute"].str().uppercase()] ?: "Oral",
                dose = dose,
                unit = x["units"].str().ifEmpty { "mg" },
                estimate = (x["isDoseAnEstimate"] as? JsonPrimitive)?.content == "true",
                time = time,
                note = x["notes"].str().trim().ifEmpty { null },
            )
        }
        ingestions += mine
        val first = mine.minByOrNull { it.time }
        if (first != null && (title.isNotEmpty() || words.isNotEmpty() || rating != null)) {
            meta[first.id] = SessionMeta(title = title.ifEmpty { null }, note = words.ifEmpty { null }, rating = rating)
        }
    }
    return JournalData(ingestions = ingestions, meta = meta, feels = feels.sortedBy { it.time })
}
