// `cook-monitoring` › Background monitoring and Docking ends monitoring, on Android: the service runs
// in the foreground while a probe is monitored, with a notification that names it, and stops, its
// notification gone, once monitoring ends; and Monitoring survives the app's process: a service
// Android killed comes back with its probes, and so do they when the app's process starts or a
// watched probe's charger appears. `cook-notification` › Live Update where supported, Live Update
// marks the core and the target with icons, Notification in the app's accent and Expanded
// notification, and
// the `cook-alerts` scenarios: the notifications Android is handed, on Android 12 and on Android
// 16, where Robolectric promotes nothing unless a test lets Android promote. Its links are fakes
// that hand out the states and alert changes `:monitoring` decides: these tests load no core.
package org.rotisseur.cook

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.rotisseur.MainActivity
import org.rotisseur.R
import org.rotisseur.RotisseurApplication
import org.rotisseur.monitoring.AlertChange
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.CookValues
import org.rotisseur.monitoring.Ending
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.system.BACK_IN_CHARGER_MILLIS
import org.rotisseur.system.EndedProbesFile
import org.rotisseur.system.KeptProbe
import org.rotisseur.system.MIN_SDK
import org.rotisseur.system.MonitorAutomatically
import org.rotisseur.system.MonitoredProbesFile
import org.rotisseur.system.NothingToMonitor
import org.rotisseur.system.NothingToMonitorFile
import org.rotisseur.system.ProbePresenceService
import org.rotisseur.system.RECENT_SDK
import org.rotisseur.system.madeUpAddress
import org.rotisseur.ui.theme.LightColors
import uniffi.rotisseur_uniffi.BindingException
import uniffi.rotisseur_uniffi.CookSummary

/** The ongoing notification's id of the first probe the service monitors. */
private const val FIRST_ONGOING = 1

/** A cook under way with an estimate: 18 min in, 12:34 left. */
private val COUNTDOWN = CookStage.Countdown(remainingSeconds = 12 * 60 + 34, endsAtMillis = 0)

/** Its values: 52 °C of 65 °C, from a 12 °C start, 162 °C ambient. */
private val COOKING = CookValues(52.2f, 161.8f, 65f, 12f, batteryPercent = 80, elapsedSeconds = 18 * 60 + 5)

/** The recorded cook's summary: 65 °C reached in 26 min 34 s, a 69.8 °C peak core. */
private val ENDED = CookStage.Ended(CookSummary(65f, true, 1594u, 69.8f))

/** A link without Bluetooth: it ends when told, and counts the timer's seconds. */
private class FakeProbeLink(override val probe: MonitoredProbe, val acknowledged: Boolean, val startCoreCelsius: Float?) : ProbeLink {
    var started = false
    var closed = false
    var bluetoothOns = 0
    var wakes = 0
    val ticks = mutableListOf<Long>()
    var ending: Ending? = null
    var stage: CookStage = CookStage.NoCook
    // The core restored, given back until the probe reports a cook, as [CookMonitor] does.
    var values = CookValues(null, null, null, startCoreCelsius, null, null)
    var link: LinkView = LinkView.Heard
    var acknowledges = 0
    val alerts = mutableListOf<AlertChange>()

    override fun start() {
        started = true
    }

    override fun tick(atMillis: Long) {
        ticks += atMillis
    }

    override fun state(atMillis: Long) = MonitorState(
        stage,
        link,
        values,
        phoneSignal = null,
        probeSignal = null,
        ended = ending,
    )

    override fun takeAlerts(): List<AlertChange> = alerts.toList().also { alerts.clear() }

    override fun acknowledge() {
        acknowledges++
    }

    override fun retry() = Unit

    override fun bluetoothOn() {
        bluetoothOns++
    }

    override fun wake() {
        wakes++
    }

    override fun stop(ending: Ending) {
        this.ending = ending
    }

    override fun close() {
        closed = true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class MonitorServiceTest {
    private val context = RuntimeEnvironment.getApplication()
    private val links = mutableMapOf<String, FakeProbeLink>()
    private val original = MonitorService.factory
    private val canPromote = CookNotifications.canPromote
    private val first = MonitoredProbe(madeUpAddress(1), "Thermomix Sensor (1)", "thermomix-sensor")
    private val second = MonitoredProbe(madeUpAddress(2), "Thermomix Sensor (2)", "thermomix-sensor")

    @BeforeTest
    fun fakeLinks() {
        MonitorService.factory = ProbeLinkFactory { _, kept ->
            FakeProbeLink(kept.probe, kept.acknowledged, kept.startCoreCelsius).also { links[kept.probe.address] = it }
        }
        shadowOf(context).grantPermissions(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.POST_NOTIFICATIONS,
            // What ContextCompat asks below API 33 for a receiver not exported; the merged
            // manifest declares it, and a phone grants it on install, Robolectric does not.
            "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
    }

    @AfterTest
    fun realLinks() {
        MonitorService.factory = original
        CookNotifications.canPromote = canPromote
        Monitors.publish(emptyMap())
        Monitors.dockedShown()
    }

    @Test
    fun `a monitored probe keeps the service in the foreground, its notification titled with it until its first values`() {
        val service = start(first)

        val shadow = shadowOf(service.get())
        assertEquals(first.label, shadow.lastForegroundNotification.words(Notification.EXTRA_TITLE))
        assertFalse(shadow.isForegroundStopped)
        assertTrue(links.getValue(first.address).started)
        assertEquals(setOf(first.address), Monitors.probes.value.keys)
    }

    @Test
    fun `the timer calls the link every second`() {
        start(first)
        val link = links.getValue(first.address)
        val before = link.ticks.size

        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))

        assertEquals(before + 3, link.ticks.size)
        assertEquals(link.ticks.last(), Monitors.probes.value.getValue(first.address).atMillis)
    }

    @Test
    fun `stop monitoring ends the service and removes its notification`() {
        val service = start(first)

        service.get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 2)

        val shadow = shadowOf(service.get())
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.notificationShouldRemoved)
        assertTrue(shadow.isStoppedBySelf)
        assertTrue(links.getValue(first.address).closed)
        assertTrue(Monitors.probes.value.isEmpty())
        assertFalse(Monitors.probeDocked.value)
    }

    @Test
    fun `a probe back in its charger ends monitoring quietly, and the list says so`() {
        val service = start(first)

        links.getValue(first.address).ending = Ending.DOCKED
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue(Monitors.probes.value.isEmpty())
        assertTrue(first.address in Monitors.inCharger.value)
        assertTrue(Monitors.probeDocked.value)
        // Monitored again, it is no longer shown in its charger.
        service.get().onStartCommand(monitor(first), 0, 3)
        assertFalse(first.address in Monitors.inCharger.value)
        assertFalse(Monitors.probeDocked.value)
    }

    @Test
    fun `nothing to monitor ends monitoring, and the list says so until monitored again`() {
        val idle = NothingToMonitorFile(context)
        val service = start(first)

        links.getValue(first.address).ending = Ending.NOTHING_TO_MONITOR
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertEquals(NothingToMonitor.Cause.NO_COOK, idle.read()[first.address])
        assertEquals(first.address, idle.read().unseen)
        // Not a probe back in its charger.
        assertFalse(first.address in Monitors.inCharger.value)
        assertFalse(Monitors.probeDocked.value)
        // Monitored again, it is no longer said, nor is its message; nor once it ends otherwise, or
        // is forgotten.
        service.get().onStartCommand(monitor(first), 0, 3)
        assertEquals(NothingToMonitor(emptyMap(), unseen = null), idle.read())
        idle.ended(first.address, NothingToMonitor.Cause.NO_COOK)
        links.getValue(first.address).ending = Ending.DOCKED
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(NothingToMonitor(emptyMap(), unseen = null), idle.read())
        idle.ended(first.address, NothingToMonitor.Cause.NO_COOK)
        MonitorService.forgotten(context, first.address)
        assertEquals(NothingToMonitor(emptyMap(), unseen = null), idle.read())
    }

    @Test
    fun `nothing to monitor with the probe unheard says no signal, not no cook`() {
        val idle = NothingToMonitorFile(context)
        start(first)

        links.getValue(first.address).link = LinkView.Lost(lastHeardMillis = null)
        links.getValue(first.address).ending = Ending.NOTHING_TO_MONITOR
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertEquals(NothingToMonitor.Cause.NO_SIGNAL, idle.read()[first.address])
    }

    @Test
    fun `a probe ended away from its charger waits to be back in it to start on its own`() {
        val now = System.currentTimeMillis()
        val ended = EndedProbesFile(context)
        for (action in listOf(MonitorService.ACTION_STOP, MonitorService.ACTION_DONE)) {
            val service = start(first)
            service.get().onStartCommand(command(action, first.address), 0, 2)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertFalse(ended.appeared(first.address, now), action)
            links.clear()
        }
        // Opened again, it is no longer held back; nor once docked.
        start(first)
        assertTrue(ended.appeared(first.address, now))
        links.getValue(first.address).ending = Ending.DOCKED
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(ended.appeared(first.address, now))
        links.clear()
        // Nor once forgotten, after its monitoring ended or while monitored.
        val service = start(first)
        service.get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 2)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        MonitorService.forgotten(context, first.address)
        assertTrue(ended.appeared(first.address, now))
        links.clear()
        val forgotten = start(first)
        MonitorService.forgotten(context, first.address)
        forgotten.get().onStartCommand(command(MonitorService.ACTION_FORGET, first.address), 0, 2)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(Monitors.probes.value.isEmpty())
        assertTrue(ended.appeared(first.address, now))
        links.clear()
    }

    @Test
    fun `a probe ended unheard counts its charger out of sight since then`() {
        val ended = EndedProbesFile(context)
        // Android says nothing more of a charger already gone: it appears once the probe is back.
        for (back in listOf(false, true)) {
            val service = start(first)
            links.getValue(first.address).link = LinkView.Lost(lastHeardMillis = null)
            val endedAt = System.currentTimeMillis()
            service.get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 2)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            val appearedAt = endedAt + BACK_IN_CHARGER_MILLIS + if (back) 60_000 else -60_000
            assertEquals(back, ended.appeared(first.address, appearedAt))
            links.clear()
        }
    }

    @Test
    fun `a probe back in its charger reads so until a later sighting`() {
        val docked = 1_000_000L
        assertTrue(Monitors.stillInCharger(docked, lastSeenMillis = null))
        assertTrue(Monitors.stillInCharger(docked, lastSeenMillis = docked - 60_000))
        assertTrue(Monitors.stillInCharger(docked, lastSeenMillis = docked))
        // The charger seen after the probe went back in, lid open or the probe out again.
        assertFalse(Monitors.stillInCharger(docked, lastSeenMillis = docked + 5_000))
        assertFalse(Monitors.stillInCharger(dockedAtMillis = null, lastSeenMillis = docked))
    }

    @Test
    fun `one notification per probe, and the service's moves to the probe still monitored`() {
        val service = start(first)
        service.get().onStartCommand(monitor(second), 0, 2)
        val notifications = context.getSystemService(NotificationManager::class.java)

        // Two cooks followed: the second probe's notification names it.
        assertEquals(second.label, shadowOf(notifications).getNotification(FIRST_ONGOING + 1)?.words(Notification.EXTRA_SUB_TEXT))

        service.get().onStartCommand(command(MonitorService.ACTION_DONE, first.address), 0, 3)

        val shadow = shadowOf(service.get())
        assertFalse(shadow.isStoppedBySelf)
        assertEquals(FIRST_ONGOING + 1, shadow.lastForegroundNotificationId)
        assertEquals(setOf(second.address), Monitors.probes.value.keys)
    }

    @Test
    fun `no monitoring without the permission to connect`() {
        shadowOf(context).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)

        assertFalse(MonitorService.monitor(context, first))
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun `monitoring starts the service in the foreground`() {
        assertTrue(MonitorService.monitor(context, first))

        val started = assertNotNull(shadowOf(context).nextStartedService)
        assertEquals(MonitorService.ACTION_MONITOR, started.action)
        assertEquals(first.address, started.getStringExtra(MonitorService.EXTRA_ADDRESS))
    }

    @Test
    fun `a service Android killed comes back with its probes`() {
        start(first).get().onStartCommand(monitor(second), 0, 2)
        links.clear()

        val restarted = restart()

        assertEquals(setOf(first.address, second.address), links.keys)
        assertTrue(links.values.all { it.started && !it.acknowledged })
        assertEquals(first.label, shadowOf(restarted.get()).lastForegroundNotification.words(Notification.EXTRA_TITLE))
        assertEquals(setOf(first.address, second.address), Monitors.probes.value.keys)
    }

    @Test
    fun `got it comes back with its probe, until a new cook starts`() {
        start(first)
        val link = links.getValue(first.address)
        link.stage = CookStage.TargetReached(timeToTargetSeconds = 1_620, acknowledged = true)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        restart()
        assertTrue(links.getValue(first.address).acknowledged)

        links.getValue(first.address).stage = CookStage.Estimating(elapsedSeconds = 60)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        restart()
        assertFalse(links.getValue(first.address).acknowledged)
    }

    @Test
    fun `a kept probe opened before it is resumed keeps its got it`() {
        start(first)
        links.getValue(first.address).stage = CookStage.TargetReached(timeToTargetSeconds = 1_620, acknowledged = true)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        killProcess()

        start(first)

        assertTrue(links.getValue(first.address).acknowledged)
        assertTrue(MonitoredProbesFile(context).read().single().acknowledged)
    }

    @Test
    fun `the core a cook started from comes back with its probe`() {
        start(first)
        val link = links.getValue(first.address)
        link.stage = CookStage.Estimating(elapsedSeconds = 60)
        link.values = link.values.copy(startCoreCelsius = 6.5f)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        restart()
        assertEquals(6.5f, links.getValue(first.address).startCoreCelsius)

        killProcess()
        start(first)
        assertEquals(6.5f, links.getValue(first.address).startCoreCelsius)

        // The probe reports no cook under way: there is no core to carry over any more.
        links.getValue(first.address).stage = CookStage.NoCook
        links.getValue(first.address).values = link.values.copy(startCoreCelsius = null)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertNull(MonitoredProbesFile(context).read().single().startCoreCelsius)
    }

    @Test
    fun `a probe no longer monitored does not come back`() {
        start(first).get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 2)
        links.clear()

        val restarted = restart()

        assertTrue(links.isEmpty())
        assertTrue(shadowOf(restarted.get()).isStoppedBySelf)
    }

    @Test
    fun `a forgotten probe is no longer monitored, nor kept to monitor again`() {
        start(first)
        shadowOf(context).clearStartedServices()

        MonitorService.forgotten(context, first.address)

        assertTrue(MonitoredProbesFile(context).read().isEmpty())
        val stop = assertNotNull(shadowOf(context).nextStartedService)
        assertEquals(MonitorService.ACTION_FORGET, stop.action)
        assertEquals(first.address, stop.getStringExtra(MonitorService.EXTRA_ADDRESS))
    }

    @Test
    fun `without the permission to connect, a restarted service stops`() {
        start(first)
        links.clear()
        shadowOf(context).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)

        val restarted = restart()

        assertTrue(links.isEmpty())
        assertTrue(shadowOf(restarted.get()).isStoppedBySelf)
    }

    @Test
    fun `the app's process starting monitors again the probes Android did not restart`() {
        start(first)
        killProcess()

        (context as RotisseurApplication).onCreate()
        val resumed = resumeStarted()

        assertEquals(setOf(first.address), links.keys)
        assertTrue(links.getValue(first.address).started)
        assertEquals(first.label, shadowOf(resumed.get()).lastForegroundNotification.words(Notification.EXTRA_TITLE))
        assertEquals(setOf(first.address), Monitors.probes.value.keys)
    }

    @Test
    fun `a watched charger appearing monitors again the kept probes, even without monitoring automatically`() {
        MonitorAutomatically(context).on = false
        start(first)
        killProcess()

        @Suppress("DEPRECATION")
        Robolectric.buildService(ProbePresenceService::class.java).create().get().onDeviceAppeared(second.address)
        resumeStarted()

        assertEquals(setOf(first.address), links.keys)
    }

    @Test
    fun `resuming starts nothing while every kept probe is monitored, or none is kept`() {
        MonitorService.resume(context)
        assertNull(shadowOf(context).nextStartedService)

        start(first)
        MonitorService.resume(context)
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun `resuming adds the kept probes to those the service still monitors`() {
        val service = start(first)
        MonitoredProbesFile(context).keep(KeptProbe(second, acknowledged = false))

        service.get().onStartCommand(Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_RESUME), 0, 2)

        assertEquals(setOf(first.address, second.address), links.keys)
        assertTrue(links.getValue(second.address).started)
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        assertEquals(setOf(first.address, second.address), Monitors.probes.value.keys)
    }

    /** Android ends the process without restarting the service: its probes stay on disk alone. */
    private fun killProcess() {
        links.clear()
        Monitors.publish(emptyMap())
    }

    /** Runs the service the app asked Android to start to resume monitoring. */
    private fun resumeStarted(): ServiceController<MonitorService> {
        val intent = assertNotNull(shadowOf(context).nextStartedService)
        assertEquals(MonitorService.ACTION_RESUME, intent.action)
        return Robolectric.buildService(MonitorService::class.java, intent).create().startCommand(0, 1)
    }

    /** What Android does after it killed the process: a new service, started without an intent. */
    private fun restart(): ServiceController<MonitorService> {
        Monitors.publish(emptyMap())
        val service = Robolectric.buildService(MonitorService::class.java).create()
        assertEquals(android.app.Service.START_STICKY, service.get().onStartCommand(null, 0, 1))
        return service
    }

    @Test
    fun `Bluetooth back on has the links connect again, not Bluetooth going off`() {
        start(first)
        val link = links.getValue(first.address)

        context.sendBroadcast(bluetoothState(BluetoothAdapter.STATE_TURNING_OFF))
        context.sendBroadcast(bluetoothState(BluetoothAdapter.STATE_OFF))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, link.bluetoothOns)

        context.sendBroadcast(bluetoothState(BluetoothAdapter.STATE_ON))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, link.bluetoothOns)
    }

    @Test
    fun `a stopped service no longer listens to Bluetooth`() {
        val service = start(first)
        val link = links.getValue(first.address)
        service.get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 2)
        service.destroy()

        context.sendBroadcast(bluetoothState(BluetoothAdapter.STATE_ON))
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(0, link.bluetoothOns)
    }

    @Test
    fun `monitoring a probe already monitored wakes its link, without a second one`() {
        val service = start(first)
        val link = links.getValue(first.address)

        service.get().onStartCommand(monitor(first), 0, 2)

        assertEquals(1, link.wakes)
        assertEquals(setOf(first.address), links.keys)
        assertSame(link, links.getValue(first.address))
        assertEquals(1, shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.size)
    }

    @Test
    fun `a probe asked for again once its monitoring ended, before the timer saw it, is monitored anew`() {
        val service = start(first)
        val ended = links.getValue(first.address)
        ended.ending = Ending.DOCKED

        service.get().onStartCommand(monitor(first), 0, 2)

        val link = links.getValue(first.address)
        assertTrue(ended.closed)
        assertEquals(0, ended.wakes)
        assertTrue(link.started)
        assertFalse(link.closed)
        assertEquals(setOf(first.address), Monitors.probes.value.keys)
        assertEquals(listOf(first.address), MonitoredProbesFile(context).read().map { it.probe.address })
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `a probe without a driver in this app is not monitored, and not kept`() {
        MonitorService.factory = ProbeLinkFactory { _, kept -> throw BindingException.UnknownDriver(kept.probe.driverKey) }

        val service = start(first)

        assertTrue(links.isEmpty())
        assertTrue(MonitoredProbesFile(context).read().isEmpty())
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `a probe Android refuses the foreground to is not monitored, and its link is closed`() {
        val service = Robolectric.buildService(MonitorService::class.java).create()
        shadowOf(service.get()).setThrowInStartForeground(ForegroundServiceStartNotAllowedException("refused"))

        service.get().onStartCommand(monitor(first), 0, 1)

        assertTrue(links.getValue(first.address).closed)
        assertTrue(MonitoredProbesFile(context).read().isEmpty())
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `the last cook's summary stays when Android refuses the foreground to the probe's next`() {
        endDocked(first)
        val service = Robolectric.buildService(MonitorService::class.java).create()
        shadowOf(service.get()).setThrowInStartForeground(ForegroundServiceStartNotAllowedException("refused"))

        service.get().onStartCommand(monitor(first), 0, 1)

        assertEquals(listOf("Cook ended"), notifications().map { it.words(Notification.EXTRA_TITLE) })
    }

    @Test
    fun `a probe ending as Android refuses the foreground to the next - the next's notification takes its place`() {
        val service = start(first).apply { get().onStartCommand(monitor(second), 0, 2) }
        val link = links.getValue(first.address)
        cooking(link)
        cooking(links.getValue(second.address))
        links.getValue(second.address).values = COOKING.copy(coreCelsius = 40f)
        link.stage = ENDED
        tick()
        shadowOf(service.get()).setThrowInStartForeground(ForegroundServiceStartNotAllowedException("refused"))

        link.ending = Ending.DOCKED
        tick()

        // The service stays in the foreground under the ended probe's notification, which only
        // stopping the foreground takes away: the next probe's shows there, once.
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertEquals("40 °C → 65 °C", manager.getNotification(FIRST_ONGOING)?.words(Notification.EXTRA_TITLE))
        assertEquals(listOf("40 °C → 65 °C", "Cook ended"), notifications().map { it.words(Notification.EXTRA_TITLE).orEmpty() }.sorted())
    }

    @Test
    fun `a start that finds nothing to monitor goes in the foreground before the service stops`() {
        val service = Robolectric.buildService(MonitorService::class.java).create()

        service.get().onStartCommand(Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_RESUME), 0, 4)

        val shadow = shadowOf(service.get())
        // The foreground went with its notification once the service stopped it; its id stays.
        assertNotEquals(0, shadow.lastForegroundNotificationId)
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
        assertEquals(4, shadow.stopSelfId)
    }

    @Test
    fun `the service stops at its latest start, so that a start on its way keeps it`() {
        val service = start(first)
        service.get().onStartCommand(monitor(second), 0, 2)
        service.get().onStartCommand(command(MonitorService.ACTION_STOP, second.address), 0, 3)

        service.get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 5)

        assertEquals(5, shadowOf(service.get()).stopSelfId)
    }

    @Test
    fun `a restarted service withdraws the ongoing notifications a killed one left`() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val left = Notification.Builder(context, CookNotifications.CHANNEL_ONGOING).setSmallIcon(org.rotisseur.ui.R.drawable.ic_notification).build()
        manager.notify(FIRST_ONGOING + 1, left)

        start(first)

        assertNull(shadowOf(manager).getNotification(FIRST_ONGOING + 1), "the second probe's, left by a killed service")
        assertNotNull(shadowOf(manager).getNotification(FIRST_ONGOING), "the first probe's")
        assertEquals(1, notifications().size, "notifications")
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `a cook's notification shows its values as soon as the person allows notifications`() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        tick()

        assertEquals("52 °C → 65 °C", ongoing(service).words(Notification.EXTRA_TITLE))
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `promotion allowed - a Live Update with one line of text, its progress bar and its chip`() {
        CookNotifications.canPromote = { true }
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        val shown = ongoing(service)
        assertTrue(shown.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING), "requests promotion")
        assertEquals("52 °C → 65 °C", shown.words(Notification.EXTRA_TITLE))
        assertTrue(Regex("13 min left · ready around .+").matches(shown.words(Notification.EXTRA_TEXT).orEmpty()), shown.words(Notification.EXTRA_TEXT))
        assertNotNull(progressStyle(shown), "the Live Update's progress bar")
        assertEquals("13 min", NotificationCompat.getShortCriticalText(shown)?.replace('\u00A0', ' '))
        // The ambient and the elapsed time stay in the app.
        assertNull(shown.words(Notification.EXTRA_BIG_TEXT))
        assertEquals(
            listOf(context.getString(org.rotisseur.ui.R.string.action_stop_following)),
            shown.actions.map { it.title.toString() },
        )
        assertNoTimeInHeader(shown)
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `core on its way to the target - the logo rides the bar, the bull's-eye ends it`() {
        CookNotifications.canPromote = { true }
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        val style = assertNotNull(progressStyle(ongoing(service)))
        assertEquals(402, style.progress, "from 12 °C to 52.2 °C, in tenths")
        assertEquals(R.drawable.ic_live_update_tracker, style.progressTrackerIcon?.resId)
        assertEquals(R.drawable.ic_live_update_target, style.progressEndIcon?.resId)
        assertTrue(style.progressPoints.isEmpty(), "no point on the bar")
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `bar in the accent - one segment, in the light theme's accent`() {
        CookNotifications.canPromote = { true }
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        val segment = assertNotNull(progressStyle(ongoing(service))).progressSegments.single()
        assertEquals(530, segment.length, "from 12 °C to 65 °C, in tenths")
        assertEquals(LightColors.accent.toArgb(), segment.color)
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `estimate's bar in the accent - no end while the starting core is not known`() {
        CookNotifications.canPromote = { true }
        val service = start(first)
        val link = links.getValue(first.address)
        link.stage = CookStage.Estimating(elapsedSeconds = 60)
        link.values = CookValues(52.2f, 161.8f, 65f, null, batteryPercent = 80, elapsedSeconds = 60)
        tick()

        val style = assertNotNull(progressStyle(ongoing(service)))
        assertTrue(style.isProgressIndeterminate, "runs with no end")
        assertEquals(LightColors.accent.toArgb(), style.progressSegments.single().color)
    }

    @Test
    @Config(sdk = [RECENT_SDK])
    fun `promotion refused by the person - the classic notification, its details expanded`() {
        CookNotifications.canPromote = { false }
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        val shown = ongoing(service)
        assertFalse(shown.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING), "no promotion requested")
        assertNull(progressStyle(shown), "no Live Update's progress bar")
        assertClassic(shown)
    }

    @Test
    @Config(sdk = [MIN_SDK])
    fun `before Android 16 - the same classic notification, its details expanded`() {
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        assertClassic(ongoing(service))
    }

    @Test
    fun `accent without colorizing - the accent on the Live Update and on the classic notification`() {
        // The Live Update on Android 16, the classic notification on Android 12.
        CookNotifications.canPromote = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA }
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        val shown = ongoing(service)
        assertEquals(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA,
            shown.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING),
        )
        assertEquals(LightColors.accent.toArgb(), shown.color, "the light theme's accent")
        assertFalse(shown.extras.getBoolean(Notification.EXTRA_COLORIZED), "not colorized, which Android would not promote")
    }

    @Test
    fun `expanded notification - the ambient reads ambient (probe), with the elapsed time`() {
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        val expanded = expanded(ongoing(service))
        assertTrue("Ambient (probe) 162 °C" in expanded, expanded)
        assertTrue("Elapsed 18 min" in expanded, expanded)
        assertFalse("oven" in expanded.lowercase(), expanded)
    }

    @Test
    fun `target reached - one alert that rings until got it, the ongoing notification staying`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.alerts += AlertChange.TargetReached(65)
        tick()

        val alert = alerts().single()
        assertEquals("Target reached: 65 °C", alert.words(Notification.EXTRA_TITLE))
        assertEquals(CookNotifications.CHANNEL_ALERTS, alert.channelId)
        assertTrue(alert.flags and Notification.FLAG_INSISTENT != 0, "rings until acknowledged")
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(alert.channelId)
        assertTrue(channel.shouldVibrate(), "vibrates")
        assertEquals(listOf("Got it"), alert.actions.map { it.title.toString() })
        assertNotNull(ongoing(service))

        gotIt(alert)
        service.get().onStartCommand(nextStartedService(), 0, 2)
        assertEquals(1, link.acknowledges)
        assertTrue(alerts().isEmpty())
        assertNotNull(ongoing(service))
    }

    @Test
    fun `target reached then cook ended - the alert is withdrawn without got it`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.alerts += AlertChange.TargetReached(65)
        tick()
        assertEquals(1, alerts().size)

        link.alerts += listOf(AlertChange.ProbeLostWithdrawn, AlertChange.TargetReachedWithdrawn)
        tick()
        assertTrue(alerts().isEmpty())
        assertEquals(0, link.acknowledges)
        assertNotNull(ongoing(service))
    }

    @Test
    fun `probe lost then found - the alert is raised, then withdrawn`() {
        start(first)
        val link = links.getValue(first.address)
        link.alerts += AlertChange.ProbeLost
        tick()

        val alert = alerts().single()
        assertEquals("Probe lost", alert.words(Notification.EXTRA_TITLE))
        assertEquals(listOf("Open"), alert.actions.map { it.title.toString() })

        link.alerts += AlertChange.ProbeLostWithdrawn
        tick()
        assertTrue(alerts().isEmpty())
    }

    @Test
    fun `cook ended - the ongoing notification follows the core cooling, the summary posted apart and once`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.stage = ENDED
        tick()

        val cooling = ongoing(service)
        assertEquals("Cooling", cooling.words(Notification.EXTRA_TITLE), "the dish cooling, not a second cook ended")
        assertEquals("52 °C, peak 70 °C", cooling.words(Notification.EXTRA_TEXT), "the core live, beside its peak")
        assertEquals(first.label, cooling.words(Notification.EXTRA_SUB_TEXT), "named, a single cook too")
        assertTrue(cooling.flags and Notification.FLAG_ONGOING_EVENT != 0, "still monitoring")

        val summary = assertNotNull(summary(first))
        assertEquals(CookNotifications.CHANNEL_ENDED, summary.channelId)
        assertEquals("Cook ended", summary.words(Notification.EXTRA_TITLE))
        assertEquals("65 °C reached in 27 min · peak core 70 °C", summary.words(Notification.EXTRA_TEXT))
        assertEquals(first.label, summary.words(Notification.EXTRA_SUB_TEXT))
        assertTrue(summary.flags and Notification.FLAG_ONGOING_EVENT == 0, "swiped away")
        assertTrue(summary.flags and Notification.FLAG_AUTO_CANCEL != 0, "a touch opens the app and clears it")
        assertTrue(summary.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0, "an update does not vibrate again")
        assertEquals("${first.address}/ENDED", NotificationCompat.WearableExtender(summary).dismissalId)
        assertEquals(first.address, with(MainActivity) { shadowOf(summary.contentIntent).savedIntent.cookAddress() }, "monitored, its cook screen")

        link.values = COOKING.copy(coreCelsius = 48f)
        tick()
        assertEquals("48 °C, peak 70 °C", ongoing(service).words(Notification.EXTRA_TEXT))
        assertSame(summary, summary(first), "posted once while the core cools")
    }

    @Test
    fun `cool-down with the probe unheard - the ongoing notification shows the summary, still cooling`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.stage = ENDED
        link.link = LinkView.Lost(lastHeardMillis = null)
        tick()

        val cooling = ongoing(service)
        assertEquals("Cooling", cooling.words(Notification.EXTRA_TITLE))
        assertEquals("65 °C reached in 27 min · peak core 70 °C", cooling.words(Notification.EXTRA_TEXT), "no core")
    }

    @Test
    fun `docked during the cool-down - only the summary stays, opening the app`() {
        endDocked(first)

        assertTrue(links.getValue(first.address).closed)
        val left = notifications().single()
        assertEquals(CookNotifications.CHANNEL_ENDED, left.channelId)
        assertEquals("Cook ended", left.words(Notification.EXTRA_TITLE))
        assertEquals("65 °C reached in 27 min · peak core 70 °C", left.words(Notification.EXTRA_TEXT))
        assertEquals(first.label, left.words(Notification.EXTRA_SUB_TEXT))
        assertTrue(left.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertNull(with(MainActivity) { shadowOf(left.contentIntent).savedIntent.cookAddress() }, "the probe has no cook screen any more")
    }

    @Test
    fun `a summary swiped away during the cool-down does not come back`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.stage = ENDED
        tick()

        context.getSystemService(NotificationManager::class.java).cancel(first.address, ProbeNotice.ENDED.id)
        tick()
        assertNull(summary(first), "not posted again while the core cools")

        link.ending = Ending.DOCKED
        tick()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue(notifications().isEmpty(), "nor once docked")
    }

    @Test
    fun `a new cook during the cool-down withdraws its summary`() {
        start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.stage = ENDED
        tick()
        assertNotNull(summary(first))

        cooking(link)
        tick()

        assertNull(summary(first))
    }

    @Test
    fun `the summary's channel vibrates, without a sound nor a heads-up`() {
        start(first)

        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CookNotifications.CHANNEL_ENDED)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
        assertTrue(channel.shouldVibrate(), "vibrates")
        assertNull(channel.sound, "silent")
    }

    @Test
    fun `cool-down over - the summary outlives monitoring, swiped away`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.stage = ENDED
        tick()

        link.ending = Ending.COOL_DOWN_OVER
        tick()

        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        val left = notifications().single()
        assertEquals("Cook ended", left.words(Notification.EXTRA_TITLE))
        assertEquals("65 °C reached in 27 min · peak core 70 °C", left.words(Notification.EXTRA_TEXT))
        assertTrue(left.flags and Notification.FLAG_ONGOING_EVENT == 0, "swiped away")
    }

    @Test
    fun `a new cook of a docked probe withdraws its summary, and only its own`() {
        endDocked(first)

        val restarted = start(second)
        assertEquals(listOf("Cook ended"), notifications().filter { it.channelId == CookNotifications.CHANNEL_ENDED }.map { it.words(Notification.EXTRA_TITLE) })

        restarted.get().onStartCommand(monitor(first), 0, 2)
        assertTrue(notifications().none { it.words(Notification.EXTRA_TITLE) == "Cook ended" })
    }

    @Test
    fun `got it silences the alert even once its probe is no longer monitored`() {
        start(first)
        links.getValue(first.address).alerts += AlertChange.TargetReached(65)
        tick()
        links.clear()

        Monitors.publish(emptyMap())

        gotIt(alerts().single())

        assertTrue(alerts().isEmpty())
    }

    @Test
    fun `got it once Android ended the process - kept for the service that resumes the probe`() {
        start(first)
        links.getValue(first.address).alerts += AlertChange.TargetReached(65)
        tick()
        killProcess()

        gotIt(alerts().single())

        assertTrue(alerts().isEmpty())
        assertTrue(MonitoredProbesFile(context).read().single().acknowledged)
        restart()
        assertTrue(links.getValue(first.address).acknowledged)
    }

    @Test
    fun `probe lost, then Android killed the service - the restarted one withdraws the alert`() {
        start(first)
        links.getValue(first.address).alerts += AlertChange.ProbeLost
        tick()
        assertEquals(listOf("Probe lost"), alerts().map { it.words(Notification.EXTRA_TITLE) })
        links.clear()

        restart()

        assertTrue(alerts().isEmpty())
    }

    @Test
    fun `target reached, then Android killed the service - the restarted one withdraws the alert`() {
        start(first)
        links.getValue(first.address).alerts += AlertChange.TargetReached(65)
        tick()
        assertEquals(1, alerts().size)
        links.clear()

        restart()

        assertTrue(alerts().isEmpty())
    }

    @Test
    fun `countdown - the minutes left and the time it ends, posted again as the minutes change`() {
        val service = start(first)
        val link = links.getValue(first.address)
        val endsAtMillis = SystemClock.elapsedRealtime() + 754_000
        link.stage = CookStage.Countdown(remainingSeconds = 12 * 60 + 34, endsAtMillis = endsAtMillis)
        link.values = COOKING
        tick()

        // The time shown is the clock plus the 13 min shown, not the core's end 26 s sooner.
        val shown = ongoing(service)
        assertEquals("13 min left · ready around ${timeOfDay(context)(endsAtMillis - 754_000 + 13 * 60_000)}", text(shown))
        assertNoTimeInHeader(shown)

        // The core's end settling by two seconds, its minutes the same, is not worth posting again.
        link.stage = CookStage.Countdown(remainingSeconds = 12 * 60 + 32, endsAtMillis = endsAtMillis - 2_000)
        tick()
        assertSame(shown, ongoing(service))

        link.stage = CookStage.Countdown(remainingSeconds = 11 * 60 + 50, endsAtMillis = SystemClock.elapsedRealtime() + 710_000)
        tick()
        assertTrue(text(ongoing(service)).startsWith("12 min left · ready around "), text(ongoing(service)))
    }

    @Test
    fun `long cook - the minutes left in hours and minutes`() {
        CookNotifications.canPromote = { true }
        val service = start(first)
        val link = links.getValue(first.address)
        link.stage = CookStage.Countdown(remainingSeconds = 64 * 60 + 10, endsAtMillis = SystemClock.elapsedRealtime() + 3_850_000)
        link.values = COOKING
        tick()

        val shown = ongoing(service)
        assertTrue(text(shown).startsWith("1 h 05 min left · ready around "), text(shown))
        assertEquals("1 h 05", NotificationCompat.getShortCriticalText(shown)?.replace('\u00A0', ' '))
    }

    @Test
    fun `one cook - its notification does not name its probe`() {
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()

        assertNull(ongoing(service).extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
    }

    @Test
    fun `a second cook - each notification names its probe, until one cook is left`() {
        val service = start(first)
        cooking(links.getValue(first.address))
        tick()
        service.get().onStartCommand(monitor(second), 0, 2)
        cooking(links.getValue(second.address))
        tick()

        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertEquals(first.label, ongoing(service).words(Notification.EXTRA_SUB_TEXT))
        assertEquals(second.label, manager.getNotification(FIRST_ONGOING + 1)?.words(Notification.EXTRA_SUB_TEXT))

        service.get().onStartCommand(command(MonitorService.ACTION_STOP, second.address), 0, 3)
        tick()

        assertNull(ongoing(service).extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        assertEquals("52 °C → 65 °C", ongoing(service).words(Notification.EXTRA_TITLE))
    }

    @Test
    fun `alerts and summary - bridged to a watch, dismissed there and here alike`() {
        endDocked(first)
        start(second)
        links.getValue(second.address).alerts += listOf(AlertChange.TargetReached(65), AlertChange.ProbeLost)
        tick()

        val shown = notifications().filter { it.channelId == CookNotifications.CHANNEL_ALERTS || it.flags and Notification.FLAG_ONGOING_EVENT == 0 }
        assertEquals(
            setOf("${first.address}/ENDED", "${second.address}/TARGET_REACHED", "${second.address}/PROBE_LOST"),
            shown.map { NotificationCompat.WearableExtender(it).dismissalId }.toSet(),
        )
        shown.forEach {
            assertTrue(it.flags and (Notification.FLAG_LOCAL_ONLY or Notification.FLAG_NO_CLEAR) == 0, "bridged, and cleared on the watch")
        }
    }

    @Test
    fun `notifications of a cook - each carries the logo's flame as its small icon`() {
        endDocked(first)
        val service = start(second)
        links.getValue(second.address).alerts += listOf(AlertChange.TargetReached(65), AlertChange.ProbeLost)
        tick()

        val shown = notifications() + ongoing(service)
        assertEquals(
            setOf("${first.address}/ENDED", "${second.address}/TARGET_REACHED", "${second.address}/PROBE_LOST"),
            shown.mapNotNull { NotificationCompat.WearableExtender(it).dismissalId }.toSet(),
            "the alerts and the summary, beside the ongoing notification",
        )
        shown.forEach { assertEquals(org.rotisseur.ui.R.drawable.ic_notification, it.smallIcon.resId, it.channelId) }
    }

    @Test
    fun `a touch on a cook's notification opens its cook screen, on the summary left the list, not again from Recents`() {
        endDocked(first)
        val service = start(second)
        links.getValue(second.address).alerts += listOf(AlertChange.TargetReached(65), AlertChange.ProbeLost)
        tick()

        val lost = alerts().single { it.words(Notification.EXTRA_TITLE) == "Probe lost" }
        val opened = listOf(ongoing(service).contentIntent) + alerts().map { it.contentIntent } +
            lost.actions.single { it.title.toString() == "Open" }.actionIntent
        opened.forEach {
            val intent = shadowOf(it).savedIntent
            assertEquals(MainActivity::class.java.name, intent.component?.className)
            assertEquals(second.address, with(MainActivity) { intent.cookAddress() })
        }
        val summary = notifications().single { it.words(Notification.EXTRA_TITLE) == "Cook ended" }
        assertNull(with(MainActivity) { shadowOf(summary.contentIntent).savedIntent.cookAddress() }, "the probe has no cook screen any more")
        val fromRecents = Intent(shadowOf(ongoing(service).contentIntent).savedIntent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(with(MainActivity) { fromRecents.cookAddress() }, "relaunched from Recents, the app shows what it would without the notification")
    }

    /** Taps "Got it" on [alert], on the phone or a watch. */
    private fun gotIt(alert: Notification) {
        val action = alert.actions.single { it.title.toString() == "Got it" }
        action.actionIntent.send()
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The command the app last sent its service, which Robolectric does not deliver itself. */
    private fun nextStartedService(): Intent = assertNotNull(shadowOf(context).nextStartedService)

    @Test
    fun `a service destroyed while monitoring leaves no alert nor progress behind`() {
        val service = start(first).get().apply { onStartCommand(monitor(second), 0, 2) }
        links.getValue(second.address).alerts += AlertChange.TargetReached(65)
        links.getValue(first.address).alerts += AlertChange.ProbeLost
        tick()
        assertEquals(2, alerts().size)

        service.onDestroy()

        assertTrue(notifications().isEmpty())
    }

    /** Has [probe] end its cook, then go back in its charger, leaving the cook's summary. */
    private fun endDocked(probe: MonitoredProbe) {
        start(probe)
        val link = links.getValue(probe.address)
        cooking(link)
        link.stage = ENDED
        tick()
        link.ending = Ending.DOCKED
        tick()
    }

    @Test
    fun `stop following after the cook ended leaves no summary`() {
        val service = start(first)
        val link = links.getValue(first.address)
        cooking(link)
        link.stage = ENDED
        tick()

        service.get().onStartCommand(command(MonitorService.ACTION_STOP, first.address), 0, 2)

        assertTrue(notifications().isEmpty())
    }

    /** Has [link] show the cook under way. */
    private fun cooking(link: FakeProbeLink) {
        link.stage = COUNTDOWN
        link.values = COOKING
    }

    private fun tick() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    private fun notifications(): List<Notification> =
        shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    private fun alerts() = notifications().filter { it.channelId == CookNotifications.CHANNEL_ALERTS }

    /** The summary of [probe]'s cook, as last handed to Android; null once withdrawn or swiped away. */
    private fun summary(probe: MonitoredProbe): Notification? =
        shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(probe.address, ProbeNotice.ENDED.id)

    /** The ongoing notification of the first probe monitored, as last handed to Android. */
    private fun ongoing(service: ServiceController<MonitorService>): Notification =
        shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(FIRST_ONGOING)
            ?: shadowOf(service.get()).lastForegroundNotification

    /** The classic ongoing notification: the cook's values, a classic progress bar, the details expanded. */
    private fun assertClassic(shown: Notification) {
        assertEquals("52 °C → 65 °C", shown.words(Notification.EXTRA_TITLE))
        assertTrue(text(shown).startsWith("13 min left · ready around "), text(shown))
        assertEquals(530, shown.extras.getInt(Notification.EXTRA_PROGRESS_MAX), "from 12 °C to 65 °C, in tenths")
        assertEquals(402, shown.extras.getInt(Notification.EXTRA_PROGRESS))
        val details = assertNotNull(shown.words(Notification.EXTRA_BIG_TEXT), "the expanded text")
        assertTrue("Ambient (probe) 162 °C" in details, details)
        assertTrue("Elapsed 18 min" in details, details)
        assertEquals(
            listOf(context.getString(org.rotisseur.ui.R.string.action_stop_following)),
            shown.actions.map { it.title.toString() },
        )
        assertTrue(shown.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertNoTimeInHeader(shown)
    }

    /** No chronometer and no time of day in the header, which would read as the time now. */
    private fun assertNoTimeInHeader(shown: Notification) {
        assertFalse(shown.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER), "a chronometer")
        assertFalse(shown.extras.getBoolean(Notification.EXTRA_SHOW_WHEN), "a time of day")
    }

    /** The Live Update's progress bar, as Android reads it back; null for any other style. */
    private fun progressStyle(notification: Notification): Notification.ProgressStyle? =
        Notification.Builder.recoverBuilder(context, notification).style as? Notification.ProgressStyle

    /** The collapsed notification's line of text. */
    private fun text(notification: Notification): String = notification.words(Notification.EXTRA_TEXT).orEmpty().lines().first()

    /** What the expanded notification shows below its title. */
    private fun expanded(notification: Notification): String =
        notification.words(Notification.EXTRA_BIG_TEXT) ?: notification.words(Notification.EXTRA_TEXT).orEmpty()

    /** A text of the notification, its no-break spaces, before a unit, read as spaces. */
    private fun Notification.words(key: String): String? = extras.getCharSequence(key)?.toString()?.replace('\u00A0', ' ')

    private fun bluetoothState(state: Int) =
        Intent(BluetoothAdapter.ACTION_STATE_CHANGED).putExtra(BluetoothAdapter.EXTRA_STATE, state)

    private fun start(probe: MonitoredProbe): ServiceController<MonitorService> =
        Robolectric.buildService(MonitorService::class.java, monitor(probe)).create().startCommand(0, 1)

    private fun monitor(probe: MonitoredProbe) = Intent(context, MonitorService::class.java)
        .setAction(MonitorService.ACTION_MONITOR)
        .putExtra(MonitorService.EXTRA_ADDRESS, probe.address)
        .putExtra(MonitorService.EXTRA_LABEL, probe.label)
        .putExtra(MonitorService.EXTRA_DRIVER, probe.driverKey)

    private fun command(action: String, address: String) = Intent(context, MonitorService::class.java)
        .setAction(action)
        .putExtra(MonitorService.EXTRA_ADDRESS, address)
}
