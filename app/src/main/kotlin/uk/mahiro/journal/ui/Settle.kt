package uk.mahiro.journal.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.gen.Tok

/* Something taking its place does so where it stands: nothing comes up from
   below, floats or lifts, anywhere outside the intro. What arrives fades in;
   words that change fade out and the new ones fade in after them; a warning
   comes into focus as well. */

/** Fades in each time `key` becomes something new (and is not null), and on first showing if `first`. */
@Composable
fun Modifier.arrives(key: Any?, first: Boolean = false): Modifier {
    val t = remember { Animatable(if (first) 0f else 1f) }
    var shown by remember { mutableStateOf(key) }
    var begun by remember { mutableStateOf(false) }
    // Hidden from the frame the key changes, not from the frame after: what arrives is never seen standing before it fades in.
    val pending = key != null && (shown != key || (first && !begun))
    LaunchedEffect(key) {
        val run = key != null && (shown != key || (first && !begun))
        if (run) t.snapTo(0f)
        shown = key
        begun = true
        if (run) t.animateTo(1f, tween(360, easing = Tok.easeOut))
    }
    return graphicsLayer {
        val v = if (pending) 0f else t.value
        if (v < 1f) alpha = v
    }
}

/** Words changing in place: the old fade out, the new fade in after them. */
fun settleThrough(): ContentTransform = ContentTransform(
    fadeIn(tween(320, 90, Tok.easeOut)),
    fadeOut(tween(110)),
    sizeTransform = SizeTransform(clip = false),
)

/** For what an AnimatedContent or AnimatedVisibility shows: blurred as it enters or leaves, sharp once there. */
@Composable
fun AnimatedVisibilityScope.focusing(by: Dp = 5.dp): Modifier {
    val haze by transition.animateFloat({ tween(440, easing = Tok.easeOut) }, label = "focus") { if (it == EnterExitState.Visible) 0f else 1f }
    return Modifier.graphicsLayer {
        val r = by.toPx() * haze
        renderEffect = if (r > 0.6f) BlurEffect(r, r, TileMode.Decal) else null
    }
}
