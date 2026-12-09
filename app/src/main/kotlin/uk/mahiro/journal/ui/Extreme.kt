package uk.mahiro.journal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* An amount in the broken stretch of a dose scale breaks the screen it is
   on as well, the way a game does when the one who loves you has stopped
   being kind. The picture tears: bands of the page slip sideways, some of
   them soaked red, hard for the first half second and then again every few
   seconds. The page beats, twice a second apart, a heart's two strokes.
   And blood comes down from the top edge in square drops, as far as each
   one will go, and stays for as long as the amount does. Flat colour in
   whole steps throughout, the same grid as the pixel number. */

object Extreme {
    /** How many scales on screen hold an amount past where they break. */
    var held by mutableIntStateOf(0)
}

/** Called by a scale while its amount is in the broken stretch. */
@Composable
fun HoldsExtreme() {
    DisposableEffect(Unit) {
        Extreme.held++
        onDispose { Extreme.held-- }
    }
}

/** Dried rather than fresh: the Extreme crimson taken a third of the way to black. */
private fun blood(extreme: Color) = androidx.compose.ui.graphics.lerp(extreme, Color.Black, 0.34f)

private fun hash(a: Int, b: Int): Int {
    var x = a * 374761393 + b * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return (x xor (x ushr 16)) and 0x7fffffff
}

private const val FRAME = 65L // one held picture of a tear, in ms
private const val BURST = 8 // frames torn on the way in
private const val PULSE = 1000L // one heartbeat

/** Whether this frame of the clock is torn: the first eight, then two together every few seconds. */
private fun torn(frame: Int): Boolean {
    if (frame < BURST) return true
    val spell = frame / 44
    val at = 6 + hash(spell, 11) % 30
    return frame % 44 in at..at + 1
}

/** The heart's two strokes as how far the page swells, in thousandths. */
private fun stroke(ms: Long): Int = when (ms % PULSE) {
    in 0..69 -> 11
    in 70..139 -> 5
    in 250..319 -> 7
    in 320..389 -> 3
    else -> 0
}

@Composable
fun BreaksAtExtreme(content: @Composable () -> Unit) {
    val on = Extreme.held > 0
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(on) {
        if (!on) return@LaunchedEffect
        // Felt for the first three beats, then only seen.
        repeat(3) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(250)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            delay(PULSE - 250)
        }
    }
    // The blood draws back up when the amount leaves, quicker than it came.
    val there by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 1 else 220), label = "blood")
    var clock by remember { mutableLongStateOf(0L) }
    if (there > 0f) LaunchedEffect(Unit) {
        val from = withFrameNanos { it }
        while (true) withFrameNanos { clock = (it - from) / 1_000_000 }
    }
    val red = blood(c.tierExtreme)
    val ground = m.surfaceContainer
    val page = rememberGraphicsLayer()
    Box(
        Modifier.fillMaxSize().drawWithContent {
            if (there <= 0f) {
                drawContent()
                return@drawWithContent
            }
            val ms = clock
            val frame = (ms / FRAME).toInt()
            page.record {
                drawRect(ground)
                this@drawWithContent.drawContent()
            }
            val swell = if (on) 1f + stroke(ms) / 1000f else 1f
            scale(swell) { drawLayer(page) }
            if (on && torn(frame)) {
                tears(frame, hard = frame < BURST) { y, tall, slip, wet ->
                    clipRect(top = y, bottom = y + tall) {
                        translate(left = slip) {
                            drawLayer(page)
                            // A soaked band: the page still shows through, barely, on either ground.
                            if (wet) drawRect(red, alpha = 0.82f)
                        }
                    }
                }
            }
            bleed(red, ms, floor(there * 5) / 5)
        },
    ) { content() }
}

/** The bands of one torn frame: where each starts, how tall, how far it slips, and whether it comes up red. */
private inline fun DrawScope.tears(frame: Int, hard: Boolean, band: (y: Float, tall: Float, slip: Float, wet: Boolean) -> Unit) {
    val s = 1.dp.toPx()
    val count = if (hard) 5 + hash(frame, 1) % 3 else 2 + hash(frame, 1) % 3
    for (n in 0 until count) {
        val y = hash(frame, n * 5 + 2) % max(1, size.height.toInt())
        val tall = (4 + hash(frame, n * 5 + 3) % (if (hard) 54 else 30)) * s
        val far = 3 + hash(frame, n * 5 + 4) % (if (hard) 34 else 18)
        val slip = (if (hash(frame, n * 5 + 5) % 2 == 0) far else -far) * s
        band(y.toFloat(), tall, slip, hash(frame, n * 5 + 6) % 3 == 0)
    }
}

/** Blood from the top edge on a grid of square cells: a ragged line along the edge, and drops let down from it. */
private fun DrawScope.bleed(red: Color, ms: Long, shown: Float) {
    val cell = max(1f, 3.dp.toPx().roundToInt().toFloat())
    val columns = ceil(size.width / cell).toInt()
    fun cells(x: Int, from: Int, count: Int, wide: Int = 1) {
        if (count <= 0) return
        drawRect(red, Offset(x * cell, from * cell), Size(wide * cell, count * cell))
    }
    var i = 0
    while (i < columns) {
        // The line along the edge, one to three cells deep, there within a fifth of a second.
        val edge = min(1 + hash(i / 2, 21) % 3, 1 + (ms / 70).toInt())
        cells(i, 0, (edge * shown).roundToInt())
        if (hash(i, 22) % 7 == 0) {
            val wide = if (hash(i, 23) % 3 == 0) 2 else 1
            val reach = 8 + hash(i, 24) % 46
            val wait = hash(i, 25) % 1400
            val pace = 40 + hash(i, 26) % 110
            // A drop runs fast and slows as it thins: the last third takes as long again as the rest.
            val run = ((ms - wait).coerceAtLeast(0) / pace).toInt()
            val slowed = if (run <= reach * 2 / 3) run else reach * 2 / 3 + (run - reach * 2 / 3) / 3
            val length = (min(reach, slowed) * shown).roundToInt()
            if (length > 0) {
                cells(i, 0, edge + length, wide)
                // The bead at its end, a cell wider each side once there is enough to hang.
                if (length >= 5) cells(i - 1, edge + length - 2, 2, wide + 2)
                if (length >= 5) cells(i, edge + length, 1, wide)
            }
            i += wide
        }
        i++
    }
}
