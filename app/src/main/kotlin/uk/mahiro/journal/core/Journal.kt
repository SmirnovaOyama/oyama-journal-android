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
        data = runCatching { JournalJson.decodeFromString<JournalData>(file!!.readText()) }.getOrDefault(JournalData())
    }

    private fun commit(next: JournalData) {
        data = next
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(JournalJson.encodeToString(JournalData.serializer(), next))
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
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), JsonObject(out))
    }

    /** Adds a file's doses to the journal. Returns how many were new, or null if the file isn't a journal. */
    fun import(text: String): Int? {
        val incoming = runCatching { JournalJson.decodeFromString<JournalData>(text) }.getOrNull() ?: return null
        if (incoming.ingestions.isEmpty() && !text.contains("\"ingestions\"")) return null
        val have = data.ingestions.associateBy { it.id }
        val fresh = incoming.ingestions.filter { it.id !in have && it.id !in data.gone }
        // Weighings: one at the same minute and weight is the same one.
        fun key(w: WeightEntry) = "${Math.round(w.time / 60000)}|${Math.round(w.kg * 100)}"
        val seen = data.weights.map(::key).toSet()
        val ids = data.weights.map { it.id }.toSet()
        val weights = incoming.weights.filter { it.id !in ids && it.id !in data.gone && key(it) !in seen }
        val feelIds = data.feels.map { it.id }.toSet()
        val feels = incoming.feels.filter { it.id !in feelIds && it.id !in data.gone }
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

    fun open(context: Context) {
        prefs = context.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        onboarded = prefs.getBoolean("onboarded", false)
        theme = prefs.getString("theme", "system") ?: "system"
        langTag = prefs.getString("lang", null)
        saved = runCatching { json.decodeFromString<Map<String, SavedMark>>(prefs.getString("saved", "{}")!!) }.getOrDefault(emptyMap())
        recent = runCatching { json.decodeFromString(ListSerializer(String.serializer()), prefs.getString("recent", "[]")!!) }.getOrDefault(emptyList())
        weightKg = prefs.getFloat("weightKg", 0f).takeIf { it > 0 }?.toDouble()
        weightUnit = prefs.getString("weightUnit", "kg") ?: "kg"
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
    }

    fun chooseWeight(kg: Double?) {
        weightKg = kg?.takeIf { it in 20.0..400.0 }
        prefs.edit().putFloat("weightKg", (weightKg ?: 0.0).toFloat()).apply()
    }

    fun isSaved(id: String) = saved[id]?.on == true
    val savedIds: List<String> get() = saved.filter { it.value.on }.entries.sortedByDescending { it.value.at }.map { it.key }

    fun toggleSaved(id: String) {
        saved = saved + (id to SavedMark(on = !isSaved(id), at = System.currentTimeMillis().toDouble()))
        prefs.edit().putString("saved", json.encodeToString(saved)).apply()
    }

    fun clearSaved() {
        saved = emptyMap()
        prefs.edit().putString("saved", "{}").apply()
    }

    fun looked(id: String) {
        recent = (listOf(id) + recent.filter { it != id }).take(8)
        prefs.edit().putString("recent", json.encodeToString(ListSerializer(String.serializer()), recent)).apply()
    }

    fun clearRecent() {
        recent = emptyList()
        prefs.edit().putString("recent", "[]").apply()
    }
}
