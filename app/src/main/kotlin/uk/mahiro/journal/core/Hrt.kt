package uk.mahiro.journal.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/* HRT as the journal keeps it (lib/hrtData.ts): doses in the Tracker's own
   shape, hours since 1970 and mg of the ester, and blood tests, inside the
   journal's record under `hrt`. Whatever else is there (the plan, supplies,
   the model's settings, written by the site) is kept as it came. A deleted
   one leaves its id in the journal's `gone`, like a dose. */

class HrtDose(val id: String, val route: String, val timeH: Double, val doseMG: Double, val ester: String, val extras: Map<String, Double> = emptyMap(), val at: Double? = null) {
    val event get() = DoseEvent(id, route, timeH, doseMG, ester, extras)
}

class HrtLab(val id: String, val timeH: Double, val concValue: Double, val unit: String, val at: Double? = null) {
    val pgMl get() = labPgMl(concValue, unit)
}

object Hrt {
    private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private val root: JsonObject get() = (Journal.data.hrt as? JsonObject) ?: JsonObject(emptyMap())

    private fun list(key: String) = runCatching { root[key]?.jsonArray?.mapNotNull { it as? JsonObject } }.getOrNull() ?: emptyList()

    val doses: List<HrtDose>
        get() = list("doses").mapNotNull { x ->
            val id = x["id"].str() ?: return@mapNotNull null
            val route = x["route"].str()?.takeIf { it in Route.ALL } ?: return@mapNotNull null
            val timeH = x["timeH"].num()?.takeIf { it in 0.0..1_500_000.0 } ?: return@mapNotNull null
            val extras = runCatching { x["extras"]?.jsonObject?.mapNotNull { (k, v) -> v.num()?.let { k to it } }?.toMap() }.getOrNull() ?: emptyMap()
            HrtDose(id, route, timeH, x["doseMG"].num() ?: 0.0, x["ester"].str() ?: Ester.E2, extras, x["at"].num())
        }.filter { it.id !in Journal.data.gone }.sortedBy { it.timeH }

    val labs: List<HrtLab>
        get() = list("labs").mapNotNull { x ->
            val id = x["id"].str() ?: return@mapNotNull null
            val timeH = x["timeH"].num() ?: return@mapNotNull null
            val v = x["concValue"].num() ?: return@mapNotNull null
            val unit = x["unit"].str()?.lowercase() ?: "pg/ml"
            HrtLab(id, timeH, v, unit, x["at"].num())
        }.filter { it.id !in Journal.data.gone && it.unit in listOf("pg/ml", "pmol/l") }.sortedBy { it.timeH }

    private fun encode(d: HrtDose) = buildJsonObject {
        put("id", d.id)
        put("route", d.route)
        put("timeH", d.timeH)
        put("doseMG", d.doseMG)
        put("ester", d.ester)
        putJsonObject("extras") { for ((k, v) in d.extras) put(k, v) }
        put("at", System.currentTimeMillis().toDouble())
    }

    private fun encode(l: HrtLab) = buildJsonObject {
        put("id", l.id)
        put("timeH", l.timeH)
        put("concValue", l.concValue)
        put("unit", l.unit)
        put("at", System.currentTimeMillis().toDouble())
    }

    /** Puts one in, or replaces the one with its id. */
    private fun upsert(key: String, id: String, value: JsonObject) {
        val kept = list(key).filter { it["id"].str() != id }
        val next = LinkedHashMap(root).apply {
            put(key, kotlinx.serialization.json.JsonArray(kept + value))
            for (k in listOf("doses", "labs", "plan", "supplies")) if (k !in this) put(k, kotlinx.serialization.json.JsonArray(emptyList()))
        }
        Journal.setHrt(JsonObject(next))
    }

    fun saveDose(d: HrtDose) = upsert("doses", d.id, encode(d))
    fun saveLab(l: HrtLab) = upsert("labs", l.id, encode(l))
    fun remove(id: String) {
        val next = LinkedHashMap(root)
        for (k in listOf("doses", "labs")) next[k] = kotlinx.serialization.json.JsonArray(list(k).filter { it["id"].str() != id })
        Journal.setHrt(JsonObject(next), gone = id)
    }

    /** The year of birth the site's settings hold, which ages the model's clearance. */
    val birthYear: Int? get() = (root["settings"] as? JsonObject)?.get("birthYear")?.jsonPrimitive?.doubleOrNull?.toInt()
}
