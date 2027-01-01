package org.rotisseur.wear

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import androidx.wear.ongoing.OngoingActivity
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.rotisseur.watchmessage.STALE_AFTER_MILLIS
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchLine
import org.rotisseur.watchmessage.WatchState

/** The watch's ongoing activity (`watch-companion` › Ongoing activity), read back from the notification it posts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SCREENSHOT_SDK], qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CookOngoingTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()

    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before
    fun allowNotifications() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test
    fun `a relayed cook shows as a silent ongoing activity that times out with the phone`() {
        CookOngoing.update(context, received(COUNTDOWN), RECEIVED_AT + 30_000)

        val notification = assertNotNull(posted())
        assertEquals(CookOngoing.CHANNEL, notification.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(CookOngoing.CHANNEL).importance)
        assertNotEquals(0, notification.flags and Notification.FLAG_ONGOING_EVENT)
        // The system removes it once the phone has gone unheard for two minutes.
        assertEquals(STALE_AFTER_MILLIS - 30_000, notification.timeoutAfter)
        assertEquals("13 min", status())
    }

    @Test
    fun `without the phone's chip, the status is the core`() {
        CookOngoing.update(context, received(CORE_ONLY), RECEIVED_AT)
        assertEquals(context.temperature(41), status())
    }

    @Test
    fun `the ongoing activity goes away once no cook is relayed`() {
        CookOngoing.update(context, received(COUNTDOWN), RECEIVED_AT)
        CookOngoing.update(context, Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = emptyList()), RECEIVED_AT), RECEIVED_AT)
        assertNull(posted())
    }

    @Test
    fun `a probe at rest before a cook under way, the ongoing activity shows the cook under way`() {
        CookOngoing.update(context, received(AT_REST_THEN_COUNTDOWN), RECEIVED_AT)
        assertEquals("13 min · Thermomix (2)", status())
        assertEquals("Thermomix (2)", posted()?.extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
    }

    @Test
    fun `with several cooks, the status names the probe after its core`() {
        val cooks = listOf(WatchCook("Thermomix", CORE_ONLY), WatchCook("Thermomix (2)", COUNTDOWN))
        CookOngoing.update(context, Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = cooks), RECEIVED_AT), RECEIVED_AT)
        assertEquals("${context.temperature(41)} · Thermomix", status())
    }

    @Test
    fun `the ongoing activity goes away once nothing is under way`() {
        CookOngoing.update(context, received(AT_REST_THEN_COUNTDOWN), RECEIVED_AT)
        CookOngoing.update(context, received(NOTHING_UNDER_WAY), RECEIVED_AT)
        assertNull(posted())
    }

    @Test
    fun `a cook last heard of two minutes ago shows no ongoing activity`() {
        CookOngoing.update(context, received(COUNTDOWN), RECEIVED_AT)
        CookOngoing.update(context, received(COUNTDOWN), RECEIVED_AT + STALE_AFTER_MILLIS)
        assertNull(posted())
    }

    @Test
    fun `without the notification permission, nothing is posted`() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        CookOngoing.update(context, received(COUNTDOWN), RECEIVED_AT)
        assertNull(posted())
    }

    /** The posted icon and status, laid out by [OngoingActivityTestLayout]. */
    @Test
    fun countdownScreenshot() = capture("watch-ongoing-activity-countdown", COUNTDOWN)

    @Test
    fun coreScreenshot() = capture("watch-ongoing-activity-core", CORE_ONLY)

    private fun capture(name: String, state: WatchState) {
        CookOngoing.update(context, received(state), RECEIVED_AT)
        val ongoing = assertNotNull(OngoingActivity.recoverOngoingActivity(context))
        compose.setContent {
            OngoingActivityTestLayout(ongoing.staticIcon.resId, ongoing.status?.getText(context, RECEIVED_AT).toString())
        }
        compose.onRoot().captureRoboImage("$name-large-en.png")
    }

    private fun posted(): Notification? = shadowOf(manager).getNotification(CookOngoing.NOTIFICATION_ID)

    private fun status(): String? = OngoingActivity.recoverOngoingActivity(context)?.status?.getText(context, RECEIVED_AT)?.toString()

    private fun received(state: WatchState) = Received(WatchCooks(sentAtMillis = RECEIVED_AT, cooks = listOf(WatchCook(state = state))), RECEIVED_AT)

    private companion object {
        /** A cook whose core estimates, so that the phone shows no chip. */
        val CORE_ONLY = WatchState.Ongoing(41, 65, WatchLine.Estimating(12), null, null, 175, 12)
    }
}

/**
 * A test layout, not the system's: the system draws the ongoing activity on the watch face, so the
 * reference shows only what the app gives it, the icon and the status, on a round dial.
 */
@Composable
private fun OngoingActivityTestLayout(icon: Int, status: String) {
    RoundScreen {
        Text("Test layout", Modifier.align(Alignment.TopCenter).padding(top = 28.dp), color = Color.Gray, fontSize = 12.sp)
        Text("10:09", Modifier.align(Alignment.Center), color = Color.White, fontSize = 44.sp)
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF303030))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(icon), contentDescription = null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(Color.White))
            Text(status, color = Color.White, fontSize = 14.sp)
        }
    }
}
