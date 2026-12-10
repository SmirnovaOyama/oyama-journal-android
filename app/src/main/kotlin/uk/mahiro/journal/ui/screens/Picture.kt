package uk.mahiro.journal.ui.screens

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.mahiro.journal.R
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Detail
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Session
import uk.mahiro.journal.core.SessionMeta
import uk.mahiro.journal.core.VERDICT
import uk.mahiro.journal.core.chartDoses
import uk.mahiro.journal.core.peopleOf
import uk.mahiro.journal.core.takenBy
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.dayLabel
import uk.mahiro.journal.core.doseText
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.sessionName
import uk.mahiro.journal.core.substancesOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.SessionChart
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

/* A night in the journal kept as a picture (lib/picture.ts), in one tap:
   drawn here, on this device, kept in Pictures and handed to the share
   sheet. Laid out as the app lays out a page: the day of the month as a
   reading with the night's name and times beside it, the night's chart,
   its substances a row each with their structures, what didn't mix and
   the rating, and at the foot the logo and the site's name. Flat
   throughout, in the theme the app is in. */

private const val SITE_HOST = "journal.mahiro.uk"

/** What didn't mix, as the picture lists it. */
private val UNMIXED = setOf("Dangerous", "Unsafe", "Caution")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NightPicture(s: Session, details: Map<String, Detail?>, modifier: Modifier = Modifier) {
    val meta = Journal.data.meta[s.id] ?: SessionMeta()
    val who = peopleOf(s).first()
    val ids = s.ingestions.takenBy(who).map { it.substance }.distinct()
    val known = ids.mapNotNull { Catalogue.byId[it] }
    val day = Date(s.start)
    val taken = s.ingestions.takenBy(who).sortedBy { it.time }
    CompositionLocalProvider(LocalContentColor provides m.onSurface) {
    Column(modifier.background(m.surfaceContainer).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            T(SimpleDateFormat("d", uk.mahiro.journal.core.Words.locale).format(day), Type.display.tabular)
            Column(Modifier.weight(1f)) {
                T(meta.title?.takeIf { it.isNotBlank() } ?: sessionName(s), Type.heading, maxLines = 2)
                T("${dayLabel(s.start)} · ${clockOf(s.start)}", Type.sm, m.onSurfaceVariant)
            }
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(m.surface).padding(16.dp)) {
            SessionChart(chartDoses(s, details, who), null, tall = true, marks = feelsOf(s), still = true)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(m.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (id in ids) {
                val mine = taken.filter { it.substance == id }
                val first = mine.first()
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (id in Catalogue.byId) Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(m.surfaceContainer), contentAlignment = Alignment.Center) { Molecule(id, 44.dp) }
                    Column(Modifier.weight(1f)) {
                        T(nameOf(first), Type.bodyStrong, Tok.curves[Journal.colorIndex(id) % Tok.curves.size])
                        for (i in mine) T(
                            listOfNotNull(doseText(i.dose, i.unit, i.estimate), i.route.takeIf { it.isNotEmpty() }?.let { roaName(it) }, clockOf(i.t)).joinToString(" · "),
                            Type.sm.tabular,
                            m.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        val pairs = if (known.size > 1) pairsAmong(known, details).filter { it.verdict in UNMIXED } else emptyList()
        if (pairs.isNotEmpty() || meta.rating != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in pairs) {
                val colour = verdictColor(c, p.verdict)
                T("${nameOf(p.a)} + ${nameOf(p.b)} · ${tr(VERDICT.getValue(p.verdict).label)}", Type.xsStrong, colour, Modifier.clip(CircleShape).background(colour.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp))
            }
            meta.rating?.let { T(it, Type.smStrong, m.primary, Modifier.clip(CircleShape).background(m.primary.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp)) }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.ic_launcher_art), null, Modifier.size(28.dp).clip(CircleShape))
            T(tr("Oyama Journal"), Type.smStrong)
            Spacer(Modifier.weight(1f))
            T(SITE_HOST, Type.sm, m.onSurfaceVariant)
        }
    }
    }
}

/** The button: draws the night, keeps it in Pictures and opens the share sheet with it. */
@Composable
fun SavePicture(s: Session, details: Map<String, Detail?>) {
    var drawing by remember { mutableStateOf(false) }
    IconButton(onClick = { drawing = true }) { Glyph("download", 22.dp) }
    if (drawing) DrawNight(s, details) { drawing = false }
}

@Composable
private fun DrawNight(s: Session, details: Map<String, Detail?>, onDone: () -> Unit) {
    val context = LocalContext.current
    val layer = rememberGraphicsLayer()
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            NightPicture(
                s,
                details,
                Modifier
                    // 1080 pixels across, as the site's picture is.
                    .width(with(LocalDensity.current) { 1080.toDp() })
                    // As tall as what's on it, whatever the window's height: the whole of it is recorded.
                    .layout { m, cs ->
                        val p = m.measure(cs.copy(maxHeight = Constraints.Infinity))
                        layout(p.width, minOf(p.height, cs.maxHeight)) { p.place(0, 0) }
                    }
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    },
            )
        }
    }
    LaunchedEffect(Unit) {
        // A frame or two for the structures to be read and drawn.
        delay(450)
        val ok = runCatching {
            val bitmap = layer.toImageBitmap().asAndroidBitmap()
            withContext(Dispatchers.IO) { share(context, bitmap, s) }
        }.isSuccess
        Toast.makeText(context, if (ok) tr("Image saved.") else tr("Couldn’t create the image."), Toast.LENGTH_SHORT).show()
        onDone()
    }
}

private fun share(context: android.content.Context, bitmap: Bitmap, s: Session) {
    val name = "night-" + SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.ROOT).format(Date(s.start)) + ".png"
    // Kept in Pictures, where Photos finds it.
    if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Oyama Journal")
        }
        context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    // And handed to the share sheet from the app's own cache.
    val dir = File(context.cacheDir, "pictures").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, name)
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".pictures", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
