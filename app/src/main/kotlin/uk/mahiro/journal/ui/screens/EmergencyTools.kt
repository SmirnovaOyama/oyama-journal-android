package uk.mahiro.journal.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.DAY
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.PARACETAMOL
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.doseText
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.gramsText
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.paracetamolMg
import uk.mahiro.journal.core.roaName
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.IconBtn
import uk.mahiro.journal.ui.Molecule
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.dateText
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular
import java.util.Locale
import java.util.concurrent.Executors

/* The tools on the emergency page (components/EmergencyTools.tsx): what was
   taken, to show the crew; a beat to press a chest to; the steps read
   aloud; and where this device is. Each works with no connection, and
   nothing here leaves the device. */

/** An outlined pill, as the site's tool buttons. */
@Composable
private fun Tool(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled) { T(text, Type.label) }
}

/* ── what was taken ─────────────────────────────────────────────────── */

private fun whenText(t: Long, now: Long): String {
    val clock = dateText(t, "HHmm")
    return if (dateText(t, "yMd") == dateText(now, "yMd")) clock else "${dateText(t, "EEE")} $clock"
}

/** A name for someone who may read another language: the reader's, and the catalogue's own beside it. */
private fun named(id: String, name: String): Pair<String, String?> {
    val e = Catalogue.byId[id]
    val local = e?.let { nameOf(it) } ?: name
    val latin = e?.name ?: name
    return local to latin.takeIf { it != local }
}

@Composable
private fun CrewBody(doses: List<Ingestion>, now: Long, big: Boolean) {
    val body = if (big) TextStyle(fontSize = 22.sp, lineHeight = 32.sp) else Type.body
    val small = if (big) body else Type.sm
    val meds = Person.medicines
    Column(verticalArrangement = Arrangement.spacedBy(if (big) 14.dp else 10.dp)) {
        if (doses.isEmpty()) T(tr("Nothing logged in the last 24 hours."), body, m.onSurfaceVariant)
        for (i in doses) {
            val (local, latin) = named(i.substance, i.name)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                T(whenText(i.t, now), small.tabular, m.onSurfaceVariant, Modifier.width(if (big) 104.dp else 72.dp))
                if (i.substance in Catalogue.byId) Molecule(i.substance, if (big) 44.dp else 32.dp)
                Column(Modifier.weight(1f)) {
                    Row {
                        T(local, body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
                        if (latin != null) T(" ($latin)", body, m.onSurfaceVariant)
                    }
                    // Whose it was, where it wasn't the reader's own: the one in danger may be either.
                    T(listOfNotNull(i.who, uk.mahiro.journal.core.amountText(i), roaName(i.route), i.end?.let { uk.mahiro.journal.core.clockSpan(i) }).joinToString(", "), small.tabular)
                }
            }
        }
        val apap = if (doses.any { it.substance == PARACETAMOL }) paracetamolMg(Journal.data.ingestions.filter { it.who == null }, now, null) else 0.0
        if (apap > 0) T(tr("Paracetamol in 24 hours: {0}", gramsText(apap)), body)
        if (meds.isNotEmpty()) {
            T(tr("Takes every day:"), body, m.onSurfaceVariant)
            for ((id, name) in meds) {
                val (local, latin) = named(id, name)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (id in Catalogue.byId) Molecule(id, if (big) 44.dp else 32.dp)
                    T(local + (latin?.let { " ($it)" } ?: ""), body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
                }
            }
        }
        Store.weightKg?.let { kg ->
            val shown = if (Store.weightUnit == "lb") "${fmtAmount(Math.round(kg / 0.45359237 * 10) / 10.0)} ${tr("lb")}" else "${fmtAmount(kg)} ${tr("kg")}"
            Row {
                T(tr("Body weight:") + " ", body, m.onSurfaceVariant)
                T(shown, body.tabular)
            }
        }
    }
}

/** The last 24 hours of the journal, the medicines taken every day and the
 *  body weight, to show the crew or read out on the call. Nothing, when
 *  the journal holds none of it. */
@Composable
fun CrewCard() {
    if (!Features.on("crewCard")) return
    val now = rememberNow()
    val doses = Journal.data.ingestions.filter { now - it.t < DAY && it.t <= now + 3_600_000 }.sortedByDescending { it.time }
    if (doses.isEmpty() && Person.medicines.isEmpty()) return
    var large by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            T(tr("Doses taken"), Type.titleMd, modifier = Modifier.weight(1f))
            Tool(tr("Enlarge")) { large = true }
        }
        T(tr("Your journal from the last 24 hours on this device, to show paramedics or read out on the call."), Type.sm, m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        uk.mahiro.journal.ui.Block { CrewBody(doses, now, big = false) }
    }
    if (large) {
        Dialog(onDismissRequest = { large = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(m.background).safeDrawingPadding()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(tr("Doses taken"), Type.headline, modifier = Modifier.weight(1f))
                        IconBtn("close", tr("Close")) { large = false }
                    }
                    Box(Modifier.padding(top = 16.dp)) { CrewBody(doses, now, big = true) }
                }
            }
        }
    }
}

/* ── a beat for chest compressions ──────────────────────────────────── */

/** 110 a minute: St John Ambulance gives 100 to 120. */
private const val BEATS = 110

private fun vibratorOf(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

/** A tick, a flash and a buzz, 110 times a minute, to press a chest to. */
@Composable
fun Metronome(modifier: Modifier = Modifier) {
    if (!Features.on("emergencyTools")) return
    val context = LocalContext.current
    // The beat goes on when the phone is turned.
    var on by rememberSaveable { mutableStateOf(false) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(on) {
        if (!on) return@LaunchedEffect
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }.getOrNull()
        val buzz = vibratorOf(context)
        try {
            while (true) {
                val start = System.nanoTime()
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
                runCatching { buzz?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
                flash.snapTo(1f)
                flash.animateTo(0f, tween(320))
                delay(maxOf(0L, 60_000L / BEATS - (System.nanoTime() - start) / 1_000_000))
            }
        } finally {
            tone?.release()
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tool(if (on) tr("Stop the beat") else tr("Play the beat")) { on = !on }
        if (on) {
            Box(Modifier.size(16.dp).alpha(0.25f + 0.75f * flash.value).background(c.danger, CircleShape))
            T(tr("Press on each tick"), Type.sm.tabular, m.onSurfaceVariant)
        }
    }
}

/* ── the steps, read aloud ──────────────────────────────────────────── */

/** Reads lines aloud in the app's language, with the device's own voice. */
@Composable
fun ReadAloud(lines: List<String>, modifier: Modifier = Modifier) {
    if (!Features.on("emergencyTools")) return
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var on by remember { mutableStateOf(false) }
    val speech = remember {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS && tts?.isLanguageAvailable(Words.locale)?.let { it >= TextToSpeech.LANG_AVAILABLE } == true }
        tts
    }
    DisposableEffect(speech) {
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { if (id == "last") on = false }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { on = false }
        })
        onDispose { speech.stop(); speech.shutdown() }
    }
    if (!ready) return
    Tool(if (on) tr("Stop reading") else tr("Read aloud"), modifier) {
        if (on) {
            speech.stop()
            on = false
        } else {
            speech.language = Words.locale
            speech.setSpeechRate(0.95f)
            lines.forEachIndexed { k, line -> speech.speak(line, if (k == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (k == lines.size - 1) "last" else "line-$k") }
            on = true
        }
    }
}

/* ── where this device is ───────────────────────────────────────────── */

data class Fix(val lat: Double, val lon: Double, val within: Int)

@SuppressLint("MissingPermission")
fun locate(context: Context, maxAge: Long = 30_000, done: (Fix?) -> Unit) {
    val lm = context.getSystemService(LocationManager::class.java) ?: return done(null)
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    if (providers.isEmpty()) return done(null)
    val fix = { l: Location? -> done(l?.let { Fix(it.latitude, it.longitude, Math.round(it.accuracy)) }) }
    // A fix from the last half-minute does (or as old as the caller allows); otherwise the device is asked afresh.
    val recent = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.filter { System.currentTimeMillis() - it.time < maxAge }.minByOrNull { it.accuracy }
    if (recent != null) return fix(recent)
    if (Build.VERSION.SDK_INT >= 30) {
        val cancel = CancellationSignal()
        val main = ContextCompat.getMainExecutor(context)
        lm.getCurrentLocation(providers.first(), cancel, main) { fix(it) }
        Executors.newSingleThreadScheduledExecutor().schedule({ main.execute { cancel.cancel() } }, 15, java.util.concurrent.TimeUnit.SECONDS)
    } else {
        @Suppress("DEPRECATION")
        lm.requestSingleUpdate(providers.first(), { fix(it) }, context.mainLooper)
    }
}

/** The device's position, to read out on the call. Asked of the device
 *  only when pressed, and shown here: it is sent nowhere. */
@Composable
fun Position(modifier: Modifier = Modifier) {
    if (!Features.on("emergencyTools")) return
    val context = LocalContext.current
    var state by remember { mutableStateOf("idle") }
    var at by remember { mutableStateOf<Fix?>(null) }
    fun ask() {
        state = "asking"
        locate(context) { f -> if (f == null) state = "failed" else { at = f; state = "idle" } }
    }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        if (got.values.any { it }) ask() else state = "failed"
    }
    Column(modifier) {
        Tool(if (state == "asking") tr("Finding where you are…") else tr("My location"), enabled = state != "asking") {
            val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
            if (granted) ask() else permit.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        at?.let { f ->
            val lat = String.format(Locale.ROOT, "%.5f", f.lat)
            val lon = String.format(Locale.ROOT, "%.5f", f.lon)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("$lat, $lon", Type.titleMd.tabular)
                T(tr("to within {0} m", f.within.toString()), Type.sm, m.onSurfaceVariant)
            }
            Row(
                Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) {
                    T(tr("Open in maps"), Type.label)
                    Glyph("chevron-right", 18.dp)
                }
            }
        }
        if (state == "failed") T(tr("Couldn’t get your location."), Type.sm, c.danger, Modifier.padding(top = 8.dp))
        T(tr("Your coordinates, to read out if you don’t know where you are. They stay on this device and aren’t sent anywhere."), Type.caption, m.onSurfaceVariant, Modifier.padding(top = 6.dp))
    }
}
