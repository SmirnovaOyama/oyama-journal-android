package uk.mahiro.journal.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Linked
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.settleThrough
import uk.mahiro.journal.ui.tabular

/* Settings, Migrate from Oyama Journal Web. A journal kept in a browser at
   journal.mahiro.uk comes here as the one file that site exports: there is no
   account in the app to carry it. What the page says is where the file is
   made, what is in it and what choosing it does; then the file is chosen,
   or its text is taken from the clipboard. */

private val STEPS = listOf(
    "On https://journal.mahiro.uk in the browser that holds your journal, Settings has “Export the journal”.",
    "It saves one file, oyama-journal.json, with your doses, weighings, blood levels, medicines, limits and products.",
    "Chosen here, the file is added to what this app already has. Nothing is replaced, and a dose already here isn’t added twice.",
)

@Composable
fun MigrateScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            // Only the site's own file: this page is not the way in for another app's export.
            val added = addJournal(text, siteOnly = true)
            said = if (added == null) tr("This file isn’t a journal exported from Oyama Journal.") else addedLine(added)
        }
    }
    // The file's text, copied and not saved: one tap takes what the clipboard holds.
    fun paste() {
        val text = clipboardText(context)
        val added = addJournal(text, siteOnly = true)
        said = when {
            text == null -> tr("The clipboard is empty.")
            added == null -> tr("What’s on the clipboard isn’t a journal exported from Oyama Journal.")
            else -> addedLine(added)
        }
    }
    Page(title = tr("Migrate from Oyama Journal Web"), back = true) {
        item(key = "steps") {
            Column {
                STEPS.forEachIndexed { k, line ->
                    Block(index = k, count = STEPS.size) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            T((k + 1).toString(), Type.bodyStrong.tabular, m.primary, Modifier.width(24.dp))
                            Linked(tr(line), Type.body, m.onSurface, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item(key = "choose") {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Btn(tr("Choose the file"), icon = "download") { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                    Btn(tr("Paste the file’s text"), kind = BtnKind.Text) { paste() }
                }
                AnimatedContent(said, transitionSpec = { settleThrough() }, label = "said") { line ->
                    Footnote(line ?: tr("Saved substances and settings aren’t in the file; they stay on the web."), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
        }
    }
}
