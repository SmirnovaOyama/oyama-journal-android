package uk.mahiro.journal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.max
import kotlin.math.roundToInt

/* A number set in pixels, five wide and seven tall a digit (the site's
   PixelNumber): the dose ruler's amount at Extreme, where the scale itself is
   drawn as pixels knocked out of line. Drawn here, not a font, so it is the
   same squares on every device. Sized by the style it stands in for: the
   digits are as tall as that style's numerals, about seven tenths of an em,
   and stand on its baseline, in a box as tall as its line. */

private val GLYPHS = mapOf(
    '0' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
    '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
    '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
    '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
    '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
    '.' to listOf("0", "0", "0", "0", "0", "0", "1"),
)

@Composable
fun PixelNumber(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    // The line the numerals it replaces would stand on.
    val line = remember(style, density) { measurer.measure("0", style) }
    // Whole pixels to a square, so every square is the same and none is soft at its edges.
    val cell = with(density) { max(1, (style.fontSize.toPx() * 0.7f / 7).roundToInt()) }
    val cells = remember(text) {
        val out = ArrayList<Pair<Int, Int>>()
        var x = 0
        for (ch in text) {
            val g = GLYPHS[ch] ?: continue
            g.forEachIndexed { y, row -> row.forEachIndexed { i, on -> if (on == '1') out += (x + i) to y } }
            x += g[0].length + 1
        }
        out to max(1, x - 1)
    }
    val top = (line.firstBaseline - 7 * cell).roundToInt()
    Canvas(
        modifier
            .size(with(density) { (cells.second * cell).toDp() }, with(density) { line.size.height.toDp() })
            .semantics { contentDescription = text },
    ) {
        for ((cx, cy) in cells.first) drawRect(color, Offset((cx * cell).toFloat(), (top + cy * cell).toFloat()), Size(cell.toFloat(), cell.toFloat()))
    }
}
