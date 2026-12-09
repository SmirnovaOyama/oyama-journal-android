@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package uk.mahiro.journal.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.FEATURES
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.Journal
import uk.mahiro.journal.core.Catalogue
import uk.mahiro.journal.core.Person
import uk.mahiro.journal.core.Vault
import uk.mahiro.journal.core.Account
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.num
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Field
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.LocalNav
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.SettingsRow
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.openLink

/* Settings: how the app reads and looks, what it keeps, and where its
   words come from. Everything it keeps is on this device; the journal
   leaves it only as a file the reader saves themself. */

const val SITE = "https://journal.mahiro.uk"
private const val REPO = "https://github.com/SmirnovaOyama/journal-mahiro-uk"

private class Credit(val name: String, val what: String, val url: String)

private val CREDITS = listOf(
    Credit(name = "PsychonautWiki", what = "Doses, timing, effects", url = "https://psychonautwiki.org"),
    Credit(name = "TripSit", what = "Combinations", url = "https://tripsit.me"),
    Credit(name = "Wikidata", what = "Names, kinds, more substances", url = "https://www.wikidata.org"),
    Credit(name = "Wikipedia", what = "Summaries", url = "https://www.wikipedia.org"),
    Credit(name = "PubChem", what = "Chemical structures", url = "https://pubchem.ncbi.nlm.nih.gov"),
)

/** Changes the language the app speaks, and remembers it. */
suspend fun speak(context: Context, lang: Lang) {
    Store.chooseLang(lang.tag)
    val assets = context.applicationContext.assets
    withContext(Dispatchers.IO) { Words.speak(lang) { path -> assets.open(path).bufferedReader().use { it.readText() } } }
}

@Composable
private fun Chevron() = Glyph("chevron-right", 20.dp, m.onSurfaceVariant)

@Composable
private fun Out() = Glyph("external", 18.dp, m.onSurfaceVariant)

/** A question before something that can't be undone. */
@Composable
private fun Ask(title: String, line: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { T(title, Type.titleMd) },
        text = { T(line, Type.body) },
        confirmButton = { Btn(yes, kind = BtnKind.Danger, onClick = onYes) },
        dismissButton = { Btn(tr("Cancel"), kind = BtnKind.Text, onClick = onNo) },
    )
}

@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<String?>(null) }
    var weighing by remember { mutableStateOf(false) }
    val doses = Journal.data.ingestions.size

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(Journal.exportText().toByteArray()) } }.isSuccess
            }
            if (ok) said = tr("Journal exported.")
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            val added = text?.let { t -> Journal.import(t) { name -> Catalogue.resolve(name)?.let { it.id to it.name } } }
            said = when {
                added == null -> tr("This file isn’t a journal exported from here or from PsychonautWiki Journal.")
                added == 0 -> tr("Nothing new to import: everything in it is already here.")
                else -> tr("Added {0}.", if (added == 1) tr("1 dose") else tr("{0} doses", added))
            }
        }
    }

    Page(title = tr("Settings")) {
        item(key = "display") {
            Column {
                SectionTitle(tr("Display"))
                Block {
                    T(tr("Language"), Type.smStrong)
                    Segmented(listOf(Lang.Hans, Lang.Hant, Lang.En).map { it to it.label }, Words.lang, Modifier.padding(top = 8.dp)) { next -> scope.launch { speak(context, next) } }
                    T(tr("Appearance"), Type.smStrong, modifier = Modifier.padding(top = 20.dp))
                    Segmented(
                        listOf("system" to tr("System"), "light" to trSense("Light", "theme"), "dark" to tr("Dark")),
                        Store.theme,
                        Modifier.padding(top = 8.dp),
                    ) { Store.chooseTheme(it) }
                }
            }
        }
        item(key = "you") {
            Column {
                SectionTitle(tr("About you"))
                val meds = Features.on("medicines")
                val rows = if (meds) 5 else 4
                SettingsRow(0, rows, tr("Account"), value = Account.user?.username ?: tr("Off"), trailing = { Chevron() }) { nav.push(Screen.SettingsPage("account")) }
                SettingsRow(1, rows, tr("Body weight"), value = Store.weightKg?.let { "${num(it)} ${tr("kg")}" } ?: tr("Not set"), trailing = { Chevron() }) { weighing = true }
                if (meds) SettingsRow(2, rows, tr("Daily medicines"), value = Person.medicines.size.let { if (it == 0) tr("None") else it.toString() }, trailing = { Chevron() }) { nav.push(Screen.SettingsPage("medicines")) }
                val off = FEATURES.flatMap { it.items }.count { !Features.on(it.id) }
                SettingsRow(rows - 2, rows, tr("Features"), value = if (off > 0) tr("{0} off", off) else tr("All on"), trailing = { Chevron() }) { nav.push(Screen.SettingsPage("features")) }
                SettingsRow(rows - 1, rows, tr("Lock and privacy"), value = if (Vault.on) tr("Locked") else null, trailing = { Chevron() }) { nav.push(Screen.SettingsPage("privacy")) }
                if (meds) Footnote(tr("Your medicines are treated as already taken in every mix check and in the dose form."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        item(key = "journal") {
            Column {
                SectionTitle(tr("Journal"))
                SettingsRow(0, 3, tr("Export the journal"), value = if (doses == 1) tr("1 dose") else tr("{0} doses", doses)) { export.launch("oyama-journal.json") }
                SettingsRow(1, 3, tr("Import a journal")) { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                SettingsRow(2, 3, tr("Delete the journal"), danger = true) { if (doses > 0) asking = "journal" }
                val appear = Motion.effects<Float>()
                val leave = Motion.effectsFast<Float>()
                AnimatedContent(said, transitionSpec = { fadeIn(appear) togetherWith fadeOut(leave) }, label = "said") { line ->
                    Footnote(line ?: tr("Stored only on this device. Export it to keep a copy."), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
        item(key = "device") {
            Column {
                SectionTitle(tr("On this device"))
                SettingsRow(0, 2, tr("Clear what I looked at"), value = Store.recent.size.let { n -> if (n == 1) tr("1 substance") else tr("{0} substances", n) }) { if (Store.recent.isNotEmpty()) asking = "recent" }
                SettingsRow(1, 2, tr("Clear saved"), value = Store.savedIds.size.let { n -> if (n == 1) tr("1 substance") else tr("{0} substances", n) }) { if (Store.savedIds.isNotEmpty()) asking = "saved" }
                Footnote(tr("Everything stays on this device and is never sent anywhere."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        item(key = "about") {
            Column {
                SectionTitle(tr("About"))
                SettingsRow(0, 6, tr("In an emergency"), trailing = { Chevron() }) { nav.push(Screen.Emergency) }
                SettingsRow(1, 6, tr("A Borrowed Spring"), value = tr("Essay"), trailing = { Chevron() }) { nav.push(Screen.SettingsPage("essay")) }
                SettingsRow(2, 6, tr("Disclaimer"), trailing = { Chevron() }) { nav.push(Screen.SettingsPage("disclaimer")) }
                SettingsRow(3, 6, tr("Show the intro again"), trailing = { Chevron() }) { Store.markOnboarded(false) }
                SettingsRow(4, 6, tr("Website"), value = "journal.mahiro.uk", trailing = { Out() }) { openLink(context, SITE) }
                SettingsRow(5, 6, "GitHub", value = tr("Source code"), trailing = { Out() }) { openLink(context, REPO) }
            }
        }
        item(key = "sources") { SectionTitle(tr("Sources")) }
        itemsIndexed(CREDITS, key = { _, s -> "credit-" + s.name }) { k, s ->
            SettingsRow(k, CREDITS.size, s.name, value = tr(s.what), trailing = { Out() }) { openLink(context, s.url) }
        }
        item(key = "offline") {
            Footnote(tr("The whole catalogue is on this device: search, the mix checker, the journal and this page work without a connection."), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }

    when (asking) {
        "journal" -> Ask(tr("Delete the journal?"), tr("This action can’t be undone."), tr("Delete"), onYes = {
            Journal.clear()
            asking = null
            said = null
        }, onNo = { asking = null })
        "recent" -> Ask(tr("Clear browsing history?"), tr("This action can’t be undone."), tr("Clear"), onYes = {
            Store.clearRecent()
            asking = null
        }, onNo = { asking = null })
        "saved" -> Ask(tr("Clear saved?"), tr("This action can’t be undone."), tr("Clear"), onYes = {
            Store.clearSaved()
            asking = null
        }, onNo = { asking = null })
    }
    if (weighing) {
        var text by rememberSaveable { mutableStateOf(Store.weightKg?.let { num(it) } ?: "") }
        val kg = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..400.0 }
        AlertDialog(
            onDismissRequest = { weighing = false },
            title = { T(tr("Body weight"), Type.titleMd) },
            text = {
                Field(text, { text = it }, tr("Body weight"), Modifier.fillMaxWidth(), suffix = tr("kg"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            },
            confirmButton = {
                Btn(tr("Save"), kind = BtnKind.Text, enabled = kg != null) {
                    Store.chooseWeight(kg)
                    weighing = false
                }
            },
            dismissButton = {
                if (Store.weightKg != null) Btn(tr("Delete body weight"), kind = BtnKind.Text) {
                    Store.chooseWeight(null)
                    weighing = false
                } else Btn(tr("Cancel"), kind = BtnKind.Text) { weighing = false }
            },
        )
    }
}

/** What the catalogue is and isn't, and the law where its readers are. */
@Composable
fun DisclaimerScreen() {
    val nav = LocalNav.current
    Page(title = tr("Disclaimer"), back = true) {
        item(key = "what") {
            Block {
                T(tr("This site collects public harm-reduction information about psychoactive substances: doses, durations and risky combinations. It’s information, not medical advice, and not a reason to take anything."), Type.body)
                T(
                    tr("Doses and timings are typical ranges from PsychonautWiki and TripSit. Your body, your tolerance, the medicines you take and what is really in a pill or powder can all change them. Start low, test what you have, and don’t use alone."),
                    Type.body,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        item(key = "law") {
            Column {
                SectionTitle(tr("Mainland China, Hong Kong and Taiwan"))
                Block {
                    T(
                        tr("Most of the substances on this site are controlled by law in mainland China, Hong Kong and Taiwan, including many that are legal or sold openly elsewhere. Under the Narcotics Control Law of the People’s Republic of China, Hong Kong’s Dangerous Drugs Ordinance (Cap. 134) and Taiwan’s Narcotics Hazard Prevention Act, making, selling, carrying or using them can lead to detention, compulsory drug treatment, prison or heavier penalties."),
                        Type.body,
                    )
                    T(
                        tr("This site is for harm reduction only. Nothing on it encourages, teaches or helps anyone to get or use a controlled substance, and it is not legal advice. Follow the law where you are."),
                        Type.body,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
        item(key = "help") {
            Column(Modifier.padding(top = 12.dp)) {
                Block {
                    T(tr("If someone is unresponsive, breathing slowly or not at all, or having a seizure, call emergency services now."), Type.bodyStrong, m.error)
                    Btn(tr("First aid"), Modifier.padding(top = 12.dp), BtnKind.Tonal) { nav.push(Screen.Emergency) }
                }
            }
        }
    }
}
