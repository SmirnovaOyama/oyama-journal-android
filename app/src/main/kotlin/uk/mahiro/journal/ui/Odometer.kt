package uk.mahiro.journal.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Words
import java.text.DecimalFormatSymbols
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/* A number set on reels that roll as one (components/Odometer.tsx).

   When the number changes, every place rolls to its new digit together: the
   same start, the same time, the same easing, each the short way round in
   the direction the number went (up rolls up, down rolls down), with a
   vertical blur while it moves fast, as a thing moving is seen. A change
   that comes mid-roll carries on from wherever the reels are. A place that
   comes or goes (9 to 24, 100 to 9) opens or folds in that same motion, so
   what follows the number slides with it.

   Each place is a window one digit tall onto two stacked digits, the one at
   the reel's position and the next, moved by the fraction in between. */

private const val PLACES = 9

private class Reel(at: Float, open: Float) {
    /** Where the reel is, in digits: 3.5 is halfway from 3 to 4. */
    var pos by mutableFloatStateOf(at)
    /** How open the place is, 0 (folded) to 1. */
    var vis by mutableFloatStateOf(open)
    /** How fast it is turning, in digits a millisecond. */
    var speed by mutableFloatStateOf(0f)
    var from = at
    var to = at
    var visFrom = open
    var visTo = open
}

private fun mod10(v: Float) = ((v % 10f) + 10f) % 10f

/**
 * `value` to `decimals` places, on reels. `instant` shows each change at once
 * (a number under a finger); `gentle` eases in as well as out, for a number
 * that changes by itself.
 */
@Composable
fun Odometer(
    value: Double,
    decimals: Int,
    style: TextStyle,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    instant: Boolean = false,
    rollMs: Int = 380,
    gentle: Boolean = false,
) {
    val scaled = max(0L, (value * 10.0.pow(decimals)).roundToLong())
    fun digit(k: Int, n: Long) = (n / 10.0.pow(k).toLong() % 10).toFloat()
    fun open(k: Int, n: Long) = if (k <= decimals || n / 10.0.pow(k).toLong() > 0) 1f else 0f
    val reels = remember(decimals) { List(PLACES) { k -> Reel(digit(k, scaled), open(k, scaled)) } }
    val shown = remember(decimals) { longArrayOf(scaled) }

    LaunchedEffect(scaled, instant, decimals) {
        val was = shown[0]
        shown[0] = scaled
        if (instant) {
            reels.forEachIndexed { k, r ->
                r.pos = digit(k, scaled); r.vis = open(k, scaled); r.speed = 0f
                r.from = r.pos; r.to = r.pos; r.visFrom = r.vis; r.visTo = r.vis
            }
            return@LaunchedEffect
        }
        if (was == scaled && reels.all { it.pos == it.to && it.speed == 0f }) return@LaunchedEffect
        val up = scaled >= was
        reels.forEachIndexed { k, r ->
            val d = digit(k, scaled)
            val delta = if (up) mod10(d - r.pos) else -mod10(r.pos - d)
            r.from = r.pos
            r.to = r.pos + if (abs(delta) < 1e-4f || abs(abs(delta) - 10f) < 1e-4f) 0f else delta
            r.visFrom = r.vis
            r.visTo = open(k, scaled)
        }
        val t0 = withFrameNanos { it }
        while (true) {
            val t = ((withFrameNanos { it } - t0) / 1e6f / rollMs).coerceIn(0f, 1f)
            // Out: off at once, slowing into place. Gentle: slow in as well.
            val e = if (gentle) (if (t < 0.5f) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2) else 1 - (1 - t).pow(3)
            val rate = (if (gentle) (if (t < 0.5f) 12 * t * t else 3 * (-2 * t + 2).pow(2)) else 3 * (1 - t).pow(2)) / rollMs
            for (r in reels) {
                if (t >= 1f) {
                    r.pos = mod10(r.to.roundToInt().toFloat()); r.from = r.pos; r.to = r.pos
                    r.vis = r.visTo; r.visFrom = r.vis; r.speed = 0f
                } else {
                    r.pos = r.from + (r.to - r.from) * e
                    r.vis = r.visFrom + (r.visTo - r.visFrom) * e
                    r.speed = abs(r.to - r.from) * rate
                }
            }
            if (t >= 1f) break
        }
    }

    val measurer = rememberTextMeasurer()
    val cell = remember(style) { measurer.measure("0", style).size }
    val tall = with(LocalDensity.current) { cell.height.toDp() }
    // The most a digit is smeared: enough to read as motion, never enough to lose the digit.
    val most = with(LocalDensity.current) { max(1.6.dp.toPx(), cell.height * 0.045f) }
    val point = remember(Words.locale) { DecimalFormatSymbols.getInstance(Words.locale).decimalSeparator.toString() }
    val said = "%.${decimals}f".format(Words.locale, value)
    Row(modifier.clearAndSetSemantics { contentDescription = said }, verticalAlignment = Alignment.Bottom) {
        for (k in PLACES - 1 downTo 0) {
            val r = reels[k]
            val base by remember(r) { derivedStateOf { floor(r.pos + 1e-4f).toInt() } }
            Box(
                Modifier
                    // A place folding away or opening: as wide as it is open.
                    .layout { measurable, constraints ->
                        val p = measurable.measure(constraints)
                        layout((p.width * r.vis).roundToInt(), p.height) { p.place(0, 0) }
                    }
                    .height(tall)
                    .clipToBounds()
                    .graphicsLayer { alpha = r.vis },
            ) {
                Column(
                    Modifier.wrapContentHeight(Alignment.Top, unbounded = true).graphicsLayer {
                        translationY = -(r.pos - floor(r.pos + 1e-4f)).coerceAtLeast(0f) * cell.height
                        // How far the digits move in a frame, smeared along the way they move.
                        val smear = min(most, r.speed * 16.7f * cell.height * 0.16f)
                        renderEffect = if (smear > 0.6f) BlurEffect(0f, smear, TileMode.Decal) else null
                    },
                ) {
                    T(((base % 10 + 10) % 10).toString(), style, color, Modifier.height(tall), maxLines = 1)
                    T((((base + 1) % 10 + 10) % 10).toString(), style, color, Modifier.height(tall), maxLines = 1)
                }
            }
            if (k == decimals && decimals > 0) T(point, style, color, Modifier.height(tall), maxLines = 1)
        }
    }
}
