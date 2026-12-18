package uk.mahiro.journal.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/* The journal as a calendar (ui/screens/JournalCalendar.kt), as the site's
   lib/calendar.ts has it: which months it covers, how each one lays out in
   weeks, and which day each session falls on. A session belongs to the day
   it began, as its row in the list says, by the device's own clock. A start
   no date on the site can hold (past what JavaScript's Date can count)
   belongs to no day and no month here either, so the same journal draws the
   same months on both and the rest is left drawn. Nothing here touches the
   screen, so CalendarTest can read it as it is. */

/** A month: its year, and the month itself from 0 (January) to 11. */
data class Month(val y: Int, val m: Int)

/** What the calendar draws, newest first: a month, or a run of months with
 *  nothing in them, folded into one summary (oldest and newest). */
sealed interface CalendarBlock {
    data class Of(val month: Month) : CalendarBlock
    data class Gap(val oldest: Month, val newest: Month) : CalendarBlock
}

/** The first day of the week, 0 for Sunday to 6 for Saturday, as calendars
 *  set it where each of the app's languages is read (Words.locale): Sunday
 *  in Taiwan, Monday in mainland China and in the British English the app
 *  writes its dates in. */
fun firstDayOf(locale: String): Int = if (locale == "zh-TW") 0 else 1

private fun pad(n: Int) = n.toString().padStart(2, '0')

/** The furthest moment either way that the site's dates can hold: a hundred million days from 1970. */
private const val FURTHEST = 8_640_000_000_000_000L

/** Whether a moment is one a date can hold. */
private fun valid(t: Long) = t in -FURTHEST..FURTHEST

private fun dayOf(t: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()

/** A day at noon by the device's clock, for any year. Noon keeps it clear of
 *  a clock change at midnight. A month or day past the end runs on into the
 *  next, and day 0 is the last of the month before. */
fun dateOf(y: Int, m: Int, d: Int, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime =
    LocalDate.of(y, 1, 1).plusMonths(m.toLong()).plusDays(d - 1L).atTime(12, 0).atZone(zone)

/** "2026-12": a month as a key. */
fun monthKey(mo: Month): String = "${mo.y}-${pad(mo.m + 1)}"

/** "2026-12-04": the day a moment falls on, by the device's clock. */
fun dayKey(t: Long, zone: ZoneId = ZoneId.systemDefault()): String = dayOf(t, zone).let { "${it.year}-${pad(it.monthValue)}-${pad(it.dayOfMonth)}" }

/** "2026-12", from a day's key ("2026-12-04"), whatever the year's length. */
fun monthOfDay(k: String): String = k.substring(0, k.lastIndexOf('-'))

/** Each day's things, in the order they began: `start` says when one did. */
fun <S> byDay(items: List<S>, zone: ZoneId = ZoneId.systemDefault(), start: (S) -> Long): Map<String, List<S>> {
    val out = LinkedHashMap<String, MutableList<S>>()
    for (s in items.filter { valid(start(it)) }.sortedBy(start)) out.getOrPut(dayKey(start(s), zone)) { ArrayList() }.add(s)
    return out
}

/** Each day's sessions, in the order they began. */
fun byDay(sessions: List<Session>, zone: ZoneId = ZoneId.systemDefault()): Map<String, List<Session>> = byDay(sessions, zone) { it.start }

/** Every month from the first session's to this one, newest first; to the
 *  last session's instead, if one was logged ahead of today. This month is
 *  always among them, whatever the starts are. */
fun monthsOf(starts: List<Long>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Month> {
    fun index(t: Long) = dayOf(t, zone).let { it.year * 12L + (it.monthValue - 1) }
    var first = index(now)
    var last = first
    for (t in starts) {
        if (!valid(t)) continue
        val k = index(t)
        if (k < first) first = k else if (k > last) last = k
    }
    val out = ArrayList<Month>()
    var k = last
    while (k >= first) {
        out += Month(Math.floorDiv(k, 12L).toInt(), Math.floorMod(k, 12L).toInt())
        k--
    }
    return out
}

/** A month as weeks of seven days: each day of the month by its number, and
 *  null for the places before the 1st and after the last day. */
fun weeksOf(mo: Month, firstDay: Int): List<List<Int?>> {
    // Sunday is 0 here, as the site counts; java.time has it as 7.
    val lead = (dateOf(mo.y, mo.m, 1).dayOfWeek.value % 7 - firstDay + 7) % 7
    val days = dateOf(mo.y, mo.m + 1, 0).dayOfMonth
    val cells = ArrayList<Int?>(42)
    repeat(lead) { cells += null }
    for (d in 1..days) cells += d
    while (cells.size % 7 != 0) cells += null
    return cells.chunked(7)
}

/** The months to draw, newest first, with each run of months that have no
 *  session folded into one summary. This month is always drawn in full, so
 *  today can be found in it. */
fun blocksOf(months: List<Month>, has: (Month) -> Boolean, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<CalendarBlock> {
    val current = monthOfDay(dayKey(now, zone))
    val out = ArrayList<CalendarBlock>()
    for (mo in months) {
        if (has(mo) || monthKey(mo) == current) {
            out += CalendarBlock.Of(mo)
            continue
        }
        val prev = out.lastOrNull()
        // Newest first: a month older than the run before it extends it.
        if (prev is CalendarBlock.Gap) out[out.lastIndex] = prev.copy(oldest = mo) else out += CalendarBlock.Gap(mo, mo)
    }
    return out
}
