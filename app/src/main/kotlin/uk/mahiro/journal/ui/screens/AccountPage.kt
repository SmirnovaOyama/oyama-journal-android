package uk.mahiro.journal.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.mahiro.journal.core.Account
import uk.mahiro.journal.core.ApiError
import uk.mahiro.journal.core.SyncStatus
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.Page
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m
import uk.mahiro.journal.ui.tabular

/* An account (pages/Account.tsx): signed out, a form to sign in or make one;
   signed in, how syncing goes, Sync now and Sign out. Passkeys, two-step
   sign-in, a new password or recovery key, and the account's devices are
   kept on the website, where the account lives. */

private val USERNAME = Regex("^[A-Za-z0-9_-]{3,30}$")

/** When it last synced, as the site says it. */
private fun ago(t: Long): String {
    val min = (System.currentTimeMillis() - t) / 60_000
    return when {
        min < 1 -> tr("just now")
        min < 60 -> tr("{0} min ago", min.toString())
        min < 24 * 60 -> tr("{0} h ago", (min / 60).toString())
        else -> tr("on {0}", java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, uk.mahiro.journal.core.Words.locale).format(java.util.Date(t)))
    }
}

@Composable
private fun Secret(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) =
    OutlinedTextField(value, onChange, label = { T(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth())

/** A new account's recovery key, until it's been kept: held here, as the form it came from is gone once signed in. */
private var newRecovery by mutableStateOf<String?>(null)

@Composable
fun AccountScreen() {
    val user = Account.user
    Page(title = tr("Account"), back = true) {
        if (user == null) signedOut(this) else signedIn(this, user.username)
    }
    newRecovery?.let { RecoveryKey(it) { newRecovery = null } }
}

private fun signedOut(scope: androidx.compose.foundation.lazy.LazyListScope) = with(scope) {
    item(key = "note") {
        Account.error?.let { n ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                T(n, Type.sm, c.danger)
                Btn(tr("Dismiss"), kind = BtnKind.Text) { Account.dismissNote() }
            }
        }
    }
    item(key = "form") { SignForm() }
    item(key = "says") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Footnote(tr("With an account, your journal and saved list stay in sync on every device you sign in on, and are encrypted before they’re sent."))
            Footnote(tr("Your password also encrypts the journal in your account. If you forget it, only your recovery key can unlock it, not the server."))
        }
    }
}

@Composable
private fun SignForm() {
    val scope = rememberCoroutineScope()
    var making by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var needCode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    Block {
        Segmented(listOf(false to tr("Sign in"), true to tr("Create account")), making) { making = it; problem = null; needCode = false }
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(username, { username = it }, label = { T(tr("Username")) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            Secret(password, { password = it }, tr("Password"))
            if (making) {
                Secret(again, { again = it }, tr("New password again"))
                Footnote(tr("At least 8 characters."))
            }
            if (needCode && !making) {
                OutlinedTextField(code, { code = it }, label = { T(tr("Code from your authenticator app")) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                Footnote(tr("Enter the code from your authenticator app, or a backup code."))
            }
            problem?.let { T(it, Type.sm, c.danger) }
            val ready = username.isNotBlank() && password.isNotEmpty() && (!making || again.isNotEmpty())
            Btn(
                when {
                    busy && making -> tr("Creating your account…")
                    busy -> tr("Signing in…")
                    making -> tr("Create account")
                    else -> tr("Sign in")
                },
                enabled = ready && !busy,
            ) {
                problem = when {
                    making && !USERNAME.matches(username.trim()) -> tr("A username is 3 to 30 letters, digits, - or _.")
                    making && password.length < 8 -> tr("A password is at least 8 characters.")
                    making && password != again -> tr("The new passwords don’t match.")
                    else -> null
                }
                if (problem != null) return@Btn
                busy = true
                scope.launch {
                    try {
                        if (making) newRecovery = Account.signUp(username, password)
                        else Account.signIn(username, password, code.takeIf { needCode })
                    } catch (e: ApiError) {
                        if (e.code == "CODE_REQUIRED") needCode = true
                        problem = if (e.code == "CODE_REQUIRED") null else e.message
                    } catch (e: Exception) {
                        problem = tr("An error occurred. Please try again.")
                    }
                    busy = false
                }
            }
        }
    }
}

/** The recovery key, shown once, when the account is made. */
@Composable
private fun RecoveryKey(code: String, onDone: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        title = { T(tr("Recovery key"), Type.titleMd) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                T(tr("If you forget your password, use this to set a new one. Keep it somewhere safe, not on this device. It’s only shown once."), Type.body)
                T(code, Type.bodyStrong.tabular, m.primary)
                Btn(if (copied) tr("Copied") else tr("Copy"), kind = BtnKind.Tonal) {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText(tr("Oyama Journal recovery key"), code))
                    copied = true
                }
            }
        },
        confirmButton = { Btn(tr("I’ve kept it somewhere safe")) { onDone() } },
    )
}

private fun signedIn(scope: androidx.compose.foundation.lazy.LazyListScope, username: String) = with(scope) {
    item(key = "who") {
        Column {
            SectionTitle(tr("Account"))
            Segment(0, 2, supporting = { T(statusLine(), Type.sm) }) { T(tr("Username: {0}", username)) }
            Segment(1, 2, onClick = { Account.syncSoon(0) }) { T(tr("Sync now"), color = m.primary) }
        }
    }
    if (Account.status == SyncStatus.Locked) item(key = "locked") { Unlock() }
    item(key = "what") {
        Footnote(
            tr("Syncs automatically: shortly after a change, when you return to the page, and every two minutes while it’s open."),
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    item(key = "site") { ManageOnSite() }
    item(key = "out") { SignOut() }
}

@Composable
private fun statusLine(): String = when (Account.status) {
    SyncStatus.Syncing, SyncStatus.Waiting -> Account.synced?.let { tr("Last synced {0}", ago(it)) } ?: tr("Not synced yet")
    SyncStatus.Offline -> listOfNotNull(Account.error, tr("It syncs when you’re back online.")).joinToString(" ")
    SyncStatus.Error -> Account.error ?: tr("Sync failed.")
    SyncStatus.Locked -> tr("This device lost the key to your synced journal, maybe because its storage was cleared. Enter your password to restore it.")
    else -> Account.synced?.let { tr("Last synced {0}", ago(it)) } ?: tr("Not synced yet")
}

@Composable
private fun Unlock() {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    Block(Modifier.padding(top = 8.dp)) {
        Secret(password, { password = it }, tr("Password"))
        problem?.let { T(it, Type.sm, c.danger, Modifier.padding(top = 8.dp)) }
        Btn(if (busy) tr("Unlocking…") else tr("Unlock"), Modifier.padding(top = 8.dp), enabled = password.isNotEmpty() && !busy) {
            busy = true
            scope.launch {
                runCatching { Account.unlock(password) }.onFailure { problem = it.message }
                busy = false
            }
        }
    }
}

/** What's done where the account lives. */
@Composable
private fun ManageOnSite() {
    val uri = LocalUriHandler.current
    Column {
        SectionTitle(tr("Password, passkeys, two-step sign-in"))
        Segment(0, 1, onClick = { uri.openUri("https://journal.mahiro.uk/settings/account") }, trailing = { T("journal.mahiro.uk", Type.sm, m.onSurfaceVariant) }) { T(tr("Change password")) }
    }
}

@Composable
private fun SignOut() {
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.Center) {
        Btn(if (busy) tr("Signing out…") else tr("Sign out"), kind = BtnKind.Danger, enabled = !busy) { asking = true }
    }
    if (asking) {
        fun out(keep: Boolean) {
            asking = false
            busy = true
            scope.launch {
                Account.signOut(keep)
                busy = false
            }
        }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { T(tr("Your journal stays in your account. And on this device?"), Type.titleMd) },
            text = {},
            confirmButton = { Btn(tr("Keep it here")) { out(true) } },
            dismissButton = { Btn(tr("Remove it from this device"), kind = BtnKind.Text) { out(false) } },
        )
    }
}
