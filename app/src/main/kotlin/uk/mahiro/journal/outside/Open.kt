package uk.mahiro.journal.outside

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uk.mahiro.journal.MainActivity
import uk.mahiro.journal.ui.Nav
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.Tab

/* Where a tap outside the app opens it: a widget's buttons, a notification
   and its actions. The page is said as a word in the intent and kept here
   until the app can show it: once it has loaded, and once the lock is open. */
object Arrive {
    private const val EXTRA = "uk.mahiro.journal.open"

    /** Where the app was asked to open, not yet shown. */
    var pending by mutableStateOf<String?>(null)
        private set

    fun take(intent: Intent?) {
        pending = intent?.getStringExtra(EXTRA) ?: return
        intent.removeExtra(EXTRA)
    }

    /** Shows the page asked for, on the place it belongs to. */
    fun go(nav: Nav) {
        val to = pending ?: return
        pending = null
        when {
            to == "journal" -> nav.go(Tab.Journal)
            to == "mix" -> nav.go(Tab.Mix)
            to == "search" -> nav.go(Tab.Search)
            to == "log" -> nav.push(Screen.Log())
            to == "log-join" -> nav.push(Screen.Log(join = true))
            to == "emergency" -> nav.push(Screen.Emergency)
            to == "safer" -> nav.push(Screen.Guide())
            to.startsWith("session:") -> {
                nav.go(Tab.Journal)
                nav.push(Screen.Session(to.removePrefix("session:")))
            }
        }
    }

    /** Opens the app at a page. Each page has its own action, so one tap's intent never stands in for another's. */
    fun open(context: Context, to: String): Intent = Intent(context, MainActivity::class.java)
        .setAction("uk.mahiro.journal.OPEN.$to")
        .putExtra(EXTRA, to)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** The same, as a tap a notification holds. */
    fun intent(context: Context, to: String): PendingIntent =
        PendingIntent.getActivity(context, to.hashCode(), open(context, to), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
