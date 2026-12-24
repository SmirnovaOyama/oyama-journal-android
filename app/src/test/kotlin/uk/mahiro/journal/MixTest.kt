package uk.mahiro.journal

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.PairResult
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.checkPair
import uk.mahiro.journal.gen.MIX_RULES
import java.io.File

/* What a pair says, and in whose language. That every pair answers as the site does is PortTest's. */
class MixTest {
    companion object {
        private val web = File(System.getProperty("web") ?: "build/web")

        @BeforeClass
        @JvmStatic
        fun open() = Catalogue.open { File(web, "assets/$it").readText() }
    }

    @After
    fun backToEnglish() = Words.speak(Lang.En) { "" }

    private fun pair(a: String, b: String) = checkPair(Catalogue.byId.getValue(a), Catalogue.byId.getValue(b), Catalogue.detail(a), Catalogue.detail(b), Catalogue.matrix)

    @Test
    fun anAntidoteIsNotTheDrugItBlocks() {
        // A site from before these rules has nothing to say of a blocker.
        val blocker = setOf("opioidblocker")
        assumeTrue(MIX_RULES.any { it.applies(blocker, setOf("opioid")) })
        for (opioid in listOf("heroin", "tramadol", "oxycodone")) {
            assertEquals(opioid, "Decrease", pair("naloxone", opioid).verdict)
            assertEquals(opioid, "Decrease", pair(opioid, "naloxone").verdict)
        }
        for (other in listOf("alcohol", "cocaine", "diazepam")) assertEquals(other, "Low risk", pair("naloxone", other).verdict)
        assertEquals("Caution", pair("flumazenil", "diazepam").verdict)
        // The drugs themselves are as dangerous as they were.
        assertEquals("Dangerous", pair("heroin", "alcohol").verdict)
        assertEquals("Dangerous", pair("heroin", "diazepam").verdict)
    }

    @Test
    fun everyRulesNoteIsSaidInChinese() {
        val e = Catalogue.byId.getValue("naloxone")
        val han = Regex("\\p{IsHan}")
        val notes = MIX_RULES.map { it.note } + listOf(pair("heroin", "alcohol"), pair("flumazenil", "diazepam")).mapNotNull { it.note }
        for (lang in listOf(Lang.Hant, Lang.Hans)) {
            Words.speak(lang) { File(web, "assets/$it").readText() }
            val english = notes.filter { !han.containsMatchIn(PairResult(e, e, "Caution", it, "AI").says!!) }
            assertTrue("$lang, still in English:\n${english.joinToString("\n")}", english.isEmpty())
        }
    }
}
