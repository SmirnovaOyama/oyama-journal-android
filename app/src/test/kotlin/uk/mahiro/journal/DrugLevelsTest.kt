package uk.mahiro.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.JournalData
import uk.mahiro.journal.core.JournalJson
import uk.mahiro.journal.core.LEVEL_DRUGS
import uk.mahiro.journal.core.LevelEntry
import uk.mahiro.journal.core.LevelStatus
import uk.mahiro.journal.core.OTHER_DRUG
import uk.mahiro.journal.core.afterDose
import uk.mahiro.journal.core.drugKey
import uk.mahiro.journal.core.fmtLevel
import uk.mahiro.journal.core.gathered
import uk.mahiro.journal.core.lastDoseBefore
import uk.mahiro.journal.core.levelDrug
import uk.mahiro.journal.core.nameOfLevel
import uk.mahiro.journal.core.parseLevel
import uk.mahiro.journal.core.rangeText
import uk.mahiro.journal.core.statusOf
import uk.mahiro.journal.core.unitOfLevel
import uk.mahiro.journal.core.validLevel
import uk.mahiro.journal.core.zonesOf

/* The site's tests/drugLevels.test.ts, asked of the port: the table of
   drugs and their ranges, how a reading is read against one, and that
   readings keep through the journal's cleaning, deletion and import. */
class DrugLevelsTest {
    private val hour = 3_600_000.0

    @Test
    fun everyRangeIsOrderedAndEveryIdIsUnique() {
        val ids = HashSet<String>()
        for (d in LEVEL_DRUGS) {
            assertTrue(d.id, ids.add(d.id))
            assertTrue(d.id, d.low > 0 && d.low < d.high && d.high <= d.alert)
            assertTrue(d.id, d.ids.isNotEmpty())
            assertTrue(d.id, d.grade in 1..4)
        }
        // The whole of the site’s table: eight, thirteen and fourteen.
        assertEquals(35, LEVEL_DRUGS.size)
        assertEquals(listOf(8, 13, 14), LEVEL_DRUGS.groupBy { it.group }.values.map { it.size })
    }

    @Test
    fun aReadingIsReadAgainstTheAgnpRange() {
        val li = levelDrug("lithium")!!
        assertEquals(LevelStatus.Below, statusOf(li, 0.3))
        assertEquals(LevelStatus.Within, statusOf(li, 0.8))
        // Lithium's alert level is the top of its range.
        assertEquals(LevelStatus.Alert, statusOf(li, 1.2))
        val clz = levelDrug("clozapine")!!
        assertEquals(LevelStatus.Above, statusOf(clz, 700.0))
        assertEquals(LevelStatus.Alert, statusOf(clz, 1000.0))
        assertEquals(listOf(0.0, 0.5, 1.2), zonesOf(li).map { it.from })
        assertEquals(listOf(LevelStatus.Below, LevelStatus.Within, LevelStatus.Alert), zonesOf(li).map { it.status })
        assertEquals(listOf(0.0, 350.0, 600.0, 1000.0), zonesOf(clz).map { it.from })
    }

    @Test
    fun bloodLevelsKeepThroughCleaningDeletionAndImport() {
        val a = LevelEntry("l1", "lithium", value = 0.7, time = 1000.0, at = 1.0)
        val b = LevelEntry("l2", OTHER_DRUG, name = "Foo", unit = "ng/mL", value = 3.0, time = 2000.0, at = 1.0)
        val junk = LevelEntry("x", OTHER_DRUG, value = 1.0, time = 1.0)
        assertTrue(validLevel(a) && validLevel(b))
        assertFalse(validLevel(junk))
        val j = gathered(JournalData(levels = listOf(b, a, junk)))
        assertEquals(listOf("l1", "l2"), j.levels.map { it.id })

        Journal.close()
        try {
            // A file with them in is read; read again, nothing is added twice.
            val file = JournalJson.encodeToString(JournalData.serializer(), j)
            assertEquals(2, Journal.import(file))
            assertEquals(2, Journal.data.levels.size)
            assertEquals(0, Journal.import(file))
            assertEquals(2, Journal.data.levels.size)
            // One changed takes the place of the one it was, and is stamped.
            Journal.saveLevel(a.copy(value = 0.9))
            assertEquals(listOf(0.9, 3.0), Journal.data.levels.map { it.value })
            assertTrue(Journal.data.levels.first().at!! > 1.0)
            // One deleted stays deleted when the file is read again.
            Journal.removeLevel("l2")
            assertEquals(0, Journal.import(file))
            assertEquals(listOf("l1"), Journal.data.levels.map { it.id })
        } finally {
            Journal.close()
        }
        assertNotEquals(drugKey(b), drugKey(OTHER_DRUG, "Bar", "ng/mL"))
    }

    @Test
    fun anOtherDrugIsOneDrugHoweverItIsTyped() {
        val b = LevelEntry("l2", OTHER_DRUG, name = "Foo", unit = "ng/mL", value = 3.0, time = 2000.0)
        assertEquals(drugKey(b), drugKey(OTHER_DRUG, "  foo ", " ng/mL"))
        assertNotEquals(drugKey(b), drugKey(OTHER_DRUG, "Foo", "µg/mL"))
        assertEquals("lithium", drugKey("lithium", "ignored", "ignored"))
        // Words.lang is English here.
        assertEquals("Lithium", nameOfLevel(LevelEntry("l1", "lithium", value = 0.7, time = 1.0)))
        assertEquals("mmol/L", unitOfLevel(LevelEntry("l1", "lithium", unit = "ng/mL", value = 0.7, time = 1.0)))
        assertEquals("Foo", nameOfLevel(b.copy(name = " Foo ")))
        assertEquals("ng/mL", unitOfLevel(b))
    }

    @Test
    fun aNumberIsWrittenWithNoMorePlacesThanItNeeds() {
        assertEquals("0", fmtLevel(0.0))
        assertEquals("0.5", fmtLevel(0.5))
        assertEquals("0.75", fmtLevel(0.754))
        assertEquals("1", fmtLevel(1.0))
        assertEquals("12.3", fmtLevel(12.34))
        assertEquals("350", fmtLevel(350.0))
        assertEquals("151", fmtLevel(150.6))
        assertEquals("0.5–1.2 mmol/L", rangeText(0.5, 1.2, "mmol/L"))
        assertEquals(0.75, parseLevel(" 0,75 ")!!, 0.0)
        assertNull(parseLevel(""))
        assertNull(parseLevel("."))
        assertNull(parseLevel("-1"))
        assertNull(parseLevel("NaN"))
    }

    @Test
    fun theLastDoseIsTheReadersOwnAtOrBeforeTheDraw() {
        fun dose(id: String, substance: String, time: Double, who: String? = null) = Ingestion(id = id, substance = substance, time = time, who = who)
        val doses = listOf(
            dose("a", "lithium-carbonate", 1 * hour),
            dose("b", "lithium", 5 * hour),
            dose("c", "lithium", 8 * hour, who = "Robin"),
            dose("d", "lithium", 20 * hour),
            dose("e", "clozapine", 9 * hour),
        )
        assertEquals(5 * hour, lastDoseBefore(doses, "lithium", 10 * hour)!!, 0.0)
        assertEquals(1 * hour, lastDoseBefore(doses, "lithium", 4 * hour)!!, 0.0)
        assertEquals(5 * hour, lastDoseBefore(doses, "lithium", 5 * hour)!!, 0.0)
        assertNull(lastDoseBefore(doses, "lithium", 0.5 * hour))
        assertNull(lastDoseBefore(doses, "sertraline", 10 * hour))
        assertNull(lastDoseBefore(doses, OTHER_DRUG, 10 * hour))

        assertEquals("12 hours after the last dose", afterDose(17 * hour, 5 * hour))
        assertEquals("1 hour after the last dose", afterDose(6 * hour, 5 * hour))
        // To the half hour.
        assertEquals("2.5 hours after the last dose", afterDose(7 * hour + 20 * 60_000, 5 * hour))
        assertNull(afterDose(4 * hour, 5 * hour))
        assertNull(afterDose(4 * hour, null))
    }
}
