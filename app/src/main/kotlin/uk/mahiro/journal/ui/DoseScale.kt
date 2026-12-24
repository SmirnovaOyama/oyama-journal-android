package uk.mahiro.journal.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.BAND_ORDER
import uk.mahiro.journal.core.DoseModel
import uk.mahiro.journal.core.DoseRow
import uk.mahiro.journal.core.LabelDoses
import uk.mahiro.journal.core.Wording
import uk.mahiro.journal.core.bandOf
import uk.mahiro.journal.core.dataText
import uk.mahiro.journal.core.doseModel
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.isRecreational
import uk.mahiro.journal.core.labelPlace
import uk.mahiro.journal.core.lastLevel
import uk.mahiro.journal.core.levelsEnd
import uk.mahiro.journal.core.phraseList
import uk.mahiro.journal.core.stepped
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.unitText
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.gen.Palette
import uk.mahiro.journal.gen.Tok
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/* The site's dose scale: a rail of ticks from the least a route's doses say
   to the most, logarithmic, coloured by level; one taller tick is the
   amount being read, its level named above it. Past where Extreme begins
   the ticks break into shards. Tap the rail or carry the tick along it. */

class BandWords(val label: String, val says: String)

val BAND_WORDS = mapOf(
    "below" to BandWords(label = "Below threshold", says = "Most people feel little or nothing at this amount."),
    // Where the source's own levels stop short (core/Dose.kt).
    "under" to BandWords(label = "Below the source’s levels", says = "The source gives no level below Common."),
    "over" to BandWords(label = "Above the source’s levels", says = "The source gives no level above {0}. That doesn’t mean a larger amount is safe."),
    "threshold" to BandWords(label = "Threshold", says = "The first effects can just be felt."),
    "light" to BandWords(label = "Light", says = "Noticeable but easy to manage. A good place to start, especially with a new batch."),
    "common" to BandWords(label = "Common", says = "The full, typical effect for most people."),
    "strong" to BandWords(label = "Strong", says = "Intense. Side effects become more likely and harder to handle."),
    "heavy" to BandWords(label = "Heavy", says = "Overwhelming for most people, and the risk of serious harm climbs steeply."),
    "extreme" to BandWords(label = "Extreme", says = "Effects may become impossible to control, with severe adverse reactions that can threaten life."),
)

private val SUGAR_SAYS = mapOf(
    "below" to "Too little to lift blood sugar much.",
    "light" to "A small lift in blood sugar, as from a few sweets.",
    "common" to "What a low blood sugar is treated with: 15 to 20 g, then check again after 15 minutes.",
    "strong" to "More than a low needs: blood sugar rises higher, then falls back.",
    "heavy" to "As much as a glucose tolerance test gives (75 g) or more: blood sugar climbs high, more so with diabetes.",
)

/** Where an amount is against a label's doses, on a row that has those and no levels. */
private val LABEL_PLACES = mapOf("less" to "Below the label’s dose", "dose" to "The label’s dose", "more" to "Above the label’s dose")

private fun bandName(b: String) = tr(BAND_WORDS.getValue(b).label)

/** What an amount in this band is like: in the row's own words where it has them. */
private fun bandSays(row: DoseRow, b: String, sugar: Boolean): String = when (b) {
    "over" -> tr(BAND_WORDS.getValue(b).says, bandName(lastLevel(row) ?: "common"))
    "under", "extreme", "threshold" -> tr(BAND_WORDS.getValue(b).says)
    else -> row.says?.get(b)?.let(::dataText) ?: tr(SUGAR_SAYS[b].takeIf { sugar } ?: BAND_WORDS.getValue(b).says)
}

/** The scale's ticks: each level's run in its colour, plain past the last where the source has none above
 *  Common. A label's doses have no levels, only the ordinary amount, in the accent. */
private fun zonesOf(model: DoseModel, p: Palette): List<Zone> {
    if (model.row.label != null) return model.seg["common"]?.let { listOf(Zone(it.first, p.accentInk), Zone(it.second * 1.0001, p.textMuted)) } ?: emptyList()
    return BAND_ORDER.mapNotNull { b -> model.seg[b]?.let { Zone(it.first, tierColor(p, b)) } } + listOfNotNull(levelsEnd(model.row)?.let { Zone(it, p.borderStrong) })
}

private const val EXTREME_WARNING =
    "Too little is known to judge the risk of an amount this large, and taking it is strongly advised against. If it is taken all the same, do not be alone. If it has already been taken, get emergency help at once for confusion, seizures, trouble breathing or chest pain."

fun tierColor(p: Palette, band: String): Color = when (band) {
    "threshold" -> p.tierThreshold
    "light" -> p.tierLight
    "common" -> p.tierCommon
    "strong" -> p.tierStrong
    "heavy" -> p.tierHeavy
    "extreme" -> p.tierExtreme
    "over" -> p.text
    else -> p.textMuted
}

/** [height, lift, shift] of each broken tick, as the site's LevelRail has them. */
internal val SHARDS = listOf(
    intArrayOf(9, 0, 0), intArrayOf(5, 7, 1), intArrayOf(13, -3, 0), intArrayOf(0, 0, 0), intArrayOf(4, 11, -1), intArrayOf(11, 2, 1), intArrayOf(6, -4, 0),
    intArrayOf(15, 4, 0), intArrayOf(3, 1, 2), intArrayOf(0, 0, 0), intArrayOf(8, 9, -1), intArrayOf(12, -2, 0), intArrayOf(4, 5, 1), intArrayOf(10, 0, -1),
)

class Zone(val from: Double, val color: Color)

@Composable
fun LevelRail(
    value: Double,
    band: Pair<Double, Double>,
    domain: Pair<Double, Double>,
    label: String,
    tone: Color,
    zones: List<Zone>,
    breakFrom: Double?,
    follow: Boolean,
    modifier: Modifier = Modifier,
    said: String = "",
    /** The range's two ends as written, when the rail isn't on the amount's own scale. */
    marks: Pair<String, String>? = null,
    /** Off: only shown, and a finger on it is left to whatever is under it. */
    touch: Boolean = true,
    /** Off: the caller moves the scale itself, frame by frame. On, a new scale (another route) is glided to. */
    glide: Boolean = true,
    /** Off: no amount yet. The scale is drawn with nothing read off it. */
    shown: Boolean = true,
    /** Off: a touch counts once it is a tap or a carry sideways, so a page scrolled from here changes nothing (a form). */
    eager: Boolean = true,
    onPress: (fraction: Float) -> Unit,
    onCarry: (fraction: Float) -> Unit,
    onLift: () -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val llo = log10(domain.first)
    val lhi = log10(domain.second)
    fun at(v: Double) = ((log10(max(v, domain.first)) - llo) / (lhi - llo)).coerceIn(0.0, 1.0).toFloat()
    // The tick glides to where it was tapped; under a finger it just follows.
    val spot = remember { Animatable(at(value)) }
    LaunchedEffect(value, follow) { if (follow) spot.snapTo(at(value)) else spot.animateTo(at(value), Motion.settle()) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1300f, tween(1300, easing = LinearEasing)) }
    // Another scale (a route's own doses): the range, each level's start and the break glide to where they now are,
    // so the ticks change colour in a sweep, and the two numbers under the range give way to the new ones.
    @Composable
    fun eased(target: Float, label: String) = if (glide) animateFloatAsState(target, Motion.settle(), label = label).value else target
    val lowAt = eased(at(band.first), "low")
    val highAt = eased(at(band.second), "high")
    val breakAt0 = eased(breakFrom?.let { at(it) } ?: 1.5f, "break")
    val zoneAt = zones.mapIndexed { i, z -> key(i) { eased(at(z.from), "zone") } }
    val ink = if (glide) animateColorAsState(tone, tween(240), label = "tone").value else tone
    val ends = marks ?: (fmtAmount(band.first) to fmtAmount(band.second))
    var endsShown by remember { mutableStateOf(ends) }
    val endsIn = remember { Animatable(1f) }
    if (glide) LaunchedEffect(ends) {
        if (ends != endsShown) {
            endsIn.animateTo(0f, tween(110))
            endsShown = ends
        }
        endsIn.animateTo(1f, tween(260))
    }
    val written = if (glide) endsShown else ends
    val there by animateFloatAsState(if (shown) 1f else 0f, tween(220), label = "there")
    val muted = m.onSurfaceVariant
    val rest = c.textMuted
    val live = breakFrom != null && value >= breakFrom && shown
    // With the amount in the broken stretch its shards twitch: a pixel or two out of place and back, in whole steps, each on its own beat.
    var beat by remember { mutableLongStateOf(0L) }
    if (live) HoldsExtreme()
    if (live) LaunchedEffect(Unit) {
        val from = withFrameNanos { it }
        while (true) withFrameNanos { beat = (it - from) / 1_000_000 }
    }
    val small = Type.caption
    // The newest of each: the gesture below outlives the composition it began in.
    val press by rememberUpdatedState(onPress)
    val carry by rememberUpdatedState(onCarry)
    val lift by rememberUpdatedState(onLift)
    Canvas(
        modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = said }.pointerInput(touch, eager) {
            if (!touch) return@pointerInput
            awaitEachGesture {
                val s = 1.dp.toPx()
                fun fraction(x: Float) = ((x - s) / max(1f, size.width - 2 * s)).coerceIn(0f, 1f)
                val down = awaitFirstDown(requireUnconsumed = false)
                if (eager) press(fraction(down.position.x))
                var sideways = false
                var tapped = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        tapped = !sideways && !change.isConsumed
                        break
                    }
                    if (!sideways) {
                        val dx = abs(change.position.x - down.position.x)
                        val dy = abs(change.position.y - down.position.y)
                        if (change.isConsumed || (dy > viewConfiguration.touchSlop && dy >= dx)) break
                        if (dx > viewConfiguration.touchSlop) sideways = true
                    }
                    if (sideways) {
                        change.consume()
                        carry(fraction(change.position.x))
                    }
                }
                if (!eager && tapped) press(fraction(down.position.x))
                lift()
            }
        },
    ) {
        val s = 1.dp.toPx()
        val w = size.width
        val count = (w / s / 7).roundToInt().coerceIn(24, 96)
        val last = count - 1
        val pos = spot.value * last
        val bandL = ceil(lowAt * last - 1e-3f).toInt()
        val bandR = floor(highAt * last + 1e-3f).toInt()
        val breakAt = ceil(breakAt0 * last - 1e-3f).toInt()
        val starts = zones.mapIndexed { i, z -> ceil((zoneAt.getOrNull(i) ?: at(z.from)) * last - 1e-3f).toInt() to z.color }
        fun tickX(i: Float) = s + i / last * (w - 2 * s)
        val baseline = 20 * s + 18 * s

        for (i in 0..last) {
            val colour = starts.lastOrNull { i >= it.first }?.second ?: rest
            val reached = if (i <= pos) 0.4f + 0.6f * there else 0.4f
            val grown = Tok.easeOut.transform(((grow.value - i * 7) / 420f).coerceIn(0f, 1f))
            val x = tickX(i.toFloat())
            if (i >= breakAt) {
                // Past Extreme the scale breaks: two shards where a tick stood.
                val pair = listOf(SHARDS[i % 14], SHARDS[(i * 3 + 5) % 14])
                val k = i - breakAt
                pair.forEachIndexed { n, (h, lift, shift) ->
                    if (h == 0) return@forEachIndexed
                    val (jx, jy) = if (live) twitch(beat + ((k * 7 + n * 4) % 11) * 110L) else STILL
                    val tall = (if (n == 0) h else max(3, h - 3)) * s * grown
                    val sx = x + (shift + jx) * s + (if (n == 1) 2.5f * s else 0f)
                    val bottom = baseline - (lift - jy) * s
                    drawLine(colour.copy(alpha = reached * (if (n == 0) 1f else 0.55f)), Offset(sx, bottom), Offset(sx, bottom - tall), 1.5f * s, StrokeCap.Butt)
                }
            } else {
                val tall = (if (i in bandL..bandR) 11 else 8) * s * grown
                drawLine(colour.copy(alpha = reached), Offset(x, baseline - 0.75f * s), Offset(x, baseline - tall + 0.75f * s), 1.5f * s, StrokeCap.Round)
            }
        }

        // The amount being read: one taller tick, and its level named above it.
        val rx = tickX(pos)
        val tall = (if (live) 24 else 18) * s
        if (live) drawRect(ink, Offset(rx - 1.5f * s, baseline - tall), Size(3 * s, tall), alpha = there)
        else drawRoundRect(ink, Offset(rx - 1.5f * s, baseline - tall), Size(3 * s, tall), CornerRadius(1.5f * s), alpha = there)
        val name = measurer.measure(label, small.copy(color = ink, fontWeight = FontWeight.SemiBold))
        val named = (grow.value / 300f).coerceIn(0f, 1f) * there
        drawText(name, topLeft = Offset(spot.value * (w - name.size.width), (if (live) -4 * s else 0f) + (20 * s - name.size.height) / 2 - 2 * s), alpha = named)

        // The common range's two ends, under their ticks.
        val number = small.tabular.copy(color = muted, fontWeight = FontWeight.Medium)
        val lowText = measurer.measure(written.first, number)
        val highText = measurer.measure(written.second, number)
        val inked = endsIn.value
        val y = baseline + 3 * s
        val close = bandR - bandL < 7
        val lx = tickX(bandL.toFloat())
        val hx = tickX(bandR.toFloat())
        if (band.first == band.second) {
            drawText(lowText, topLeft = Offset((lx - lowText.size.width / 2f).coerceIn(0f, w - lowText.size.width), y), alpha = inked)
        } else {
            drawText(lowText, topLeft = Offset((if (close) lx - lowText.size.width else lx - lowText.size.width / 2f).coerceIn(0f, w - lowText.size.width), y), alpha = inked)
            drawText(highText, topLeft = Offset((if (close) hx + 2 * s else hx - highText.size.width / 2f).coerceIn(0f, w - highText.size.width), y), alpha = inked)
        }
    }
}

/**
 * Where an amount falls on a route's scale, in a form: the rail, what an
 * amount at that level is like, and what one this large is met with. `value`
 * is in the row's own unit, or null while nothing is written. With `onPick`
 * the rail sets the amount; without, it is only read. `quiet` keeps the
 * words for the levels that want care (several rails in one list). On a row
 * with a label's doses the rail only names where the amount is against them.
 */
@Composable
fun AmountRail(
    row: DoseRow,
    value: Double?,
    modifier: Modifier = Modifier,
    sugar: Boolean = false,
    quiet: Boolean = false,
    onPick: ((Double) -> Unit)? = null,
) {
    val model = remember(row, sugar) { doseModel(row, sugar) }
    var follow by remember { mutableStateOf(false) }
    val palette = c
    val at = value ?: model.initial
    // Null where the row has a label's doses, which have no levels.
    val band = if (row.label == null) bandOf(model, at) else null
    val llo = log10(model.domain.first)
    val lhi = log10(model.domain.second)
    fun valueAt(p: Float): Double = stepped(model, 10.0.pow(llo + p * (lhi - llo)))
    val unit = unitText(row.unit)
    val rx = row.prescribed
    val most = rx?.single ?: rx?.daily
    val extremeInk = lerp(palette.tierExtreme, m.onSurface, 0.1f)
    Column(modifier) {
        LevelRail(
            value = at,
            band = model.seg["common"] ?: (model.start to model.start),
            domain = model.domain,
            label = if (band != null) bandName(band) else labelPlace(row, at)?.let { tr(LABEL_PLACES.getValue(it)) } ?: "",
            tone = if (band != null) tierColor(palette, band) else palette.text,
            zones = zonesOf(model, palette),
            breakFrom = model.extreme,
            follow = follow,
            said = tr("Amount in {0}", unit),
            touch = onPick != null,
            shown = value != null,
            eager = false,
            onPress = {
                follow = false
                onPick?.invoke(valueAt(it))
            },
            onCarry = {
                follow = true
                onPick?.invoke(valueAt(it))
            },
            onLift = { follow = false },
        )
        // What this amount is like, once there is one.
        val over = value != null && band != "extreme" && most != null && value > most
        val told = when {
            value == null || band == null -> null
            quiet && band !in CARE && !over -> null
            else -> band to over
        }
        AnimatedContent(told, transitionSpec = { settleThrough() }, label = "says") { now ->
            if (now != null) Column(focusing().padding(top = 8.dp)) {
                val (b, above) = now
                if (above) T(tr(if (rx?.otc == true) "Above the label’s dose." else "Above the prescribed dose."), Type.sm)
                if (!quiet || b in CARE) {
                    T(bandSays(row, b, sugar), if (b == "extreme") Type.smStrong else Type.sm, if (b == "extreme") extremeInk else m.onSurfaceVariant)
                }
            }
        }
        Unfolding(value != null && band == "extreme") {
            Advisories(listOf(Advice(tr(EXTREME_WARNING), label = tr("Warning"))), focusing().padding(top = 8.dp), tone = palette.tierExtreme)
        }
    }
}

/** The bands that are said even where the rest are left out. */
private val CARE = listOf("heavy", "extreme", "over")

/** Room made for a warning, which comes into focus in it: nothing slides or is wiped open. */
@Composable
private fun Unfolding(open: Boolean, content: @Composable AnimatedVisibilityScope.() -> Unit) {
    AnimatedVisibility(
        open,
        enter = expandVertically(Motion.spatial(), expandFrom = Alignment.Top, clip = false) + fadeIn(tween(320, 90, Tok.easeOut)),
        exit = shrinkVertically(Motion.spatialFast(), shrinkTowards = Alignment.Top, clip = false) + fadeOut(tween(110)),
        content = content,
    )
}

private val STILL = 0 to 0

/** Where a shard is at `ms` into its twitch (the site's shard-twitch: 1.2 s, held between its marks). */
internal fun twitch(ms: Long): Pair<Int, Int> = when ((ms % 1200) * 100 / 1200) {
    in 12..23 -> 1 to -2
    in 55..66 -> -1 to 2
    in 67..78 -> 0 to -1
    else -> STILL
}

/** A route's doses: an amount to read off, what that amount is like, and each level's range, or a label's doses in its own terms. */
@Composable
fun DoseRuler(
    row: DoseRow,
    label: String,
    wording: Wording,
    modifier: Modifier = Modifier,
    aside: (Double) -> String? = { null },
    onPick: (Double) -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
) {
    val sugar = wording == Wording.Sugar
    val model = remember(row, sugar) { doseModel(row, sugar) }
    var value by remember(model) { mutableDoubleStateOf(model.initial) }
    var rising by remember { mutableStateOf(true) }
    var follow by remember { mutableStateOf(false) }
    fun set(next: Double) {
        if (next == value) return
        rising = next > value
        value = next
    }
    LaunchedEffect(value) { onPick(value) }
    val palette = c
    // Null where the row has a label's doses: an amount is only below them, within them or above.
    val band = if (row.label == null) bandOf(model, value) else null
    val tone = if (band != null) tierColor(palette, band) else palette.text
    val unit = unitText(row.unit)
    val rx = row.prescribed
    val most = rx?.single ?: rx?.daily
    val aboveLine = tr(if (rx?.otc == true) "Above the label’s dose." else "Above the prescribed dose.")
    val llo = log10(model.domain.first)
    val lhi = log10(model.domain.second)
    fun valueAt(p: Float): Double = stepped(model, 10.0.pow(llo + p * (lhi - llo)))
    val common = model.seg["common"] ?: (model.start to model.start)
    val zones = zonesOf(model, palette)
    val extremeInk = lerp(palette.tierExtreme, m.onSurface, 0.1f)
    val shownNumber = String.format(Locale.ROOT, "%.${model.decimals}f", value)

    Column(modifier) {
        if (label.isNotEmpty()) T(label, Type.xsStrong, m.onSurfaceVariant)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // At Extreme the amount is set in pixels, as the scale under it is: the same height, on the same line.
            if (band == "extreme") PixelNumber(shownNumber, Type.number, extremeInk)
            else RollingNumber(shownNumber, Type.number, m.onSurface, follow)
            T(unit, Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 3.dp))
            aside(value)?.let { T(it, Type.caption.tabular, m.onSurfaceVariant, Modifier.padding(start = 4.dp, bottom = 4.dp)) }
        }
        LevelRail(
            value = value,
            band = common,
            domain = model.domain,
            label = if (band != null) bandName(band) else labelPlace(row, value)?.let { tr(LABEL_PLACES.getValue(it)) } ?: "",
            tone = tone,
            zones = zones,
            breakFrom = model.extreme,
            follow = follow,
            modifier = Modifier.padding(top = 2.dp),
            said = tr("Amount in {0}", unit),
            onPress = {
                follow = false
                set(valueAt(it))
            },
            onCarry = {
                follow = true
                set(valueAt(it))
            },
            onLift = { follow = false },
        )
        // What this amount is like. The words change in place, the rows under them stay where they are.
        val over = band != "extreme" && most != null && value > most
        if (band != null) AnimatedContent(
            targetState = band to over,
            transitionSpec = { settleThrough() },
            modifier = Modifier.padding(top = 12.dp).heightIn(min = 44.dp),
            label = "says",
        ) { (b, above) ->
            Column(focusing()) {
                if (above) T(aboveLine, Type.sm)
                T(bandSays(row, b, sugar), if (b == "extreme") Type.smStrong else Type.sm, if (b == "extreme") extremeInk else m.onSurfaceVariant)
            }
        }
        row.label?.let { label -> LabelUses(label, Modifier.padding(top = 12.dp)) { set(stepped(model, it)) } }
        if (band != null) Column(Modifier.padding(top = 4.dp)) {
            for (b in BAND_ORDER) {
                val seg = model.seg[b] ?: continue
                val text = when {
                    model.extreme != null && b == "heavy" -> "${fmtAmount(seg.first)}–${fmtAmount(model.extreme)} $unit"
                    b == "extreme" -> model.extreme?.let { "${fmtAmount(it)} $unit+" }
                    b == "threshold" -> "${fmtAmount(seg.first)}–${fmtAmount(seg.second)} $unit"
                    else -> when (b) {
                        "light" -> row.light
                        "common" -> row.common
                        "strong" -> row.strong
                        else -> row.heavy
                    }
                } ?: continue
                val here = band == b
                val colour = tierColor(palette, b)
                val wash by animateFloatAsState(if (here) 1f else 0f, Motion.spatial(), label = "wash")
                Surface(
                    onClick = { set(stepped(model, if (b == "heavy" || b == "extreme") seg.first else (seg.first + seg.second) / 2)) },
                    color = Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier
                            .drawBehind {
                                // The level's own colour: a spine down the left, and a wash that wipes out from it when the amount is here.
                                if (wash > 0f) drawRect(colour.copy(alpha = 0.14f), Offset(1.dp.toPx(), 0f), Size((size.width - 1.dp.toPx()) * wash.coerceIn(0f, 1f), size.height))
                                drawRoundRect(colour, Offset(0f, 6.dp.toPx()), Size(3.dp.toPx(), size.height - 12.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                            }
                            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            T(bandName(b), if (here) Type.smStrong else Type.sm, if (here) m.onSurface else m.onSurfaceVariant)
                            val line = if (b != "extreme" && most != null && seg.first >= most)
                                tr(if (rx?.otc == true) "{0}, above the label’s dose" else "{0}, above the prescribed dose", text)
                            else text
                            T(line, Type.caption.tabular, m.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Unfolding(band == "extreme") {
            Advisories(listOf(Advice(tr(EXTREME_WARNING), label = tr("Warning"))), focusing().padding(top = 8.dp, bottom = 8.dp), tone = palette.tierExtreme)
        }
        if (row.threshold != null && model.seg["threshold"] == null) {
            T(tr("Threshold {0}: below it most people feel little.", row.threshold), Type.caption, m.onSurfaceVariant, Modifier.padding(vertical = 6.dp))
        }
        if (isRecreational(row.source)) {
            val gap = if (Words.isZh) "" else " "
            fun amount(n: Double) = "${fmtAmount(n)} $unit"
            val line = buildString {
                // A row that words its own levels isn't one taken for a high (naloxone by mouth).
                append(tr(if (row.says != null) "These levels are from {0}." else "These levels are from {0}: amounts taken recreationally.", row.source ?: ""))
                row.filled?.takeIf { it.isNotEmpty() }?.let {
                    append(gap + tr("{0} has no amount for {1}, so Oyama works it out from the levels it does give.", row.source ?: "", phraseList(it.map(::bandName))))
                }
                if (model.extreme != null) append(gap + tr("Extreme is a level Oyama adds for harm reduction. The source has none: here it begins at twice where Heavy does."))
                if (rx != null) {
                    append(gap)
                    append(
                        if (rx.single != null && rx.daily != null && rx.single != rx.daily) tr("Its label gives at most {0} at a time and {1} a day.", amount(rx.single), amount(rx.daily))
                        else if (rx.daily != null) tr("Its label gives at most {0} a day.", amount(rx.daily))
                        else tr("Its label gives at most {0} at a time.", amount(rx.single ?: 0.0)),
                    )
                    if (rx.note != null) append(gap + dataText(rx.note))
                }
            }
            T(line, Type.caption, m.onSurfaceVariant, Modifier.padding(vertical = 6.dp))
            if (rx != null) Cite(listOf(dataText(rx.source) to rx.url.ifEmpty { null }), Modifier.padding(bottom = 4.dp))
        }
        if (footer != null) Box(Modifier.padding(top = 6.dp)) { footer() }
    }
}

/** A label's doses in its own terms, each set on the scale at a press, then what it says of taking more, and where it is. */
@Composable
private fun LabelUses(label: LabelDoses, modifier: Modifier = Modifier, onPick: (Double) -> Unit) {
    Column(modifier) {
        for (use in label.uses) {
            Surface(onClick = { onPick((use.low + use.high) / 2) }, color = Color.Transparent, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    T(dataText(use.name), Type.sm)
                    T(dataText(use.says), Type.sm, m.onSurfaceVariant)
                }
            }
        }
        label.note?.let { T(dataText(it), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 6.dp)) }
        Cite(label.sources.map { dataText(it.name) to it.url.ifEmpty { null } }, Modifier.padding(bottom = 6.dp))
    }
}
