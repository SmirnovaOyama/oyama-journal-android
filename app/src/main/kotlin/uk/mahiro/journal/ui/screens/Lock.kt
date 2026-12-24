package uk.mahiro.journal.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.mahiro.journal.MainActivity
import uk.mahiro.journal.core.Boot
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Vault
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Toggle
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m

/* The screen that asks for the code (lib/lockscreen.ts). It names nothing:
   no title, no logo, nothing that says what it locks. Its words are its
   own, in the language last chosen. */

private class LockWords(val code: String, val open: String, val wrong: String, val wait: String, val erase: String, val sure: String, val yes: String, val no: String)

private val LOCK_WORDS = mapOf(
    Lang.En to LockWords("Code", "Open", "That isn’t the code.", "Opening…", "Erase everything on this device", "Everything this app keeps on this device is erased, and can’t be brought back from here.", "Erase", "Keep it"),
    Lang.Hant to LockWords("密碼", "開啟", "密碼不對。", "開啟中…", "清除這台裝置上的所有資料", "這個 App 存在這台裝置上的一切都會清除，無法從這裡復原。", "清除", "保留"),
    Lang.Hans to LockWords("密码", "打开", "密码不对。", "正在打开…", "清除这台装置上的所有资料", "这个 App 存在这台装置上的一切都会清除，无法从这里复原。", "清除", "保留"),
)

@Composable
fun LockScreen(onOpen: () -> Unit) {
    val context = LocalContext.current
    val w = LOCK_WORDS.getValue(Lang.of(Store.langTag) ?: Lang.device())
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        if (code.isEmpty() || busy) return
        busy = true
        wrong = false
        scope.launch {
            val ok = withContext(Dispatchers.Default) { Vault.tryCode(code) }
            busy = false
            if (ok) onOpen() else {
                wrong = true
                code = ""
            }
        }
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it; wrong = false },
                label = { T(w.code) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                isError = wrong,
                supportingText = if (wrong) ({ T(w.wrong, Type.caption) }) else null,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Btn(if (busy) w.wait else w.open, Modifier.fillMaxWidth(), enabled = code.isNotEmpty() && !busy) { submit() }
            Btn(w.erase, Modifier.fillMaxWidth(), BtnKind.Text) { asking = true }
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            text = { T(w.sure, Type.body) },
            confirmButton = {
                Btn(w.yes, kind = BtnKind.Danger) {
                    asking = false
                    startOver(context)
                }
            },
            dismissButton = { Btn(w.no, kind = BtnKind.Text) { asking = false } },
        )
    }
}

/** Erases everything, and starts the app afresh from its first screen. It's opened anew rather than made
    again, so that no page that was open, nor anything typed in one, comes back; and the journal is opened
    again, empty, or what's logged next would be written nowhere. */
private fun startOver(context: Context) {
    Vault.wipe(context)
    Boot.openPrivate(context)
    context.startActivity(Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java)))
}

private const val MIN_CODE = 4
private val AFTER = listOf(0 to "Only when the app is opened", 1 to "After 1 minute away", 5 to "After 5 minutes away", 30 to "After 30 minutes away")

/** When the lock comes back on: one of four, each a row. */
@Composable
fun LockAfterScreen() = ChoicePage(tr("Lock after"), AFTER.map { it.first to tr(it.second) }, Vault.after) { Vault.chooseAfter(it) }

/** Settings, Lock and privacy (pages/Privacy.tsx). */
@Composable
fun PrivacyScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var setting by remember { mutableStateOf(false) }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var erasing by remember { mutableStateOf(false) }
    val locked = Vault.on
    val nav = uk.mahiro.journal.ui.LocalNav.current
    Page(title = tr("Lock and privacy"), back = true) {
        item(key = "lock-title") { SectionTitle(tr("Lock")) }
        item(key = "lock") {
            Segment(
                0, if (locked) 3 else 1,
                onClick = { if (locked) scope.launch { withContext(Dispatchers.Default) { Vault.lockOff() } } else setting = !setting },
                supporting = { T(if (locked) tr("On: you’ll be asked for the code when you open the app.") else tr("Off"), Type.sm) },
                trailing = { Toggle(locked || setting) { on -> if (!on && locked) scope.launch { withContext(Dispatchers.Default) { Vault.lockOff() } } else setting = on } },
            ) { T(tr("Lock the journal with a code")) }
        }
        if (!locked && setting) item(key = "new-code") {
            val ok = a.length >= MIN_CODE && a == b
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(a, { a = it }, label = { T(tr("Code")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(b, { b = it }, label = { T(tr("Confirm the code")) }, singleLine = true, isError = b.isNotEmpty() && a != b, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                if (a.isNotEmpty() && a.length < MIN_CODE) T(tr("At least {0} characters.", MIN_CODE.toString()), Type.caption, m.onSurfaceVariant)
                Btn(if (busy) tr("Locking…") else tr("Turn the lock on"), enabled = ok && !busy) {
                    busy = true
                    scope.launch {
                        withContext(Dispatchers.Default) { Vault.lockOn(a) }
                        busy = false
                        setting = false
                        a = ""
                        b = ""
                    }
                }
            }
        }
        if (locked) {
            item(key = "after") {
                uk.mahiro.journal.ui.SettingsRow(1, 3, tr("Lock after"), value = tr(AFTER.firstOrNull { it.first == Vault.after }?.second ?: AFTER[0].second), trailing = { uk.mahiro.journal.ui.Glyph("chevron-right", 20.dp, m.onSurfaceVariant) }) {
                    nav.push(uk.mahiro.journal.ui.Screen.SettingsPage("lock-after"))
                }
            }
            item(key = "now") { Segment(2, 3, onClick = { Vault.lockNow() }) { T(tr("Lock now")) } }
        }
        item(key = "lock-says") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Footnote(tr("With the lock on, your journal, saved list, medicines, limits and products are encrypted on this device and can’t be read until the code is entered."))
                Footnote(tr("The code can’t be reset. If you forget it, the data on this device is lost."))
                Footnote(tr("A short code stops someone who picks up your phone, not someone with time and tools; a longer one is harder to guess."))
            }
        }
        item(key = "erase") {
            Segment(0, 1, Modifier.padding(top = 16.dp), onClick = { erasing = true }) { T(tr("Erase everything on this device"), color = c.danger) }
        }
        item(key = "erase-says") { Footnote(tr("Clears your journal, saved list, medicines, limits, products and lock at once."), Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
    }
    if (erasing) {
        AlertDialog(
            onDismissRequest = { erasing = false },
            title = { T(tr("Erase everything on this device?"), Type.titleMd) },
            text = { T(tr("This action can’t be undone from here."), Type.body) },
            confirmButton = {
                Btn(tr("Erase"), kind = BtnKind.Danger) {
                    erasing = false
                    startOver(context)
                }
            },
            dismissButton = { Btn(tr("Keep it"), kind = BtnKind.Text) { erasing = false } },
        )
    }
}
