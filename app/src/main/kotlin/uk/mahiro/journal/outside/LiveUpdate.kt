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
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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

    /** The night's curves, one over another on the line they rise from: inked as far as now, pencilled from
     *  there on. The bar under the words can only be one bar, so this is where the notification has each
     *  substance's own rise and fall. Four to three: wider, it leaves the words too little room. */
    private fun picture(context: Context, plan: Plan, now: Long): Bitmap? {
        if (plan.traces.isEmpty()) return null
        val s = context.resources.displayMetrics.density
        val w = (72 * s).toInt()
        val h = (54 * s).toInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val inset = 5 * s
        val top = 4 * s
        val base = h - 6 * s
        val x = { f: Float -> inset + f * (w - 2 * inset) }
        val nx = x(((now - plan.start).toFloat() / (plan.end - plan.start).coerceAtLeast(1)).coerceIn(0f, 1f))
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val ink = if (night) Color.WHITE else Color.BLACK
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        fun fill(path: Path, color: Int, alpha: Int, cut: Boolean = false) {
            paint.style = Paint.Style.FILL
            paint.xfermode = if (cut) clear else null
            paint.color = color
            paint.alpha = alpha
            canvas.drawPath(path, paint)
        }
        fun line(path: Path, color: Int, alpha: Int, width: Float, cut: Boolean = false) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width
            paint.xfermode = if (cut) clear else null
            paint.color = color
            paint.alpha = alpha
            canvas.drawPath(path, paint)
        }
        // The line they rise from.
        line(Path().apply { moveTo(0f, base); lineTo(w.toFloat(), base) }, ink, 46, s)
        // Each one's curve, and the same closed along the line for filling. The longest behind.
        val shapes = plan.traces.sortedByDescending { t -> t.levels.count { it > 0f } }.mapNotNull { t ->
            val n = t.levels.lastIndex.coerceAtLeast(1)
            val first = t.levels.indexOfFirst { it > 0f }
            val last = t.levels.indexOfLast { it > 0f }
            if (first < 0) return@mapNotNull null
            val a = (first - 1).coerceAtLeast(0)
            val b = (last + 1).coerceAtMost(n)
            val curve = Path()
            for (k in a..b) {
                val px = x(k.toFloat() / n)
                val py = base - t.levels[k] * (base - top)
                if (k == a) curve.moveTo(px, py) else curve.lineTo(px, py)
            }
            val filled = Path(curve).apply { lineTo(x(b.toFloat() / n), base); lineTo(x(a.toFloat() / n), base); close() }
            Triple(t, curve, filled)
        }
        for ((t, curve, filled) in shapes) {
            fill(filled, t.color, 36)
            line(curve, t.color, 140, 1.5f * s)
        }
        canvas.save()
        canvas.clipRect(0f, 0f, nx, h.toFloat())
        shapes.forEachIndexed { k, (t, curve, filled) ->
            fill(filled, 0, 255, cut = true)
            if (k > 0) line(curve, 0, 255, 4.5f * s, cut = true)
            fill(filled, t.color, 255)
            line(curve, t.color, 255, 1.5f * s)
        }
        canvas.restore()
        // Each dose: a ring on the line where it was taken.
        for (t in plan.traces) for (d in t.doses) {
            paint.style = Paint.Style.FILL
            paint.xfermode = clear
            canvas.drawCircle(x(d), base, 3.75f * s, paint)
            paint.xfermode = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * s
            paint.color = t.color
            canvas.drawCircle(x(d), base, 2.75f * s, paint)
        }
        // Now: the picture is cut there, and a fine line stands in the cut.
        if (now > plan.start && now < plan.end) {
            line(Path().apply { moveTo(nx, top - 2 * s); lineTo(nx, base + 4 * s) }, 0, 255, 3 * s, cut = true)
            line(Path().apply { moveTo(nx, top - 2 * s); lineTo(nx, base + 4 * s) }, ink, 200, s)
        }
        return out
    }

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
            .setLargeIcon(picture(context, plan, now)?.let { Icon.createWithBitmap(it) })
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
                    .setContentText(unnamedLine(frame.stage, plan.end, frame.at))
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
                    // The system forgot the widget picker's pictures with the old app: made again, without
                    // waiting for the app to be opened.
                    Widgets.previewsNow(app)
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
