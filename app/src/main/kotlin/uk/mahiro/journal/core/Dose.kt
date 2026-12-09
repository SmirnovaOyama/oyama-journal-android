package uk.mahiro.journal.core

import kotlin.math.max
import kotlin.math.pow

/* A route's dose scale, as the site's DoseRuler lays it out: the source's
   bands, Threshold below Light where the source gives one, and Extreme,
   which the site adds for harm reduction at twice where Heavy begins. */

val BAND_ORDER = listOf("threshold", "light", "common", "strong", "heavy", "extreme")

class DoseModel(
    val seg: Map<String, Pair<Double, Double>>,
    val extreme: Double?,
    val lo: Double,
    val hi: Double,
    /** Where effects begin: below it is "Below threshold". */
    val start: Double,
    val initial: Double,
    val step: Double,
    val decimals: Int,
    /** The scale is logarithmic between these two. */
    val domain: Pair<Double, Double>,
)

private val NUMBER = Regex("[\\d.]+")

fun doseModel(row: DoseRow, sugar: Boolean = false): DoseModel {
    val extreme = if (sugar) null else extremeFrom(row)
    val seg = LinkedHashMap<String, Pair<Double, Double>>()
    for (b in listOf("light", "common", "strong", "heavy")) row.seg(b)?.let { seg[b] = it }
    val heavy = seg["heavy"]
    if (extreme != null && heavy != null) {
        seg["heavy"] = heavy.first to extreme
        seg["extreme"] = extreme to extreme * 3
    }
    val threshold = NUMBER.find(row.threshold ?: "")?.value?.toDoubleOrNull()
    val light = seg["light"]
    if (!sugar && row.says == null && threshold != null && light != null && threshold < light.first) seg["threshold"] = threshold to light.first
    val lo = row.domain?.getOrNull(0) ?: max(0.0, (light?.first ?: 0.0) * 0.8)
    val hi = seg["extreme"]?.second ?: row.domain?.getOrNull(1) ?: seg["heavy"]?.second ?: ((seg["strong"]?.second ?: 1.0) * 1.3)
    val start = threshold ?: light?.first ?: lo
    val initial = row.commonEstimate ?: seg["common"]?.let { (it.first + it.second) / 2 } ?: ((lo + hi) / 2)
    val step = stepOf(row, lo, hi)
    val decimals = if (step >= 1) 0 else if (step >= 0.1) 1 else 2
    return DoseModel(seg, extreme, lo, hi, start, initial, step, decimals, max(max(lo, hi / 400), 1e-6) to hi)
}

/** Which band an amount falls in: "below", or one of BAND_ORDER. */
fun bandOf(model: DoseModel, v: Double): String {
    if (v < model.start) return "below"
    for (b in BAND_ORDER.asReversed()) {
        val range = model.seg[b] ?: continue
        if (v >= range.first) return b
    }
    return "light"
}

/** An amount snapped to the scale's step, written to its decimals. */
fun stepped(model: DoseModel, raw: Double): Double {
    val v = Math.round(raw / model.step) * model.step
    val f = 10.0.pow(model.decimals + 2)
    return (Math.round(v * f) / f).coerceIn(model.lo, model.hi)
}
