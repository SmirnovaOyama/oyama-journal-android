package uk.mahiro.journal.core


import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh

/* The estradiol model of Oyama's HRT Tracker (src/hrt/domain on the site),
   for the feminising side: estradiol and its esters by every route, and
   cyproterone acetate. Doses are DoseEvents in the Tracker's own shape
   (hours since 1970, mg of the ester as logged). Each dose's amount in the
   body is a closed-form compartment chain; the level is the sum over doses,
   divided by the volume. Testosterone, bicalutamide and the drugs the
   Tracker doesn't model are left out, as the site leaves the last two. */

object Route {
    const val sublingual = "sublingual"
    const val injection = "injection"
    const val patchApply = "patchApply"
    const val patchRemove = "patchRemove"
    const val gel = "gel"
    const val oral = "oral"
    val ALL = listOf(sublingual, injection, patchApply, patchRemove, gel, oral, "nasal", "sc", "pellet")
}

object Ester {
    const val E2 = "E2"
    const val EB = "EB"
    const val EV = "EV"
    const val EC = "EC"
    const val EN = "EN"
    const val EU = "EU"
    const val CPA = "CPA"
    val ESTRADIOL = listOf(E2, EB, EV, EC, EN, EU)
}

object Extra {
    const val releaseRateUGPerDay = "releaseRateUGPerDay"
    const val sublingualTheta = "sublingualTheta"
    const val sublingualTier = "sublingualTier"
    const val gelSite = "gelSite"
    const val patchWearH = "patchWearH"
}

class DoseEvent(val id: String, val route: String, val timeH: Double, val doseMG: Double, val ester: String, val extras: Map<String, Double> = emptyMap())

private class PK(
    val fracFast: Double = 1.0,
    val k1Fast: Double = 0.0,
    val k1Slow: Double = 0.0,
    val k2: Double = 0.0,
    val k2Slow: Double = 0.0,
    val k3: Double,
    val k3Fast: Double? = null,
    val F: Double = 0.0,
    val rateMGh: Double = 0.0,
    val fFast: Double = F,
    val fSlow: Double = F,
)

private object CorePK {
    const val vdPerKG = 2.0
    const val vdPerKG_CPA = 14.0
    const val kClear = 0.41
}

private object P {
    const val e2_kClear = 0.41
    const val e2_kClearInj = 0.041
    val ff = mapOf(Ester.EB to 0.1092, Ester.EV to 0.0623, Ester.EC to 0.1173, Ester.EN to 0.12, Ester.EU to 0.04, Ester.E2 to 1.0)
    const val e2_oral_bio = 0.03
    val sl = mapOf("quick" to 0.01, "casual" to 0.04, "standard" to 0.11, "strict" to 0.18)
    val gel = mapOf("arm" to 0.05, "thigh" to 0.05, "scrotal" to 0.25)
}

private val SL_TIER_ORDER = listOf("quick", "casual", "standard", "strict")
private val GEL_SITE_ORDER = listOf("arm", "thigh", "scrotal")

private val MW = mapOf(Ester.E2 to 272.38, Ester.EB to 376.5, Ester.EV to 356.5, Ester.EC to 396.58, Ester.EN to 384.56, Ester.EU to 440.66, Ester.CPA to 416.94)

/** mg of estradiol per mg of the dose as logged; 1 for estradiol itself and for cyproterone. */
fun toE2Factor(ester: String): Double = if (ester == Ester.E2 || ester !in MW || ester == Ester.CPA) 1.0 else MW.getValue(Ester.E2) / MW.getValue(ester)

private val FRAC_FAST = mapOf(Ester.EB to 0.9, Ester.EV to 0.4, Ester.EC to 0.229164549, Ester.EN to 0.05, Ester.EU to 0.08, Ester.E2 to 1.0)
private val K1_FAST = mapOf(Ester.EB to 0.144, Ester.EV to 0.0216, Ester.EC to 0.005035046, Ester.EN to 0.001, Ester.EU to 0.006, Ester.E2 to 0.5)
private val K1_SLOW = mapOf(Ester.EB to 0.114, Ester.EV to 0.0138, Ester.EC to 0.004510574, Ester.EN to 0.005, Ester.EU to 0.0022, Ester.E2 to 0.0)
private val K2 = mapOf(Ester.EB to 0.09, Ester.EV to 0.07, Ester.EC to 0.045, Ester.EN to 0.015, Ester.EU to 0.012, Ester.E2 to 0.0)

private object OralPK {
    const val kAbsE2 = 0.32
    const val kAbsEV = 0.05
    val kE1Pool = ln(2.0) / 14.36
    const val kAbsSL = 1.8
    const val kElimSL = 1.2
}

private object CPA_ORAL {
    const val F = 0.88
    const val ka = 0.5
    const val alpha = 0.25
    val beta = ln(2.0) / 43.9
    const val wFast = 5.2786
    val wSlow = (14 / (0.0035 * 60) - wFast / alpha) * beta
}

/* ── age and weight ── */

private const val AGE_REF_YEARS = 54.0
private const val AGE_MAX_YEARS = 75.0
private val AGE_SLOPE_E2 = ln(1 / 0.75) / (79 - 27)
private val ADULT_AT_19 = exp(-AGE_SLOPE_E2 * (19 - AGE_REF_YEARS))
private const val HOURS_PER_YEAR = 365.2425 * 24

private fun ageAtH(birthYear: Int, timeH: Double) = 1970 + timeH / HOURS_PER_YEAR - (birthYear + 0.5)

private fun maturation(age: Double): Double = when {
    age < 10 -> 0.7
    age >= 19 -> 1.0
    age < 12 -> 0.7 + (0.78 - 0.7) * ((age - 10) / 2)
    age < 15 -> 0.78 + (0.9 - 0.78) * ((age - 12) / 3)
    else -> 0.9 + (1 - 0.9) * ((age - 15) / 4)
}

private fun ageClearance(birthYear: Int?, timeH: Double): Double {
    if (birthYear == null) return 1.0
    val age = ageAtH(birthYear, timeH)
    if (age < 19) return ADULT_AT_19 * maturation(age)
    return exp(-AGE_SLOPE_E2 * (min(AGE_MAX_YEARS, age) - AGE_REF_YEARS))
}

private fun weightK3Factor(kg: Double): Double {
    val ratio = max(1.0, if (kg == 0.0) 70.0 else kg) / 70.0
    return ratio.pow(0.75) / ratio.pow(1.0)
}

private fun e2Clearance(e: DoseEvent, born: Int?, kg: Double) =
    (if (e.route == Route.injection) P.e2_kClearInj else P.e2_kClear) * ageClearance(born, e.timeH) * weightK3Factor(kg)

/* ── the closed forms (shared/math.ts) ── */

private fun expDivDiff1(x: Double, y: Double, tau: Double): Double {
    val z = abs(y - x) * tau / 2
    if (z > 1) return (exp(-x * tau) - exp(-y * tau)) / (x - y)
    val sinhc = if (z == 0.0) 1.0 else sinh(z) / z
    return -tau * exp(-(x + y) / 2 * tau) * sinhc
}

private fun expDivDiff2(a0: Double, b0: Double, c0: Double, tau: Double): Double {
    var a = a0
    var b = b0
    var c = c0
    if (a > b) a = b.also { b = a }
    if (b > c) b = c.also { c = b }
    if (a > b) a = b.also { b = a }
    if ((c - a) * tau >= 0.5) return (expDivDiff1(b, c, tau) - expDivDiff1(a, b, tau)) / (c - a)
    val mean = (a + b + c) / 3
    val ua = (mean - a) * tau
    val ub = (mean - b) * tau
    val uc = (mean - c) * tau
    var h1 = 1.0
    var h2 = 1.0
    var h3 = 1.0
    var fact = 2.0
    var sum = 0.5
    for (j in 1 until 20) {
        h1 *= ua
        h2 = h1 + ub * h2
        h3 = h2 + uc * h3
        fact *= j + 2
        sum += h3 / fact
    }
    return tau * tau * exp(-mean * tau) * sum
}

private fun c2(tau: Double, dose: Double, F: Double, ka: Double, ke: Double): Double =
    if (ka <= 0 || dose <= 0) 0.0 else -dose * F * ka * expDivDiff1(ka, ke, tau)

private fun c3(tau: Double, dose: Double, F: Double, k1: Double, k2: Double, k3: Double): Double =
    if (k1 <= 0 || dose <= 0) 0.0 else dose * F * k1 * k2 * expDivDiff2(k1, k2, k3, tau)

/* ── each route (the transfem modules) ── */

private fun slTheta(extras: Map<String, Double>): Double {
    extras[Extra.sublingualTheta]?.takeIf { it.isFinite() }?.let { return it.coerceIn(0.0, 1.0) }
    extras[Extra.sublingualTier]?.takeIf { it.isFinite() }?.let { return P.sl.getValue(SL_TIER_ORDER[it.roundToInt().coerceIn(0, SL_TIER_ORDER.size - 1)]) }
    return P.sl.getValue("standard")
}

private fun gelSite(extras: Map<String, Double>) = GEL_SITE_ORDER[(extras[Extra.gelSite] ?: 0.0).roundToInt().coerceIn(0, GEL_SITE_ORDER.size - 1)]

/** Whether the model draws this route and ester. */
fun modelled(route: String, ester: String): Boolean = when {
    ester == Ester.CPA -> route == Route.oral
    ester in Ester.ESTRADIOL -> route in listOf(Route.injection, Route.sublingual, Route.gel, Route.patchApply, Route.patchRemove, Route.oral)
    else -> false
}

private fun paramsOf(e: DoseEvent, born: Int?, kg: Double): PK {
    if (e.ester == Ester.CPA) return PK(k1Fast = CPA_ORAL.ka, k3 = CPA_ORAL.beta, F = CPA_ORAL.F)
    val k3 = e2Clearance(e, born, kg)
    val toE2 = toE2Factor(e.ester)
    return when (e.route) {
        Route.injection -> {
            val F = (P.ff[e.ester] ?: 0.08) * toE2
            PK(FRAC_FAST[e.ester] ?: 0.5, K1_FAST[e.ester] ?: 0.1, K1_SLOW[e.ester] ?: 0.01, K2[e.ester] ?: 0.0, k3 = k3, F = F)
        }
        Route.sublingual -> {
            val theta = slTheta(e.extras)
            val k2 = K2[e.ester] ?: 0.0
            val fSlow = P.e2_oral_bio * toE2
            PK(
                fracFast = theta,
                k1Fast = OralPK.kAbsSL,
                k1Slow = if (e.ester == Ester.EV) OralPK.kAbsEV else OralPK.kAbsE2,
                k2 = k2,
                k2Slow = if (e.ester == Ester.EV) 0.0 else OralPK.kE1Pool,
                k3 = k3,
                k3Fast = if (k2 == 0.0) k3 * (OralPK.kElimSL / CorePK.kClear) else null,
                F = theta * toE2 + (1 - theta) * fSlow,
                fFast = toE2,
                fSlow = fSlow,
            )
        }
        Route.gel -> PK(k1Fast = 0.0193, k3 = k3, F = P.gel.getValue(gelSite(e.extras)) * toE2)
        Route.patchApply -> {
            val rate = e.extras[Extra.releaseRateUGPerDay]?.takeIf { it.isFinite() && it > 0 }?.let { it / 24 / 1000 * toE2 } ?: 0.0
            if (rate > 0) PK(k3 = k3, F = toE2, rateMGh = rate) else PK(k1Fast = 0.0075, k3 = k3, F = toE2)
        }
        Route.oral -> PK(
            k1Fast = if (e.ester == Ester.EV) OralPK.kAbsEV else OralPK.kAbsE2,
            k2 = if (e.ester == Ester.EV) 0.0 else OralPK.kE1Pool,
            k3 = k3,
            F = P.e2_oral_bio * toE2,
        )
        else -> PK(k3 = k3)
    }
}

/* ── patches: when each one came off (shared/patch.ts) ── */

private const val PATCH_MIN_WEAR_H = 1.0
private const val PATCH_REMOVAL_GRACE_H = 24.0
private const val PATCH_MAX_OVERWEAR_H = 240.0

private fun plannedWear(e: DoseEvent) = e.extras[Extra.patchWearH]?.takeIf { it.isFinite() && it > 0 }

private fun patchRemovals(all: List<DoseEvent>): Map<DoseEvent, Double> {
    val pairs = HashMap<DoseEvent, Double>()
    val applies = all.filter { it.route == Route.patchApply }.sortedWith(
        compareBy<DoseEvent> { it.timeH }.thenBy { plannedWear(it) ?: Double.POSITIVE_INFINITY }.thenBy { it.doseMG }
            .thenBy { it.extras[Extra.releaseRateUGPerDay] ?: 0.0 }.thenBy { it.ester }.thenBy { it.id },
    )
    val removals = all.filter { it.route == Route.patchRemove }.sortedBy { it.timeH }
    var open = mutableListOf<DoseEvent>()
    var next = 0
    for (r in removals) {
        while (next < applies.size && applies[next].timeH <= r.timeH - PATCH_MIN_WEAR_H) open.add(applies[next++])
        open = open.filter { a -> plannedWear(a)?.let { a.timeH + it + PATCH_REMOVAL_GRACE_H >= r.timeH } ?: true }.toMutableList()
        if (open.isNotEmpty()) {
            pairs[open.removeAt(0)] = r.timeH
            continue
        }
        val last = next - 1
        if (last < 0) continue
        var first = last
        while (first > 0 && applies[first - 1].timeH == applies[last].timeH) first--
        for (i in first..last) {
            val a = applies[i]
            if (a in pairs) continue
            if (r.timeH > a.timeH + (plannedWear(a) ?: 0.0) + PATCH_MAX_OVERWEAR_H) continue
            pairs[a] = r.timeH
            break
        }
    }
    return pairs
}

private fun wearOf(e: DoseEvent, removals: Map<DoseEvent, Double>): Double {
    removals[e]?.takeIf { it > e.timeH }?.let { return it - e.timeH }
    return plannedWear(e) ?: Double.MAX_VALUE
}

/* ── the amount of one dose over time (shared/amounts.ts) ── */

private fun amountOf(e: DoseEvent, p: PK, removals: Map<DoseEvent, Double>): (Double) -> Double {
    val start = e.timeH
    val dose = e.doseMG
    if (e.ester == Ester.CPA) return { t ->
        val tau = t - start
        if (tau < 0) 0.0 else c2(tau, dose, CPA_ORAL.F * CPA_ORAL.wFast, CPA_ORAL.ka, CPA_ORAL.alpha) + c2(tau, dose, CPA_ORAL.F * CPA_ORAL.wSlow, CPA_ORAL.ka, CPA_ORAL.beta)
    }
    return when (e.route) {
        Route.injection -> { t ->
            val tau = t - start
            if (tau < 0) 0.0 else {
                val fast = dose * p.fracFast
                val slow = dose * (1 - p.fracFast)
                if (p.k2 > 0) c3(tau, fast, p.F, p.k1Fast, p.k2, p.k3) + c3(tau, slow, p.F, p.k1Slow, p.k2, p.k3)
                else c2(tau, fast, p.F, p.k1Fast, p.k3) + c2(tau, slow, p.F, p.k1Slow, p.k3)
            }
        }
        Route.sublingual -> {
            val dF = dose * p.fracFast
            val dS = dose * (1 - p.fracFast)
            val k3f = p.k3Fast ?: p.k3
            val f: (Double) -> Double = { t ->
                val tau = t - start
                if (tau < 0) 0.0 else {
                    val fast = if (p.k2 > 0) c3(tau, dF, p.fFast, p.k1Fast, p.k2, k3f) else c2(tau, dF, p.fFast, p.k1Fast, k3f)
                    val slow = if (p.k2Slow > 0) c3(tau, dS, p.fSlow, p.k1Slow, p.k2Slow, p.k3) else c2(tau, dS, p.fSlow, p.k1Slow, p.k3)
                    fast + slow
                }
            }
            f
        }
        Route.gel, Route.oral -> { t ->
            val tau = t - start
            if (tau < 0) 0.0 else if (p.k2 > 0) c3(tau, dose, p.F, p.k1Fast, p.k2, p.k3) else c2(tau, dose, p.F, p.k1Fast, p.k3)
        }
        Route.patchApply -> {
            val wear = wearOf(e, removals)
            val f: (Double) -> Double = { t ->
                val tau = t - start
                when {
                    tau < 0 -> 0.0
                    p.rateMGh > 0 -> if (tau <= wear) p.rateMGh / p.k3 * (1 - exp(-p.k3 * tau))
                    else p.rateMGh / p.k3 * (1 - exp(-p.k3 * wear)) * exp(-p.k3 * (tau - wear))
                    tau > wear -> c2(wear, dose, p.F, p.k1Fast, p.k3) * exp(-p.k3 * (tau - wear))
                    else -> c2(tau, dose, p.F, p.k1Fast, p.k3)
                }
            }
            f
        }
        else -> { _ -> 0.0 }
    }
}

private fun lifetimeOf(e: DoseEvent, p: PK, removals: Map<DoseEvent, Double>): Double {
    if (e.route == Route.patchApply) {
        val wear = wearOf(e, removals)
        if (wear >= Double.MAX_VALUE) return Double.POSITIVE_INFINITY
        return wear + if (p.k3 > 0) ceil(13.816 / p.k3) else 10000.0
    }
    val rates = listOf(p.k1Fast, p.k1Slow, p.k2, p.k2Slow, p.k3, p.k3Fast ?: 0.0).filter { it > 0 }
    if (rates.isEmpty()) return Double.POSITIVE_INFINITY
    return ceil(13.816 / rates.min())
}

/** The estimated levels over time: estradiol in pg/mL, cyproterone in ng/mL. */
class HrtCurve(val timeH: DoubleArray, val e2: DoubleArray, val cpa: DoubleArray) {
    /** The level at a time, between the computed points. */
    fun e2At(t: Double) = at(e2, t)
    fun cpaAt(t: Double) = at(cpa, t)
    private fun at(ys: DoubleArray, t: Double): Double {
        if (timeH.isEmpty()) return 0.0
        if (t <= timeH.first()) return ys.first()
        if (t >= timeH.last()) return ys.last()
        var lo = 0
        var hi = timeH.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (timeH[mid] <= t) lo = mid else hi = mid
        }
        val span = timeH[hi] - timeH[lo]
        return if (span <= 0) ys[lo] else ys[lo] + (ys[hi] - ys[lo]) * (t - timeH[lo]) / span
    }
}

/** The site's runSimulation, for estradiol and cyproterone. Null with nothing it draws. */
fun simulateHrt(all: List<DoseEvent>, bodyWeightKG: Double, birthYear: Int? = null, nowH: Double = System.currentTimeMillis() / 3_600_000.0): HrtCurve? {
    val events = all.filter { modelled(it.route, it.ester) }
    if (events.isEmpty() || bodyWeightKG <= 0) return null
    val born = birthYear?.takeIf { it in 1900..(java.time.Year.now().value) }
    val sorted = events.sortedBy { it.timeH }
    val removals = patchRemovals(sorted)

    class Pre(val amount: (Double) -> Double, val cpa: Boolean, val start: Double, val life: Double)
    val pre = sorted.filter { it.route != Route.patchRemove }.map { e ->
        val p = paramsOf(e, born, bodyWeightKG)
        Pre(amountOf(e, p, removals), e.ester == Ester.CPA, e.timeH, lifetimeOf(e, p, removals))
    }
    val start = sorted.first().timeH - 24
    val end = max(sorted.last().timeH + 24 * 14, nowH + 24)
    val steps = min(100000, max(2000, ceil(end - start).toInt()))
    val step = (end - start) / (steps - 1)
    val times = java.util.TreeSet<Double>()
    for (i in 0 until steps) times.add(start + i * step)
    for (e in sorted) times.add(e.timeH)
    for (p in pre) for (o in listOf(0.25, 0.5, 0.75, 1.0, 2.0, 4.0, 6.0, 8.0, 12.0, 24.0, 48.0)) {
        if (o > p.life) break
        val t = p.start + o
        if (t in start..end) times.add(t)
    }
    if (nowH in start..end) times.add(nowH)

    val vE2 = CorePK.vdPerKG * bodyWeightKG * 1000
    val vCPA = CorePK.vdPerKG_CPA * bodyWeightKG * 1000
    val n = times.size
    val ts = DoubleArray(n)
    val e2 = DoubleArray(n)
    val cpa = DoubleArray(n)
    val active = ArrayList<Pre>()
    var next = 0
    var i = 0
    for (t in times) {
        while (next < pre.size && pre[next].start <= t) active.add(pre[next++])
        active.removeAll { t - it.start > it.life }
        var mgE2 = 0.0
        var mgCPA = 0.0
        for (p in active) {
            val a = p.amount(t)
            if (p.cpa) mgCPA += a else mgE2 += a
        }
        ts[i] = t
        e2[i] = mgE2 * 1e9 / vE2
        cpa[i] = mgCPA * 1e6 / vCPA
        i++
    }
    return HrtCurve(ts, e2, cpa)
}

/** A blood test's value in the model's unit: pg/mL of estradiol. */
fun labPgMl(value: Double, unit: String) = when (unit) {
    "pmol/l" -> value / 3.671
    else -> value
}
