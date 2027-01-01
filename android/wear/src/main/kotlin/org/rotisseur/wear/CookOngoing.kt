// The ongoing activity: the status of the first cook under way on the watch face while the phone is
// heard (`watch-companion` › Ongoing activity). Each post times out at the stale time, so that the system
// removes it when the phone falls silent, without a timer on the watch.
package org.rotisseur.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import org.rotisseur.ui.notification.channelNames
import org.rotisseur.watchmessage.isStale
import org.rotisseur.watchmessage.staleAtMillis
import org.rotisseur.ui.R as UiR

/** Posts, updates or removes the watch's one ongoing activity. */
object CookOngoing {
    /** The ongoing activity's channel, named as the phone's: "Cook in progress". */
    internal const val CHANNEL = "cook_in_progress"

    /** The ongoing activity's notification. */
    internal const val NOTIFICATION_ID = 1

    /**
     * Shows the first cook under way of [received] as the ongoing activity, at [nowMillis] on the watch's
     * wall clock, or removes it when no cook is under way, the phone is unheard, or notifications are
     * denied.
     */
    fun update(context: Context, received: Received?, nowMillis: Long) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val cook = received?.cooks?.firstUnderWay()
        if (cook == null || isStale(received.receivedAtMillis, nowMillis) || !canPost(context)) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.resources.channelNames().ongoing, NotificationManager.IMPORTANCE_LOW),
        )
        val text = context.cookText(cook.state)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, CookActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(UiR.drawable.ic_notification)
            .setContentTitle(text.title)
            .setContentText(text.text)
            .setSubText(cook.label)
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setTimeoutAfter(staleAtMillis(received.receivedAtMillis) - nowMillis)
        OngoingActivity.Builder(context, NOTIFICATION_ID, builder)
            .setStaticIcon(UiR.drawable.ic_notification)
            .setTouchIntent(open)
            .setStatus(Status.forPart(Status.TextPart(context.ongoingStatus(cook))))
            .build()
            .apply(context)
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    /** Whether the person lets the watch app post notifications, a runtime permission since API 33. */
    fun canPost(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}
