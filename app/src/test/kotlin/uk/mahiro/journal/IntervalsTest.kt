package uk.mahiro.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.trendOf
import uk.mahiro.journal.core.usesOf
import java.time.LocalDateTime
import java.time.ZoneOffset

/* How often a substance is used lately (core/Intervals.kt), checked as the site checks its own (tests/intervals.test.ts). */
class IntervalsTest {
    private val day = 86_400_000L
    private val now = LocalDateTime.of(2026, 12, 15, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private var n = 0
    private fun dose(daysBack: Double, amount: Double? = 100.0, substance: String = "gabapentin") =
        Ingestion(id = (n++).toString(), substance = substance, name = substance, route = "Oral", dose = amount, unit = "mg", time = now - daysBack * day)

    @Test
    fun dosesLessThanTwelveHoursApartAreOneUseAddedUp() {
        val uses = usesOf(listOf(dose(2.0), dose(2 - 4 / 24.0, 50.0), dose(1.0)), "gabapentin")
        assertEquals(2, uses.size)
        assertEquals(150.0, uses[0].amount!!, 0.0)
    }

    @Test
    fun gapsShorterLatelyReadAsShorter() {
        val list = listOf(80, 73, 66, 59, 52, 45, 38, 31, 26, 22, 18, 14, 10, 6, 2).map { dose(it.toDouble()) }
        val t = trendOf(list, "gabapentin", now)
        assertEquals("shorter", t.change)
        assertTrue(t.recent!! >= 4 && t.recent!! < 4.2)
        assertTrue(t.before!! > 6)
        assertEquals(12, t.weeks.size)
        assertEquals(t.uses.size, t.weeks.sumOf { it.uses })
    }

    @Test
    fun aSteadyRhythmReadsAsSteadyAndOtherSubstancesAreLeftOut() {
        val list = listOf(77, 70, 63, 56, 49, 42, 35, 28, 21, 14, 7, 0).map { dose(it.toDouble()) } + dose(3.0, 200.0, "caffeine")
        val t = trendOf(list, "gabapentin", now)
        assertEquals("same", t.change)
        assertEquals("mg", t.unit)
        assertEquals(1200.0, t.weeks.sumOf { it.amount }, 0.0)
    }
}
