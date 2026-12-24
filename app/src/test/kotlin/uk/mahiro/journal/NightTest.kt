package uk.mahiro.journal

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.Course
import uk.mahiro.journal.core.Wording
import uk.mahiro.journal.core.later
import uk.mahiro.journal.core.nightSpan

/* The hours a session's chart shows (core/Time.kt). */
class NightTest {
    private val hour = 3_600_000L
    private fun course(hours: Double, fromHalfLife: Boolean = false) =
        Course(firstEffects = 15.0, peakStart = 60.0, peakEnd = 120.0, over = hours * 60, afterEnd = null, total = null, fromHalfLife = fromHalfLife)
    private fun dose(at: Long, course: Course) = ChartDose("$at", at, course, 1.0, "$at", "X", 0, null, Wording.Feel)
    private fun hoursShown(vararg doses: ChartDose) = nightSpan(doses.toList(), null).let { (it.end - it.start) / hour.toDouble() }

    @Test
    fun aLevelThatRunsForDaysHoldsTheChartOpenTwelveHours() {
        // A medicine timed only by its half-life, and an hour later something that lasts four hours.
        assertEquals(12.985, hoursShown(dose(0, course(105.0, fromHalfLife = true)), dose(hour, course(4.0))), 0.001)
        // One that ends sooner than that is shown whole, no longer.
        assertEquals(8.745, hoursShown(dose(0, course(8.0, fromHalfLife = true))), 0.001)
    }

    @Test
    fun aCourseASourceGivesIsShownWholeForAsLongAsThirtySixHours() {
        assertEquals(21.465, hoursShown(dose(0, course(20.0))), 0.001)
        assertEquals(36.0, hoursShown(dose(0, course(60.0))), 0.001)
    }

    @Test
    fun aFullStomachHoldsTheSessionOpenThatMuchLonger() {
        assertEquals(720.0, course(105.0, fromHalfLife = true).holds, 0.0)
        assertEquals(900.0, course(105.0, fromHalfLife = true).later(180.0).holds, 0.0)
        assertEquals(420.0, course(4.0).later(180.0).holds, 0.0)
    }
}
