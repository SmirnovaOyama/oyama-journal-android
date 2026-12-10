@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package uk.mahiro.journal.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.Care
import uk.mahiro.journal.gen.CareCopy
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LinkLine
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Tab
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.openLink
import uk.mahiro.journal.ui.tabular
import java.text.Normalizer
import java.util.Locale
import java.util.TimeZone

/* What to do when something has gone wrong: when to call, the number, what
   to do meanwhile, the signs by kind of drug, and what to do when someone
   may harm themselves. Every line is the site's (pages/Emergency.tsx),
   which puts into plain words what the sources at the foot say; none is
   this app's own advice. The whole page is on the device. */

private class Place(val id: String, val name: String, val number: String)

private val PLACES = listOf(
    Place(id = "cn", name = "Mainland China", number = "120"),
    Place(id = "hk", name = "Hong Kong and Macau", number = "999"),
    Place(id = "tw", name = "Taiwan", number = "119"),
    Place(id = "jp", name = "Japan and South Korea", number = "119"),
    Place(id = "sg", name = "Singapore", number = "995"),
    Place(id = "my", name = "Malaysia", number = "999"),
    Place(id = "eu", name = "European Union", number = "112"),
    Place(id = "uk", name = "United Kingdom", number = "999"),
    Place(id = "us", name = "United States and Canada", number = "911"),
    Place(id = "au", name = "Australia", number = "000"),
    Place(id = "nz", name = "New Zealand", number = "111"),
)

private val ORDER = mapOf(
    Lang.En to listOf("eu", "uk", "us", "au", "nz", "cn", "hk", "tw", "jp", "sg", "my"),
    Lang.Hans to listOf("cn", "hk", "tw", "sg", "my", "jp", "eu", "uk", "us", "au", "nz"),
    Lang.Hant to listOf("tw", "hk", "cn", "sg", "my", "jp", "eu", "uk", "us", "au", "nz"),
)

private val ZONE = mapOf(
    "Asia/Shanghai" to "cn", "Asia/Chongqing" to "cn", "Asia/Harbin" to "cn", "Asia/Urumqi" to "cn", "Asia/Hong_Kong" to "hk", "Asia/Macau" to "hk",
    "Asia/Taipei" to "tw", "Asia/Tokyo" to "jp", "Asia/Seoul" to "jp", "Asia/Singapore" to "sg", "Asia/Kuala_Lumpur" to "my", "Asia/Kuching" to "my",
    "Europe/London" to "uk", "Pacific/Auckland" to "nz", "Pacific/Honolulu" to "us", "Asia/Nicosia" to "eu",
)
private val EU_CITIES =
    "Amsterdam Athens Berlin Bratislava Brussels Bucharest Budapest Copenhagen Dublin Helsinki Lisbon Ljubljana Luxembourg Madrid Malta Paris Prague Riga Rome Sofia Stockholm Tallinn Vienna Vilnius Warsaw Zagreb".split(' ').toSet()
private val US_CA_CITIES = "New_York Chicago Denver Los_Angeles Phoenix Anchorage Detroit Boise Juneau Toronto Vancouver Edmonton Winnipeg Halifax St_Johns Regina Moncton".split(' ').toSet()

/** Where the device's clock says it is: that place's number goes first. Read on the device and sent nowhere. */
private fun placeHere(): String? {
    val zone = TimeZone.getDefault().id
    ZONE[zone]?.let { return it }
    val area = zone.substringBefore('/')
    val city = zone.substringAfter('/', "")
    return when {
        area == "Australia" -> "au"
        area == "Europe" && city in EU_CITIES -> "eu"
        area == "America" && city in US_CA_CITIES -> "us"
        else -> null
    }
}

private class Source(val name: String, val title: String, val href: String)

private val SOURCES = listOf(
    Source(name = "FRANK", title = "What to do in an emergency", href = "https://www.talktofrank.com/get-help/what-to-do-in-an-emergency"),
    Source(name = "World Health Organization", title = "Opioid overdose", href = "https://www.who.int/news-room/fact-sheets/detail/opioid-overdose"),
    Source(name = "St John Ambulance", title = "The recovery position", href = "https://www.sja.org.uk/first-aid-advice/recovery-position/"),
    Source(name = "St John Ambulance", title = "CPR", href = "https://www.sja.org.uk/first-aid-advice/cpr/"),
    Source(name = "NHS", title = "What to do if someone has a seizure (fit)", href = "https://www.nhs.uk/conditions/what-to-do-if-someone-has-a-seizure-fit/"),
    Source(name = "NHS", title = "Heat exhaustion and heatstroke", href = "https://www.nhs.uk/conditions/heat-exhaustion-heatstroke/"),
    Source(name = "PsychonautWiki", title = "Serotonin syndrome", href = "https://psychonautwiki.org/wiki/Serotonin_syndrome"),
    Source(name = "988 Lifeline", title = "Help someone else", href = "https://988lifeline.org/help-someone-else/"),
    Source(name = "Samaritans", title = "Supporting someone with suicidal thoughts", href = "https://www.samaritans.org/how-we-can-help/if-youre-worried-about-someone-else/supporting-someone-suicidal-thoughts/"),
    Source(name = "NHS", title = "Help for suicidal thoughts", href = "https://www.nhs.uk/mental-health/feelings-symptoms-behaviours/behaviours/help-for-suicidal-thoughts/"),
    Source(name = "NHS", title = "Self-harm: how to help someone else", href = "https://www.nhs.uk/mental-health/feelings-symptoms-behaviours/behaviours/self-harm/how-to-help-someone-else/"),
    Source(name = "World Health Organization", title = "Suicide", href = "https://www.who.int/news-room/fact-sheets/detail/suicide"),
    Source(name = "Wikipedia", title = "List of emergency telephone numbers", href = "https://en.wikipedia.org/wiki/List_of_emergency_telephone_numbers"),
)

private class ByKind(val title: String, val who: String?, val lines: List<String>)

private val KINDS = listOf(
    ByKind(
        title = "Opioids and other depressants",
        who = "Heroin, fentanyl, oxycodone, tramadol, and with them benzodiazepines, GHB, alcohol and pregabalin.",
        lines = listOf(
            "Signs: breathing very slow or stopped, blue or grey lips or fingertips, pinpoint pupils, can’t be woken.",
            "Call, and start pressing on the chest if they aren’t breathing.",
            "If you have naloxone, use it now and tell paramedics. It reverses opioids and does almost nothing to someone who hasn’t taken any.",
            "Naloxone works only for a short time. Stay with them: they may need it again.",
        ),
    ),
    ByKind(
        title = "Stimulants",
        who = "MDMA, amphetamine, methamphetamine, cocaine, cathinones.",
        lines = listOf(
            "Signs: very hot, a fast heartbeat and fast breathing, confused or restless.",
            "Move them somewhere cool, take off extra clothing, fan them, and sponge them with cool water or lay a cool cloth on them.",
            "Small sips of water, slowly.",
            "Call if they don’t cool down, and at once if their skin is hot and dry, they are confused, they have a seizure or they pass out.",
        ),
    ),
    ByKind(
        title = "Serotonin syndrome",
        who = "From drugs that raise serotonin, taken together: MDMA and other stimulants, antidepressants (MAOIs and SSRIs among them), tramadol, DXM.",
        lines = listOf(
            "Signs: agitation, confusion, shivering, twitching or tremors, heavy sweating, a high temperature, a fast heartbeat, diarrhoea. It usually comes on fast, often within minutes.",
            "This is a medical emergency: call for help. If they’re very hot, cool them down as described for stimulants while you wait.",
        ),
    ),
    ByKind(
        title = "A seizure",
        who = null,
        lines = listOf(
            "Move things away from them. Move them only if they are in danger where they are.",
            "Cushion their head, and loosen anything tight around the neck.",
            "Put nothing in their mouth, not even your fingers.",
            "Note the time it starts and the time it stops.",
            "When the jerking stops, turn them onto their side, stay, and talk to them calmly.",
            "Call for any seizure after taking a drug. Always call if it lasts more than 5 minutes, another one follows, or they don’t come round.",
        ),
    ),
    ByKind(
        title = "Bad trip",
        who = "Psychedelics, cannabis, dissociatives: panic or hallucinations, with none of the signs at the top of this page.",
        lines = listOf(
            "Take them somewhere quiet and calm, away from bright lights and loud noise.",
            "Speak softly, breathe slowly and deeply with them, and stay.",
            "If any of the signs at the top of this page appear, call.",
        ),
    ),
)

private val CALL_IF = listOf(
    "can’t be woken",
    "is struggling to breathe, breathing very slowly, or not breathing",
    "has blue or grey lips or fingertips",
    "is having a seizure",
    "is very hot and confused, or hot with dry skin",
    "has hurt themselves badly or taken an overdose on purpose, or is about to",
)

private val UNTIL_HELP = listOf(
    "Stay with them. Don’t leave them alone, even for a moment.",
    "If they’re awake, keep them calm and sitting up, and keep talking to them. Don’t shout at them or shake them.",
    "If they can’t be woken but are breathing, lay them on their side, as below.",
    "If they aren’t breathing, say so on the call and start pressing on their chest: the heel of one hand on the middle of the chest, the other hand on top, arms straight, 5 to 6 cm down, about twice a second. Keep going until help takes over. The person on the line will talk you through it.",
    "Tell paramedics what was taken, how much and when, and give them whatever is left. If it’s in your journal, show them the session.",
)

private val PRESSING = "If they aren’t breathing, say so on the call and start pressing on their chest: the heel of one hand on the middle of the chest, the other hand on top, arms straight, 5 to 6 cm down, about twice a second. Keep going until help takes over. The person on the line will talk you through it."

private val ON_SIDE = listOf(
    "Kneel beside them and straighten their legs. Take off their glasses.",
    "Lay the arm nearest you out at a right angle to their body, elbow bent, palm up.",
    "Bring their other arm across the chest and hold the back of that hand against the cheek nearest you.",
    "With your other hand, pull the far knee up until the foot is flat on the floor.",
    "Keeping their hand against the cheek, pull on the knee to roll them towards you, onto their side. Leave the top leg bent at a right angle.",
    "Tilt the head back gently and lift the chin, so the airway stays open.",
    "Keep watching their breathing. After 30 minutes, roll them onto their other side.",
)

private val DONTS = listOf(
    "Don’t make them vomit.",
    "Don’t give them coffee, or more alcohol.",
    "Don’t put them in a cold bath: it wastes time, and they could drown.",
    "Don’t give food or drink to someone who has had a seizure until they have fully come round.",
    "Don’t leave them to sleep it off alone.",
)

private val SELF_HARM = listOf(
    "If they have hurt themselves badly or taken an overdose, or are about to, call an ambulance now.",
    "Ask them plainly whether they are thinking of suicide. Asking can protect them: it lets them say how they feel.",
    "Listen more than you speak. Don’t judge, don’t argue, and don’t call it attention-seeking.",
    "Stay with them.",
    "Move what they could use out of reach, pills first. Many attempts are made on impulse, in a moment of crisis.",
    "Keep alcohol and other drugs away from them.",
    "Don’t promise to keep it secret. Bring in someone they trust, or one of the lines below.",
)

/** Opens the dialler with a number in it. The call is the reader's to place. */
fun dial(context: Context, number: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun Lines(lines: List<String>, numbered: Boolean = false, modifier: Modifier = Modifier, under: (String) -> (@Composable () -> Unit)? = { null }) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEachIndexed { k, line ->
            Row {
                T(if (numbered) "${k + 1}." else "•", Type.body.tabular, m.onSurfaceVariant, Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    T(tr(line), Type.body)
                    under(line)?.invoke()
                }
            }
        }
    }
}

/** The people to talk to, the nearest to the reader first. */
fun LazyListScope.careLines(zh: Boolean, hant: Boolean) {
    val lines = Care.lines.filter { zh || !it.zhOnly }.let { all -> if (hant) all.sortedByDescending { Care.nearHant.indexOf(it.name) } else all }
    itemsIndexed(lines, key = { _, l -> "care-" + l.name }) { k, l ->
        val context = LocalContext.current
        Segment(
            k, lines.size,
            onClick = { if (l.href != null) openLink(context, l.href) else dial(context, l.tel ?: l.number) },
            supporting = { T((if (hant) l.hantWhere else null) ?: l.where, Type.sm) },
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    T((if (hant) l.hantNumber else null) ?: l.number, Type.sm.tabular, m.primary)
                    Glyph(if (l.href != null) "external" else "phone", 16.dp, m.primary)
                }
            },
        ) { T((if (hant) l.hantName else null) ?: l.name) }
    }
}

private val NOT_A_LETTER = Regex("[\\s\\p{P}\\p{S}]+")
private fun squashed(q: String) = Normalizer.normalize(q.lowercase(Locale.ROOT), Normalizer.Form.NFKC).replace(NOT_A_LETTER, "")

/** A search for something nobody takes for how it feels: the page says something kind first. */
fun isCareSearch(q: String): Boolean {
    val t = squashed(q)
    return t.isNotEmpty() && (t in Care.whole || Care.anywhere.any { it in t })
}

/** A search made in a hurry: first aid goes above whatever else it finds. */
fun isHelpSearch(q: String): Boolean {
    val t = squashed(q)
    return t.isNotEmpty() && (t in Care.helpWhole || Care.helpAnywhere.any { it in t })
}

private val HAN = Regex("\\p{IsHan}")

/** The site's note, word for word, and the people to call under it. */
fun LazyListScope.careNote(q: String) {
    val zh = HAN.containsMatchIn(q) || Words.isZh
    val hant = Words.lang == Lang.Hant
    val copy: CareCopy = if (hant) Care.zhHant else if (zh) Care.zh else Care.en
    item(key = "care") {
        Block(Modifier.padding(top = 8.dp)) {
            T(copy.title, Type.heading)
            for (p in copy.body) T(p, Type.sm.copy(lineHeight = Type.reading.lineHeight), modifier = Modifier.padding(top = 8.dp))
            if (copy.urgent.isNotEmpty()) T(copy.urgent, Type.smStrong, modifier = Modifier.padding(top = 12.dp))
        }
    }
    item(key = "care-heading") { SectionTitle(copy.heading) }
    careLines(zh, hant)
}

@Composable
fun EmergencyScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val here = placeHere()
    val order = ORDER.getValue(Words.lang).let { all -> if (here != null) listOf(here) + all.filter { it != here } else all }.map { id -> PLACES.first { it.id == id } }
    Page(title = tr("In an emergency"), back = true) {
        item(key = "call-if") {
            Block {
                T(tr("Call an ambulance now if someone:"), Type.bodyStrong, m.error)
                Lines(CALL_IF, modifier = Modifier.padding(top = 8.dp))
                T(tr("Don’t wait to see if it passes. Tell them what was taken: paramedics are there to help, and what you tell them shapes the treatment."), Type.body, modifier = Modifier.padding(top = 12.dp))
            }
        }
        item(key = "numbers") { SectionTitle(tr("The number to call")) }
        itemsIndexed(order, key = { _, p -> "place-" + p.id }) { k, p ->
            Segment(k, order.size, onClick = { dial(context, p.number) }, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(p.number, Type.bodyStrong.tabular, m.primary)
                    Glyph("phone", 20.dp, m.primary)
                }
            }) { T(tr(p.name)) }
        }
        item(key = "elsewhere") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Footnote(tr("Elsewhere, try 112: many mobile networks connect it to the local emergency number."))
                Position(Modifier.padding(top = 12.dp))
            }
        }
        item(key = "crew") { CrewCard() }

        item(key = "first-aid") {
            Column {
                SectionTitle(tr("First aid"))
                Block {
                    Lines(UNTIL_HELP, under = { line -> if (line == PRESSING) ({ Metronome(Modifier.padding(top = 8.dp)) }) else null })
                    ReadAloud(UNTIL_HELP.map { tr(it) }, Modifier.padding(top = 12.dp))
                    Btn(tr("Open the journal"), Modifier.padding(top = 12.dp), BtnKind.Tonal, icon = "log") { nav.go(Tab.Journal) }
                }
            }
        }
        item(key = "on-side") {
            Column {
                SectionTitle(tr("On their side"))
                Block {
                    T(tr("The recovery position, for someone who can’t be woken but is breathing normally."), Type.sm, m.onSurfaceVariant, Modifier.padding(bottom = 12.dp))
                    Lines(ON_SIDE, numbered = true)
                    ReadAloud(ON_SIDE.map { tr(it) }, Modifier.padding(top = 12.dp))
                }
            }
        }
        item(key = "donts") {
            Column {
                SectionTitle(tr("Don’ts"))
                Block { Lines(DONTS) }
            }
        }
        item(key = "by-substance") { SectionTitle(tr("By substance")) }
        itemsIndexed(KINDS, key = { _, k -> "kind-" + k.title }) { k, kind ->
            Block(index = k, count = KINDS.size) {
                T(tr(kind.title), Type.heading)
                kind.who?.let { T(tr(it), Type.sm, m.onSurfaceVariant, Modifier.padding(top = 2.dp)) }
                Lines(kind.lines, modifier = Modifier.padding(top = 10.dp))
            }
        }
        item(key = "self-harm") {
            Column {
                SectionTitle(tr("Self-harm risk"))
                Block { Lines(SELF_HARM) }
            }
        }
        item(key = "support") { SectionTitle(tr("Support")) }
        careLines(Words.isZh, Words.lang == Lang.Hant)
        item(key = "for-you") { T(tr("If the one in danger is you, these lines are for you too. You don’t need the right words to call."), Type.body, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }

        item(key = "sources") {
            Column {
                SectionTitle(tr("Sources"))
                Block {
                    T(tr("This page summarises the sources below in plain language. It isn’t medical advice: always follow what the emergency operator tells you."), Type.sm, m.onSurfaceVariant)
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (s in SOURCES) LinkLine("${s.name}: ${tr(s.title)}", s.href, style = Type.sm)
                    }
                }
            }
        }
    }
}
