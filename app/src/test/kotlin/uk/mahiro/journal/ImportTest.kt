package uk.mahiro.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uk.mahiro.journal.core.parsePsychonautWiki

/* A file in the shape PsychonautWiki Journal exports, read as the site reads it. */
class ImportTest {
    private val file = """
        {"experiences":[{"title":"Quiet night","text":"Music and tea.","creationDate":1700000000000,
          "ingestions":[
            {"substanceName":"MDMA","time":1700003600000,"administrationRoute":"ORAL","dose":100,"units":"mg","isDoseAnEstimate":false,"notes":"first"},
            {"substanceName":"Something unknown","time":1700001800000,"administrationRoute":"INSUFFLATED","dose":null,"units":"mg","isDoseAnEstimate":true}
          ],
          "ratings":[{"option":"TWO_PLUS","time":1700007200000},{"option":"THREE_PLUS","time":null}],
          "timedNotes":[{"note":"warm","time":1700005400000,"color":"BLUE"}]}],
         "substanceCompanions":[],"customSubstances":[]}
    """.trimIndent()

    @Test
    fun readsExperiences() {
        val d = parsePsychonautWiki(file) { name -> if (name == "MDMA") "mdma" to "MDMA" else null }!!
        assertEquals(2, d.ingestions.size)
        val mdma = d.ingestions.first { it.substance == "mdma" }
        assertEquals(100.0, mdma.dose)
        assertEquals("Oral", mdma.route)
        assertEquals("first", mdma.note)
        val other = d.ingestions.first { it.substance == "Something unknown" }
        assertNull(other.dose)
        assertEquals("Insufflated", other.route)
        assertEquals(true, other.estimate)
        // The experience's words go on its first dose, with the overall rating.
        val meta = d.meta.getValue(other.id)
        assertEquals("Quiet night", meta.title)
        assertEquals("Music and tea.", meta.note)
        assertEquals("+++", meta.rating)
        // A rating and a note at a time are feelings, oldest first.
        assertEquals(listOf(null to "warm", "++" to null), d.feels.map { it.rating to it.note })
    }

    @Test
    fun refusesOtherFiles() {
        assertNull(parsePsychonautWiki("""{"ingestions":[]}""") { null })
        assertNull(parsePsychonautWiki("not json") { null })
    }
}
