package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Cite
import uk.mahiro.journal.ui.Doodle
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.KeySquare
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.openLink
import uk.mahiro.journal.ui.tierColor

/* Safer use, in a few pages that hold for whatever is taken: testing what
   you have, what the dose scale's words mean, how the routes differ, and
   what to keep in mind with psychedelics, with stimulants and when
   sniffing. Each is a summary in plain words of what its sources say, with
   the sources named under it. They are read on the device like the rest. */

/** One point: said outright, or a name and what is said of it. `band` gives it its colour on the dose scale. */
private class Point(val says: String, val name: String? = null, val band: String? = null)

private class Part(val heading: String?, val points: List<Point>)

/** Somewhere a sample can be sent or taken: where it is and how, and its own site. */
private class Service(val name: String, val where: String, val url: String)

private class Guide(
    val id: String,
    val title: String,
    val says: String,
    val doodle: String,
    val parts: List<Part>,
    val sources: List<Pair<String, String>>,
    val services: List<Service> = emptyList(),
)

private const val PW_RESPONSIBLE = "https://psychonautwiki.org/wiki/Responsible_drug_use"

private val GUIDES = listOf(
    Guide(
        id = "testing",
        title = "Testing what you have",
        says = "Reagents, strips and checking services",
        doodle = "flask",
        parts = listOf(
            Part(
                null,
                listOf(
                    Point("What’s sold as one thing is often another, or is cut with something stronger. A test can’t prove a drug is safe. It can tell you when it isn’t what you were told."),
                ),
            ),
            Part(
                "Reagent kits",
                listOf(
                    Point("A reagent is a liquid that changes colour when it meets certain substances. A crumb the size of a pinhead is enough."),
                    Point("Use more than one. Each rules out different things: Marquis, Mecke and Mandelin are a common set, and Ehrlich shows whether something is an indole, such as LSD."),
                    Point("Read the colour in good light, within the time the kit gives, against the chart that comes with it."),
                    Point("A reagent shows what is there, not how much, and not everything that’s there. The right colour doesn’t rule out a second substance."),
                    Point("Reagents are strong acids. Keep them off your skin and out of your eyes, and throw the tested crumb away."),
                ),
            ),
            Part(
                "Fentanyl test strips",
                listOf(
                    Point("A strip dipped in a sample dissolved in water shows fentanyl and many drugs like it."),
                    Point("Fentanyl isn’t spread evenly through a powder or a pill. A clear result on one part says nothing about the rest: dissolve all of what you’ll take, or accept that the test can miss it."),
                ),
            ),
            Part(
                "Drug-checking services",
                listOf(
                    Point("A laboratory can say what is in a sample, and often how much. Some take samples in person and some by post. Results take from minutes to weeks."),
                ),
            ),
        ),
        services = listOf(
            Service("DrugsData", "United States, by post", "https://www.drugsdata.org"),
            Service("Energy Control", "Spain, by post", "https://energycontrol-international.org"),
            Service("WEDINOS", "Wales, by post within the UK", "https://www.wedinos.org"),
            Service("The Loop", "United Kingdom, in person", "https://wearetheloop.org"),
            Service("Saferparty", "Zürich, in person", "https://www.saferparty.ch"),
            Service("checkit!", "Vienna, in person", "https://checkit.wien"),
            Service("DIMS", "The Netherlands, in person", "https://www.drugs-test.nl"),
            Service("Get Your Drugs Tested", "Vancouver, in person and by post within Canada", "https://getyourdrugstested.com"),
        ),
        sources = listOf("PsychonautWiki" to "https://psychonautwiki.org/wiki/Reagent_testing_kits", "DanceSafe" to "https://dancesafe.org"),
    ),
    Guide(
        id = "doses",
        title = "What the dose words mean",
        says = "Threshold, light, common, strong and heavy",
        doodle = "report",
        parts = listOf(
            Part(
                null,
                listOf(
                    Point("The least that can be felt at all.", "Threshold", "threshold"),
                    Point("The effects are there but easy to ignore.", "Light", "light"),
                    Point("What most people take for the full effect.", "Common", "common"),
                    Point("More than most people take. The effects can be hard to handle.", "Strong", "strong"),
                    Point("The top of what the sources describe. Side effects and risks climb steeply.", "Heavy", "heavy"),
                    Point("Added by this journal at twice where Heavy begins: past what the sources describe at all.", "Extreme", "extreme"),
                ),
            ),
            Part(
                "What moves them",
                listOf(
                    Point("The ranges are for an adult with no tolerance, taking the pure substance by one route."),
                    Point("Your body weight, your medicines, your tolerance and whatever else you took all shift them. With anything new, start at the low end of Light."),
                    Point("The same amount is a different dose by a different route. Read the scale for the route you’re using."),
                ),
            ),
            Part(
                "Measuring",
                listOf(
                    Point("An amount in milligrams can’t be judged by eye. It takes a scale that reads to 0.001 g."),
                    Point("Below about 20 mg even that scale is too coarse. Dissolve a weighed amount in a measured volume and take it by the millilitre instead."),
                ),
            ),
        ),
        sources = listOf("PsychonautWiki" to PW_RESPONSIBLE),
    ),
    Guide(
        id = "routes",
        title = "Routes",
        says = "How the way it’s taken changes the dose",
        doodle = "lens",
        parts = listOf(
            Part(
                null,
                listOf(
                    Point("Swallowed. The slowest to start and the longest to last, and food delays it further. Taking more because nothing has happened yet is the usual mistake.", "Oral"),
                    Point("Held under the tongue or against the cheek, and absorbed through the lining of the mouth without passing the stomach.", "Sublingual and buccal"),
                    Point("Sniffed. It starts within minutes, ends sooner, and is hard on the nose.", "Insufflated"),
                    Point("It reaches the brain in seconds and fades fast, which invites taking more.", "Smoked and vaporized"),
                    Point("Fast and strong: often stronger than swallowing the same amount.", "Rectal"),
                    Point("Into a vein, a muscle or under the skin. The fastest and the least forgiving, because the whole dose arrives at once. New sterile equipment every time, never shared.", "Injected"),
                    Point("Through the skin, slowly, over hours.", "Transdermal"),
                ),
            ),
        ),
        sources = listOf("PsychonautWiki" to "https://psychonautwiki.org/wiki/Route_of_administration"),
    ),
    Guide(
        id = "psychedelics",
        title = "Psychedelics",
        says = "Mind, place, and when it turns hard",
        doodle = "heart",
        parts = listOf(
            Part(
                "Before",
                listOf(
                    Point("How you feel going in and where you are shape the whole experience. A calm mind and a place you know matter more than the dose."),
                    Point("Have someone sober with you whom you trust, above all the first time or at a higher dose."),
                    Point("Clear the day, and the next one. Many last eight hours or more, and sleep comes late."),
                    Point("A psychedelic can set off psychosis or mania in someone prone to them. A family history of either is a reason not to."),
                    Point("Lithium with a psychedelic has caused seizures. Check everything you take in the mix checker first."),
                ),
            ),
            Part(
                "During",
                listOf(
                    Point("Don’t take more because it hasn’t started. Some take two hours to come up."),
                    Point("If it turns frightening, change something small: the room, the music, the light. Breathe slowly. It ends when the drug does."),
                    Point("Don’t drive, swim or climb, and stay away from roads, water and heights."),
                ),
            ),
        ),
        sources = listOf("PsychonautWiki" to PW_RESPONSIBLE, "Zendo Project" to "https://zendoproject.org"),
    ),
    Guide(
        id = "stimulants",
        title = "Stimulants",
        says = "Heat, water, the heart and the days after",
        doodle = "caution",
        parts = listOf(
            Part(
                null,
                listOf(
                    Point("Overheating is what kills. Take breaks from dancing, find cooler air, and loosen what you’re wearing."),
                    Point("Sip water: about half a litre an hour while dancing, less while resting. Too much water is dangerous as well."),
                    Point("Each further dose adds more strain than effect. Decide how much before you start, and leave the rest at home."),
                    Point("Two stimulants together push heart rate and blood pressure up further than either alone. Chest pain, a pounding headache or a racing heart at rest means stop, and get help."),
                    Point("Eat and sleep beforehand, since you won’t want to during. The low that follows is the drug leaving, and taking more only postpones it."),
                    Point("Leave days between sessions. Used daily, stimulants bring sleeplessness, anxiety and paranoia quickly."),
                ),
            ),
        ),
        sources = listOf("PsychonautWiki" to PW_RESPONSIBLE, "DanceSafe" to "https://dancesafe.org"),
    ),
    Guide(
        id = "sniffing",
        title = "Sniffing",
        says = "Kinder to your nose, and nothing shared",
        doodle = "person",
        parts = listOf(
            Part(
                null,
                listOf(
                    Point("Chop it as fine as you can. Crystals cut the lining of the nose."),
                    Point("Use your own straw and never share it: traces of blood pass hepatitis C from one nose to the next. A rolled banknote has been through many hands."),
                    Point("Start with a small line and wait. By this route it comes on in minutes, and a second line can’t be taken back."),
                    Point("Alternate nostrils, and rinse with salt water afterwards."),
                    Point("Give your nose days off. Nosebleeds, sores or a blocked nose that doesn’t clear are signs to stop."),
                ),
            ),
        ),
        sources = listOf("PsychonautWiki" to PW_RESPONSIBLE, "Saferparty" to "https://www.saferparty.ch"),
    ),
)

/** The guide that bears on a kind of substance, where one does. */
private fun guideOf(category: String): String? = when (category) {
    "Psychedelic" -> "psychedelics"
    "Stimulant", "Empathogen" -> "stimulants"
    else -> null
}

/** The guide for what a session holds: its id and its title, or none where no kind in it has one. */
internal fun guideFor(categories: List<String>): Pair<String, String>? =
    categories.firstNotNullOfOrNull { guideOf(it) }?.let { id -> GUIDES.first { it.id == id } }?.let { it.id to it.title }

/** On a substance's page, the guides that bear on it: its kind's, sniffing where it's sniffed, testing always; then the way to the rest. */
@Composable
fun GuideLinks(category: String, sniffed: Boolean, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val guides = listOfNotNull(guideOf(category), "sniffing".takeIf { sniffed }, "testing").mapNotNull { id -> GUIDES.firstOrNull { it.id == id } }
    Column(modifier) {
        SectionTitle(tr("Safer use"))
        guides.forEachIndexed { k, g ->
            Segment(
                k, guides.size + 1,
                onClick = { nav.push(Screen.Guide(g.id)) },
                leading = { Doodle(g.doodle, 32.dp) },
                supporting = { T(tr(g.says), Type.sm) },
                trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) },
            ) { T(tr(g.title)) }
        }
        Segment(guides.size, guides.size + 1, onClick = { nav.push(Screen.Guide()) }, trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) }) { T(tr("All safer-use guides")) }
    }
}

@Composable
private fun Dot() = Box(Modifier.padding(top = 9.dp).size(5.dp).clip(CircleShape).background(m.onSurfaceVariant))

@Composable
private fun Points(points: List<Point>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (p in points) {
            if (p.name != null) Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.band != null) KeySquare(tierColor(c, p.band), Modifier.padding(top = 5.dp))
                    T(tr(p.name), Type.smStrong)
                }
                T(tr(p.says), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 2.dp))
            } else if (points.size == 1) T(tr(p.says), Type.body)
            else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Dot()
                T(tr(p.says), Type.sm, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The safer-use guides: the list of them, or one. */
@Composable
fun GuideScreen(which: String?) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val guide = GUIDES.firstOrNull { it.id == which }
    if (guide == null) {
        Page(title = tr("Safer use"), back = true) {
            itemsIndexed(GUIDES, key = { _, g -> "guide-" + g.id }) { k, g ->
                Segment(
                    k, GUIDES.size,
                    onClick = { nav.push(Screen.Guide(g.id)) },
                    leading = { Doodle(g.doodle, 32.dp) },
                    supporting = { T(tr(g.says), Type.sm) },
                    trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) },
                ) { T(tr(g.title)) }
            }
            item(key = "says") {
                Footnote(tr("Short summaries of public harm-reduction advice. They’re information, not medical advice, and no guide makes a drug safe."), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
            item(key = "help") {
                Segment(0, 1, onClick = { nav.push(Screen.Emergency) }, leading = { Glyph("lifebuoy", 28.dp, m.primary, stroke = 1.6f) }, trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) }) {
                    T(tr("If something goes wrong: what to do until help arrives"))
                }
            }
        }
        return
    }
    Page(title = tr(guide.title), back = true) {
        guide.parts.forEachIndexed { n, part ->
            item(key = "part-$n") {
                Column {
                    if (part.heading != null) SectionTitle(tr(part.heading))
                    Block { Points(part.points) }
                }
            }
        }
        if (guide.services.isNotEmpty()) {
            itemsIndexed(guide.services, key = { _, s -> "service-" + s.name }) { k, s ->
                Segment(
                    k, guide.services.size,
                    modifier = Modifier.padding(top = if (k == 0) 8.dp else 0.dp),
                    onClick = { openLink(context, s.url) },
                    supporting = { T(tr(s.where), Type.sm) },
                    trailing = { Glyph("external", 18.dp, m.onSurfaceVariant) },
                ) { T(s.name) }
            }
            item(key = "services-note") { Footnote(tr("Services open, close and change their rules. Check each one’s own site before sending anything."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
        item(key = "sources") { Cite(guide.sources.map { it.first to it.second }, Modifier.padding(horizontal = 16.dp)) }
        if (guide.id == "doses") item(key = "volumetric") {
            Footnote(tr("A substance’s own page works the liquid out for you, under Volumetric dosing."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        item(key = "help") {
            Box(Modifier.padding(top = 16.dp)) { Btn(tr("In an emergency"), kind = BtnKind.Tonal) { nav.push(Screen.Emergency) } }
        }
    }
}
