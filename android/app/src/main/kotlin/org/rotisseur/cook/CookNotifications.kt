// The notifications of a monitored cook on Android (`cook-notification`, `cook-alerts`, docs/UX.md
// E1 to E9): what `:monitoring` decided, in the words of `:ui`, handed to Android. The ongoing
// notification is a Live Update when Android may promote it, from Android 16 on, a classic one
// otherwise; the alerts ring on their own channel, and the summary vibrates once on another.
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
import androidx.compose.ui.graphics.toArgb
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
import org.rotisseur.monitoring.StreamState
import org.rotisseur.monitoring.notification
import org.rotisseur.ui.notification.EndedNotification
import org.rotisseur.ui.notification.NotificationStage
import org.rotisseur.ui.notification.NotificationText
import org.rotisseur.ui.notification.OngoingNotification
import org.rotisseur.ui.notification.channelNames
import org.rotisseur.ui.notification.coolingText
import org.rotisseur.ui.notification.endedText
import org.rotisseur.ui.notification.ongoingText
import org.rotisseur.ui.notification.probeLostText
import org.rotisseur.ui.notification.targetReachedText
import org.rotisseur.ui.theme.LightColors
import org.rotisseur.ui.R as UiR

/**
 * A probe's alerts, and its summary once its cook ended, each tagged with the probe's address:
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

    /**
     * "Cook in progress", silent; "Cook alerts", which rings and vibrates; and "Cook ended", which
     * vibrates once without a sound. The first version's channel goes.
     */
    fun createChannels() {
        val names = context.resources.channelNames()
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ONGOING, names.ongoing, NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, names.alerts, NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
        )
        // Default importance: in the shade and on a watch, without a heads-up; a vibration and no sound.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ENDED, names.ended, NotificationManager.IMPORTANCE_DEFAULT).apply {
                enableVibration(true)
                setSound(null, null)
            },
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

    /** Whether [notice] of the probe at [address] is still shown: not swiped away, nor withdrawn. */
    fun isShown(address: String, notice: ProbeNotice): Boolean =
        manager.activeNotifications.any { it.tag == address && it.id == notice.id }

    /**
     * E1 to E5, and the cool-down after the cook ended, titled "Cooling", its core live: the
     * notification of [probe] in [state], or its label alone before the first state. A cook in
     * progress names its probe only when [several] cooks are followed (E9), the cool-down always;
     * no time in its header: its text says when the cook ends.
     */
    fun ongoing(probe: MonitoredProbe, state: MonitorState?, several: Boolean): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(UiR.drawable.ic_notification)
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // The accent alone: Android promotes no colorized notification.
            .setColor(ACCENT)
            .setContentIntent(cookScreen(probe))
            .addAction(0, context.getString(UiR.string.action_stop_following), command(MonitorService.ACTION_STOP, probe))
        val shown = state?.notification()
        if (several || shown is CookNotification.Ended) builder.setSubText(probe.label)
        when (shown) {
            null -> builder.setContentTitle(probe.label)
            is CookNotification.Ended -> builder.content(context.resources.coolingText(shown.toUi()))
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

    /**
     * E7: the probe lost; withdrawn once it is heard again. Through a gateway, its [stream] tells
     * which link broke; [reworded] when another one broke since, without ringing again.
     */
    fun probeLost(probe: MonitoredProbe, stream: StreamState?, reworded: Boolean = false): Notification =
        alert(probe, ProbeNotice.PROBE_LOST, context.resources.probeLostText(stream?.toScreen()))
            .setOnlyAlertOnce(reworded)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .addAction(0, context.getString(UiR.string.action_open), cookScreen(probe))
            .build()

    /**
     * E8: the cook's summary, posted apart from the ongoing notification once the cook ended, so a
     * watch shows it too, since it may be swiped away. It vibrates once; updated when monitoring
     * ends, it stays quiet. A touch opens the cook screen while the probe is [monitored], the app on
     * its list after.
     */
    fun ended(probe: MonitoredProbe, ended: CookNotification.Ended, monitored: Boolean): Notification =
        NotificationCompat.Builder(context, CHANNEL_ENDED)
            .setSmallIcon(UiR.drawable.ic_notification)
            .setSubText(probe.label)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .extend(bridged(probe, ProbeNotice.ENDED))
            .setContentIntent(if (monitored) cookScreen(probe) else launcher())
            .content(context.resources.endedText(ended.toUi()))
            .build()

    private fun alert(probe: MonitoredProbe, notice: ProbeNotice, text: NotificationText) = NotificationCompat.Builder(context, CHANNEL_ALERTS)
        .setSmallIcon(UiR.drawable.ic_notification)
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
        if (canPromote(context)) {
            // A Live Update: its one line of text, the details left to the app. Were it posted
            // while Android may not promote it, it would show as an ordinary notification without
            // them: the classic one below keeps them, expanded.
            setRequestPromotedOngoing(true)
            shown.chip?.let(::setShortCriticalText)
            if (progress != null) {
                setStyle(liveUpdateProgress(progress))
            } else if (shown.line is NotificationLine.Estimating) {
                setStyle(estimateProgress())
            }
        } else {
            setStyle(NotificationCompat.BigTextStyle().bigText(expanded(text)))
            if (progress != null) setProgress(progress.max, progress.current, false)
        }
        return this
    }

    /**
     * The Live Update's bar from the starting core to the target, one segment in the accent: the
     * app's logo riding it at the core and the target's bull's-eye at its end, both drawn untinted.
     */
    private fun liveUpdateProgress(progress: NotificationProgress) = NotificationCompat.ProgressStyle()
        .setProgressSegments(listOf(accentSegment(progress.max)))
        .setProgress(progress.current)
        .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_live_update_tracker))
        .setProgressEndIcon(IconCompat.createWithResource(context, R.drawable.ic_live_update_target))

    /**
     * The estimate's bar, running with no end while the starting core is not known yet: Android
     * draws it in the colour of its first segment, whose length does not matter.
     */
    private fun estimateProgress() = NotificationCompat.ProgressStyle()
        .setProgressSegments(listOf(accentSegment(1)))
        .setProgressIndeterminate(true)

    private fun accentSegment(length: Int) = NotificationCompat.ProgressStyle.Segment(length).setColor(ACCENT)

    private fun NotificationCompat.Builder.content(text: NotificationText) =
        setContentTitle(text.title).setContentText(text.text).setStyle(NotificationCompat.BigTextStyle().bigText(expanded(text)))

    /** The text, then the details on their own lines: what the expanded notification shows. */
    private fun expanded(text: NotificationText): String = (listOf(text.text) + text.details).joinToString("\n")

    private fun CookNotification.Ongoing.toUi() = OngoingNotification(coreCelsius, targetCelsius, line.toUi(), ambientCelsius, elapsedMinutes)

    private fun NotificationLine.toUi(): NotificationStage = when (this) {
        NotificationLine.NoCook -> NotificationStage.NoCook
        NotificationLine.NotStarted -> NotificationStage.NotStarted
        is NotificationLine.Estimating -> NotificationStage.Estimating(elapsedMinutes)
        is NotificationLine.About -> NotificationStage.About(minutes)
        is NotificationLine.Countdown -> NotificationStage.Countdown(minutesLeft, timeOfDay(endsAtMillis))
        is NotificationLine.TargetReached -> NotificationStage.TargetReached(minutesToTarget)
        NotificationLine.ProbeLost -> NotificationStage.ProbeLost
        NotificationLine.ChargerBusy -> NotificationStage.ChargerBusy
    }

    private fun CookNotification.Ended.toUi() =
        EndedNotification(targetCelsius, targetReached, minutesToTarget, peakCoreCelsius, coreCelsius)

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

    /** The cook screen of [probe]: a touch on its ongoing notification, E6, E7, or E8 during the cool-down. */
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
        const val CHANNEL_ENDED = "cook_ended"

        /**
         * Whether Android may promote the app's notifications to Live Updates: never before Android
         * 16, and not once the person turned them off. Asked before each post, since the setting
         * may change during a cook; a test's answer under Robolectric, which models no such setting.
         */
        internal var canPromote: (Context) -> Boolean = { NotificationManagerCompat.from(it).canPostPromotedNotifications() }

        /**
         * The light theme's accent, read from its token, for the notification and its bar: Android
         * draws them on its own background and adapts the colour to a dark one.
         */
        private val ACCENT = LightColors.accent.toArgb()

        /** The channel of the first `cook-monitoring` notification, the probe's label alone. */
        private const val LEGACY_CHANNEL = "following"

        /** The scheme of the data that tells one probe's commands from another's. */
        private const val PROBE_SCHEME = "rotisseur-probe"
    }
}
