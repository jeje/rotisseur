// `cook-monitoring` › Background monitoring and Docking ends monitoring, on Android: the service runs
// in the foreground while a probe is monitored, with a notification that names it, and stops, its
// notification gone, once monitoring ends; and Monitoring survives the app's process: a service
// Android killed comes back with its probes, and so do they when the app's process starts or a
// watched probe's charger appears. Its links are fakes: these tests load no core.
package org.rotisseur.cook

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Intent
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
import org.rotisseur.RotisseurApplication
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
import uniffi.rotisseur_uniffi.BindingException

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

    override fun acknowledge() = Unit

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
        Monitors.publish(emptyMap())
        Monitors.dockedShown()
    }

    @Test
    fun `a monitored probe keeps the service in the foreground, its notification naming it`() {
        val service = start(first)

        val shadow = shadowOf(service.get())
        assertEquals(first.label, shadow.lastForegroundNotification.extras.getString("android.title"))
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

        val titles = shadowOf(notifications).allNotifications.map { it.extras.getString("android.title") }
        assertTrue(second.label in titles, "notifications: $titles")

        service.get().onStartCommand(command(MonitorService.ACTION_DONE, first.address), 0, 3)

        val shadow = shadowOf(service.get())
        assertFalse(shadow.isStoppedBySelf)
        assertEquals(second.label, shadow.lastForegroundNotification.extras.getString("android.title"))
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
        assertEquals(first.label, shadowOf(restarted.get()).lastForegroundNotification.extras.getString("android.title"))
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
        assertEquals(first.label, shadowOf(resumed.get()).lastForegroundNotification.extras.getString("android.title"))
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
