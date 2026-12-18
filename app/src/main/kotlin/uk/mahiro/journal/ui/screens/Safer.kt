@file:OptIn(ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Cite
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Gap
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Nav
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.RollingNumber
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Tab
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.openLink
import uk.mahiro.journal.ui.tabular

/* Using more safely (the site's pages/Safer.tsx), as PsychonautWiki Journal's
   Safer tab sets it out, in the site's own words: look it up, test it, dose
   it, take it, and don't be alone with it. A list of topics, each on a page
   of its own, with the tools that go with it: the spray calculator here, and
   the ways on to Search, Mix, the journal and the emergency page.

   Each line says what one of the sources under it says. The drug-checking
   services are left out in Chinese, as the site leaves them out (its
   lib/cnControlled.ts gives the reason: there it is a lookup and a journal,
   nothing more). Session watch isn't in the app, so the line about it and
   the way on to it are not here. */

/** Where a topic's lines are from: the place, its page there, and the address. */
private class SaferSource(val name: String, val page: String, val url: String)

private fun wikipedia(page: String) = SaferSource("Wikipedia", page.replace('_', ' '), "https://en.wikipedia.org/wiki/$page")
private fun psychonaut(page: String) = SaferSource("PsychonautWiki", page.replace('_', ' '), "https://psychonautwiki.org/wiki/$page")

/** A way on to one of the app's own places. */
private class SaferLink(val label: String, val go: (Nav) -> Unit)

/** What a topic has besides its lines. */
private enum class SaferExtra { Services, Spray }

private class SaferTopic(
    val id: String,
    val title: String,
    /** One line in the list of topics. */
    val hint: String,
    val lines: List<String>,
    val sources: List<SaferSource>,
    val links: List<SaferLink> = emptyList(),
    val extra: SaferExtra? = null,
)

/** The nine topics in the site's order (SAFER_TOPICS in its lib/routes.ts), in the reader's language. */
private fun saferTopics(): List<SaferTopic> = listOf(
    SaferTopic(
        id = "research",
        title = tr("Research first"),
        hint = tr("Doses, timing and what it doesn’t mix with"),
        lines = listOf(
            tr("Before the first time, read its page: its doses, how long it lasts and what it doesn’t mix with"),
            tr("Check everything you mean to take that day together in Mix, with the medicines you take every day as well"),
            tr("What you were sold isn’t always what it was sold as, so plan as if it could be something stronger"),
        ),
        links = listOf(
            SaferLink(tr("Search")) { it.go(Tab.Search) },
            SaferLink(tr("Mix")) { it.go(Tab.Mix) },
        ),
        sources = listOf(psychonaut("Responsible_drug_use")),
    ),
    SaferTopic(
        id = "testing",
        title = tr("Testing"),
        hint = tr("What reagents and test strips can and can’t tell you"),
        lines = listOf(
            tr("A reagent test shows a colour for a family of substances: it can tell you something unexpected is there, but not how much there is or how pure it is"),
            tr("Use more than one reagent and the colour chart from the kit’s maker, because one colour that looks right doesn’t make it safe"),
            tr("A strong colour can hide a weak one, so a mix of two substances can read as one"),
            tr("Ehrlich’s reagent turns colour with LSD and other indoles but not with NBOMes, which are sometimes sold as LSD"),
            tr("Fentanyl test strips find fentanyl and many of its analogues in a dissolved sample, though not all of them, and one part of a pill can have it while another doesn’t"),
            tr("A drug-checking service with lab equipment can tell you what is in a sample, and often how much"),
        ),
        sources = listOf(wikipedia("Reagent_testing"), wikipedia("Drug_checking"), psychonaut("Reagent_testing_kits")),
        extra = if (Words.isZh) null else SaferExtra.Services,
    ),
    SaferTopic(
        id = "dosage",
        title = tr("Dosage"),
        hint = tr("Start low, weigh it, and wait for the peak"),
        lines = listOf(
            tr("Start with a low dose the first time you take something, and with every new batch, even of something you know"),
            tr("Weigh powders on a milligram scale; under about 10 mg a scale isn’t accurate enough, so dissolve a weighed amount and measure the liquid instead"),
            tr("Wait for the peak before you think about taking more, because many bad nights begin with a second dose taken before the first had come up"),
            tr("Food in the stomach can hold back a swallowed dose for hours, and that is no reason to take more"),
            tr("Tolerance falls during a break, so a dose that was usual before it can be too much after it"),
            tr("The dose levels on a substance’s page are ranges people have reported, not limits that are safe for you"),
        ),
        links = listOf(
            SaferLink(tr("Nasal spray calculator")) { it.push(Screen.Guide("spray")) },
            // Tolerance is one of the journal's own tabs, which the journal opens for itself: this leads to the journal.
            SaferLink(tr("Tolerance")) { it.go(Tab.Journal) },
        ),
        sources = listOf(psychonaut("Volumetric_liquid_dosing"), psychonaut("Dosage_classification"), psychonaut("Responsible_drug_use")),
    ),
    SaferTopic(
        id = "spray",
        title = tr("Nasal spray calculator"),
        hint = tr("How much is in each spray of a solution you made"),
        lines = listOf(
            tr("A spray bottle gives about the same amount of liquid each time, so a substance dissolved in it can be measured out by the spray"),
            tr("Count sprays into a small measuring cup to find how much one spray gives, since bottles differ"),
            tr("Label the bottle with what is in it and how strong it is, and keep it away from anyone else"),
        ),
        sources = listOf(psychonaut("Volumetric_liquid_dosing")),
        extra = SaferExtra.Spray,
    ),
    SaferTopic(
        id = "routes",
        title = tr("Routes"),
        hint = tr("Swallowing, snorting, smoking and injecting"),
        lines = listOf(
            tr("How it’s taken changes how fast it starts, how strong it is and how long it lasts, so a dose for one route isn’t a dose for another"),
            tr("Snorting: crush it finely, use your own straw or rolled paper, switch nostrils, and rinse your nose with saline afterwards"),
            tr("Sharing straws, pipes or needles can pass on hepatitis C and HIV"),
            tr("Smoking or vaping reaches the brain within seconds, so take a little and wait before taking more"),
            tr("Injecting carries the highest risk of overdose and infection; if you inject, use a new sterile needle and syringe every time and never share them"),
        ),
        sources = listOf(psychonaut("Route_of_administration"), psychonaut("Responsible_drug_use")),
    ),
    SaferTopic(
        id = "allergy",
        title = tr("Allergy test"),
        hint = tr("A tiny amount first, with anything new"),
        lines = listOf(
            tr("With a substance you haven’t had before, take a tiny amount first and wait a day to see how your body takes it"),
            tr("Stop and get help at once if your face or throat swells, you find it hard to breathe, or a rash spreads"),
        ),
        sources = listOf(psychonaut("Responsible_drug_use")),
    ),
    SaferTopic(
        id = "setting",
        title = tr("Set and setting"),
        hint = tr("How you feel going in, and where you are"),
        lines = listOf(
            tr("How you feel going in shapes how it goes, so put it off when you’re unwell, very anxious or going through something hard"),
            tr("Choose a place you know, where you can rest, get water and leave if you need to"),
            tr("Keep the next day free, and don’t drive until it has worn off completely"),
        ),
        sources = listOf(wikipedia("Set_and_setting"), psychonaut("Set_and_setting")),
    ),
    SaferTopic(
        id = "others",
        title = tr("Not using alone"),
        hint = tr("Someone sober nearby who knows what you took"),
        // The site has a line on session watch here, and a way on to it; the app has no session watch.
        lines = listOf(
            tr("Don’t use alone: have someone sober nearby who knows what you took and how much"),
            tr("Tell them what to do if things go wrong, and show them where this app’s emergency page is"),
            tr("Keep what you have labelled and out of reach of others, children and pets most of all"),
        ),
        links = listOf(SaferLink(tr("In an emergency")) { it.push(Screen.Emergency) }),
        sources = listOf(psychonaut("Responsible_drug_use")),
    ),
    SaferTopic(
        id = "after",
        title = tr("Aftercare"),
        hint = tr("Rest, write it down, and leave time between"),
        lines = listOf(
            tr("Rest, eat and drink water in the days after; a low mood after stimulants or MDMA is common, and it passes"),
            tr("Write down how it went while you still remember, in the session’s notes"),
            tr("Leave time between sessions, and if you find you’re using more often or more each time, that is worth noticing and talking to someone about"),
        ),
        links = listOf(SaferLink(tr("Journal")) { it.go(Tab.Journal) }),
        sources = listOf(psychonaut("Responsible_drug_use")),
    ),
)

/** A service that tests a sample in a lab: where it is and how it takes samples, and its own site. */
private class CheckingService(val name: String, val where: String, val url: String)

/** Mail-in ones first. From TripSit's list, as the site read it on 2026-12-10. */
private val CHECKING = listOf(
    CheckingService("DrugsData", "United States, worldwide by post", "https://drugsdata.org"),
    CheckingService("Energy Control", "Spain, worldwide by post", "https://energycontrol-international.org"),
    CheckingService("Kykeon Analytics", "Spain, worldwide by post", "https://www.kykeonanalytics.com"),
    CheckingService("WEDINOS", "Wales, UK by post", "https://www.wedinos.org"),
    CheckingService("Get Your Drugs Tested", "Canada, by post", "https://getyourdrugstested.com"),
    CheckingService("The Loop", "United Kingdom", "https://wearetheloop.org"),
    CheckingService("DIMS", "Netherlands", "https://www.drugs-test.nl/en/testlocations/"),
    CheckingService("checkit!", "Vienna, Austria", "https://checkit.wien"),
    CheckingService("Saferparty", "Zürich, Switzerland", "https://en.saferparty.ch/angebote/drug-checking"),
    CheckingService("drugchecking berlin", "Berlin, Germany", "https://drugchecking.berlin"),
    CheckingService("CanTEST", "Canberra, Australia", "https://pilltestingaustralia.com.au/cantest/"),
    CheckingService("Know Your Stuff NZ", "New Zealand", "https://knowyourstuff.nz"),
)

/** The services as rows that open each one's own site, what to mind before posting anything, and whose list it is. */
private fun LazyListScope.checkingServices(open: (String) -> Unit) {
    item(key = "services-title") { SectionTitle(tr("Drug-checking services")) }
    itemsIndexed(CHECKING, key = { _, s -> "service-" + s.name }) { k, s ->
        Segment(
            k, CHECKING.size,
            onClick = { open(s.url) },
            supporting = { T(s.where, Type.sm) },
            trailing = { Glyph("external", 18.dp, m.onSurfaceVariant) },
        ) { T(s.name) }
    }
    item(key = "services-note") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Footnote(tr("Rules on sending samples by post differ between countries, so read the service’s own instructions before sending anything."), Modifier.padding(top = 8.dp))
            Cite(listOf("TripSit, Sources for Laboratory Analysis" to "https://wiki.tripsit.me/wiki/Sources_for_Laboratory_Analysis"))
        }
    }
}

/* ── the spray calculator ───────────────────────────────────────────── */

/** What a field holds, where it is a number above nothing. */
private fun positive(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }

/** What a number field takes: digits, with one point or comma. */
private val SPRAY_DECIMAL = Regex("""^\d*[.,]?\d*$""")

/** A result as it is written: to a tenth from 10 up, to a hundredth under it. */
private fun sprayRound(v: Double) = fmtAmount(if (v >= 10) Math.round(v * 10) / 10.0 else Math.round(v * 100) / 100.0)

/* A line's pieces: a number, one Chinese character or mark, or a run of
   anything else up to the next space. Laid side by side they wrap as the
   line would, and each number can stand on reels of its own. */
private const val HAN = """\u3000-\u303f\u3400-\u9fff\uff00-\uffef"""
private val PIECE = Regex("""\d+(?:,\d{3})*(?:\.\d+)?|[$HAN]|[^\s\d$HAN]+""")
private val PLAIN_NUMBER = Regex("""\d+(?:\.\d+)?""")

/** A line whose numbers roll when they change while the words around them stay (the site's Roll). */
@Composable
private fun RollLine(text: String, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    val pieces = remember(text) { PIECE.findAll(text).map { it.value to (text.getOrNull(it.range.last + 1)?.isWhitespace() == true) }.toList() }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // The width of the space between two words, which pieces set side by side would lose.
    val space = remember(style, density) { with(density) { (measurer.measure("0 0", style).size.width - measurer.measure("00", style).size.width).coerceAtLeast(0).toDp() } }
    val ink = if (color == Color.Unspecified) m.onSurface else color
    FlowRow(modifier.clearAndSetSemantics { contentDescription = text }, itemVerticalAlignment = Alignment.CenterVertically) {
        for ((piece, spaced) in pieces) {
            val gap = Modifier.padding(end = if (spaced) space else 0.dp)
            // A number written with a comma in it (1,000) is shown as written: the reels have no place for the comma.
            if (PLAIN_NUMBER.matches(piece)) RollingNumber(piece, style, ink, instant = false, modifier = gap)
            else T(piece, style, ink, gap)
        }
    }
}

/** How much is in one spray: from the sprays counted into a cup and the
 *  liquid they made, and what was dissolved in how much liquid. And, given
 *  a dose, how many sprays it is, or how much to dissolve for one spray to
 *  be that dose. */
@Composable
private fun SprayCalculator() {
    var sprays by rememberSaveable { mutableStateOf("10") }
    var caught by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var liquid by rememberSaveable { mutableStateOf("") }
    var want by rememberSaveable { mutableStateOf("") }
    val counted = positive(sprays)
    val made = positive(caught)
    val dissolved = positive(amount)
    val solvent = positive(liquid)
    val perSpray = if (counted != null && made != null) made / counted else null
    val strength = if (dissolved != null && solvent != null) dissolved / solvent else null
    val each = if (perSpray != null && strength != null) perSpray * strength else null
    val target = positive(want)
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Column {
        SectionTitle(tr("Calculator"))
        Block {
            Field(sprays, { if (SPRAY_DECIMAL.matches(it)) sprays = it }, tr("Number of sprays"), keyboard = decimal)
            Gap(8.dp)
            Field(caught, { if (SPRAY_DECIMAL.matches(it)) caught = it }, tr("Volume collected"), suffix = "mL", keyboard = decimal)
            if (perSpray != null) RollLine(tr("One spray is {0} mL.", sprayRound(perSpray)), Type.caption.tabular, m.onSurfaceVariant, Modifier.padding(top = 6.dp))
            Gap(8.dp)
            Field(amount, { if (SPRAY_DECIMAL.matches(it)) amount = it }, tr("Amount dissolved"), suffix = "mg", keyboard = decimal)
            Gap(8.dp)
            Field(liquid, { if (SPRAY_DECIMAL.matches(it)) liquid = it }, tr("Solvent volume"), suffix = "mL", keyboard = decimal)
            Gap(8.dp)
            Field(want, { if (SPRAY_DECIMAL.matches(it)) want = it }, tr("Target dose"), suffix = "mg", keyboard = decimal)
            // What the fields come to, said again by a screen reader when it changes.
            Column(Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (each != null) RollLine(tr("Each spray has {0} mg.", sprayRound(each)), Type.sm.tabular)
                if (each != null && target != null) RollLine(tr("{0} mg is {1} sprays.", sprayRound(target), sprayRound(target / each)), Type.sm.tabular)
                if (perSpray != null && target != null && solvent != null) {
                    RollLine(tr("For one spray to be {0} mg, dissolve {1} mg in {2} mL.", sprayRound(target), sprayRound(target / perSpray * solvent), sprayRound(solvent)), Type.sm.tabular)
                }
                if (perSpray == null) T(tr("Count some sprays into a measuring cup and fill in what they made."), Type.sm, m.onSurfaceVariant)
            }
        }
    }
}

/* ── the pages ──────────────────────────────────────────────────────── */

/** A topic's lines, each after a dot. */
@Composable
private fun SaferLines(lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (l in lines) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 9.dp).size(5.dp).clip(CircleShape).background(m.onSurfaceVariant))
            T(l, Type.sm, modifier = Modifier.weight(1f))
        }
    }
}

/** Safer use: the list of its topics, or one topic on a page of its own. */
@Composable
fun SaferScreen(topic: String?) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val all = remember(Words.lang) { saferTopics() }
    val t = all.firstOrNull { it.id == topic }
    if (t == null) {
        Page(title = tr("Safer use"), back = true) {
            itemsIndexed(all, key = { _, s -> "topic-" + s.id }) { k, s ->
                Segment(
                    k, all.size,
                    onClick = { nav.push(Screen.Guide(s.id)) },
                    supporting = { T(s.hint, Type.sm) },
                    trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) },
                ) { T(s.title) }
            }
            item(key = "emergency") {
                Segment(
                    0, 1,
                    modifier = Modifier.padding(top = 16.dp),
                    onClick = { nav.push(Screen.Emergency) },
                    supporting = { T(tr("Emergency numbers and first aid"), Type.sm) },
                    trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) },
                ) { T(tr("In an emergency")) }
            }
        }
        return
    }
    Page(title = t.title, back = true) {
        item(key = "lines") { Block { SaferLines(t.lines) } }
        itemsIndexed(t.links, key = { _, l -> "link-" + l.label }) { k, l ->
            Segment(
                k, t.links.size,
                modifier = Modifier.padding(top = if (k == 0) 12.dp else 0.dp),
                onClick = { l.go(nav) },
                trailing = { Glyph("chevron-right", 20.dp, m.onSurfaceVariant) },
            ) { T(l.label) }
        }
        when (t.extra) {
            SaferExtra.Services -> checkingServices { openLink(context, it) }
            SaferExtra.Spray -> item(key = "calculator") { SprayCalculator() }
            null -> {}
        }
        item(key = "sources") { Cite(t.sources.map { "${it.name}, ${it.page}" to it.url }, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
    }
}
