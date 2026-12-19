package uk.mahiro.journal.outside

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import uk.mahiro.journal.core.Boot
import uk.mahiro.journal.core.Features
import uk.mahiro.journal.core.JournalJson
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.LightPalette
import uk.mahiro.journal.ui.inkedBitmap

/* The session going on, in a notification that stays until it's over. On
   Android 16 it asks to be a Live Update: a chip in the status bar counting
   down to the end, and a bar of how far through the night it is on the lock
   screen and at the top of the shade. Before that, it's an ordinary notification
   that stays. It's off until turned on in Settings, Features. */
object LiveUpdate {
    const val FEATURE = "liveUpdate"
    private const val CHANNEL = "session"
    private const val ID = 1
    private const val PLAN = "plan"
    private const val TICK = "uk.mahiro.journal.LIVE_TICK"

    /** The plan last worked out or carried in by an alarm, while the process lasts. */
    @Volatile var current: Plan? = null
        private set

    /** Work done outside a page: working out the night, and posting it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun allowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** Whether it's to be shown: turned on, and let post. */
    fun wanted(context: Context): Boolean = Features.on(FEATURE) && allowed(context)

    /** Works the night out again from the journal, and shows it, or takes it away when nothing is going on.
     *  Only while the journal is open: locked, what's already shown is left as it is. Blocking. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        // Read in full first: worked out from a journal not yet read, nothing would seem to be going on.
        Boot.all(app)
        if (uk.mahiro.journal.core.Vault.shut) return
        val now = System.currentTimeMillis()
        val plan = if (wanted(app) || Widgets.placed(app)) planNow(now) else null
        show(app, plan, now)
    }

    /** Shows a plan as it stands at `now`, and sets the alarm for its next change. Null takes it all away.
     *  A widget drawing itself asks only for the alarm: it's already being drawn. */
    fun show(context: Context, plan: Plan?, now: Long, widgets: Boolean = true) {
        current = plan
        val nm = context.getSystemService(NotificationManager::class.java)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val next = plan?.nextAfter(now)
        if (plan == null || next == null) {
            current = null
            nm.cancel(ID)
            alarms.cancel(tick(context, null))
        } else {
            if (wanted(context)) nm.notify(ID, build(context, plan, now)) else nm.cancel(ID)
            // Not exact: the system may be some minutes late with it. A stage that's said a few minutes late is no
            // harm, and the countdown keeps its own time.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, tick(context, plan))
        }
        if (widgets) Widgets.update(context)
    }

    private fun tick(context: Context, plan: Plan?): PendingIntent {
        val i = Intent(context, LiveReceiver::class.java).setAction(TICK)
        if (plan != null) i.putExtra(PLAN, JournalJson.encodeToString(Plan.serializer(), plan))
        return PendingIntent.getBroadcast(context, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun planOf(intent: Intent): Plan? =
        intent.getStringExtra(PLAN)?.let { runCatching { JournalJson.decodeFromString(Plan.serializer(), it) }.getOrNull() }

    private fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        // Named in the reader's language, each time it's posted: the system shows the name in its settings.
        val ch = NotificationChannel(CHANNEL, tr("Current"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private var icon: Icon? = null

    private fun smallIcon(): Icon = icon ?: Icon.createWithBitmap(inkedBitmap("notebook", 96, stroke = 3.2f)).also { icon = it }

    fun build(context: Context, plan: Plan, now: Long): Notification {
        channel(context)
        val frame = plan.frameAt(now)
        val text = frame.lines.joinToString("\n")
        val b = Notification.Builder(context, CHANNEL)
            .setSmallIcon(smallIcon())
            .setColor(LightPalette.accent.toArgb())
            .setContentTitle(plan.title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            // The time left, counting down by itself: in the status bar's chip, and beside the title.
            .setWhen(plan.end)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter((plan.end - now).coerceAtLeast(1))
            .setContentIntent(Arrive.intent(context, "session:" + plan.session))
            .addAction(Notification.Action.Builder(null, tr("Log a dose"), Arrive.intent(context, "log-join")).build())
            .addAction(Notification.Action.Builder(null, tr("In an emergency"), Arrive.intent(context, "emergency")).build())
            // On a locked phone, where its contents are hidden: that something is going on, and when it ends.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(smallIcon())
                    .setColor(LightPalette.accent.toArgb())
                    .setContentTitle(tr("Session"))
                    .setContentText(unnamedLine(frame.stage, plan.end))
                    .setWhen(plan.end)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .build(),
            )
        if (Build.VERSION.SDK_INT >= 36) {
            // One plain bar: how far through the night it is. Cut into stages with a mark at each dose it was
            // more than a glance reads; where each thing is, is said in words above it.
            val total = ((plan.end - plan.start) / 60_000L).toInt().coerceAtLeast(1)
            val style = Notification.ProgressStyle()
                .setStyledByProgress(true)
                .setProgressSegments(listOf(Notification.ProgressStyle.Segment(total).setColor(LightPalette.accent.toArgb())))
                .setProgress(((now - plan.start) / 60_000L).toInt().coerceIn(0, total))
            b.setStyle(style)
            // Asks to be a Live Update: kept at the top, with its chip in the status bar.
            b.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        } else {
            b.setStyle(Notification.BigTextStyle().bigText(text))
        }
        return b.build()
    }
}

/** An alarm the plan set for itself: the next change in the night, or the bar's next step. Or the app, just updated. */
class LiveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val done = goAsync()
        LiveUpdate.scope.launch {
            try {
                // The app replaced by a newer one: its alarms went with the old one, so the night is worked
                // out again where the journal can be read, and left for the app's next opening where it can't.
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    if (Boot.readable(app)) LiveUpdate.refresh(app)
                    return@launch
                }
                Boot.settings(app)
                val plan = LiveUpdate.planOf(intent) ?: LiveUpdate.current
                LiveUpdate.show(app, plan, System.currentTimeMillis())
            } finally {
                done.finish()
            }
        }
    }
}
