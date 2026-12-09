package uk.mahiro.journal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.max

/* An amount in the broken stretch of a dose scale breaks the screen it is
   on as well: the page jolts once, a pixel or two and back in whole steps,
   and the scale's shards stand along all four edges for as long as the
   amount stays there, twitching on the same beats. Flat, and nothing is
   covered: the shards keep to the rim. */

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

private val JOLT = listOf(2 to -3, -2 to 2, 1 to -1, 0 to 0)

@Composable
fun BreaksAtExtreme(content: @Composable () -> Unit) {
    val on = Extreme.held > 0
    val haptics = LocalHapticFeedback.current
    var jolt by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(on) {
        if (!on) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        for (step in JOLT) {
            jolt = step
            delay(45)
        }
    }
    // The rim comes on as pixels do, in whole steps, and goes the same way, quicker.
    val there by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 300 else 160), label = "rim")
    var beat by remember { mutableLongStateOf(0L) }
    if (there > 0f) LaunchedEffect(Unit) {
        val from = withFrameNanos { it }
        while (true) withFrameNanos { beat = (it - from) / 1_000_000 }
    }
    val ink = c.tierExtreme
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = jolt.first.dp.toPx()
                translationY = jolt.second.dp.toPx()
            },
        ) { content() }
        if (there > 0f) Canvas(Modifier.fillMaxSize()) {
            val s = 1.dp.toPx()
            val shown = floor(there * 6) / 6
            val gap = 7 * s
            // One edge: shards every seven units along it, standing in from the rim. `at` turns a place
            // along the edge and a distance in from it into a point on the screen.
            fun edge(length: Float, deep: Float, salt: Int, at: (along: Float, inward: Float) -> Offset) {
                val count = (length / gap).toInt()
                for (i in 0..count) {
                    val k = i + salt
                    listOf(SHARDS[k % 14], SHARDS[(k * 3 + 5) % 14]).forEachIndexed { n, (h, lift, shift) ->
                        if (h == 0) return@forEachIndexed
                        val (jx, jy) = twitch(beat + ((k * 7 + n * 4) % 11) * 110L)
                        val along = i * gap + (shift + jx) * s + (if (n == 1) 2.5f * s else 0f)
                        val inward = max(0f, (lift + 4) * 0.5f * deep + jy) * s
                        val tall = (if (n == 0) h else max(3, h - 3)) * s * deep * shown
                        drawLine(ink.copy(alpha = shown * (if (n == 0) 1f else 0.55f)), at(along, inward), at(along, inward + tall), 1.5f * s, StrokeCap.Butt)
                    }
                }
            }
            val w = size.width
            val h = size.height
            // The sides stand deeper than the top and bottom, which keep clear of the clock and the bar's handle.
            edge(h, 0.7f, 0) { along, inward -> Offset(inward, along) }
            edge(h, 0.7f, 5) { along, inward -> Offset(w - inward, along) }
            edge(w, 0.3f, 9) { along, inward -> Offset(along, inward) }
            edge(w, 0.3f, 3) { along, inward -> Offset(along, h - inward) }
        }
    }
}
