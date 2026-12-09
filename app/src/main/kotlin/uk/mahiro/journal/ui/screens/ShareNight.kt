package uk.mahiro.journal.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.mahiro.journal.core.Share
import uk.mahiro.journal.core.Watch
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.trSense
import uk.mahiro.journal.ui.Block
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Footnote
import uk.mahiro.journal.ui.SectionTitle
import uk.mahiro.journal.ui.Segmented
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Toggle
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.c
import uk.mahiro.journal.ui.m

/* The session going on, shared with someone trusted (components/ShareNight.tsx):
   one tap makes the link and hands it to the share sheet, and the copy
   follows it to the server. Once shared: what the watcher sees, how often a
   check-in is asked for, the link again, and stopping. */

private val EVERY = listOf(0 to "Off", 30 to "30 min", 60 to "1 h")

/** What the person watching sees: which doses, and whether the weight and the daily medicines go with them. */
@Composable
private fun ShareOptions(scope: String, weight: Boolean, medicines: Boolean, onChange: (String, Boolean, Boolean) -> Unit) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(tr("Shared content"), Type.sm)
        Segmented(listOf("session" to tr("This session"), "day" to tr("Last 24 hours")), scope) { onChange(it, weight, medicines) }
        Footnote(if (scope == "session") tr("Only the doses in the session going on now.") else tr("Every dose from the last 24 hours, from other sessions too."))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(tr("Weight"), Type.sm, modifier = Modifier.weight(1f))
            Toggle(weight) { onChange(scope, it, medicines) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(tr("Daily medicines"), Type.sm, modifier = Modifier.weight(1f))
            Toggle(medicines) { onChange(scope, weight, it) }
        }
        Footnote(tr("Either can help paramedics if something goes wrong."))
    }
}

@Composable
fun ShareNight() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val share = Watch.share
    val now = rememberNow()
    fun handOver(link: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
        context.startActivity(Intent.createChooser(send, null))
    }
    var scopeOf by remember { mutableStateOf("session") }
    var weight by remember { mutableStateOf(false) }
    var medicines by remember { mutableStateOf(false) }
    if (share == null) {
        Column {
            SectionTitle(tr("Request a watcher"))
            Block {
                T(tr("A link for someone you trust. They’ll see what you log in this session, how far along each dose is, and whether you’ve checked in. It’s encrypted on this device, and the key is in the link: the server keeps a copy it can’t read for 12 hours."), Type.sm, m.onSurfaceVariant)
                ShareOptions(scopeOf, weight, medicines) { s, w, md -> scopeOf = s; weight = w; medicines = md }
                Btn(tr("Share this session"), Modifier.padding(top = 12.dp)) {
                    handOver(Watch.start { copy(scope = scopeOf, withWeight = weight, withMedicines = medicines) })
                }
            }
        }
        return
    }
    Column {
        SectionTitle(tr("Shared until {0}", clockOf(share.expires.toLong())))
        Watch.dueAt(share)?.let { due ->
            val late = now > due
            Btn(tr("I’m okay"), Modifier.fillMaxWidth().heightIn(min = 56.dp), kind = if (late) BtnKind.Danger else BtnKind.Tonal) { Watch.checkIn() }
            T(
                if (late) tr("A check-in was due at {0}. The person watching sees it as missed until you tap.", clockOf(due.toLong()))
                else tr("Checked in at {0}. The next is due by {1}.", clockOf(share.checked.toLong()), clockOf(due.toLong())),
                Type.sm, if (late) c.danger else m.onSurfaceVariant, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        Block {
            T(tr("Anyone with this link can see this session’s doses until then, so it’s meant only for the person watching. They’ll see updates while this app is open on your phone."), Type.sm, m.onSurfaceVariant)
            ShareOptions(share.scope, share.withWeight, share.withMedicines) { s, w, md -> Watch.choose { copy(scope = s, withWeight = w, withMedicines = md) } }
            T(tr("Check-in reminders"), Type.sm, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            Segmented(EVERY.map { (k, l) -> k to trSense(l, "every") }, share.every) { Watch.every(it) }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn(tr("Send again")) { handOver(Watch.link(share)) }
                Btn(tr("Stop sharing"), kind = BtnKind.Danger) { scope.launch { Watch.stop() } }
            }
            val sent = share.sent
            Footnote(
                if (share.pending == true) tr("Not sent yet. It will be sent once there’s a connection.") else if (sent != null) tr("Last sent at {0}.", clockOf(sent.toLong())) else "",
                Modifier.padding(top = 8.dp),
            )
        }
    }
}
