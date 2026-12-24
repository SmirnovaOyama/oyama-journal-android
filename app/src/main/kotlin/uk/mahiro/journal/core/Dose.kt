package uk.mahiro.journal.core

import kotlin.math.max
import kotlin.math.pow

/* A route's dose scale, as the site's DoseRuler lays it out: the source's
   bands, Threshold below Light where the source gives one, and Extreme,
   which the site adds for harm reduction at twice where Heavy begins. Where
   the source's levels stop short, or the row has a label's doses in place of
   levels, an amount is said to be outside them (lib/doseBands.ts). */

val BAND_ORDER = listOf("threshold", "light", "common", "strong", "heavy", "extreme")

class DoseModel(
    val row: DoseRow,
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

private val NUMBER = Regex("^\\s*(\\d*\\.?\\d+)")
private val MICRO = Regex("[μµu]g")

/** A row's threshold in the row's own unit. Some are written in another ("500–750 μg" on a row in mg).
 *  One at or above the first level's top says nothing about where feeling it begins, so it isn't read against. */
fun thresholdOf(row: DoseRow): Double? {
    val text = row.threshold ?: return null
    val n = NUMBER.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
    val t = when {
        "mg" in row.unit && MICRO.containsMatchIn(text) -> n / 1000
        MICRO.containsMatchIn(row.unit) && "mg" in text -> n * 1000
        else -> n
    }
    val first = row.seg("light") ?: row.seg("common")
    return if (first != null && t >= first.second) null else t
}

/** The highest level a row's source gives, where that is Common or Light. */
fun lastLevel(row: DoseRow): String? =
    if (row.seg("strong") != null || row.seg("heavy") != null) null else listOf("common", "light").firstOrNull { row.seg(it) != null }

/** Where an amount falls outside the levels a row's source gives, on a row that stops at Common or doesn't
 *  start at Light: PMMA's one level is Common, and 300 mg of it isn't a common dose. "over", "under" or null. */
fun outsideLevels(row: DoseRow, v: Double): String? {
    if (row.segments == null || row.label != null) return null
    // An open end counts as an end too: valerylfentanyl's one level is "Light: 50 mg+", and no larger amount of it may read as light.
    val last = lastLevel(row)?.let { row.seg(it) }
    if (last != null && v > last.second) return "over"
    val common = row.seg("common")
    // With a threshold, that is the level under Common.
    return if (row.seg("light") == null && common != null && v < common.first && thresholdOf(row) == null) "under" else null
}

/** Where the ticks lose their colour: the end of the last level, on a row whose source has none above Common. */
fun levelsEnd(row: DoseRow): Double? = lastLevel(row)?.let { row.seg(it) }?.let { it.second * 1.0001 }

/** Where an amount is against the label's doses: "less", "dose" or "more". Null on any other row, and past
 *  the label's dose where it sets no most (naloxone's is given again until it works). */
fun labelPlace(row: DoseRow, v: Double): String? {
    val label = row.label ?: return null
    if (label.uses.isEmpty()) return null
    if (v < label.uses.minOf { it.low }) return "less"
    val most = label.single ?: label.uses.maxOf { it.high }
    return if (v <= most) "dose" else if (label.single != null) "more" else null
}

fun doseModel(row: DoseRow, sugar: Boolean = false): DoseModel {
    val extreme = if (sugar) null else extremeFrom(row)
    val seg = LinkedHashMap<String, Pair<Double, Double>>()
    for (b in listOf("light", "common", "strong", "heavy")) row.seg(b)?.let { seg[b] = it }
    val heavy = seg["heavy"]
    if (extreme != null && heavy != null) {
        seg["heavy"] = heavy.first to extreme
        seg["extreme"] = extreme to extreme * 3
    }
    val threshold = thresholdOf(row)
    val light = seg["light"]
    // The threshold is a level of its own, up to where the next one begins.
    val next = (light ?: seg["common"])?.first
    if (!sugar && row.says == null && row.label == null && threshold != null && next != null && threshold < next) seg["threshold"] = threshold to next
    val lo = row.domain?.getOrNull(0) ?: max(0.0, (light?.first ?: 0.0) * 0.8)
    val hi = seg["extreme"]?.second ?: row.domain?.getOrNull(1) ?: seg["heavy"]?.second ?: ((seg["strong"]?.second ?: 1.0) * 1.3)
    val start = threshold ?: light?.first ?: lo
    val initial = row.commonEstimate ?: seg["common"]?.let { (it.first + it.second) / 2 } ?: light?.first ?: ((lo + hi) / 2)
    val step = stepOf(row, lo, hi)
    val decimals = if (step >= 1) 0 else if (step >= 0.1) 1 else 2
    return DoseModel(row, seg, extreme, lo, hi, start, initial, step, decimals, max(max(lo, hi / 400), 1e-6) to hi)
}

/** Which band an amount falls in: "below", one of BAND_ORDER, or "over" or "under" where the source's levels
 *  stop short of it. Not asked of a row with a label's doses, which has no bands (labelPlace). */
fun bandOf(model: DoseModel, v: Double): String {
    outsideLevels(model.row, v)?.let { return it }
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
