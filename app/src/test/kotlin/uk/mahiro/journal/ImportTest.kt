package uk.mahiro.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.Assert.assertTrue
import uk.mahiro.journal.core.ChartDose
import uk.mahiro.journal.core.Course
import uk.mahiro.journal.core.Ingestion
import uk.mahiro.journal.core.JournalData
import uk.mahiro.journal.core.gathered
import uk.mahiro.journal.core.parted
import uk.mahiro.journal.gen.Tok
import uk.mahiro.journal.core.Wording
import uk.mahiro.journal.core.later
import uk.mahiro.journal.core.levelAt
import uk.mahiro.journal.core.own
import uk.mahiro.journal.core.ownSessions
import uk.mahiro.journal.core.leadSubstances
import uk.mahiro.journal.core.parsePsychonautWiki
import uk.mahiro.journal.core.peopleOf
import uk.mahiro.journal.core.sessionsOf
import uk.mahiro.journal.core.stomachDelay
import uk.mahiro.journal.core.takenBy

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
        val d = parsePsychonautWiki(file) { name -> if (name == "MDMA") "mdma" to "MDMA" else null }!!.journal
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

    /* Everything else such a file can hold: a unit of its reader's own and a dose counted in it, a dose for
       someone else, one taken over a while on a full stomach, a heart, a place, a colour, a substance described. */
    private val full = """
        {"experiences":[
          {"title":"","text":"","isFavorite":true,"location":{"name":"The lake","latitude":47.3,"longitude":8.5},
           "ingestions":[
            {"substanceName":"MDMA","time":1700000000000,"administrationRoute":"ORAL","dose":2,"units":"capsule","isDoseAnEstimate":false,"customUnitId":7,"stomachFullness":"FULL"},
            {"substanceName":"MDMA","time":1700001000000,"administrationRoute":"ORAL","dose":120,"units":"mg","isDoseAnEstimate":true,"estimatedDoseStandardDeviation":20,"consumerName":"Robin"},
            {"substanceName":"Homebrew","time":1700002000000,"endTime":1700005600000,"administrationRoute":"ORAL","dose":1,"units":"drink","isDoseAnEstimate":false}
           ],"ratings":[],"timedNotes":[]},
          {"title":"Soon after","text":"","ingestions":[
            {"substanceName":"MDMA","time":1700009000000,"administrationRoute":"ORAL","dose":1,"units":"capsule","customUnitId":8}
           ],"ratings":[],"timedNotes":[]}],
         "substanceCompanions":[{"substanceName":"MDMA","color":"PINK"},{"substanceName":"Homebrew","color":"NOT_A_COLOUR"}],
         "customSubstances":[{"name":"Homebrew","units":"drink","description":"From the cellar."}],
         "customUnits":[
           {"id":7,"substanceName":"MDMA","name":"Blue","administrationRoute":"ORAL","dose":40,"estimatedDoseStandardDeviation":5,"isEstimate":true,"isArchived":true,"unit":"capsule","unitPlural":"capsules","originalUnit":"mg","note":"tested"},
           {"id":8,"substanceName":"MDMA","name":"Unknown press","administrationRoute":"ORAL","dose":null,"isEstimate":false,"isArchived":false,"unit":"pill","originalUnit":"mg","note":""},
           {"id":9,"substanceName":"MDMA","name":"Never used","administrationRoute":"ORAL","dose":10,"isEstimate":false,"isArchived":true,"unit":"pill","originalUnit":"mg","note":""}]}
    """.trimIndent()

    @Test
    fun keepsWhatElseAFileHolds() {
        val read = parsePsychonautWiki(full) { name -> if (name == "MDMA") "mdma" to "MDMA" else null }!!
        val d = read.journal
        val (counted, robins, drink, later) = d.ingestions.sortedBy { it.time }

        // Two capsules of 40 mg are 80 mg, and still two capsules; the unit's own ± goes with them.
        val blue = read.person.units.values.first { it.label == "Blue" }
        assertEquals(80.0, counted.dose)
        assertEquals("mg", counted.unit)
        assertEquals(2.0, counted.count)
        assertEquals(blue.id, counted.per)
        assertEquals(10.0, counted.sd)
        assertEquals(true, counted.estimate)
        assertEquals("full", counted.stomach)
        assertNull(counted.who)
        assertEquals(40.0, blue.each)
        assertEquals("capsules", blue.plural)
        assertEquals("tested", blue.note)
        // Used up but counted in, it is kept; used up and never counted in, it isn't.
        assertEquals(setOf("Blue", "Unknown press"), read.person.units.values.map { it.label }.toSet())
        // The same unit read twice is the same unit.
        assertEquals(read.person.units.keys, parsePsychonautWiki(full) { null }!!.person.units.keys.map { it.replace("|MDMA|", "|mdma|") }.toSet())

        // A unit that doesn't say what it holds leaves the amount unknown, and the count kept.
        assertNull(later.dose)
        assertEquals(1.0, later.count)
        assertEquals(false, later.estimate)

        // Someone else's dose is theirs.
        assertEquals("Robin", robins.who)
        assertEquals(20.0, robins.sd)
        assertEquals(listOf(counted, drink, later).map { it.id }, d.ingestions.own().sortedBy { it.time }.map { it.id })
        assertEquals(listOf(robins.id), d.ingestions.takenBy("Robin").map { it.id })

        // Taken over a while, it ends when it ended.
        assertEquals(1700005600000.0, drink.end)
        assertEquals("Homebrew", drink.substance)
        assertEquals("From the cellar.", read.person.substances.getValue("homebrew").says)
        assertEquals("drink", read.person.substances.getValue("homebrew").unit)

        // An experience is a session of its own, however soon after the last; its heart and place go with it.
        val sessions = sessionsOf(d.ingestions)
        assertEquals(2, sessions.size)
        val meta = d.meta.getValue(sessions.first { counted in it.ingestions }.id)
        assertEquals(true, meta.favorite)
        assertEquals("The lake", meta.place)
        assertEquals(47.3, meta.lat)
        assertEquals("Soon after", d.meta.getValue(later.id).title)
        // The reader's sessions hold the reader's doses, under the session's own id.
        assertEquals(sessions.map { it.id }, ownSessions(d.ingestions).map { it.id })
        assertTrue(ownSessions(d.ingestions).none { s -> s.ingestions.any { it.who != null } })

        // The reader comes first in a session they took part in, then the others; its mix is the reader's alone.
        val shared = sessions.first { counted in it.ingestions }
        assertEquals(listOf(null, "Robin"), peopleOf(shared))
        assertEquals(listOf("mdma", "Homebrew"), leadSubstances(shared))
        assertEquals(listOf<String?>(null), peopleOf(sessions.first { later in it.ingestions }))
        val theirs = sessionsOf(listOf(robins)).single()
        assertEquals(listOf<String?>("Robin"), peopleOf(theirs))
        assertEquals(listOf("mdma"), leadSubstances(theirs))

        // A colour it names is the nearest of ours; one it doesn't is left to be handed out.
        assertEquals(setOf("mdma"), d.colors.keys)
    }

    @Test
    fun aFullStomachDelaysOnlyWhatIsSwallowed() {
        val dose = Ingestion(id = "a", substance = "x", route = "Oral", time = 0.0, stomach = "full")
        assertEquals(180.0, stomachDelay(dose), 0.0)
        assertEquals(0.0, stomachDelay(dose.copy(route = "Insufflated")), 0.0)
        assertEquals(0.0, stomachDelay(dose.copy(stomach = null)), 0.0)
        val course = Course(firstEffects = 30.0, peakStart = 60.0, peakEnd = 120.0, over = 240.0, afterEnd = null, total = null)
        val late = course.later(180.0)
        assertEquals(210.0, late.firstEffects, 0.0)
        assertEquals(420.0, late.over, 0.0)
    }

    @Test
    fun aDoseTakenOverAWhileRisesAndFallsLater() {
        val course = Course(firstEffects = 30.0, peakStart = 60.0, peakEnd = 120.0, over = 240.0, afterEnd = null, total = null)
        val minute = 60_000L
        fun dose(until: Long?) = ChartDose("a", 0L, course, 1.0, "x", "X", 0, null, Wording.Feel, until)
        val once = dose(null)
        val slow = dose(120 * minute)
        // At the first one's peak the slow one is still being taken, so less of it is felt.
        assertTrue(levelAt(slow, 90.0 * minute) < levelAt(once, 90.0 * minute))
        // When the first is over, the last of the slow one is still wearing off.
        assertEquals(0.0, levelAt(once, 300.0 * minute), 0.0)
        assertTrue(levelAt(slow, 300.0 * minute) > 0.0)
        assertEquals(0.0, levelAt(slow, 361.0 * minute), 0.0)
    }

    /* The site keeps other people's doses in a list of their own; here they sit among the rest, each
       with its `who`. A file is read into the one shape and written back out in the other. */
    @Test
    fun othersAreGatheredOnTheWayInAndPartedOnTheWayOut() {
        val mine = Ingestion(id = "a", substance = "mdma", route = "Oral", time = 1000.0, stomach = "very full")
        val theirs = Ingestion(id = "b", substance = "mdma", route = "Oral", time = 2000.0, who = " Ana ")
        val file = JournalData(ingestions = listOf(mine), others = listOf(theirs, theirs.copy(id = "c", who = null)), colors = mapOf("mdma" to "oklch(62% 0.12 150)", "lsd" to "#123456"))
        val kept = gathered(file)
        assertEquals(listOf("a", "b"), kept.ingestions.map { it.id })
        assertEquals("Ana", kept.ingestions[1].who)
        assertTrue(kept.others.isEmpty())
        // "very full" is "very" now, and a colour the palette no longer has is the one that took its place.
        assertEquals("very", kept.ingestions[0].stomach)
        assertEquals(Tok.curveNames[2], kept.colors["mdma"])
        assertEquals("#123456", kept.colors["lsd"])
        val out = parted(kept)
        assertEquals(listOf("a"), out.ingestions.map { it.id })
        assertEquals(listOf("b"), out.others.map { it.id })
        // A journal with nobody else's doses is left as it is.
        val alone = JournalData(ingestions = listOf(mine.copy(stomach = "full")))
        assertTrue(gathered(alone) === alone)
        assertTrue(parted(alone) === alone)
    }

    /* The newer Journal, and PsyLog after it: names without underscores, a unit's number written as
       text, and a unit that names its substance only in its first dose component. */
    @Test
    fun readsTheNewerShape() {
        val text = """
            {"experiences":[{"title":"","text":"","creationDate":1700000000000,
              "ingestions":[
                {"time":1700000000000,"administrationRoute":"ORAL","dose":2,"units":"capsule","customUnitId":"7","stomachFullness":"VERYFULL"}
              ],
              "ratings":[{"option":"TWOPLUS","time":null}]}],
             "customUnits":[{"id":7,"name":"Blue caps","unit":"capsule","administrationRoute":"ORAL",
               "doseComponents":[{"substanceName":"MDMA","dose":40,"units":"mg"}]}],
             "substanceCompanions":[],"customSubstances":[]}
        """.trimIndent()
        val read = parsePsychonautWiki(text) { name -> if (name == "MDMA") "mdma" to "MDMA" else null }!!
        val dose = read.journal.ingestions.single()
        assertEquals("mdma", dose.substance)
        assertEquals(80.0, dose.dose)
        assertEquals("mg", dose.unit)
        assertEquals(2.0, dose.count)
        assertEquals("very", dose.stomach)
        assertEquals("++", read.journal.meta.getValue(dose.id).rating)
    }
}
