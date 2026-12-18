package uk.mahiro.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mahiro.journal.core.CalendarBlock
import uk.mahiro.journal.core.Month
import uk.mahiro.journal.core.blocksOf
import uk.mahiro.journal.core.byDay
import uk.mahiro.journal.core.dateOf
import uk.mahiro.journal.core.dayKey
import uk.mahiro.journal.core.firstDayOf
import uk.mahiro.journal.core.monthKey
import uk.mahiro.journal.core.monthOfDay
import uk.mahiro.journal.core.monthsOf
import uk.mahiro.journal.core.weeksOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/* The site's tests/calendar.test.ts, asked of core/Calendar.kt: the same
   months, weeks and days from the same starts, by the clock of whatever
   machine runs it, as the site's are. */
class CalendarTest {
    /** Something that began at a moment, as a session did. */
    private data class Began(val id: String, val start: Long)

    /** A moment by this machine's clock; the month counts from 0, as the site's do. */
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDateTime.of(y, m + 1, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private fun keys(ms: List<Month>) = ms.map(::monthKey)
    private fun ms(y: Int, m: Int, d: Int) = dateOf(y, m, d).toInstant().toEpochMilli()

    /** A start no date on the site can hold: a finite number, but past what its dates count. */
    private val far = (-1e16).toLong()

    @Test
    fun theWeekStartsOnSundayInTaiwanAndOnMondayOtherwise() {
        assertEquals(0, firstDayOf("zh-TW"))
        assertEquals(1, firstDayOf("zh-CN"))
        assertEquals(1, firstDayOf("en-GB"))
    }

    @Test
    fun aMonthIsLaidOutInWeeksFromTheFirstDayOfTheWeek() {
        // 1 December 2026 is a Tuesday.
        val sunday = weeksOf(Month(2026, 11), 0)
        assertEquals(listOf(null, null, 1, 2, 3, 4, 5), sunday[0])
        assertEquals(listOf(27, 28, 29, 30, 31, null, null), sunday[4])
        val monday = weeksOf(Month(2026, 11), 1)
        assertEquals(listOf(null, 1, 2, 3, 4, 5, 6), monday[0])
        assertEquals(5, monday.size)
        assertTrue(monday.all { it.size == 7 })
    }

    @Test
    fun aFebruaryThatStartsOnTheFirstDayOfTheWeekFillsFourWeeksExactly() {
        // 1 February 2026 is a Sunday.
        assertEquals(4, weeksOf(Month(2026, 1), 0).size)
        assertEquals(5, weeksOf(Month(2026, 1), 1).size)
    }

    @Test
    fun theMonthsRunFromThisOneBackToTheFirstSessionsAcrossANewYear() {
        assertEquals(listOf("2026-02", "2026-01", "2025-12", "2025-11"), keys(monthsOf(listOf(at(2025, 10, 20), at(2026, 0, 3)), at(2026, 1, 6))))
    }

    @Test
    fun aSessionLoggedAheadOfTodayBringsItsMonthIn() {
        assertEquals(listOf("2027-01", "2026-12"), keys(monthsOf(listOf(at(2026, 11, 1), at(2027, 0, 2)), at(2026, 11, 6))))
    }

    @Test
    fun monthsWithNothingInThemFoldIntoOneSummaryButThisMonthIsAlwaysDrawn() {
        val months = monthsOf(listOf(at(2026, 5, 10), at(2026, 9, 2)), at(2026, 11, 6))
        val used = setOf("2026-06", "2026-10")
        val blocks = blocksOf(months, { monthKey(it) in used }, at(2026, 11, 6))
        assertEquals(
            listOf("2026-12", "2026-11..2026-11", "2026-10", "2026-07..2026-09", "2026-06"),
            blocks.map {
                when (it) {
                    is CalendarBlock.Gap -> "${monthKey(it.oldest)}..${monthKey(it.newest)}"
                    is CalendarBlock.Of -> monthKey(it.month)
                }
            },
        )
    }

    @Test
    fun aSessionBelongsToTheDayItBeganEvenIfItRunsPastMidnight() {
        val late = Began("a", at(2026, 11, 4, 23, 30))
        val next = Began("b", at(2026, 11, 5, 20))
        val early = Began("c", at(2026, 11, 5, 9))
        val days = byDay(listOf(next, late, early)) { it.start }
        assertEquals(listOf("a"), days["2026-12-04"]?.map { it.id })
        // The day's sessions in the order they began.
        assertEquals(listOf("c", "b"), days["2026-12-05"]?.map { it.id })
        assertEquals("2026-01-09", dayKey(at(2026, 0, 9)))
    }

    @Test
    fun aStartNoDateCanHoldIsLeftOutAndThisMonthIsStillDrawn() {
        val now = at(2026, 11, 6)
        // The site's dates stop a hundred million days from 1970; a start has no "not a number"
        // here, so the furthest a Long goes either way stands in for that and for infinity.
        assertEquals(listOf("2026-12", "2026-11"), keys(monthsOf(listOf(far, Long.MIN_VALUE, at(2026, 10, 2)), now)))
        assertEquals(listOf("2026-12"), keys(monthsOf(listOf(far, Long.MIN_VALUE, Long.MAX_VALUE), now)))
        assertEquals(listOf("2026-12"), keys(monthsOf(emptyList(), now)))
        val days = byDay(listOf(Began("far", far), Began("none", Long.MIN_VALUE), Began("kept", at(2026, 10, 2)))) { it.start }
        assertEquals(listOf("2026-11-02"), days.keys.toList())
        assertEquals(listOf("kept"), days["2026-11-02"]?.map { it.id })
        // The last moment the site's dates hold is still a day, and the one after it is not.
        assertEquals(1, byDay(listOf(Began("edge", 8_640_000_000_000_000L))) { it.start }.size)
        assertEquals(0, byDay(listOf(Began("past", 8_640_000_000_000_001L))) { it.start }.size)
    }

    @Test
    fun aYearOfFewerThanFourDigitsIsItsOwnTheYears0To99Too() {
        val now = at(2026, 11, 6)
        // 3 January 202: its key, and its month's, as the calendar matches them.
        val old = ms(202, 0, 3)
        assertEquals("202-01-03", dayKey(old))
        assertEquals(monthKey(Month(202, 0)), monthOfDay(dayKey(old)))
        val months = monthsOf(listOf(old, at(2026, 11, 1)), now)
        assertEquals(Month(202, 0), months.last())
        val used = byDay(listOf(Began("old", old), Began("new", at(2026, 11, 1)))) { it.start }.keys.map(::monthOfDay).toSet()
        val blocks = blocksOf(months, { monthKey(it) in used }, now)
        assertEquals(CalendarBlock.Of(Month(202, 0)), blocks.last())
        assertEquals(3, blocks.size)
        // The year 50 is not 1950: its 1 January was a Saturday (1950's, a Sunday).
        assertEquals(DayOfWeek.SATURDAY, LocalDate.of(50, 1, 1).dayOfWeek)
        assertEquals(50, dateOf(50, 0, 1).year)
        assertEquals(DayOfWeek.SATURDAY, dateOf(50, 0, 1).dayOfWeek)
        assertEquals(listOf(null, null, null, null, null, 1, 2), weeksOf(Month(50, 0), 1)[0])
        assertEquals(28, weeksOf(Month(50, 1), 1).flatten().count { it != null })
        assertEquals(29, weeksOf(Month(52, 1), 1).flatten().count { it != null })
        assertEquals("50-01-01", dayKey(ms(50, 0, 1)))
        assertEquals(monthKey(Month(50, 0)), monthOfDay("50-01-01"))
        // Past a month's end the date runs on, and day 0 is the last of the month before.
        assertEquals("2027-01-01", dayKey(ms(2026, 12, 1)))
        assertEquals(31, dateOf(2026, 1, 0).dayOfMonth)
    }

    @Test
    fun aVeryLongRecordIsReadInOnePass() {
        // 300,000 starts ten minutes apart, from 1 January 2020.
        val first = at(2020, 0, 1, 0)
        val starts = List(300_000) { first + it * 600_000L }
        val months = monthsOf(starts, at(2026, 11, 6))
        assertEquals("2026-12", monthKey(months.first()))
        assertEquals("2020-01", monthKey(months.last()))
        assertEquals(7 * 12, months.size)
        val days = byDay(starts.mapIndexed { i, start -> Began(i.toString(), start) }) { it.start }
        assertEquals(144, days["2020-01-01"]?.size)
    }

    /* The site reads the browser's clock and no other; here the zone can be named, so a day's edge can be tried. */
    @Test
    fun aDayIsTheNamedZonesOwn() {
        val utc = ZoneId.of("UTC")
        val tokyo = ZoneId.of("Asia/Tokyo")
        // Half past eleven at night in London's winter is the next morning in Tokyo.
        val t = at(2026, 11, 31, 23, 30, utc)
        assertEquals("2026-12-31", dayKey(t, utc))
        assertEquals("2027-01-01", dayKey(t, tokyo))
        assertEquals(listOf("2026-12"), keys(monthsOf(listOf(t), t, utc)))
        assertEquals(listOf("2027-01"), keys(monthsOf(listOf(t), t, tokyo)))
        // Read in London's month, a start that is already January in Tokyo brings that month in there.
        assertEquals(listOf("2027-01", "2026-12"), keys(monthsOf(listOf(t), at(2026, 11, 6, zone = tokyo), tokyo)))
        assertEquals(listOf("2027-01-01"), byDay(listOf(Began("a", t)), tokyo) { it.start }.keys.toList())
        assertFalse(blocksOf(monthsOf(listOf(t), t, tokyo), { false }, t, tokyo).any { it is CalendarBlock.Gap })
        assertEquals(12, dateOf(2026, 11, 4, tokyo).hour)
    }
}
