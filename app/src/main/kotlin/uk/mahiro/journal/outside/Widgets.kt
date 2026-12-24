package uk.mahiro.journal.outside

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxHeight
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import android.util.Log
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.mahiro.journal.BuildConfig
import uk.mahiro.journal.R
import uk.mahiro.journal.core.Boot
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.leadSubstances
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.two
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.since
import uk.mahiro.journal.core.stackEnd
import uk.mahiro.journal.core.stacks
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.DarkPalette
import uk.mahiro.journal.gen.LightPalette
import uk.mahiro.journal.ui.endWord
import uk.mahiro.journal.ui.inkedBitmap
import uk.mahiro.journal.ui.screens.exampleDoses
import uk.mahiro.journal.ui.NightRow
import uk.mahiro.journal.ui.nightOverlayBitmaps
import uk.mahiro.journal.ui.restDaysBitmaps
import uk.mahiro.journal.ui.stageWord
import androidx.glance.color.ColorProvider as DayNight
import kotlin.math.floor

/* Two widgets for the home screen. The session going on: where each thing
   in it is and when it ends, with a way to log the next dose and the way
   to help. And the app's ways in: log a dose, mix, safer use, an emergency.
   With the lock on, the first shows nothing from the journal: only the ways in. */
object Widgets {
    /** Whether a session widget is on a home screen. */
    fun placed(context: Context): Boolean =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, SessionWidgetReceiver::class.java)).isNotEmpty()

    private val setting = AtomicBoolean(false)

    /** The pictures the widget picker shows of each (Android 15 on; before that, and until these are made,
     *  the picker has the pictures the app is built with). Made again when the app is installed or updated,
     *  since the system forgets them then, and when its language or its light and dark change; not
     *  otherwise, since the system counts how often and refuses past a few times an hour. */
    fun previews(context: Context) {
        LiveUpdate.scope.launch { previewsNow(context) }
    }

    /** As [previews], and done when it returns. */
    suspend fun previewsNow(context: Context) {
        if (Build.VERSION.SDK_INT < 35) return
        val app = context.applicationContext
        // The words and the colours first: asked for with nothing of the app running, they aren't read yet.
        withContext(Dispatchers.IO) { Boot.all(app) }
        val prefs = app.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        val installed = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val made = "$installed|${Words.lang}|${Store.theme}|6"
        if (prefs.getString("widgetPreviews", null) == made) return
        // One at a time: two asked for at once would each count against what the system allows.
        if (!setting.compareAndSet(false, true)) return
        try {
            val manager = GlanceAppWidgetManager(app)
            val a = manager.setWidgetPreviews(SessionWidgetReceiver::class)
            val b = manager.setWidgetPreviews(ShortcutsWidgetReceiver::class)
            // Refused for now, it's asked again the next time the app is opened.
            if (a == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS && b == a) prefs.edit().putString("widgetPreviews", made).apply()
            else Log.w("Widgets", "The widget previews were refused for now ($a, $b)")
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("Widgets", "The widget previews couldn't be made", e)
        } finally {
            setting.set(false)
        }
    }

    /** Draws the session widgets again, from the journal as it is now. */
    fun update(context: Context) {
        if (!placed(context)) return
        LiveUpdate.scope.launch { runCatching { SessionWidget().updateAll(context.applicationContext) } }
    }
}

/** The app's colours, light or dark as the reader chose in Settings, or as the phone is. */
private class Ink(
    val ground: ColorProvider, val text: ColorProvider, val muted: ColorProvider, val accent: ColorProvider,
    val chip: ColorProvider, val lead: ColorProvider, val onLead: ColorProvider, val doodle: ColorProvider,
    /** The text's colours as plain numbers, for the one view the system draws. */
    val textLight: Int, val textDark: Int, val mutedLight: Int, val mutedDark: Int,
)

private fun ink(): Ink {
    fun pick(light: Color, dark: Color): ColorProvider = when (Store.theme) {
        "light" -> ColorProvider(light)
        "dark" -> ColorProvider(dark)
        else -> DayNight(day = light, night = dark)
    }
    val l = LightPalette
    val d = DarkPalette
    val day = if (Store.theme == "dark") d else l
    val night = if (Store.theme == "light") l else d
    return Ink(
        ground = pick(l.surface, d.surface),
        text = pick(l.text, d.text),
        muted = pick(l.textMuted, d.textMuted),
        accent = pick(l.accent, d.accent),
        chip = pick(l.surfaceMuted, d.surfaceMuted),
        lead = pick(l.accentSubtleHover, d.accentSubtleHover),
        onLead = pick(l.onAccentSubtle, d.onAccentSubtle),
        doodle = pick(l.illustrationLine, d.illustrationLine),
        textLight = day.text.toArgb(), textDark = night.text.toArgb(),
        mutedLight = day.textMuted.toArgb(), mutedDark = night.textMuted.toArgb(),
    )
}

private fun px(context: Context, dp: Float): Int = (dp * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

/** One of the app's line drawings, in a colour that follows light and dark. */
@Composable
private fun Drawn(name: String, size: Dp, color: ColorProvider, stroke: Float = 1.9f) {
    val context = LocalContext.current
    Image(ImageProvider(inkedBitmap(name, px(context, size.value), stroke = stroke)), contentDescription = null, modifier = GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))
}

/** One way into the app, as a key: its drawing over its name. The one that leads is in the accent's
 *  wash, as the journal's own Log a dose is. */
@Composable
private fun Key(ink: Ink, glyph: String, label: String, to: String, modifier: GlanceModifier, leads: Boolean = false, named: Boolean = true, says: String = label) {
    val context = LocalContext.current
    Column(
        modifier.background(if (leads) ink.lead else ink.chip).cornerRadius(16.dp)
            .clickable(actionStartActivity(Arrive.open(context, to))).semantics { contentDescription = says },
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Drawn(glyph, 26.dp, if (leads) ink.onLead else ink.accent, stroke = if (glyph == "flask") 1.9f else 1.75f)
        if (named) {
            Spacer(GlanceModifier.height(3.dp))
            Text(label, maxLines = 1, style = TextStyle(color = if (leads) ink.onLead else ink.text, fontSize = 11.sp, fontWeight = FontWeight.Medium))
        }
    }
}

/** One substance in the session going on: its doses, its name, where it is, and when it ends. */
private class Line(val doses: List<ChartDose>, val label: String, val stage: String, val ends: String?)

/** What the session widget has to say, read before it's drawn. */
private sealed interface Said {
    /** The lock is on: nothing from the journal. */
    data object Locked : Said
    /** `still` for the picture the widget picker keeps: nothing in it counts down. */
    class Live(val session: String, val start: Long, val end: Long, val lines: List<Line>, val now: Long, val still: Boolean = false) : Said
    /** Nothing going on: how long ago the last session ended, and the last four weeks a day at a time,
     *  each day with a session on it in that session's colour. */
    class Quiet(val ago: String?, val days: List<Int?>) : Said
}

/* The session widget isn't the journal's card made small. Going on, it's one picture: the time left,
   counting down, over a line for each substance and the night's curves laid one over another, inked as
   far as now and pencilled from there on. Quiet, it's how long it has
   been, over the last four weeks a dot a day, a week a row. Down its side, the two ways in that matter in a night:
   log a dose, and what to do in an emergency. */
class SessionWidget : GlanceAppWidget() {
    // Drawn for the size it has: the night is a picture, made to fit.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val said = withContext(Dispatchers.IO) { read(context) }
        provideContent { Content(said) }
    }

    private fun read(context: Context): Said {
        if (!Boot.readable(context)) return Said.Locked
        val now = System.currentTimeMillis()
        val sessions = sessionsOf(Journal.data.ingestions)
        val plan = LiveUpdate.current?.takeIf { it.named && now < it.end && it.session == sessions.firstOrNull()?.id } ?: planNow(now)
        // Placed while a session was already going on, with the app closed: nothing yet moves it on as the night goes.
        if (plan != null && LiveUpdate.current == null) LiveUpdate.show(context, plan, now, widgets = false)
        if (plan != null) return Said.Live(plan.session, plan.start, plan.end, linesOf(liveDoses(sessions.first()), now), now)
        val midnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val days = arrayOfNulls<Int>(DAYS)
        // Oldest first, so a day with two sessions on it is the later one's colour.
        for (s in sessions.sortedBy { it.start }) {
            val back = ((midnight + DAY - 1 - s.start) / DAY).toInt()
            if (s.start <= now && back in 0 until DAYS) days[DAYS - 1 - back] = leadSubstances(s).firstOrNull()?.let { Journal.color(it).toArgb() }
        }
        return Said.Quiet(sessions.firstOrNull()?.let { tr("{0} ago", since(it.end, now)) }, days.toList())
    }

    private fun linesOf(doses: List<ChartDose>, now: Long): List<Line> = stacks(doses).mapNotNull { ds ->
        val end = stackEnd(ds) ?: return@mapNotNull null
        val over = now >= end
        Line(ds, ds.last().label, if (over) stageSaid("over") else stageWord(ds, now.toDouble()), if (over) null else endWord(end.toLong(), now))
    }

    // What the widget picker shows before it's placed: the intro's example night, at the size it's placed at.
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(340.dp, 210.dp)))

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val said = withContext(Dispatchers.IO) {
            Boot.all(context)
            val now = System.currentTimeMillis()
            val doses = exampleDoses(now)
            val end = stacks(doses).mapNotNull { stackEnd(it) }.max().toLong()
            Said.Live("", doses.minOf { it.time }, end, linesOf(doses, now), now, still = true)
        }
        provideContent { Content(said) }
    }

    /** The time left, large, and kept by the system between one drawing of the widget and the next. */
    @Composable
    private fun Countdown(ink: Ink, end: Long, now: Long, sp: Float) {
        val context = LocalContext.current
        val (before, after) = tr("{0} left", "\u0000").split('\u0000').let { it[0] to it.getOrElse(1) { "" } }
        val views = RemoteViews(context.packageName, R.layout.widget_countdown).apply {
            setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (end - now), null, true)
            setChronometerCountDown(R.id.countdown, true)
            setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_SP, sp)
            setTextViewText(R.id.before, before)
            setTextViewText(R.id.after, after)
            val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            for ((id, light, dark) in listOf(Triple(R.id.countdown, ink.textLight, ink.textDark), Triple(R.id.before, ink.mutedLight, ink.mutedDark), Triple(R.id.after, ink.mutedLight, ink.mutedDark))) {
                if (Build.VERSION.SDK_INT >= 31) setColorInt(id, "setTextColor", light, dark) else setTextColor(id, if (night) dark else light)
            }
        }
        // A view the system draws takes all the room it's offered: it's given its own height, and the picture keeps the rest.
        AndroidRemoteViews(views, GlanceModifier.fillMaxWidth().height(headOf(context, sp).dp))
    }

    /** How tall the time left stands, at the size it's set in. */
    private fun headOf(context: Context, sp: Float): Float = sp * 1.22f * context.resources.configuration.fontScale

    /** The same, standing still: for the picture the widget picker keeps. */
    @Composable
    private fun Stopped(ink: Ink, end: Long, now: Long, sp: Float) {
        val (before, after) = tr("{0} left", "\u0000").split('\u0000').let { it[0] to it.getOrElse(1) { "" } }
        val minutes = (end - now) / 60_000
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            if (before.isNotEmpty()) Text(before, maxLines = 1, style = TextStyle(color = ink.muted, fontSize = 13.sp), modifier = GlanceModifier.padding(bottom = 4.dp))
            Text("${minutes / 60}:${two((minutes % 60).toInt())}:00", maxLines = 1, style = TextStyle(color = ink.text, fontSize = sp.sp, fontWeight = FontWeight.Medium))
            if (after.isNotEmpty()) Text(after, maxLines = 1, style = TextStyle(color = ink.muted, fontSize = 13.sp), modifier = GlanceModifier.padding(bottom = 4.dp))
        }
    }

    /** Two pictures the same size, one on the other: what's in its own colours, and what's in the text's. */
    @Composable
    private fun Layered(ink: Ink, pictures: Pair<android.graphics.Bitmap, android.graphics.Bitmap>, height: Dp, says: String) {
        Box(GlanceModifier.fillMaxWidth().height(height)) {
            Image(ImageProvider(pictures.first), contentDescription = says, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Image(ImageProvider(pictures.second), contentDescription = null, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = ColorFilter.tint(ink.text))
        }
    }

    @Composable
    private fun Content(said: Said) {
        val ink = ink()
        val context = LocalContext.current
        val size = LocalSize.current
        val metrics = context.resources.displayMetrics
        // The keys stand down the side where there's room for them beside the picture.
        val keys = size.width >= 200.dp && size.height >= 110.dp
        val named = size.height >= 150.dp
        val rail = if (keys) 66f + 10f else 0f
        val open = if (said is Said.Live && said.session.isNotEmpty()) "session:" + said.session else "journal"
        Row(GlanceModifier.fillMaxSize().appWidgetBackground().background(ink.ground).cornerRadius(24.dp).padding(8.dp)) {
            Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 8.dp, top = 6.dp, bottom = 4.dp).clickable(actionStartActivity(Arrive.open(context, open)))) {
                val w = (size.width.value - 16 - 8 - rail).coerceAtLeast(40f)
                val h = size.height.value - 16 - 10
                when (said) {
                    is Said.Live -> {
                        // Short, the time left is smaller and the lines have what's left.
                        val sp = if (h < 120) 20f else if (said.end - said.now >= 10 * 3_600_000L && w < 200) 26f else 30f
                        if (said.still) Stopped(ink, said.end, said.now, sp) else Countdown(ink, said.end, said.now, sp)
                        val head = headOf(context, sp)
                        val block = (h - head - 6).coerceAtLeast(24f)
                        // As many as there's room for: what's still going on before what's over.
                        val fit = ((block - 70) / 17).toInt().coerceAtLeast(1)
                        val shown = if (said.lines.size <= fit) said.lines else said.lines.filter { it.ends != null }.take(fit).ifEmpty { said.lines.take(fit) }
                        Spacer(GlanceModifier.height(6.dp))
                        Layered(
                            ink,
                            nightOverlayBitmaps(
                                shown.map { NightRow(it.doses, it.label, it.stage, it.ends?.let { at -> tr("ends {0}", at) }, it.ends) },
                                said.start, said.end, said.now, px(context, w), px(context, block), metrics.density,
                                metrics.density * context.resources.configuration.fontScale, tr("now"),
                            ),
                            block.dp,
                            shown.joinToString(tr(", ")) { line -> line.label + " " + line.stage + (line.ends?.let { " " + tr("ends {0}", it) } ?: "") },
                        )
                    }
                    is Said.Quiet -> if (said.ago == null) Resting(ink, tr("Journal"), null) else {
                        // Each line is given its height, a Chinese line's, which is taller than a Latin one:
                        // left to measure themselves, the lines pushed the last one out of the widget.
                        val scale = context.resources.configuration.fontScale
                        val big = if (h < 120) 20 else 28
                        val label = 13 * 1.5f * scale
                        val ago = big * 1.5f * scale
                        val foot = 11 * 1.5f * scale
                        Text(tr("Last session"), maxLines = 1, style = TextStyle(color = ink.muted, fontSize = 13.sp), modifier = GlanceModifier.height(label.dp))
                        Text(said.ago, maxLines = 1, style = TextStyle(color = ink.text, fontSize = big.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.height(ago.dp))
                        // The four weeks have what's left of the height, with a line under them saying what they are.
                        val grid = floor(h - label - ago - 4 - foot)
                        if (grid >= 44) {
                            Spacer(GlanceModifier.height(4.dp))
                            Layered(ink, restDaysBitmaps(said.days, px(context, w), px(context, grid), metrics.density), grid.dp, tr("Last 4 weeks"))
                            Row(GlanceModifier.fillMaxWidth().height(foot.dp), verticalAlignment = Alignment.Bottom) {
                                Text(tr("Last 4 weeks"), maxLines = 1, style = TextStyle(color = ink.muted, fontSize = 11.sp), modifier = GlanceModifier.defaultWeight())
                                Text(tr("Today"), maxLines = 1, style = TextStyle(color = ink.muted, fontSize = 11.sp))
                            }
                        }
                    }
                    Said.Locked -> Resting(ink, tr("Journal"), tr("Locked"))
                }
            }
            if (keys) {
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.width(66.dp).fillMaxHeight()) {
                    Key(ink, "plus", tr("Log"), if (said is Said.Live) "log-join" else "log", GlanceModifier.fillMaxWidth().defaultWeight(), leads = true, named = named, says = tr("Log a dose"))
                    Spacer(GlanceModifier.height(6.dp))
                    Key(ink, "lifebuoy", tr("Emergency"), "emergency", GlanceModifier.fillMaxWidth().defaultWeight(), named = named, says = tr("In an emergency"))
                }
            }
        }
    }

    /** Nothing to draw: the journal's own drawing, and a word or two. */
    @Composable
    private fun Resting(ink: Ink, title: String, sub: String?) {
        Drawn("notebook", 34.dp, ink.doodle)
        Spacer(GlanceModifier.height(8.dp))
        Text(title, maxLines = 1, style = TextStyle(color = ink.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
        if (sub != null) Text(sub, maxLines = 1, style = TextStyle(color = ink.muted, fontSize = 13.sp))
    }

    private companion object {
        const val DAY = 86_400_000L
        const val DAYS = 28
    }
}

class ShortcutsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // The words, too: its names are in the reader's language.
        withContext(Dispatchers.IO) { Boot.all(context) }
        provideContent { Content() }
    }

    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(340.dp, 84.dp)))

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        withContext(Dispatchers.IO) { Boot.all(context) }
        provideContent { Content() }
    }

    @Composable
    private fun Content() {
        val ink = ink()
        val size = LocalSize.current
        // A name under each drawing where the widget is tall enough for both.
        val named = size.height >= 64.dp && size.width >= 240.dp
        val ways = listOf(
            Triple("plus", tr("Log"), "log"),
            Triple("flask", tr("Mix"), "mix"),
            Triple("shield", tr("Safer use"), "safer"),
            Triple("lifebuoy", tr("Emergency"), "emergency"),
        )
        Row(GlanceModifier.fillMaxSize().appWidgetBackground().background(ink.ground).cornerRadius(24.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ways.forEachIndexed { k, (drawing, label, to) ->
                if (k > 0) Spacer(GlanceModifier.width(6.dp))
                Key(ink, drawing, label, to, GlanceModifier.defaultWeight().fillMaxHeight(), leads = k == 0, named = named)
            }
        }
    }
}

class SessionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SessionWidget()
}

class ShortcutsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShortcutsWidget()
}
