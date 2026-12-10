package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.CatalogueJson
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Chip
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/* A substance's structure on a page of its own (components/StructureViewer.tsx),
   reached from its drawing: the molecule in space, to turn with a finger and
   pinch closer, or the flat drawing large. Balls and rods lit from the upper
   left, in the page's own warm colours (carbon in the illustration's clay).

   The shape in space is worked out when the site's data is built, one small
   file per compound, by its PubChem CID or by the substance's id. A compound
   with no shape opens on the drawing alone. */

/** A shape: element, x, y, z (ångström × 100); and bonds from, to, order. */
@Serializable
private class Shape(val a: List<List<JsonElement>>, val b: List<List<Double>> = emptyList()) {
    val el get() = a.map { (it[0] as JsonPrimitive).content }
}

private fun loadShape(key: String): Shape? = runCatching {
    CatalogueJson.decodeFromString<Shape>(Catalogue.asset("shapes/$key.json"))
}.getOrNull()?.takeIf { it.a.size > 1 }

/** How big each kind of atom is drawn, as a share of a carbon. */
private val SIZE = mapOf("H" to 0.6, "C" to 1.0, "N" to 0.96, "O" to 0.94, "F" to 0.9, "Cl" to 1.14, "Br" to 1.24, "I" to 1.38, "S" to 1.18, "P" to 1.18)

/** app.css, .structure-stage: the atoms' colours, light and dark; the rest share --neutral-400. */
private val INK_LIGHT = mapOf(
    "C" to Color(0xFFD18A6F), "H" to Color(0xFFF9F6F2), "O" to Color(0xFFD55759), "N" to Color(0xFF5283BA), "S" to Color(0xFFEACB6C),
    "P" to Color(0xFFE89A50), "F" to Color(0xFF9AD5A5), "Cl" to Color(0xFF69B27A), "Br" to Color(0xFF955545), "I" to Color(0xFF7955A0),
)
private val INK_DARK = INK_LIGHT + mapOf("C" to Color(0xFFC8866C), "H" to Color(0xFFE0DEDA), "O" to Color(0xFFD86162), "N" to Color(0xFF5E90C7))
private val INK_OTHER = Color(0xFFAAA69E)

/* ── the arithmetic of turning ── */

private typealias Mat = DoubleArray // 3×3, row-major

private val IDENTITY: Mat get() = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
private fun mul(a: Mat, b: Mat): Mat {
    val o = DoubleArray(9)
    for (i in 0..2) for (j in 0..2) for (k in 0..2) o[i * 3 + j] += a[i * 3 + k] * b[k * 3 + j]
    return o
}
private fun rotX(t: Double): Mat = doubleArrayOf(1.0, 0.0, 0.0, 0.0, cos(t), -sin(t), 0.0, sin(t), cos(t))
private fun rotY(t: Double): Mat = doubleArrayOf(cos(t), 0.0, sin(t), 0.0, 1.0, 0.0, -sin(t), 0.0, cos(t))

/** The molecule's own axes, longest first (Jacobi on its spread), so it opens seen broadside. */
private fun principalAxes(pts: List<DoubleArray>): Mat {
    val a = DoubleArray(9)
    for (p in pts) for (i in 0..2) for (j in 0..2) a[i * 3 + j] += p[i] * p[j]
    var v = IDENTITY
    var aa = a
    repeat(24) {
        for ((p, q) in listOf(0 to 1, 0 to 2, 1 to 2)) {
            val apq = aa[p * 3 + q]
            if (abs(apq) < 1e-9) continue
            val theta = (aa[q * 3 + q] - aa[p * 3 + p]) / (2 * apq)
            val t = (if (theta == 0.0) 1.0 else sign(theta)) / (abs(theta) + sqrt(theta * theta + 1))
            val cs = 1 / sqrt(t * t + 1)
            val sn = t * cs
            val r = IDENTITY
            r[p * 3 + p] = cs; r[q * 3 + q] = cs; r[p * 3 + q] = sn; r[q * 3 + p] = -sn
            val rt = doubleArrayOf(r[0], r[3], r[6], r[1], r[4], r[7], r[2], r[5], r[8])
            aa = mul(rt, mul(aa, r))
            v = mul(v, r)
        }
    }
    val order = listOf(0, 1, 2).sortedByDescending { aa[it * 3 + it] }
    val rows = order.map { k -> doubleArrayOf(v[k], v[3 + k], v[6 + k]) }
    val x = rows[0]
    val y = rows[1]
    val z = doubleArrayOf(x[1] * y[2] - x[2] * y[1], x[2] * y[0] - x[0] * y[2], x[0] * y[1] - x[1] * y[0])
    return x + y + z
}

private fun opening(base: Mat) = mul(rotX(-0.32), mul(rotY(0.42), base))

@Composable
private fun Stage(shape: Shape, hydrogens: Boolean, label: String) {
    val el = remember(shape) { shape.el }
    val raw = remember(shape) { shape.a.map { doubleArrayOf((it[1] as JsonPrimitive).double / 100, (it[2] as JsonPrimitive).double / 100, (it[3] as JsonPrimitive).double / 100) } }
    val base = remember(shape) { principalAxes(raw) }
    val radii = remember(shape) {
        fun reach(keep: (String) -> Boolean) = max(1.6, raw.filterIndexed { i, _ -> keep(el[i]) }.maxOfOrNull { hypot(hypot(it[0], it[1]), it[2]) } ?: 0.0) + 0.45
        reach { it != "H" } to reach { true }
    }
    var rot by remember(shape) { mutableStateOf(opening(base)) }
    var zoom by remember(shape) { mutableFloatStateOf(1f) }
    var auto by remember(shape) { mutableStateOf(true) }
    var spinX by remember { mutableFloatStateOf(0f) }
    var spinY by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableIntStateOf(0) }
    val dark = m.surface.luminance() < 0.5
    val ink = if (dark) INK_DARK else INK_LIGHT

    // One loop while it's open: turning by itself until touched, then coasting to a stop after a flick.
    LaunchedEffect(shape) {
        var last = 0L
        while (true) withFrameNanos { t ->
            val dt = if (last == 0L) 1.0 else min(64.0, (t - last) / 1e6) / 16.67
            last = t
            if (auto) { rot = mul(rotY(0.0045 * dt), rot); frame++ }
            else if (abs(spinX) + abs(spinY) > 0.0002f) {
                rot = mul(rotX(spinX * dt), mul(rotY(spinY * dt), rot))
                val k = 0.94.pow(dt).toFloat()
                spinX *= k; spinY *= k
                frame++
            }
        }
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics { contentDescription = label }
            .pointerInput(shape) {
                var lastTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown()
                    auto = false
                    spinX = 0f; spinY = 0f
                    // Twice quickly: back to how it opened.
                    if (down.uptimeMillis - lastTap < 300) { rot = opening(base); zoom = 1f }
                    lastTap = down.uptimeMillis
                    val k = 3.2 / max(160f, min(size.width, size.height) / density)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            zoom = (zoom * ev.calculateZoom()).coerceIn(0.55f, 3.2f)
                            spinX = 0f; spinY = 0f
                        } else {
                            val pan = ev.calculatePan() / density
                            val ay = pan.x * k
                            val ax = pan.y * k
                            rot = mul(rotX(ax), mul(rotY(ay), rot))
                            spinX = (ax * 0.9).toFloat(); spinY = (ay * 0.9).toFloat()
                        }
                        ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            },
    ) {
        frame // read, so each turn redraws
        val w = size.width
        val h = size.height
        val reach = if (hydrogens) radii.second else radii.first
        val scale = (min(w, h) / 2) * 0.96 * zoom / reach
        val cam = reach * 3.2
        val r = rot
        class P(val x: Float, val y: Float, val z: Double, val f: Double)
        val pts = raw.map { p ->
            val x = r[0] * p[0] + r[1] * p[1] + r[2] * p[2]
            val y = r[3] * p[0] + r[4] * p[1] + r[5] * p[2]
            val z = r[6] * p[0] + r[7] * p[1] + r[8] * p[2]
            val f = cam / (cam - z)
            P((w / 2 + x * scale * f).toFloat(), (h / 2 - y * scale * f).toFloat(), z, f)
        }
        val show = el.map { hydrogens || it != "H" }
        /** Nearer is lit, farther sits a little in shadow: depth without fog. */
        fun dim(z: Double) = (0.12 * ((reach - z) / (2 * reach)).coerceIn(0.0, 1.0)).toFloat()
        fun colour(i: Int) = ink[el[i]] ?: INK_OTHER
        val items = ArrayList<Pair<Double, () -> Unit>>()
        val stick = max(2.0, 0.11 * scale)

        for (bond in shape.b) {
            val i = bond[0].toInt()
            val j = bond[1].toInt()
            if (i !in pts.indices || j !in pts.indices || !show[i] || !show[j]) continue
            val a = pts[i]
            val b = pts[j]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy).takeIf { it > 0f } ?: 1f
            val nx = -dy / len
            val ny = dx / len
            val n = bond.getOrElse(2) { 1.0 }.roundToInt().coerceIn(1, 3)
            // A double bond as two rods and a triple as three, each thinner, with clear space between.
            val width = ((if (n == 1) stick else stick * (if (n == 2) 0.62 else 0.5)) * ((a.f + b.f) / 2)).toFloat()
            val gap = width * (if (n == 2) 2.3f else 2.1f)
            val offsets = when (n) { 1 -> listOf(0f); 2 -> listOf(-gap / 2, gap / 2); else -> listOf(-gap, 0f, gap) }
            val mx = (a.x + b.x) / 2
            val my = (a.y + b.y) / 2
            // Each half in its own atom's colour, as a lit rod.
            for ((from, k) in listOf(a to i, b to j)) {
                val z = (from.z * 3 + (if (from === a) b.z else a.z)) / 4
                items += (z - 0.002) to {
                    for (o in offsets) {
                        val s = Offset(from.x + nx * o, from.y + ny * o)
                        val e = Offset(mx + nx * o, my + ny * o)
                        drawLine(colour(k), s, e, width, StrokeCap.Butt)
                        if (dim(z) > 0) drawLine(Color.Black.copy(alpha = dim(z)), s, e, width, StrokeCap.Butt)
                        val lit = Offset(-abs(nx) * width * 0.18f, -abs(ny) * width * 0.18f)
                        drawLine(Color.White.copy(alpha = 0.38f), s + lit, e + lit, width * 0.34f, StrokeCap.Butt)
                    }
                }
            }
        }
        pts.forEachIndexed { i, p ->
            if (!show[i]) return@forEachIndexed
            items += p.z to {
                val rad = (0.31 * (SIZE[el[i]] ?: 1.1) * scale * p.f).toFloat()
                val c = Offset(p.x, p.y)
                drawCircle(colour(i), rad, c)
                // Lit from the upper left: a broad soft light, a shaded underside, and a small glint.
                val l = Offset(p.x - rad * 0.36f, p.y - rad * 0.4f)
                drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.7f), 0.5f to Color.White.copy(alpha = 0.14f), 1f to Color.Transparent, center = l, radius = rad * 1.1f), rad, c)
                drawCircle(Brush.radialGradient(0.83f to Color.Transparent, 1f to Color(0xFF28140A).copy(alpha = 0.14f + dim(p.z)), center = c, radius = rad * 1.02f), rad, c)
                if (dim(p.z) > 0) drawCircle(Color(0xFF28140A).copy(alpha = dim(p.z) * 0.5f), rad, c)
                drawOval(Color.White.copy(alpha = 0.7f), Offset(p.x - rad * 0.54f, p.y - rad * 0.55f), androidx.compose.ui.geometry.Size(rad * 0.32f, rad * 0.22f))
            }
        }
        items.sortBy { it.first }
        for ((_, paint) in items) paint()
    }
}

/* ── the page ── */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StructureScreen(id: String) {
    val detail by produceState(Catalogue.cached(id), id) { value = withContext(Dispatchers.IO) { Catalogue.detail(id) } }
    val drawing by produceState(Catalogue.drawingIfLoaded(id), id) { value = withContext(Dispatchers.IO) { Catalogue.drawing(id) } }
    val shape by produceState<Shape?>(null, drawing) {
        val d = drawing ?: return@produceState
        value = withContext(Dispatchers.IO) { loadShape(d.c?.toString() ?: id) }
    }
    var flat by remember(id) { mutableStateOf(false) }
    var hydrogens by remember { mutableStateOf(true) }
    val name = detail?.let { nameOf(it) } ?: ""
    val d = drawing
    val drawn = d?.n?.takeIf { it.isNotBlank() } ?: name
    val s = shape
    Page(title = name.ifEmpty { tr("Structure") }, subtitle = tr("Structure"), back = true) {
        item(key = "about") {
            val dt = detail
            val line = when (d?.r) {
                "active" -> tr("Shown: its main active compound, {0}. ", drawn)
                "core" -> tr("Shown: the family’s parent structure, {0}. ", drawn)
                "example" -> tr("Shown: the family’s best-known member, {0}. ", drawn)
                "unit" -> tr("Shown: the unit its chains are built from, {0}. ", drawn)
                else -> dt?.formula?.let { f -> f.map { if (it.isDigit()) "₀₁₂₃₄₅₆₇₈₉"[it - '0'] else it }.joinToString("") + (dt.molarMass?.let { tr(", {0} g/mol", it) } ?: "") }
            }
            if (line != null) T(line.trim(), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp))
        }
        item(key = "stage") {
            Block {
                if (s != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Segmented(listOf(false to tr("3D"), true to trSense("Flat", "structure")), flat, Modifier.weight(1f)) { flat = it }
                    if (!flat && s.el.contains("H")) {
                        Spacer(Modifier.width(12.dp))
                        Chip(tr("Hydrogens"), hydrogens) { hydrogens = !hydrogens }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    if (s != null && !flat) Stage(s, hydrogens, tr("{0}, in 3D", drawn))
                    else if (d != null) Molecule(id, 320.dp)
                }
                if (s != null && !flat) {
                    val shown = s.el.distinct().filter { hydrogens || it != "H" }.sortedWith(compareBy({ it != "C" }, { it != "H" }, { it }))
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (e in shown) Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background((if (m.surface.luminance() < 0.5) INK_DARK else INK_LIGHT)[e] ?: INK_OTHER))
                            T(e, Type.sm, m.onSurfaceVariant, Modifier.padding(start = 6.dp))
                        }
                    }
                    Footnote(tr("Drag to turn, pinch to zoom"), Modifier.padding(top = 4.dp))
                }
            }
        }
        if (s != null) item(key = "note") {
            Footnote(tr("One likely shape of the molecule, worked out from its structure. In the body it bends and turns between many."), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
}
