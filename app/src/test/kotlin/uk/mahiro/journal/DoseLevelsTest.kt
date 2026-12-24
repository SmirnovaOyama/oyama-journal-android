package uk.mahiro.journal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.CatalogueJson
import uk.mahiro.journal.core.DoseRow
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.bandOf
import uk.mahiro.journal.core.dataText
import uk.mahiro.journal.core.doseModel
import uk.mahiro.journal.core.extremeFrom
import uk.mahiro.journal.core.labelPlace
import uk.mahiro.journal.core.lastLevel
import uk.mahiro.journal.core.levelsEnd
import uk.mahiro.journal.core.outsideLevels
import uk.mahiro.journal.core.thresholdOf
import uk.mahiro.journal.core.tr
import java.io.File
import kotlin.math.abs

/* The site's tests/dose-levels.test.ts, asked of the port: a label's doses
   in place of levels, amounts past a source's last level, and a threshold
   written in another unit than its row. The rows here are written out, as
   the site's data has them; what is asked of the catalogue itself waits for
   a site that has label doses. */
class DoseLevelsTest {
    companion object {
        private val web = File(System.getProperty("web") ?: "build/web")

        @BeforeClass
        @JvmStatic
        fun open() = Catalogue.open { File(web, "assets/$it").readText() }

        private val LEVELS = listOf("light", "common", "strong", "heavy")
        private val SIX = listOf("ibuprofen", "naproxen", "apap", "aspirin", "citalopram", "naloxone")
        private val labelled get() = Catalogue.detail("ibuprofen")?.doseRows?.firstOrNull()?.label != null
    }

    @After
    fun backToEnglish() = Words.speak(Lang.En) { "" }

    private fun row(json: String) = CatalogueJson.decodeFromString<DoseRow>(json)
    private fun band(row: DoseRow, v: Double) = bandOf(doseModel(row), v)

    private val ibuprofen = row(
        """{"roa":"Oral","source":"FDA label","unit":"mg","common":"200–400 mg","commonEstimate":300,"domain":[80,2000],"segments":{"common":[200,400]},
        "label":{"single":800,"uses":[{"name":"Without a prescription","dose":[200,400],"says":"200 mg every 4 to 6 hours."},{"name":"Prescribed","dose":[400,800],"says":"Up to 800 mg."}],
        "note":"More.","sources":[{"name":"FDA label (Advil)","url":"https://dailymed.nlm.nih.gov/"}]}}""",
    )
    private val naloxone = row(
        """{"roa":"Insufflated","source":"FDA label","unit":"mg","common":"4 mg","commonEstimate":4,"domain":[1.6,10],"segments":{"common":[4,4]},
        "label":{"uses":[{"name":"Opioid overdose","dose":[4,4],"says":"One 4 mg spray."}],"sources":[{"name":"FDA label","url":""}]}}""",
    )
    private val pmma = row("""{"roa":"Oral","source":"PsychonautWiki","unit":"mg","common":"100–120 mg","commonEstimate":110,"domain":[32,264],"segments":{"common":[100,120]}}""")
    private val mpmi = row(
        """{"roa":"Oral","source":"TripSit","unit":"mg","threshold":"500–750 μg.","light":"750 μg–1 mg","common":"1–2 mg.","commonEstimate":1.5,"domain":[0.4,4.4],"segments":{"light":[0.75,1],"common":[1,2]}}""",
    )

    @Test
    fun anAmountIsReadAgainstTheLabel() {
        assertEquals("less", labelPlace(ibuprofen, 100.0))
        assertEquals("dose", labelPlace(ibuprofen, 800.0))
        assertEquals("more", labelPlace(ibuprofen, 810.0))
        assertEquals("more", labelPlace(ibuprofen, 1450.0))
        // Naloxone is given again until it works: a second spray is not "above" anything.
        assertEquals("dose", labelPlace(naloxone, 4.0))
        assertNull(labelPlace(naloxone, 8.0))
        // Neither has levels, or an Extreme.
        for (r in listOf(ibuprofen, naloxone)) {
            assertNull(extremeFrom(r))
            assertNull(outsideLevels(r, 1450.0))
            assertEquals(setOf("common"), doseModel(r).seg.keys)
        }
        assertNull(labelPlace(pmma, 110.0))
    }

    @Test
    fun pastItsSourcesLastLevelAnAmountHasNone() {
        assertEquals("common", band(pmma, 110.0))
        assertEquals("common", band(pmma, 120.0))
        assertEquals("over", band(pmma, 300.0))
        assertEquals("under", band(pmma, 50.0))
        assertNull(doseModel(pmma).extreme)
        assertEquals("common", lastLevel(pmma))
        assertEquals(120.012, levelsEnd(pmma)!!, 1e-9)
        // With a threshold, that is the level under Common.
        val under = pmma.copy(threshold = "40 mg")
        assertEquals("threshold", band(under, 50.0))
        assertEquals("below", band(under, 35.0))
        // Nor is a large amount "Light" because Light, "50 mg+", is all there is.
        val light = row("""{"roa":"Oral","source":"TripSit","unit":"mg","light":"50 mg+","domain":[40,220],"segments":{"light":[50,75]}}""")
        assertEquals("light", band(light, 60.0))
        assertEquals("over", band(light, 80.0))
        assertEquals(50.0, doseModel(light).initial, 1e-9)
        // A whole ladder has no such place.
        val whole = row("""{"roa":"Oral","source":"TripSit","unit":"mg","heavy":"40 mg+","domain":[4,60],"segments":{"light":[5,10],"common":[10,20],"strong":[20,40],"heavy":[40,58]}}""")
        assertEquals("extreme", band(whole, 90.0))
        assertNull(levelsEnd(whole))
    }

    @Test
    fun aThresholdIsReadInItsRowsUnit() {
        assertEquals(0.5, thresholdOf(mpmi)!!, 1e-9)
        assertEquals("common", band(mpmi, 1.5))
        assertEquals("threshold", band(mpmi, 0.6))
        assertEquals("below", band(mpmi, 0.3))
        assertEquals(500.0, thresholdOf(row("""{"unit":"μg","threshold":"0.5 mg","segments":{"common":[1000,2000]}}"""))!!, 1e-9)
        // One above the first level's top says nothing of where feeling it begins (tizanidine).
        val odd = row("""{"roa":"Oral","source":"TripSit","unit":"mg","threshold":"25 mg","domain":[1,30],"segments":{"light":[2,4],"common":[4,8]}}""")
        assertNull(thresholdOf(odd))
        assertEquals("common", band(odd, 4.5))
    }

    @Test
    fun theSixMedicinesHaveTheirLabelsDoses() {
        assumeTrue(labelled)
        for (id in SIX) {
            val first = Catalogue.detail(id)!!.doseRows.first()
            assertNotNull(id, first.label)
            assertEquals(id, listOf(null, null, null), listOf(first.light, first.strong, first.heavy))
            assertNull(id, first.prescribed)
            assertTrue(id, first.label!!.uses.isNotEmpty() && first.label!!.sources.all { it.url.startsWith("https://") })
        }
        // Paracetamol's packet gives 1000 mg at a time; it once read "Heavy" from 800.
        assertEquals("dose", labelPlace(Catalogue.detail("apap")!!.doseRows.first(), 1000.0))
        // The rows above are the catalogue's own.
        assertEquals("over", band(Catalogue.detail("pmma")!!.doseRows.first(), 300.0))
        for (id in listOf("4-ho-mpmi", "doip")) assertEquals(id, "common", band(Catalogue.detail(id)!!.doseRows.first(), 1.9))
    }

    @Test
    fun aLevelShownIsItsSourcesOrNamedAsWorkedOut() {
        assumeTrue(labelled)
        var filled = 0
        for (e in Catalogue.index) for (r in Catalogue.detail(e.id)?.doseRows ?: emptyList()) {
            val said = listOf(r.light, r.common, r.strong, r.heavy)
            LEVELS.forEachIndexed { k, b -> assertEquals("${e.id} ${r.roa} $b", said[k] != null, r.seg(b) != null) }
            for (b in r.filled ?: emptyList()) assertNotNull("${e.id} ${r.roa} $b", said[LEVELS.indexOf(b)])
            if (r.filled != null) filled++
        }
        assertTrue("$filled rows with a level worked out", filled > 0)
    }

    @Test
    fun theNewLinesAreSaidInChinese() {
        assumeTrue(labelled)
        val lines = listOf(
            "Below the source’s levels", "Above the source’s levels", "The source gives no level below Common.",
            "The source gives no level above {0}. That doesn’t mean a larger amount is safe.",
            "Below the label’s dose", "The label’s dose", "Above the label’s dose", "These levels are from {0}.",
            "{0} has no amount for {1}, so Oyama works it out from the levels it does give.",
        )
        val said = SIX.flatMap { Catalogue.detail(it)!!.doseRows }.flatMap { r ->
            r.label?.let { l -> l.uses.flatMap { listOf(it.name, it.says) } + listOfNotNull(l.note) + l.sources.map { it.name } } ?: r.says?.values?.toList().orEmpty()
        }.distinct()
        for (lang in listOf(Lang.Hant, Lang.Hans)) {
            Words.speak(lang) { File(web, "assets/$it").readText() }
            for (s in lines) assertNotEquals("$lang", s, tr(s))
            val han = Regex("\\p{IsHan}")
            for (s in said) assertTrue("$lang: $s → ${dataText(s)}", han.containsMatchIn(dataText(s)))
        }
    }

    @Test
    fun everyRowStandsWhereTheSiteHasIt() {
        val path = System.getProperty("expected").orEmpty()
        assumeTrue(path.isNotEmpty() && File(path).exists())
        val levels = Json.parseToJsonElement(File(path).readText()).jsonObject["levels"] as? JsonObject
        assumeTrue(levels != null)
        fun JsonElement.text() = if (this is JsonNull) null else jsonPrimitive.content
        fun near(a: Double?, b: JsonElement) = if (b is JsonNull) a == null else a != null && abs(a - b.jsonPrimitive.double) < 1e-9 * maxOf(1.0, abs(a))
        val wrong = ArrayList<String>()
        for ((id, rows) in levels!!) rows.jsonArray.forEachIndexed { k, want ->
            val r = Catalogue.detail(id)!!.doseRows[k]
            val (_, threshold, last, end, asked) = want.jsonArray
            if (!near(thresholdOf(r), threshold) || lastLevel(r) != last.text() || !near(levelsEnd(r), end)) wrong += "$id ${r.roa}: ${thresholdOf(r)}, ${lastLevel(r)}, ${levelsEnd(r)}; the site says $threshold, $last, $end"
            for (a in asked.jsonArray) {
                val v = a.jsonArray[0].jsonPrimitive.double
                val got = outsideLevels(r, v) to labelPlace(r, v)
                if (got != a.jsonArray[1].text() to a.jsonArray[2].text()) wrong += "$id ${r.roa} at $v: $got, the site says $a"
            }
        }
        assertEquals("${wrong.size} differ:\n${wrong.take(25).joinToString("\n")}", 0, wrong.size)
    }
}
