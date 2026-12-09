package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.R
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m

/* An essay on using, opened from Settings, About (pages/Essay.tsx): a year
   in four pictures, read as one column, with the site's two pictures. */
@Composable
fun EssayScreen(essay: EssayText = BORROWED_SPRING) {
    Page(title = tr(essay.title), back = true) {
        item(key = "picture") { Picture(essay.picture, tr(essay.alt)) }
        item(key = "opening") { Paragraphs(essay.opening, Modifier.padding(top = 24.dp)) }
        for (s in essay.seasons) item(key = "season-" + s.heading) {
            Column(Modifier.padding(top = 32.dp)) {
                T(tr(s.heading), Type.heading, modifier = Modifier.padding(horizontal = 4.dp))
                if (s.picture != null) Picture(s.picture, tr(s.alt ?: ""), Modifier.padding(top = 12.dp))
                Paragraphs(s.paragraphs, Modifier.padding(top = 12.dp))
            }
        }
        item(key = "rule") { Box(Modifier.padding(start = 4.dp, top = 32.dp).width(40.dp).height(1.dp).background(m.outlineVariant)) }
        item(key = "closing") { Paragraphs(essay.closing, Modifier.padding(top = 32.dp, bottom = 48.dp)) }
    }
}

@Composable
private fun Paragraphs(lines: List<String>, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (p in lines) T(tr(p), Type.reading)
    }
}

@Composable
private fun Picture(which: String, alt: String, modifier: Modifier = Modifier) {
    val id = if (which == "autumn") R.drawable.essay_autumn else R.drawable.essay_rain
    Image(
        painterResource(id),
        contentDescription = alt,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxWidth().aspectRatio(1376f / 768f).clip(RoundedCornerShape(16.dp)),
    )
}
