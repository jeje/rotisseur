// The notifications of a monitored cook on Android (`cook-notification`, `cook-alerts`, docs/UX.md
// E1 to E9): what `:monitoring` decided, in the words of `:ui`, handed to Android. The ongoing
// notification is a Live Update when Android may promote it, from Android 16 on, a classic one
// otherwise; the alerts ring on their own channel.
package org.rotisseur.cook

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import org.rotisseur.MainActivity
import org.rotisseur.R
import org.rotisseur.monitoring.CookNotification
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.NotificationLine
import org.rotisseur.monitoring.NotificationProgress
import org.rotisseur.monitoring.notification
import org.rotisseur.ui.notification.EndedNotification
import org.rotisseur.ui.notification.NotificationStage
import org.rotisseur.ui.notification.NotificationText
import org.rotisseur.ui.notification.OngoingNotification
import org.rotisseur.ui.notification.channelNames
import org.rotisseur.ui.notification.endedText
import org.rotisseur.ui.notification.ongoingText
import org.rotisseur.ui.notification.probeLostText
import org.rotisseur.ui.notification.targetReachedText
import org.rotisseur.ui.R as UiR

/**
 * A probe's alerts, and its summary once monitoring ended, each tagged with the probe's address:
 * the same notification from one service to the next, so a restart replaces or withdraws what an
 * earlier service posted. Its ongoing notification has an id of the service's instead, since the
 * foreground one cannot be tagged.
 */
internal enum class ProbeNotice(val id: Int) {
    TARGET_REACHED(1),
    PROBE_LOST(2),
    ENDED(3),
}

/** Builds and posts the notifications of the monitored cooks. */
internal class CookNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val timeOfDay = timeOfDay(context)

    /** "Cook in progress", silent, and "Cook alerts", which rings and vibrates; the first version's channel goes. */
    fun createChannels() {
        val (ongoing, alerts) = context.resources.channelNames()
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ONGOING, ongoing, NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, alerts, NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
        )
        manager.deleteNotificationChannel(LEGACY_CHANNEL)
    }

    /**
     * Whether the person lets the app post notifications, a permission from Android 13 on; without
     * it, the service's is in the task manager only.
     */
    fun canPost(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    fun post(id: Int, notification: Notification) {
        if (canPost()) manager.notify(id, notification)
    }

    fun cancel(id: Int) = manager.cancel(id)

    /**
     * Withdraws the ongoing notifications a service Android killed left: a new service numbers its
     * own afresh, so would never withdraw them.
     */
    fun cancelOngoing() = manager.activeNotifications
        .filter { it.tag == null && it.notification.channelId == CHANNEL_ONGOING }
        .forEach { manager.cancel(it.id) }

    fun post(probe: MonitoredProbe, notice: ProbeNotice, notification: Notification) {
        if (canPost()) manager.notify(probe.address, notice.id, notification)
    }

    fun cancel(address: String, notice: ProbeNotice) = manager.cancel(address, notice.id)

    /**
     * E1 to E5, and E8 while monitoring goes on after the cook ended: the notification of [probe] in
     * [state], or its label alone before the first state.
     */
    fun ongoing(probe: MonitoredProbe, state: MonitorState?): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setSubText(probe.label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // The accent alone: Android promotes no colorized notification.
            .setColor(ACCENT)
            .setContentIntent(cookScreen(probe))
            .addAction(0, context.getString(UiR.string.action_stop_following), command(MonitorService.ACTION_STOP, probe))
        when (val shown = state?.notification()) {
            null -> builder.setContentTitle(probe.label)
            is CookNotification.Ended -> builder.content(context.resources.endedText(shown.toUi()))
            is CookNotification.Ongoing -> builder.ongoing(shown)
        }
        return builder.build()
    }

    /** E6: the target reached; it rings and vibrates until "Got it". */
    fun targetReached(probe: MonitoredProbe, targetCelsius: Int?): Notification {
        val text = context.resources.targetReachedText(targetCelsius)
        return alert(probe, ProbeNotice.TARGET_REACHED, text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .addAction(0, context.getString(UiR.string.action_got_it), gotIt(probe))
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
    }

    /** E7: the probe lost; withdrawn once it is heard again. */
    fun probeLost(probe: MonitoredProbe): Notification = alert(probe, ProbeNotice.PROBE_LOST, context.resources.probeLostText())
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .addAction(0, context.getString(UiR.string.action_open), cookScreen(probe))
        .build()

    /**
     * E8 once monitoring ended: the cook's summary, swiped away, a touch opening the app on its
     * list, since the probe has no cook screen any more.
     */
    fun ended(probe: MonitoredProbe, ended: CookNotification.Ended): Notification =
        NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setSubText(probe.label)
            .setSilent(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .extend(bridged(probe, ProbeNotice.ENDED))
            .setContentIntent(launcher())
            .content(context.resources.endedText(ended.toUi()))
            .build()

    private fun alert(probe: MonitoredProbe, notice: ProbeNotice, text: NotificationText) = NotificationCompat.Builder(context, CHANNEL_ALERTS)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .extend(bridged(probe, notice))
        .setSubText(probe.label)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(cookScreen(probe))
        .content(text)

    /**
     * The alert, or the summary, as a watch shows it: bridged there, and dismissed on one side when
     * dismissed or withdrawn on the other (D-73).
     */
    private fun bridged(probe: MonitoredProbe, notice: ProbeNotice) =
        NotificationCompat.WearableExtender().setDismissalId("${probe.address}/${notice.name}")

    private fun NotificationCompat.Builder.ongoing(shown: CookNotification.Ongoing): NotificationCompat.Builder {
        val text = context.resources.ongoingText(shown.toUi())
        setContentTitle(text.title).setContentText(text.text)
        val progress = shown.progress
        (shown.line as? NotificationLine.Countdown)?.let { countdown(it.endsAtMillis) }
        if (canPromote(context)) {
            // A Live Update. Its style takes no big text: the details make the second of the two
            // lines it shows expanded, and the collapsed notification shows the first alone. Were
            // it posted while Android may not promote it, it would show as an ordinary notification
            // without those details: the classic one below keeps them.
            setRequestPromotedOngoing(true)
            setContentText(liveUpdateText(text))
            // A countdown's chip is the chronometer below, which Android counts itself.
            shown.chip?.let(::setShortCriticalText)
            if (progress != null) {
                setStyle(liveUpdateProgress(progress))
            } else if (shown.line is NotificationLine.Estimating) {
                setStyle(NotificationCompat.ProgressStyle().setProgressIndeterminate(true))
            }
        } else {
            setStyle(NotificationCompat.BigTextStyle().bigText(expanded(text)))
            if (progress != null) setProgress(progress.max, progress.current, false)
        }
        return this
    }

    /**
     * The Live Update's bar from the starting core to the target: the core's thermometer riding it,
     * drawn untinted, and the target's point at its end.
     */
    private fun liveUpdateProgress(progress: NotificationProgress) = NotificationCompat.ProgressStyle()
        .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(progress.max)))
        .setProgress(progress.current)
        .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_live_update_tracker))
        .setProgressPoints(listOfNotNull(progress.targetPoint?.let { NotificationCompat.ProgressStyle.Point(it).setColor(TARGET) }))

    /**
     * The countdown to the cook's end, which Android counts itself, in the notification and on a
     * watch: posted again only once the end moves, never each second (D-73).
     */
    private fun NotificationCompat.Builder.countdown(endsAtMillis: Long) {
        setWhen(wallClock(endsAtMillis)).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
    }

    private fun NotificationCompat.Builder.content(text: NotificationText) =
        setContentTitle(text.title).setContentText(text.text).setStyle(NotificationCompat.BigTextStyle().bigText(expanded(text)))

    /** The text, then the details on one line: the two lines of an expanded Live Update. */
    private fun liveUpdateText(text: NotificationText): String =
        text.details.reduceOrNull { a, b -> context.getString(UiR.string.notification_joined, a, b) }
            ?.let { "${text.text}\n$it" } ?: text.text

    /** The text, then the details on their own lines: what the expanded notification shows. */
    private fun expanded(text: NotificationText): String = (listOf(text.text) + text.details).joinToString("\n")

    private fun CookNotification.Ongoing.toUi() = OngoingNotification(coreCelsius, targetCelsius, line.toUi(), ambientCelsius, elapsedMinutes)

    private fun NotificationLine.toUi(): NotificationStage = when (this) {
        NotificationLine.NoCook -> NotificationStage.NoCook
        NotificationLine.NotStarted -> NotificationStage.NotStarted
        is NotificationLine.Estimating -> NotificationStage.Estimating(elapsedMinutes)
        is NotificationLine.About -> NotificationStage.About(minutes)
        is NotificationLine.Countdown -> NotificationStage.Countdown(timeOfDay(endsAtMillis))
        is NotificationLine.TargetReached -> NotificationStage.TargetReached(minutesToTarget)
        NotificationLine.ProbeLost -> NotificationStage.ProbeLost
        NotificationLine.ChargerBusy -> NotificationStage.ChargerBusy
    }

    private fun CookNotification.Ended.toUi() = EndedNotification(targetCelsius, targetReached, minutesToTarget, peakCoreCelsius)

    /**
     * A command to the service for [probe]. The probe's address is also the intent's data, which
     * keeps each probe's commands apart: Android tells pending intents apart by their action and
     * data, not their extras.
     */
    private fun command(action: String, probe: MonitoredProbe): PendingIntent = PendingIntent.getService(
        context,
        0,
        Intent(context, MonitorService::class.java)
            .setAction(action)
            .setData(Uri.fromParts(PROBE_SCHEME, probe.address, null))
            .putExtra(MonitorService.EXTRA_ADDRESS, probe.address),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * "Got it" for [probe], from the phone or a watch: a broadcast, which Android delivers even with
     * the app in the background and the service gone, where a start of the service may be refused.
     */
    private fun gotIt(probe: MonitoredProbe): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, GotItReceiver::class.java)
            .setData(Uri.fromParts(PROBE_SCHEME, probe.address, null))
            .putExtra(MonitorService.EXTRA_ADDRESS, probe.address),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The cook screen of [probe]: a touch on its ongoing notification, E6 or E7. */
    private fun cookScreen(probe: MonitoredProbe): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        MainActivity.cookScreen(context, probe.address),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun launcher(): PendingIntent? = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
        PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val CHANNEL_ONGOING = "cook_in_progress"
        const val CHANNEL_ALERTS = "cook_alerts"

        /**
         * Whether Android may promote the app's notifications to Live Updates: never before Android
         * 16, and not once the person turned them off. Asked before each post, since the setting
         * may change during a cook; a test's answer under Robolectric, which models no such setting.
         */
        internal var canPromote: (Context) -> Boolean = { NotificationManagerCompat.from(it).canPostPromotedNotifications() }

        /** The theme's accent, aubergine (docs/UX.md): Android adapts it to a dark background. */
        private const val ACCENT = 0xFF6B4FD8.toInt()

        /** The theme's target-reached green, `ok`, for the target's point on the Live Update's bar. */
        private const val TARGET = 0xFF0E7A57.toInt()

        /** The channel of the first `cook-monitoring` notification, the probe's label alone. */
        private const val LEGACY_CHANNEL = "following"

        /** The scheme of the data that tells one probe's commands from another's. */
        private const val PROBE_SCHEME = "rotisseur-probe"
    }
}
