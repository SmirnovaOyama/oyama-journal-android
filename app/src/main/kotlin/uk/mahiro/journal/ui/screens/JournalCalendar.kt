@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package uk.mahiro.journal.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.mahiro.journal.BuildConfig
import uk.mahiro.journal.core.CalendarBlock
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Month
import uk.mahiro.journal.core.Session
import uk.mahiro.journal.core.SessionMeta
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.blocksOf
import uk.mahiro.journal.core.byDay
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.dateOf
import uk.mahiro.journal.core.dayKey
import uk.mahiro.journal.core.dayLabel
import uk.mahiro.journal.core.firstDayOf
import uk.mahiro.journal.core.leadSubstances
import uk.mahiro.journal.core.monthKey
import uk.mahiro.journal.core.monthOfDay
import uk.mahiro.journal.core.monthsOf
import uk.mahiro.journal.core.sessionName
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.weeksOf
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Disclosure
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LocalDark
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.SessionMark
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.dateText
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.openLink
import uk.mahiro.journal.ui.tabular
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/* The journal's log as a calendar, and as a map (the site's
   components/JournalCalendar.tsx and SessionViews.tsx): how often, when and
   where are easier seen than read. Each is one item of the journal's page.

   The calendar is a month to a block, newest first, as the list runs. Under
   each day, a disc for each thing in each session begun on it, tucked
   together, and "+n" past six; a day without one is grey, and today is in
   the accent. A day with one session opens it, as its row would; a day with
   more is chosen instead: the grey fill glides to it from the day chosen
   before, its discs spread apart so every colour shows, and its sessions
   unfold as rows under its month. Months with nothing in them fold into one
   line, so a long record stays short. Days, months and their names are the
   device's, by its time zone as it is now.

   A month's numbers are drawn, not built: only the days with something on
   them are parts of the page, so years of months cost little. */

/* ── how it is written ──────────────────────────────────────────────── */

/** How the calendar writes its dates, made once for the reader's language and the device's time
 *  zone: "December 2026", and "Friday 4 December 2026" (a day's name for a screen reader, with
 *  its year, as months of other years have the same days). By the calendar the days are counted
 *  in, whatever the year: a year mistyped as 202 is still its own January. */
private class Formats(val locale: Locale, val zone: ZoneId) {
    private fun of(skeleton: String, plain: String) =
        runCatching { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale) }.getOrElse { DateTimeFormatter.ofPattern(plain, locale) }

    private val month = of("yMMMM", "MMMM y")
    private val day = of("yMMMMEEEEd", "EEEE d MMMM y")

    fun month(mo: Month): String = month.format(dateOf(mo.y, mo.m, 1, zone))
    fun day(mo: Month, d: Int): String = day.format(dateOf(mo.y, mo.m, d, zone))

    /** "March 2025 – August 2025", each month as its heading writes it; or the one month a run of one is. */
    fun run(gap: CalendarBlock.Gap): String = if (gap.oldest == gap.newest) month(gap.oldest) else "${month(gap.oldest)} – ${month(gap.newest)}"
}

private val NUMBER = Type.sm.tabular
private val WEIGHTS = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)
private val WEEKDAY = Type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
private val COUNT = Type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium)

/** What every month is drawn with: its numbers and weekdays laid out once, and the sizes they give, in pixels. */
private class Ink(private val measurer: TextMeasurer, density: Density, weekdays: List<String>) {
    private val numbers = HashMap<Int, TextLayoutResult>()
    private val counts = HashMap<String, TextLayoutResult>()
    val weekdays = weekdays.map { measurer.measure(it, WEEKDAY) }

    /** A day's number in its day's weight: 0 with nothing on it, 1 with something, 2 today. */
    fun number(d: Int, weight: Int): TextLayoutResult = numbers.getOrPut(weight * 32 + d) { measurer.measure(d.toString(), NUMBER.copy(fontWeight = WEIGHTS[weight])) }

    /** "+3": what's past the discs that fit. */
    fun count(text: String): TextLayoutResult = counts.getOrPut(text) { measurer.measure(text, COUNT) }

    /** Above a number in its day. */
    val lift = with(density) { 5.dp.roundToPx() }

    /** The weekdays' line, with the air under it. */
    val head = this.weekdays.maxOf { it.size.height } + with(density) { 12.dp.roundToPx() }

    /** Where a day's discs are centred, from its top: every day keeps the room, marked or not, so every week is as tall as any other. */
    val band = lift + number(8, 0).size.height + with(density) { 8.dp.roundToPx() }

    /** A day, tall enough for a finger. */
    val cell = band + with(density) { 15.dp.roundToPx() }
    val round = with(density) { Tok.radiusMd.dp.toPx() }
}

/** The colours a month is drawn in. */
private class Tones(val text: Color, val muted: Color, val today: Color, val fill: Color, val pressed: Color, val ground: Color)

/** The day a key ends in: 4 for "2026-12-04". */
private fun dayIn(k: String) = k.substring(k.lastIndexOf('-') + 1).toInt()

/* ── the fill ───────────────────────────────────────────────────────── */

/* The chosen day is filled, as a row under a finger is. The fill is one block
   behind the days: it fades in on the first day chosen, glides to the next on
   a spring, out of one month and into another where they differ, and fades
   out when the day is closed. It is kept as the day it lies on and how far it
   still has to go to get there, so it lands on its day even while the months
   between move (the rows of the day before folding away above it). */
private class Glide {
    /** The calendar itself: every month's place is measured from its top. */
    var frame: LayoutCoordinates? = null

    /** The day the fill lies on, or is on its way to. */
    var day by mutableStateOf<String?>(null)

    /** The month it is leaving, while it glides from one to another. */
    var from by mutableStateOf<String?>(null)
    val carry = Animatable(Offset.Zero, Offset.VectorConverter)
    val alpha = Animatable(0f)

    /** A day's width: every month's is the same. */
    var col by mutableFloatStateOf(0f)

    private class Spot(var lead: Int) {
        var top by mutableFloatStateOf(0f)
    }

    private val spots = HashMap<String, Spot>()

    /** A month's grid is where it is: how far down the calendar, and how many places come before its 1st. */
    fun seat(month: String, lead: Int, at: LayoutCoordinates) {
        val frame = frame?.takeIf { it.isAttached } ?: return
        val spot = spots.getOrPut(month) { Spot(lead) }
        spot.lead = lead
        spot.top = frame.localPositionOf(at, Offset.Zero).y
        col = at.size.width / 7f
    }

    fun leave(month: String) {
        spots.remove(month)
    }

    /** A day's place in its own month's grid. */
    fun within(lead: Int, k: String, ink: Ink): Offset = (lead + dayIn(k) - 1).let { Offset(it % 7 * col, (ink.head + it / 7 * ink.cell).toFloat()) }

    /** A day's place in the calendar. */
    fun place(k: String, ink: Ink): Offset? = spots[monthOfDay(k)]?.let { within(it.lead, k, ink) + Offset(0f, it.top) }

    /** A day's place as another month's grid sees it. */
    fun seenFrom(month: String, k: String, ink: Ink): Offset? = spots[month]?.let { mine -> place(k, ink)?.minus(Offset(0f, mine.top)) }
}

/* ── the calendar ───────────────────────────────────────────────────── */

/** The sessions by the day, newest month first. `onlyStarred` says only favourites are shown, so a
 *  run of months folded has none of them rather than nothing. */
@Composable
fun JournalCalendar(sessions: List<Session>, now: Long, modifier: Modifier = Modifier, onlyStarred: Boolean = false, onOpen: (Session) -> Unit) {
    val locale = Words.locale
    val firstDay = firstDayOf(locale.toLanguageTag())
    // The device's time zone as it is now: `now` moves on every minute, so a change of zone
    // while the page is open moves the days, and the dates' names, with it.
    val zone = ZoneId.systemDefault()
    val f = remember(locale, zone) { Formats(locale, zone) }
    val days = remember(sessions, zone) { byDay(sessions, zone) }
    val today = dayKey(now, zone)
    // Laid out again when the month turns, not every minute.
    val thisMonth = monthOfDay(today)
    val blocks = remember(days, sessions, thisMonth) {
        val used = days.keys.mapTo(HashSet(), ::monthOfDay)
        blocksOf(monthsOf(sessions.map { it.start }, now, zone), { monthKey(it) in used }, now, zone)
    }
    // Each day's discs, every session's colours in the order they began: a session's are its mark's, as its row has them.
    val colours = Journal.data.colors
    val hues = remember(days, colours) { days.mapValues { (_, list) -> list.flatMap { s -> leadSubstances(s).map { Journal.color(it) } } } }
    // The weekdays' initials, from the first day of the week (0 is Sunday).
    val weekdays = remember(locale, firstDay) {
        List(7) { DayOfWeek.of((firstDay + it + 6) % 7 + 1).getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, locale) }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val ink = remember(measurer, density, weekdays) { Ink(measurer, density, weekdays) }
    val tones = Tones(m.onSurface, m.onSurfaceVariant, c.accentInk, c.surfaceHover, c.surfacePressed, m.surface)

    // The day whose sessions are laid out under its month, if any. Turning Favourites on or off
    // closes it, and so does its having one session or none left; it doesn't open again by itself.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var starred by rememberSaveable { mutableStateOf(onlyStarred) }
    val chosen = open?.takeIf { starred == onlyStarred && (days[it]?.size ?: 0) > 1 }
    if (starred != onlyStarred || open != chosen) SideEffect {
        starred = onlyStarred
        open = chosen
    }

    val glide = remember { Glide() }
    val move = Motion.spatial<Offset>()
    val fadeIn = Motion.standard<Float>(Tok.durationQuick)
    LaunchedEffect(chosen) {
        val had = glide.day
        if (chosen == null) {
            glide.alpha.animateTo(0f, fadeIn)
            glide.day = null
            glide.from = null
            glide.carry.snapTo(Offset.Zero)
        } else if (had != null && had != chosen && glide.alpha.value > 0f) {
            // Still on screen (or fading out): it glides from where it is.
            val a = glide.place(had, ink)
            val b = glide.place(chosen, ink)
            glide.from = monthOfDay(had).takeIf { it != monthOfDay(chosen) }
            glide.day = chosen
            if (a != null && b != null) glide.carry.snapTo(glide.carry.value + a - b)
            coroutineScope {
                launch { glide.alpha.animateTo(1f, fadeIn) }
                launch {
                    glide.carry.animateTo(Offset.Zero, move)
                    glide.from = null
                }
            }
        } else {
            glide.from = null
            glide.day = chosen
            glide.carry.snapTo(Offset.Zero)
            glide.alpha.animateTo(1f, fadeIn)
        }
    }

    Column(modifier.fillMaxWidth().onGloballyPositioned { glide.frame = it }) {
        blocks.forEachIndexed { n, b -> when (b) {
            is CalendarBlock.Gap -> key("gap:" + monthKey(b.oldest)) {
                T(
                    tr("{0}: {1}", f.run(b), if (onlyStarred) tr("No favourites") else tr("Nothing logged")),
                    Type.sm, m.onSurfaceVariant, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
                )
            }
            is CalendarBlock.Of -> key(monthKey(b.month)) {
                val mo = b.month
                val opened = chosen?.takeIf { monthOfDay(it) == monthKey(mo) }?.let { days[it] }
                Column {
                    MonthTitle(f.month(mo), first = n == 0)
                    // The grid and the chosen day's rows are one group: its foot squares off where they hang from it.
                    val foot by animateDpAsState(if (opened != null) 4.dp else 20.dp, Motion.spatial(), label = "foot")
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = foot.coerceAtLeast(0.dp), bottomStart = foot.coerceAtLeast(0.dp)),
                        color = m.surface,
                    ) {
                        MonthGrid(mo, firstDay, days, hues, today, chosen, ink, tones, glide, f, Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) { k, list ->
                            if (list.size == 1) onOpen(list[0]) else open = if (open == k) null else k
                        }
                    }
                    // The chosen day's sessions, each row naming its day as in the list. While they fold away they are still the day's that was.
                    val kept = remember { arrayOfNulls<List<Session>>(1) }
                    if (opened != null) kept[0] = opened
                    val rows = opened ?: kept[0].orEmpty()
                    Disclosure(opened != null) {
                        Column(Modifier.padding(top = ListItemDefaults.SegmentedGap).animateContentSize(Motion.spatial())) {
                            rows.forEachIndexed { k, s -> key(s.id) { SessionLine(s, k + 1, rows.size + 1, onOpen) } }
                        }
                    }
                }
            }
        } }
    }
}

/** A month's name over its block, set as the page's headings are. The first sits close under the heading the calendar came with. */
@Composable
private fun MonthTitle(text: String, first: Boolean) {
    Box(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (first) 0.dp else 20.dp, bottom = 8.dp).heightIn(min = 32.dp).semantics { heading() },
        contentAlignment = Alignment.CenterStart,
    ) { T(text, Type.group, m.onSurfaceVariant) }
}

/** A session's row, as the list draws it. */
@Composable
private fun SessionLine(s: Session, index: Int, count: Int, onOpen: (Session) -> Unit) {
    val meta = Journal.data.meta[s.id]
    val accent = c.accent
    Segment(
        index, count,
        onClick = { onOpen(s) },
        leading = { SessionMark(leadSubstances(s).map { Journal.color(it) }, 40.dp) },
        supporting = { T(sessionName(s), Type.sm, maxLines = 2) },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                meta?.rating?.let { T(it, Type.caption.tabular, m.onSurfaceVariant) }
                if (meta?.favorite == true) Glyph("heart", 16.dp, accent, stroke = 2.5f)
                T(clockOf(s.start), Type.caption.tabular, m.onSurfaceVariant)
            }
        },
    ) { T(meta?.title?.takeIf { it.isNotBlank() } ?: dayLabel(s.start)) }
}

/** A day that is a part of the page: one with sessions, or today with none, which is still read out. */
private class Marked(val slot: Int, val d: Int, val k: String, val list: List<Session>?)

/** One month: the weekdays' initials, and its days in weeks under them. */
@Composable
private fun MonthGrid(
    mo: Month,
    firstDay: Int,
    days: Map<String, List<Session>>,
    hues: Map<String, List<Color>>,
    today: String,
    chosen: String?,
    ink: Ink,
    tones: Tones,
    glide: Glide,
    f: Formats,
    modifier: Modifier = Modifier,
    onDay: (String, List<Session>) -> Unit,
) {
    val month = monthKey(mo)
    val cells = remember(mo, firstDay) { weeksOf(mo, firstDay).flatten() }
    val lead = cells.indexOfFirst { it != null }
    val marked = remember(cells, days, today, month) {
        cells.mapIndexedNotNull { slot, d ->
            if (d == null) return@mapIndexedNotNull null
            val k = "$month-${d.toString().padStart(2, '0')}"
            if (k in days || k == today) Marked(slot, d, k, days[k]) else null
        }
    }
    val todayAt = if (monthOfDay(today) == month) lead + dayIn(today) - 1 else -1
    // The day under a finger: it darkens as a row does, and its discs spread while it is held.
    var pressed by remember { mutableStateOf<Int?>(null) }
    val last = remember { intArrayOf(-1) }
    pressed?.let { last[0] = it }
    val press by animateFloatAsState(if (pressed != null) 1f else 0f, if (pressed != null) snap() else Motion.standard(Tok.durationQuick), label = "press")
    DisposableEffect(month) { onDispose { glide.leave(month) } }

    /** A day's name for a screen reader: with its year, and on today, "Today". */
    fun name(x: Marked): String = f.day(mo, x.d).let { if (x.k == today) tr("{0}, {1}", tr("Today"), it) else it }

    Layout(
        content = {
            for (x in marked) key(x.k) {
                val list = x.list
                if (list == null) Spacer(Modifier.semantics { contentDescription = name(x) })
                else DayDiscs(
                    hues[x.k].orEmpty(), chosen == x.k || pressed == x.slot, ink, tones,
                    Modifier
                        .semantics {
                            contentDescription = tr(
                                "{0}: {1}", name(x),
                                tr("{0}, {1}", if (list.size == 1) tr("1 session") else tr("{0} sessions", list.size), list.joinToString(tr(", ")) { sessionName(it) }),
                            )
                            // A day that lays its rows out says whether it has.
                            if (list.size > 1) {
                                if (chosen == x.k) collapse { onDay(x.k, list); true } else expand { onDay(x.k, list); true }
                            }
                        }
                        .clickable(interactionSource = null, indication = null, role = Role.Button) { onDay(x.k, list) },
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { glide.seat(month, lead, it) }
            .pointerInput(marked, ink) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val row = floor((down.position.y - ink.head) / ink.cell).toInt()
                    val slot = row * 7 + (down.position.x / (size.width / 7f)).toInt().coerceIn(0, 6)
                    try {
                        pressed = slot.takeIf { s -> row >= 0 && marked.any { it.slot == s && it.list != null } }
                        // Until the finger lifts, or the page takes it to scroll.
                        waitForUpOrCancellation(PointerEventPass.Initial)
                    } finally {
                        pressed = null
                    }
                }
            }
            .drawBehind {
                val col = size.width / 7f
                val box = Size(col, ink.cell.toFloat())
                val corner = CornerRadius(ink.round)
                fun at(slot: Int) = Offset(slot % 7 * col, (ink.head + slot / 7 * ink.cell).toFloat())
                ink.weekdays.forEachIndexed { i, w -> drawText(w, tones.muted, Offset(i * col + (col - w.size.width) / 2, 0f)) }
                // The fill, where it is on its way to its day: in its day's month, and in the one it is leaving.
                val on = glide.day
                if (on != null && (monthOfDay(on) == month || glide.from == month)) {
                    val place = if (monthOfDay(on) == month) glide.within(lead, on, ink) else glide.seenFrom(month, on, ink)
                    val a = glide.alpha.value
                    if (place != null && a > 0f) drawRoundRect(tones.fill, place + glide.carry.value, box, corner, alpha = a)
                }
                if (press > 0f && last[0] >= 0) drawRoundRect(tones.pressed, at(last[0]), box, corner, alpha = press)
                cells.forEachIndexed { slot, d ->
                    if (d == null) return@forEachIndexed
                    val has = marked.any { it.slot == slot && it.list != null }
                    val n = ink.number(d, if (slot == todayAt) 2 else if (has) 1 else 0)
                    drawText(n, if (slot == todayAt) tones.today else if (has) tones.text else tones.muted, at(slot) + Offset((col - n.size.width) / 2, ink.lift.toFloat()))
                }
            },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val col = width / 7f
        val box = Constraints.fixed(col.roundToInt(), ink.cell)
        val placed = measurables.map { it.measure(box) }
        layout(width, ink.head + cells.size / 7 * ink.cell) {
            placed.forEachIndexed { i, p -> marked[i].slot.let { p.place((it % 7 * col).roundToInt(), ink.head + it / 7 * ink.cell) } }
        }
    }
}

/* ── the day's discs ────────────────────────────────────────────────── */

/* Under a day, a disc for each thing taken in each session begun on it,
   tucked well under one another so a busy day still fits its column. When
   the day is chosen, or held under a finger, they spread apart on a spring,
   each a little after the one before it from the middle out, so every colour
   shows, as far as the day is wide; past DISCS the rest are counted. */

private const val DISCS = 6
private val DISC = 9.dp
private val REST = 4.5.dp
private val SPREAD = 12.dp
private val RING = 1.5.dp

@Composable
private fun DayDiscs(hues: List<Color>, spread: Boolean, ink: Ink, tones: Tones, modifier: Modifier = Modifier) {
    val shown = hues.take(DISCS)
    val more = hues.size - shown.size
    val n = shown.size + if (more > 0) 1 else 0
    val mid = (n - 1) / 2f
    // How far each has spread, 0 to 1: made the first time the day is touched, as most never are.
    var parts by remember(n) { mutableStateOf<List<Animatable<Float, AnimationVector1D>>?>(null) }
    val spring = Motion.spatial<Float>()
    LaunchedEffect(spread, n) {
        if (!spread && parts == null) return@LaunchedEffect
        val each = parts ?: List(n) { Animatable(0f) }.also { parts = it }
        each.forEachIndexed { i, a ->
            launch {
                if (spread) delay((abs(i - mid) * 25).toLong())
                a.animateTo(if (spread) 1f else 0f, spring)
            }
        }
    }
    Spacer(
        modifier.drawBehind {
            val disc = DISC.toPx()
            val rest = REST.toPx()
            val count = if (more > 0) ink.count("+" + if (more > 9) "9" else more.toString()) else null
            // What the last of them reaches past its own place: the day keeps its discs within its width.
            val reach = count?.let { it.size.width + 2.dp.toPx() } ?: (disc / 2 + RING.toPx())
            val wide = if (n > 1) max(rest, min(SPREAD.toPx(), (size.width / 2 - reach) * 2 / (n - 1))) else rest
            val y = ink.band.toFloat()
            fun x(i: Int) = size.width / 2 + (i - mid) * (rest + (wide - rest) * (parts?.getOrNull(i)?.value ?: 0f))
            for (i in shown.indices) {
                // A thin cut of the ground's colour keeps each disc's edge clear of the one under it.
                drawCircle(tones.ground, disc / 2 + RING.toPx(), Offset(x(i), y))
                drawCircle(shown[i], disc / 2, Offset(x(i), y))
            }
            // The count starts clear of the last disc's cut, which would take half of its "+".
            if (count != null) drawText(count, tones.muted, Offset(x(n - 1) + 2.dp.toPx(), y - count.size.height / 2f))
        },
    )
}

/* ── the map ────────────────────────────────────────────────────────── */

/* The sessions pinned to a place, drawn by where they were: each a session's
   own mark, and a tap opens it. Under the map, the same sessions as rows.

   The site draws its map from OpenStreetMap's tiles, only when asked, as
   OpenStreetMap then sees roughly where the sessions were. So does this,
   where the app is allowed on the internet at all; where it is not (it has
   never asked to be), nothing is fetched and nothing is asked: the marks
   stand by where they were on a plain ground, at once. */

private const val TILE = 256
private const val DAY = 86_400_000L

private fun worldX(lon: Double, z: Int) = (lon + 180) / 360 * TILE * 2.0.pow(z)
private fun worldY(lat: Double, z: Int): Double {
    val r = lat.coerceIn(-85.0, 85.0) * PI / 180
    return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * TILE * 2.0.pow(z)
}

private class Pin(val s: Session, val meta: SessionMeta, val lat: Double, val lon: Double)

/** What the map shows: how close, and where its top left corner is in the world at that zoom. */
private class MapView(val z: Int, val left: Double, val top: Double)

/** The closest zoom that fits every pin, with a margin, no closer than a neighbourhood. */
private fun viewOf(pins: List<Pin>, w: Double, h: Double): MapView {
    val west = pins.minOf { it.lon }
    val east = pins.maxOf { it.lon }
    val south = pins.minOf { it.lat }
    val north = pins.maxOf { it.lat }
    var z = 16
    while (z > 1) {
        if (worldX(east, z) - worldX(west, z) < w - 64 && worldY(south, z) - worldY(north, z) < h - 64) break
        z--
    }
    return MapView(z, (worldX(east, z) + worldX(west, z)) / 2 - w / 2, (worldY(south, z) + worldY(north, z)) / 2 - h / 2)
}

/** One of OpenStreetMap's tiles, and where it lies on the map. */
private class Tile(val key: String, val z: Int, val x: Int, val y: Int, val left: Float, val top: Float)

private fun tilesOf(view: MapView, w: Double, h: Double): List<Tile> {
    val n = 1 shl view.z
    val out = ArrayList<Tile>()
    for (ty in floor(view.top / TILE).toInt()..floor((view.top + h) / TILE).toInt()) {
        if (ty < 0 || ty >= n) continue
        for (tx in floor(view.left / TILE).toInt()..floor((view.left + w) / TILE).toInt()) {
            out += Tile("${view.z}/$tx/$ty", view.z, Math.floorMod(tx, n), ty, (tx * TILE - view.left).toFloat(), (ty * TILE - view.top).toFloat())
        }
    }
    return out
}

/** OpenStreetMap's own tiles, under its tile usage policy: a few, on request, with its credit shown
 *  and the app named. Kept while the app is open and no longer, so nothing of where a session was
 *  is left on the device outside the journal. */
private object Tiles {
    private val kept = object : LinkedHashMap<String, ImageBitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 48
    }

    fun had(t: Tile): ImageBitmap? = synchronized(kept) { kept["${t.z}/${t.x}/${t.y}"] }

    /** A tile that can't be fetched is null: the plain ground stays, not a broken picture. */
    suspend fun fetch(t: Tile): ImageBitmap? = had(t) ?: withContext(Dispatchers.IO) {
        runCatching {
            val link = URL("https://tile.openstreetmap.org/${t.z}/${t.x}/${t.y}.png").openConnection() as HttpURLConnection
            try {
                link.connectTimeout = 10_000
                link.readTimeout = 10_000
                link.setRequestProperty("User-Agent", "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME}")
                if (link.responseCode == 200) link.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap() else null
            } finally {
                link.disconnect()
            }
        }.getOrNull()
    }?.also { synchronized(kept) { kept["${t.z}/${t.x}/${t.y}"] = it } }
}

@Composable
fun SessionMap(sessions: List<Session>, modifier: Modifier = Modifier, onOpen: (Session) -> Unit) {
    val meta = Journal.data.meta
    val pins = remember(sessions, meta) {
        sessions.mapNotNull { s ->
            val m = meta[s.id] ?: return@mapNotNull null
            val lat = m.lat?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val lon = m.lon?.takeIf { it.isFinite() } ?: return@mapNotNull null
            Pin(s, m, lat, lon)
        }
    }
    if (pins.isEmpty()) {
        T(
            tr("No session is pinned to a place yet. On a session’s page, Pin location records where you are."),
            Type.sm, m.onSurfaceVariant, modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }
    val context = LocalContext.current
    val online = remember(context) { context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED }
    var asked by rememberSaveable { mutableStateOf(false) }
    val colours = Journal.data.colors
    val hues = remember(pins, colours) { pins.associate { p -> p.s.id to leadSubstances(p.s).map { Journal.color(it) }.take(4) } }
    val now = System.currentTimeMillis()
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth.value.toDouble()
            val h = (w * 0.75).coerceIn(260.0, 420.0).roundToInt().toDouble()
            Box(Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(20.dp)).background(m.surface)) {
                if (online && !asked) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        T(
                            (if (pins.size == 1) tr("1 session is pinned to a place.") else tr("{0} sessions are pinned to a place.", pins.size)) +
                                " " + tr("The map is drawn from OpenStreetMap, which then sees roughly where they are."),
                            Type.sm, m.onSurfaceVariant, align = TextAlign.Center,
                        )
                        Btn(tr("Show the map"), kind = BtnKind.Tonal) { asked = true }
                    }
                } else {
                    val view = remember(pins, w, h) { viewOf(pins, w, h) }
                    Ground(view, if (online) remember(view, w, h) { tilesOf(view, w, h) } else emptyList())
                    // On a map the marks stand on the page's own colour; on the plain ground, a step apart from it.
                    val plate = if (online) m.surface else m.surfaceContainerHigh
                    for (p in pins) key(p.s.id) {
                        val said = p.meta.title?.takeIf { it.isNotBlank() } ?: p.meta.place?.takeIf { it.isNotBlank() } ?: dateText(p.s.start, "yMd")
                        Box(
                            Modifier
                                .offset((worldX(p.lon, view.z) - view.left).dp - 20.dp, (worldY(p.lat, view.z) - view.top).dp - 20.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onOpen(p.s) }
                                .semantics { contentDescription = said },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(28.dp).background(plate, CircleShape), contentAlignment = Alignment.Center) {
                                SessionMark(hues[p.s.id].orEmpty(), 24.dp, ground = plate)
                            }
                        }
                    }
                    if (online) T(
                        "© OpenStreetMap", COUNT, m.onSurfaceVariant,
                        Modifier.align(Alignment.BottomEnd).background(m.surface).clickable { openLink(context, "https://www.openstreetmap.org/copyright") }.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        pins.forEachIndexed { k, p ->
            key(p.s.id) {
                Segment(
                    k, pins.size,
                    onClick = { onOpen(p.s) },
                    leading = { SessionMark(hues[p.s.id].orEmpty(), 40.dp) },
                    trailing = { T(dateText(p.s.start, if (now - p.s.start > 300 * DAY) "yMMMd" else "MMMd"), Type.caption.tabular, m.onSurfaceVariant) },
                ) { T(p.meta.place?.takeIf { it.isNotBlank() } ?: p.meta.title?.takeIf { it.isNotBlank() } ?: tr("Pinned"), maxLines = 1) }
            }
        }
    }
}

/** What the marks stand on: a plain ground ruled like a plan, and over it the map's tiles as they arrive. */
@Composable
private fun Ground(view: MapView, tiles: List<Tile>, modifier: Modifier = Modifier) {
    val arrived = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(tiles) {
        for (t in tiles) if (t.key !in arrived) launch { Tiles.fetch(t)?.let { arrived[t.key] = it } }
    }
    val rule = c.chartGrid
    // In the dark the map is dimmed a little, as the site has it.
    val shade = if (LocalDark.current) 0.8f else 1f
    Canvas(modifier.fillMaxSize()) {
        val step = 64.dp.toPx()
        var x = -(Math.floorMod(view.left.roundToInt(), 64)).dp.toPx()
        while (x < size.width) {
            if (x > 0f) drawLine(rule, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            x += step
        }
        var y = -(Math.floorMod(view.top.roundToInt(), 64)).dp.toPx()
        while (y < size.height) {
            if (y > 0f) drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            y += step
        }
        for (t in tiles) {
            val image = arrived[t.key] ?: continue
            // Each edge rounded by itself, so neighbours meet without a seam.
            val left = t.left.dp.toPx().roundToInt()
            val top = t.top.dp.toPx().roundToInt()
            drawImage(
                image,
                dstOffset = IntOffset(left, top),
                dstSize = IntSize((t.left + TILE).dp.toPx().roundToInt() - left, (t.top + TILE).dp.toPx().roundToInt() - top),
                alpha = shade,
            )
        }
    }
}
