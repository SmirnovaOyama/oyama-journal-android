package uk.mahiro.journal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.DoseEvent
import uk.mahiro.journal.core.simulateHrt
import uk.mahiro.journal.core.checkPair
import uk.mahiro.journal.core.courseOf
import uk.mahiro.journal.core.describe
import uk.mahiro.journal.core.doseModel
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.fmtDose
import uk.mahiro.journal.core.formatMinutes
import uk.mahiro.journal.core.formatSpan
import uk.mahiro.journal.core.mixRows
import uk.mahiro.journal.core.search
import java.io.File
import kotlin.math.abs

/* The Kotlin port against the site itself. tools/expected.mjs runs the
   site's own lib/mix.ts, lib/data.ts, lib/time.ts and lib/doseBands.ts over
   the catalogue and writes down what they answer; this asks the port the
   same and expects the same, pair for pair.

       node tools/expected.mjs build/expected.json
       ./gradlew :app:testDebugUnitTest -Pexpected=$PWD/build/expected.json

   Without -Pexpected only the catalogue's files are read. */
class PortTest {
    companion object {
        private val web = File(System.getProperty("web") ?: "build/web")
        private var expected: JsonElement? = null

        @BeforeClass
        @JvmStatic
        fun open() {
            Catalogue.open { File(web, "assets/$it").readText() }
            val path = System.getProperty("expected").orEmpty()
            if (path.isNotEmpty() && File(path).exists()) expected = Json.parseToJsonElement(File(path).readText())
        }

        private fun JsonElement.text(): String? = if (this is JsonNull) null else jsonPrimitive.content
    }

    /* What's taken without being logged is checked by its kind: one with no page of its own answers
       to its kind's name in a substance's own list, and to its family's row in the chart. */
    @Test
    fun kindsAreCheckedLikeSubstances() {
        fun with(id: String, kind: String) = checkPair(Catalogue.byId.getValue(id), uk.mahiro.journal.core.habitEntry(kind)!!, Catalogue.detail(id), null, Catalogue.matrix).verdict
        assertEquals("Dangerous", with("oxycodone", "grapefruit"))
        assertEquals("Dangerous", with("modafinil", "hormonal-birth-control"))
        assertEquals("Dangerous", with("mdma", "maois"))
        assertEquals("Dangerous", with("tramadol", "ssris"))
        // A kind lends its family's worst from the chart: an SNRI with tramadol is no safer than an SSRI.
        assertEquals("Dangerous", with("tramadol", "snris"))
        assertEquals("Dangerous", with("dextromethorphan", "antihistamines"))
        // Nothing said of a pair is nothing to warn about.
        assertEquals("Unknown", with("caffeine", "grapefruit"))
        // The catalogue's own entry is used where there is one, and every habit listed can be checked.
        assertEquals("alcohol", uk.mahiro.journal.core.habitEntry("alcohol")!!.id)
        assertTrue(uk.mahiro.journal.core.HABITS.all { uk.mahiro.journal.core.habitEntry(it.id) != null })
    }

    @Test
    fun hrtLevelsMatchTheSite() {
        val all = expected?.jsonObject?.get("hrt")?.jsonObject
        assumeTrue(all != null)
        var worst = 0.0
        var where = ""
        for ((name, c) in all!!) {
            val o = c.jsonObject
            val events = o.getValue("events").jsonArray.map { e ->
                val x = e.jsonObject
                DoseEvent(
                    x.getValue("id").jsonPrimitive.content,
                    x.getValue("route").jsonPrimitive.content,
                    x.getValue("timeH").jsonPrimitive.double,
                    x.getValue("doseMG").jsonPrimitive.double,
                    x.getValue("ester").jsonPrimitive.content,
                    x.getValue("extras").jsonObject.mapValues { it.value.jsonPrimitive.double },
                )
            }
            val born = o.getValue("born").let { if (it is JsonNull) null else it.jsonPrimitive.content.toInt() }
            val curve = simulateHrt(events, o.getValue("kg").jsonPrimitive.double, born, o.getValue("now").jsonPrimitive.double)!!
            for (p in o.getValue("points").jsonArray) {
                val (t, e2, cpa) = p.jsonArray.map { it.jsonPrimitive.double }
                for ((mine, theirs) in listOf(curve.e2At(t) to e2, curve.cpaAt(t) to cpa)) {
                    val off = abs(mine - theirs) / maxOf(1.0, abs(theirs))
                    if (off > worst) { worst = off; where = "$name at $t: $mine against $theirs" }
                }
            }
        }
        assertTrue("HRT levels differ from the site's: $where", worst < 1e-9)
    }

    @Test
    fun everyPageOfTheCatalogueReads() {
        assertTrue(Catalogue.index.size > 3000)
        val broken = Catalogue.index.filter { Catalogue.detail(it.id) == null }.map { it.id }
        assertEquals("substances whose file doesn't read", emptyList<String>(), broken)
    }

    @Test
    fun everyStructureReads() {
        val drawn = Catalogue.index.count { Catalogue.drawing(it.id) != null }
        assertTrue("only $drawn structures", drawn > 2000)
    }

    @Test
    fun pairsAnswerAsTheSiteDoes() {
        val e = expected
        assumeTrue(e != null)
        val wrong = ArrayList<String>()
        for (p in e!!.jsonObject["pairs"]!!.jsonArray) {
            val row = p.jsonArray
            val a = row[0].text()!!
            val b = row[1].text()!!
            val r = checkPair(Catalogue.byId.getValue(a), Catalogue.byId.getValue(b), Catalogue.detail(a), Catalogue.detail(b), Catalogue.matrix)
            val got = listOf(r.verdict, r.source, r.note?.takeIf { it.isNotEmpty() })
            val want = listOf(row[2].text(), row[3].text(), row[4].text()?.takeIf { it.isNotEmpty() })
            if (got != want) wrong += "$a + $b: $got, the site says $want"
        }
        assertEquals("${wrong.size} pairs differ:\n${wrong.take(25).joinToString("\n")}", 0, wrong.size)
    }

    @Test
    fun mixListsAreTheSites() {
        val e = expected
        assumeTrue(e != null)
        val wrong = ArrayList<String>()
        for ((id, rows) in e!!.jsonObject["rows"]!!.jsonObject) {
            val got = mixRows(Catalogue.byId.getValue(id), Catalogue.detail(id)!!, Catalogue.matrix, Catalogue.byId, Catalogue::resolve)
                .map { listOf(it.entry?.id, it.name, it.verdict, it.source) }
            val want = rows.jsonArray.map { r -> r.jsonArray.map { it.text() } }
            if (got != want) wrong += "$id:\n  ${got.filter { it !in want }.take(5)}\n  the site: ${want.filter { it !in got }.take(5)}"
        }
        assertEquals(wrong.take(10).joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun searchFindsWhatTheSiteFinds() {
        val e = expected
        assumeTrue(e != null)
        for ((q, hits) in e!!.jsonObject["search"]!!.jsonObject) {
            val got = search(Catalogue.index, q, 20).map { listOf(it.entry.id, it.via, it.cas) }
            val want = hits.jsonArray.map { r -> r.jsonArray.map { it.text() } }
            // Hits that score the same are in name order, which the two platforms' collators
            // don't break alike: the best two must be the site's, and most of the rest.
            assertEquals("search “$q”", want.take(2), got.take(2))
            assertTrue("search “$q”: $got, the site finds $want", got.count { it in want } >= want.size * 0.7)
        }
    }

    @Test
    fun wordsAndTimesAreTheSites() {
        val e = expected
        assumeTrue(e != null)
        val wrong = ArrayList<String>()
        for ((id, said) in e!!.jsonObject["describe"]!!.jsonObject) {
            val entry = Catalogue.byId.getValue(id)
            val got = describe(entry.category, entry.chemicalClass)
            if (got != said.text()) wrong += "describe $id: $got, the site says ${said.text()}"
        }
        fun near(a: Double?, b: JsonElement) = if (b is JsonNull) a == null else a != null && abs(a - b.jsonPrimitive.double) < 1e-6
        for ((id, rows) in e.jsonObject["course"]!!.jsonObject) {
            val d = Catalogue.detail(id)!!
            rows.jsonArray.forEachIndexed { k, r ->
                val want = r as JsonArray
                val c = courseOf(d.durationRows[k])
                if (want[1] is JsonNull) {
                    if (c != null) wrong += "course $id ${d.durationRows[k].roa}: the site draws none"
                } else if (c == null) wrong += "course $id ${d.durationRows[k].roa}: none here"
                else {
                    val same = near(c.firstEffects, want[1]) && near(c.peakStart, want[2]) && near(c.peakEnd, want[3]) && near(c.over, want[4]) && near(c.afterEnd, want[5]) &&
                        c.guessed == want[6].jsonPrimitive.content.toBoolean() && formatMinutes(c.over) == want[7].text() && c.total?.let(::formatSpan) == want[8].text()
                    if (!same) wrong += "course $id ${d.durationRows[k].roa}: ${listOf(c.firstEffects, c.peakStart, c.peakEnd, c.over, c.afterEnd, c.guessed, formatMinutes(c.over), c.total?.let(::formatSpan))}, the site says $want"
                }
            }
        }
        for ((id, rows) in e.jsonObject["rail"]!!.jsonObject) {
            val d = Catalogue.detail(id)!!
            rows.jsonArray.forEachIndexed { k, r ->
                val want = r as JsonArray
                val m = doseModel(d.doseRows[k])
                val sameHi = near(m.hi, want[2])
                if (!near(m.lo, want[1]) || !near(m.extreme, want[4]) || (sameHi && (!near(m.step, want[3]) || !near(m.domain.first, want[6]))))
                    wrong += "scale $id ${d.doseRows[k].roa}: ${listOf(m.lo, m.hi, m.step, m.extreme, m.domain.first)}, the site says $want"
            }
        }
        for (f in e.jsonObject["fmt"]!!.jsonArray) {
            val v = f.jsonArray[0].jsonPrimitive.double
            if (fmtAmount(v) != f.jsonArray[1].text() || fmtDose(v) != f.jsonArray[2].text()) wrong += "number $v: ${fmtAmount(v)} / ${fmtDose(v)}, the site says ${f.jsonArray[1]} / ${f.jsonArray[2]}"
        }
        assertEquals("${wrong.size} differ:\n${wrong.take(25).joinToString("\n")}", 0, wrong.size)
    }
}
