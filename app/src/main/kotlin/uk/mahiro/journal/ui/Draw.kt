package uk.mahiro.journal.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Drawing
import uk.mahiro.journal.gen.DEEP
import uk.mahiro.journal.gen.DOODLES
import uk.mahiro.journal.gen.GLYPHS
import uk.mahiro.journal.gen.INK
import uk.mahiro.journal.gen.NONE
import uk.mahiro.journal.gen.SHADE
import uk.mahiro.journal.gen.TINT
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.gen.WASH
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/* The site's drawings, in its own ink: the line icons (icons/glyphs.ts, a
   24-unit grid), the washed doodles (Doodle.tsx, 40 units), and a
   substance's structure as lib/molsvg.ts draws it. Path data comes from the
   site's sources (gen/Drawings.kt, assets/mol); here it is only inked. */

private val parsed = java.util.concurrent.ConcurrentHashMap<String, Path>()
private fun pathOf(d: String): Path = parsed.getOrPut(d) { PathParser().parsePathString(d).toPath() }

private fun pen(width: Float) = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/* A session's mark (components/SessionMark.tsx): what was taken, as a solid
   disc in each substance's colour, the first on the left. Two or three sit in
   a row, each tucked a little under the next; four or more sit round the
   centre as a pinwheel, each under one neighbour and over the other. A thin
   cut of the ground's own colour keeps each disc's edge clear where they meet. */
@Composable
fun SessionMark(colors: List<Color>, size: Dp = 28.dp, modifier: Modifier = Modifier, ground: Color = m.surface) {
    val none = m.outlineVariant
    Canvas(modifier.size(size)) {
        val box = this.size.width
        val shown = colors.take(10).ifEmpty { listOf(none) }
        val n = shown.size
        val wheel = n >= 4
        val mid = box / 2f
        val gap = box * 1.5f / 28f
        val chord = if (n == 4) 1.55f else 1.6f
        val sine = sin(PI / max(n, 2)).toFloat()
        val fit = (mid - gap - 0.5f) / (1 + chord / (2 * sine))
        val r = when {
            n == 1 -> box * 0.21f
            n == 2 -> box * 0.19f
            wheel -> min(box * 0.18f, fit)
            else -> box * 0.18f
        }
        val round = r * chord / (2 * sine)
        val a0 = (if (n == 4) -0.75 else -0.5) * PI
        val step = r * 1.3f
        val at = List(n) { k ->
            if (!wheel) Offset(mid - (n - 1) * step / 2 + k * step, mid)
            else (a0 + k * 2 * PI / n).let { a -> Offset(mid + round * cos(a).toFloat(), mid + round * sin(a).toFloat()) }
        }
        fun disc(k: Int, cut: Boolean) {
            if (cut) drawCircle(ground, r + gap, at[k])
            drawCircle(shown[k], r, at[k])
        }
        for (k in 0 until n) disc(k, k > 0)
        if (wheel) {
            // The first disc's half that meets the last, drawn again over the last.
            val ux = (at[0].x - mid) / round
            val uy = (at[0].y - mid) / round
            val side = sign(ux * (at[n - 1].y - mid) - uy * (at[n - 1].x - mid))
            val px = -uy * side * box
            val py = ux * side * box
            val half = Path().apply {
                moveTo(mid - ux * box, mid - uy * box)
                lineTo(mid + ux * box, mid + uy * box)
                lineTo(mid + ux * box + px, mid + uy * box + py)
                lineTo(mid - ux * box + px, mid - uy * box + py)
                close()
            }
            clipPath(half) { disc(0, true) }
        }
    }
}

/* Line icons the app draws for itself, in the same hand and on the same 24-unit grid as the site's. */
private val OWN: Map<String, List<uk.mahiro.journal.gen.Stroke>> = mapOf(
    // A lifebuoy: help that is thrown to someone.
    "lifebuoy" to listOf(
        uk.mahiro.journal.gen.Stroke("M12.1 3.65c4.7-.05 8.3 3.7 8.3 8.3.05 4.65-3.65 8.4-8.3 8.4-4.6.05-8.4-3.6-8.45-8.25C3.6 7.5 7.35 3.75 12.1 3.65Z"),
        uk.mahiro.journal.gen.Stroke("M12.05 8.6c1.9.05 3.4 1.55 3.4 3.4.05 1.9-1.5 3.45-3.4 3.45-1.9.05-3.45-1.5-3.5-3.4 0-1.9 1.55-3.45 3.5-3.45Z"),
        uk.mahiro.journal.gen.Stroke("M14.5 9.6c1.1-1.2 2.2-2.3 3.35-3.5"),
        uk.mahiro.journal.gen.Stroke("M14.45 14.45c1.15 1.1 2.3 2.25 3.45 3.4"),
        uk.mahiro.journal.gen.Stroke("M9.6 14.5c-1.15 1.15-2.25 2.3-3.4 3.4"),
        uk.mahiro.journal.gen.Stroke("M9.55 9.6c-1.1-1.15-2.25-2.3-3.4-3.45"),
    ),
)

/** One of the hand-drawn line icons, in the colour given. */
@Composable
fun Glyph(name: String, size: Dp = 24.dp, color: Color = LocalContentColor.current, modifier: Modifier = Modifier, stroke: Float = 1.75f) {
    val strokes = GLYPHS[name] ?: OWN[name] ?: return
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            for (s in strokes) {
                val p = pathOf(s.d)
                when (s.fill) {
                    TINT -> drawPath(p, color, alpha = 0.28f)
                    INK -> {
                        drawPath(p, color)
                        drawPath(p, color, style = pen(stroke))
                    }
                    else -> drawPath(p, color, style = pen(stroke * (if (s.w > 0f) s.w else 1f)))
                }
            }
        }
    }
}

/** A line icon or a doodle's lines as a picture, for where nothing is drawn as it's shown: a
 *  notification's icon, a widget's buttons. In one colour, on nothing. */
fun inkedBitmap(name: String, px: Int, color: Color = Color.White, stroke: Float = 1.9f): android.graphics.Bitmap {
    val glyph = GLYPHS[name] ?: OWN[name]
    val strokes = glyph ?: DOODLES[name] ?: emptyList()
    val grid = if (glyph != null) 24f else 40f
    val image = androidx.compose.ui.graphics.ImageBitmap(px, px)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(image), androidx.compose.ui.geometry.Size(px.toFloat(), px.toFloat()),
    ) {
        scale(px / grid, pivot = Offset.Zero) {
            for (s in strokes) {
                val p = pathOf(s.d)
                when {
                    glyph != null && s.fill == TINT -> drawPath(p, color, alpha = 0.28f)
                    glyph != null && s.fill == INK -> {
                        drawPath(p, color)
                        drawPath(p, color, style = pen(stroke))
                    }
                    s.stroke -> drawPath(p, color, style = pen(if (s.w > 0f) (if (glyph != null) stroke * s.w else s.w) else stroke))
                }
            }
        }
    }
    return image.asAndroidBitmap()
}

/** One of the washed drawings. With `line` set it is drawn as lines only, in that colour (a tab's icon). */
@Composable
fun Doodle(name: String, size: Dp = 32.dp, modifier: Modifier = Modifier, line: Color? = null, asleep: Boolean = false) {
    val strokes = DOODLES[name] ?: return
    val ink = line ?: c.illustrationLine
    val wash = c.illustrationWash
    val shade = c.illustrationShade
    val deep = c.illustrationDeep
    Canvas(modifier.size(size)) {
        scale(this.size.width / 40f, pivot = Offset.Zero) {
            val a = if (asleep) 0.45f else 1f
            for (s in strokes) {
                val p = pathOf(s.d)
                if (s.fill != NONE && line == null) drawPath(p, when (s.fill) { WASH -> wash; SHADE -> shade; DEEP -> deep; else -> ink }, alpha = a)
                if (s.stroke) drawPath(p, ink, alpha = a, style = pen(if (s.w > 0f) s.w else 1.9f))
            }
        }
    }
}

/** A stroke that draws itself on, start to end, when `on` turns true: a tick, a ring. */
@Composable
fun DrawnGlyph(name: String, on: Boolean, size: Dp = 24.dp, color: Color = LocalContentColor.current, modifier: Modifier = Modifier, stroke: Float = 2f) {
    val strokes = GLYPHS[name] ?: return
    val drawn = remember { Animatable(if (on) 1f else 0f) }
    LaunchedEffect(on) {
        if (on) drawn.animateTo(1f, Motion.ink(Tok.durationSlow)) else drawn.animateTo(0f, Motion.standard(Tok.durationQuick))
    }
    Canvas(modifier.size(size)) {
        if (drawn.value <= 0f) return@Canvas
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val measure = PathMeasure()
            for (s in strokes) {
                measure.setPath(pathOf(s.d), false)
                val part = Path()
                measure.getSegment(0f, measure.length * drawn.value, part, true)
                drawPath(part, color, style = pen(stroke))
            }
        }
    }
}

/* ── structures ──────────────────────────────────────────────────────── */

private const val FS = 16.8f // lib/molsvg.ts: letters are 0.56 of a bond's length
private val molType: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

private fun DrawScope.ink(d: Drawing, color: Color, strokePx: Float) {
    val (vx, vy, vw, vh) = d.v
    val k = min(size.width / vw, size.height / vh)
    translate((size.width - vw * k) / 2 - vx * k, (size.height - vh * k) / 2 - vy * k) {
        var i = 0
        while (i + 3 < d.l.size) {
            drawLine(color, Offset(d.l[i] * k, d.l[i + 1] * k), Offset(d.l[i + 2] * k, d.l[i + 3] * k), strokeWidth = strokePx, cap = StrokeCap.Round)
            i += 4
        }
        for (w in d.p) {
            if (w.size < 6) continue
            val p = Path()
            p.moveTo(w[0] * k, w[1] * k)
            p.lineTo(w[2] * k, w[3] * k)
            p.lineTo(w[4] * k, w[5] * k)
            p.close()
            drawPath(p, color)
        }
        if (d.t.isEmpty()) return@translate
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            typeface = molType
        }
        val canvas = drawContext.canvas.nativeCanvas
        for (t in d.t) {
            if (t.size < 5) continue
            val x = t[0].jsonPrimitive.float * k
            val y = t[1].jsonPrimitive.float * k
            val anchor = t[2].jsonPrimitive.int
            val em = (t[3].jsonPrimitive.float.takeIf { it > 0f } ?: FS) * k
            val text = t[4].jsonPrimitive.content
            val sub = t.getOrNull(5)?.jsonPrimitive?.content.orEmpty()
            paint.textSize = em
            val w = paint.measureText(text)
            val subSize = FS * 0.68f * k
            val subW = if (sub.isEmpty()) 0f else paint.apply { textSize = subSize }.measureText(sub)
            paint.textSize = em
            val left = when (anchor) { 1 -> x - (w + subW) / 2; 2 -> x - (w + subW); else -> x }
            val base = y + 0.35f * em
            canvas.drawText(text, left, base, paint)
            if (sub.isNotEmpty()) {
                paint.textSize = subSize
                canvas.drawText(sub, left + w, base + FS * 0.28f * k, paint)
            }
        }
    }
}

/** A substance's structure, drawn in one ink. `stroke` is the pen at this size: 1, 1.2 or 1.5 dp, as the site has it. */
@Composable
fun Molecule(id: String, size: Dp = 40.dp, modifier: Modifier = Modifier, color: Color = c.illustrationLine) {
    // Another id in the same place takes its own drawing, not the last one's.
    val drawing by produceState(Catalogue.drawingIfLoaded(id), id) {
        value = Catalogue.drawingIfLoaded(id) ?: withContext(Dispatchers.IO) { Catalogue.drawing(id) }
    }
    val known = drawing != null || Catalogue.drawingKnown(id)
    val d = drawing
    if (d == null) {
        // A kind of drug rather than one chemical: nothing to draw but a flask.
        if (known) Doodle("flask", size = min(size.value, 40f).dp, modifier = modifier.size(size), asleep = true) else Canvas(modifier.size(size)) {}
        return
    }
    val pen = when {
        size < 30.dp -> 1f
        size < 80.dp -> 1.2f
        else -> 1.5f
    }
    Canvas(modifier.size(size)) { ink(d, color, max(1f, pen * density)) }
}
