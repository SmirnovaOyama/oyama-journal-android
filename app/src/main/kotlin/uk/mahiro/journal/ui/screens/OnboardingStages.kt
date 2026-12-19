package uk.mahiro.journal.ui.screens

import androidx.compose.animation.core.Animatable
import uk.mahiro.journal.ui.Odometer
import uk.mahiro.journal.ui.SessionMark
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import uk.mahiro.journal.R
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.Course
import uk.mahiro.journal.core.VERDICT
import uk.mahiro.journal.core.Wording
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.ui.Doodle
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LevelRail
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.SessionChart
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.Zone
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/* The intro's stages (pages/Onboarding.tsx): each page shows a live piece of
   the app at work, with examples. A dose read off its scale, one substance
   after another; the mix checker answering for one pair after another; a
   night on the journal's chart. Each runs only while its page is the one
   shown, and everything that moves settles on a spring. */

/** Steps through `n` states every `ms` while its page is the one shown. */
@Composable
private fun cycle(n: Int, ms: Long, active: Boolean): Int {
    var k by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        while (active) {
            delay(ms)
            k = (k + 1) % n
        }
    }
    return k
}

/** A reading gliding to its next value: slow to leave, slow to land, never past it. */
private fun <T> glide() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 55f)

/** One state giving way to the next: the old one drifts up, blurring as it fades, while the new one
 *  rises into its place out of a blur, quick at first and slow to land, each after `delay`. */
@Composable
private fun Swap(k: Int, modifier: Modifier = Modifier, delay: Int = 0, content: @Composable (Int) -> Unit) {
    var shown by remember { mutableIntStateOf(k) }
    var leaving by remember { mutableStateOf<Int?>(null) }
    val enter = remember { Animatable(1f) }
    val leave = remember { Animatable(1f) }
    LaunchedEffect(k) {
        if (k == shown) return@LaunchedEffect
        leaving = shown
        shown = k
        enter.snapTo(0f)
        leave.snapTo(0f)
        coroutineScope {
            launch {
                leave.animateTo(1f, tween(460, delay, CubicBezierEasing(0.4f, 0f, 0.6f, 1f)))
                leaving = null
            }
            launch { enter.animateTo(1f, tween(820, delay + 140, CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) }
        }
    }
    fun GraphicsLayerScope.haze(amount: Float) {
        val r = 4.dp.toPx() * amount
        renderEffect = if (r > 0.6f) BlurEffect(r, r, TileMode.Decal) else null
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        leaving?.let { old ->
            Box(
                Modifier.matchParentSize().wrapContentSize(unbounded = true).graphicsLayer {
                    alpha = 1 - leave.value
                    translationY = -10.dp.toPx() * leave.value
                    haze(leave.value)
                },
            ) { key(old) { content(old) } }
        }
        Box(
            Modifier.graphicsLayer {
                alpha = enter.value
                translationY = 14.dp.toPx() * (1 - enter.value)
                haze(1 - enter.value)
            },
        ) { key(shown) { content(shown) } }
    }
}

/** The logo, with molecules drifting round it. */
@Composable
fun WelcomeStage() {
    val drift = rememberInfiniteTransition(label = "drift")
    Box(Modifier.fillMaxSize()) {
        listOf(
            Triple("caffeine", Alignment.TopStart, 9000),
            Triple("estradiol-valerate", Alignment.TopEnd, 11000),
            Triple("nicotine", Alignment.BottomStart, 10000),
            Triple("melatonin", Alignment.BottomEnd, 12000),
        ).forEachIndexed { n, (id, corner, ms) ->
            val t by drift.animateFloat(-1f, 1f, infiniteRepeatable(tween(ms / 2, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = id)
            val side = if (n % 2 == 0) 1 else -1
            Molecule(
                id, 72.dp,
                Modifier.align(corner).graphicsLayer {
                    alpha = 0.6f
                    translationY = t * 7.dp.toPx()
                    rotationZ = side * t * 5f
                },
            )
        }
        Image(painterResource(R.drawable.ic_launcher_art), null, Modifier.align(Alignment.Center).size(124.dp).clip(RoundedCornerShape(28.dp)))
    }
}

private class DoseExample(val id: String, val name: String, val route: String, val unit: String, val low: Double, val high: Double, val from: Double, val to: Double, val v: Double)

/* The substances the dose page reads off one after another: each its own
   route, unit, common range and scale, landing in a different level. All of
   them legal to buy or be prescribed. */
private val DOSES = listOf(
    DoseExample(id = "estradiol-valerate", name = "Estradiol valerate", route = "Oral", unit = "mg", low = 2.0, high = 6.0, from = 0.5, to = 10.0, v = 4.0),
    DoseExample(id = "caffeine", name = "Caffeine", route = "Oral", unit = "mg", low = 50.0, high = 150.0, from = 8.0, to = 675.0, v = 35.0),
    DoseExample(id = "nicotine", name = "Nicotine", route = "Buccal", unit = "mg", low = 2.0, high = 4.0, from = 0.16, to = 8.8, v = 5.0),
    DoseExample(id = "melatonin", name = "Melatonin", route = "Oral", unit = "mg", low = 1.0, high = 3.0, from = 0.2, to = 8.1, v = 2.0),
    DoseExample(id = "alcohol", name = "Alcohol", route = "Oral", unit = "g", low = 20.0, high = 30.0, from = 8.0, to = 66.0, v = 36.0),
    DoseExample(id = "l-theanine", name = "L-Theanine", route = "Oral", unit = "mg", low = 175.0, high = 300.0, from = 40.0, to = 675.0, v = 120.0),
)

/** One substance's dose after another, read off its rail: the tick and the
 *  range glide to the next substance's scale while the number rolls with them. */
@Composable
fun DoseStage(active: Boolean) {
    val k = cycle(DOSES.size, 2800, active)
    val d = DOSES[k]
    // Where a value sits on a substance's own scale, 0 at its left end to 1 at its right.
    fun along(v: Double) = (ln(v / d.from) / ln(d.to / d.from)).toFloat()
    val v by animateFloatAsState(along(d.v), glide(), label = "v")
    val low by animateFloatAsState(along(d.low), glide(), label = "low")
    val high by animateFloatAsState(along(d.high), glide(), label = "high")
    val lowMark by animateFloatAsState(d.low.toFloat(), glide(), label = "low-mark")
    val highMark by animateFloatAsState(d.high.toFloat(), glide(), label = "high-mark")
    val band = if (v < low - 1e-4f) "Light" else if (v > high + 1e-4f) "Strong" else "Common"
    val tone = when (band) {
        "Light" -> c.tierLight
        "Strong" -> c.tierStrong
        else -> c.tierCommon
    }
    // Every scale is drawn on one shared 1–1000 rail, so the reading and the range glide together.
    fun onRail(f: Float) = 1000.0.pow(f.toDouble())
    Column(Modifier.fillMaxWidth()) {
        Swap(k) { i ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Molecule(DOSES[i].id, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    T(tr(DOSES[i].name), Type.smStrong)
                    T(tr(DOSES[i].route), Type.caption, m.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
            Odometer(d.v, 0, Type.number.copy(fontSize = 52.sp, lineHeight = 52.sp), m.onSurface, rollMs = 1100, gentle = true)
            Spacer(Modifier.width(8.dp))
            Swap(k, Modifier.padding(bottom = 8.dp), delay = 110) { i -> T(DOSES[i].unit, Type.sm, m.onSurfaceVariant) }
        }
        LevelRail(
            value = onRail(v),
            band = onRail(low) to onRail(high),
            domain = 1.0 to 1000.0,
            glide = false,
            label = tr(band),
            tone = tone,
            zones = listOf(Zone(1.0, c.tierLight), Zone(onRail(low), c.tierCommon), Zone(onRail(high) * 1.0001, c.tierStrong)),
            breakFrom = null,
            follow = true,
            modifier = Modifier.padding(top = 4.dp),
            marks = lowMark.roundToInt().toString() to highMark.roundToInt().toString(),
            touch = false,
            onPress = {},
            onCarry = {},
            onLift = {},
        )
    }
}

private class Pair2(val a: String, val aName: String, val b: String, val bName: String, val verdict: String)

/* Each verdict is the one the mix checker gives for that pair. */
private val PAIRS = listOf(
    Pair2(a = "alcohol", aName = "Alcohol", b = "diphenhydramine", bName = "Diphenhydramine", verdict = "Dangerous"),
    Pair2(a = "estradiol-valerate", aName = "Estradiol valerate", b = "nicotine", bName = "Nicotine", verdict = "Caution"),
    Pair2(a = "estradiol-valerate", aName = "Estradiol valerate", b = "cyproterone-acetate", bName = "Cyproterone acetate", verdict = "Low risk"),
    Pair2(a = "caffeine", aName = "Caffeine", b = "alcohol", bName = "Alcohol", verdict = "Caution"),
)

@Composable
private fun Named(id: String, name: String) {
    Row(Modifier.background(m.surfaceContainer, CircleShape).padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Molecule(id, 24.dp)
        Spacer(Modifier.width(6.dp))
        T(tr(name), Type.label, maxLines = 1)
    }
}

/** The mix checker, answering for one pair after another. */
@Composable
fun MixStage(active: Boolean) {
    val k = cycle(PAIRS.size, 3000, active)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Swap(k) { i ->
            val p = PAIRS[i]
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Named(p.a, p.aName)
                T("+", Type.sm, m.onSurfaceVariant)
                Named(p.b, p.bName)
            }
        }
        Swap(k, Modifier.padding(top = 24.dp), delay = 110) { i ->
            val verdict = PAIRS[i].verdict
            val tone = verdictColor(c, verdict)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (verdict == "Low risk") Glyph("clover", 32.dp, tone)
                T(tr(VERDICT.getValue(verdict).label), Type.number.copy(fontSize = 44.sp, lineHeight = 48.sp), tone)
            }
        }
        Swap(k, Modifier.padding(top = 12.dp).heightIn(min = 40.dp), delay = 220) { i ->
            T(tr(VERDICT.getValue(PAIRS[i].verdict).meaning), Type.caption, m.onSurfaceVariant, Modifier.fillMaxWidth(0.86f), align = TextAlign.Center)
        }
    }
}

private class Taken(val name: String, val ago: Int, val course: List<Int>, val strength: Double)
private class NightExample(val title: String, val what: String, val doses: List<Taken>)

private val CAFFEINE = listOf(15, 45, 150, 300)
private val THEANINE = listOf(30, 60, 180, 360)
private val ALCOHOL = listOf(5, 35, 95, 180)

/* A night on the journal's clock: one session after another, each its
   substances' curves in their colours, the "now" line partway through. */
private val NIGHTS = listOf(
    NightExample(title = "Monday", what = "Caffeine, twice, and L-Theanine", doses = listOf(Taken("Caffeine", 200, CAFFEINE, 0.9), Taken("L-Theanine", 200, THEANINE, 0.7), Taken("Caffeine", 70, CAFFEINE, 0.6))),
    NightExample(title = "Tuesday", what = "Estradiol valerate and Caffeine", doses = listOf(Taken("Estradiol valerate", 300, listOf(90, 210, 480, 1140), 0.8), Taken("Caffeine", 150, CAFFEINE, 0.8))),
    NightExample(title = "Friday night", what = "Alcohol, twice, and Nicotine", doses = listOf(Taken("Alcohol", 130, ALCOHOL, 1.0), Taken("Nicotine", 90, listOf(10, 20, 35, 125), 0.6), Taken("Alcohol", 50, ALCOHOL, 0.7))),
    NightExample(title = "Sunday night", what = "Melatonin and L-Theanine", doses = listOf(Taken("L-Theanine", 120, THEANINE, 0.6), Taken("Melatonin", 60, listOf(12, 57, 147, 297), 0.9))),
)

/** Each substance keeps its colour from one session to the next. */
private val HUE = mapOf("Estradiol valerate" to 0, "Nicotine" to 1, "Caffeine" to 2, "Melatonin" to 3, "Alcohol" to 5, "L-Theanine" to 7)

/** One of them as a session's chart draws it, "now" partway through. The first is also the example
 *  the home screen's widget picker shows: never the reader's own journal. */
fun exampleDoses(now: Long, night: Int = 0): List<ChartDose> = NIGHTS[night].doses.mapIndexed { j, t ->
    ChartDose(
        id = "$night-$j",
        time = now - t.ago * 60_000L,
        course = Course(firstEffects = t.course[0].toDouble(), peakStart = t.course[1].toDouble(), peakEnd = t.course[2].toDouble(), over = t.course[3].toDouble(), afterEnd = null, total = null),
        strength = t.strength,
        group = t.name,
        label = tr(t.name),
        colorIndex = HUE.getValue(t.name),
        category = null,
        wording = Wording.Feel,
    )
}

/* The night on the chart fades out where it stands; once it has gone the
   next is drawn the way the journal draws a session: dots land, curves are
   inked left to right, "now" comes last. Drawn again each time the page is
   come back to. */
@Composable
fun JournalStage(active: Boolean) {
    val now = remember { System.currentTimeMillis() }
    val k = cycle(NIGHTS.size, 4200, active)
    var shown by remember { mutableIntStateOf(0) }
    var visit by remember { mutableIntStateOf(0) }
    val ink = remember { Animatable(1f) }
    LaunchedEffect(k) {
        if (shown == k) return@LaunchedEffect
        ink.animateTo(0f, tween(260))
        shown = k
        ink.snapTo(1f)
    }
    LaunchedEffect(active) { if (active) visit++ }
    val night = NIGHTS[shown]
    val doses = exampleDoses(now, shown)
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = ink.value }) {
        key(visit, shown) { SessionChart(doses, now, touch = false) }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SessionMark(night.doses.map { Tok.curves[HUE.getValue(it.name)] }.distinct(), 28.dp)
            Spacer(Modifier.width(6.dp))
            Column {
                T(tr(night.title), Type.smStrong)
                T(tr(night.what), Type.caption, m.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** What stays where: each line ticked in turn as the page is come to. */
@Composable
fun PrivateStage(active: Boolean) {
    val lines = listOf("No account needed", "Kept on this device", "Export it any time")
    Column(Modifier.fillMaxWidth(0.82f), horizontalAlignment = Alignment.CenterHorizontally) {
        Doodle("lock", 88.dp)
        Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            lines.forEachIndexed { n, line ->
                val tick = remember { Animatable(0f) }
                LaunchedEffect(active) {
                    if (!active) return@LaunchedEffect
                    tick.snapTo(0f)
                    delay(260L + n * 160L)
                    tick.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 320f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(22.dp).graphicsLayer { scaleX = tick.value; scaleY = tick.value }.background(m.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Glyph("check", 14.dp, m.onPrimaryContainer, stroke = 2.4f)
                    }
                    Spacer(Modifier.width(10.dp))
                    T(tr(line), Type.sm)
                }
            }
        }
    }
}
