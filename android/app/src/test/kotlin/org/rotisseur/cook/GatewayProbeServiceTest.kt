// `cook-monitoring › Monitoring through a gateway` and `Monitoring starts on its own`, on Android's
// side: a probe saved through a gateway is held by the same foreground service as the others, needs
// no Bluetooth, and starts only when the person opens it. `cook-alerts › Probe lost through a
// gateway` too: the words of E7 name the link that broke. What its stream says is tested in
// `:monitoring`.
package org.rotisseur.cook

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.rotisseur.monitoring.AlertChange
import org.rotisseur.monitoring.CookStage
import org.rotisseur.monitoring.CookValues
import org.rotisseur.monitoring.Ending
import org.rotisseur.monitoring.LinkView
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.StreamState
import org.rotisseur.system.KeptProbe
import org.rotisseur.system.LOCAL_NETWORK_SDK
import org.rotisseur.system.MIN_SDK
import org.rotisseur.system.MonitoredProbesFile
import org.rotisseur.system.RECENT_SDK
import org.rotisseur.system.madeUpAddress

private val throughGateway = MonitoredProbe("gateway:kitchen-gateway/", "Thermomix Sensor", "thermomix-sensor")
private val overBluetooth = MonitoredProbe(madeUpAddress(1), "Thermomix Sensor (2)", "thermomix-sensor")

/** A link that follows nothing: only what the service does with it matters here. */
private class IdleLink(override val probe: MonitoredProbe) : ProbeLink {
    var wakes = 0
    var stream: StreamState? = null
    val alerts = mutableListOf<AlertChange>()
    private var ending: Ending? = null

    override fun start() = Unit
    override fun tick(atMillis: Long) = Unit
    override fun state(atMillis: Long) = MonitorState(
        CookStage.NoCook,
        LinkView.Heard,
        CookValues(null, null, null, null, null, null),
        phoneSignal = null,
        probeSignal = null,
        ended = ending,
        stream = stream,
    )

    override fun takeAlerts(): List<AlertChange> = alerts.toList().also { alerts.clear() }
    override fun acknowledge() = Unit
    override fun retry() = Unit
    override fun bluetoothOn() = Unit
    override fun wake() {
        wakes++
    }

    override fun stop(ending: Ending) {
        this.ending = ending
    }

    override fun close() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class GatewayProbeServiceTest {
    private val context = RuntimeEnvironment.getApplication()
    private val links = mutableMapOf<String, IdleLink>()
    private val original = MonitorService.factory

    /** Bluetooth never granted: a person who only follows probes through a gateway has no use for it. */
    @BeforeTest
    fun withoutBluetooth() {
        MonitorService.factory = ProbeLinkFactory { _, kept -> IdleLink(kept.probe).also { links[kept.probe.address] = it } }
        shadowOf(context).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        shadowOf(context).grantPermissions(
            Manifest.permission.POST_NOTIFICATIONS,
            "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
    }

    @AfterTest
    fun realLinks() {
        MonitorService.factory = original
        Monitors.publish(emptyMap())
    }

    @Test
    fun `a gateway's probe opened without Bluetooth is held by the connected-device service`() {
        assertTrue(MonitorService.monitor(context, throughGateway))
        val service = started()

        assertEquals(setOf(throughGateway.address), links.keys)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE, service.get().foregroundServiceType)
        assertFalse(shadowOf(service.get()).isForegroundStopped)
    }

    @Test
    fun `a probe over Bluetooth still needs its permission`() {
        assertFalse(MonitorService.monitor(context, overBluetooth))

        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    @Config(sdk = [LOCAL_NETWORK_SDK])
    fun `the local network refused, nothing starts until it is allowed`() {
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        assertFalse(MonitorService.monitor(context, throughGateway))
        assertNull(shadowOf(context).nextStartedService)

        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        assertTrue(MonitorService.monitor(context, throughGateway))
    }

    @Test
    fun `the probe opened again wakes its link`() {
        MonitorService.monitor(context, throughGateway)
        val service = started()

        MonitorService.monitor(context, throughGateway)
        service.get().onStartCommand(assertNotNull(shadowOf(context).nextStartedService), 0, 2)

        assertEquals(1, links.getValue(throughGateway.address).wakes)
    }

    @Test
    fun `killed during a cook, the service follows the gateway's probe again, and only that one without Bluetooth`() {
        val file = MonitoredProbesFile(context)
        file.keep(KeptProbe(overBluetooth, acknowledged = false))
        file.keep(KeptProbe(throughGateway, acknowledged = false))

        MonitorService.resume(context)
        started()

        assertEquals(setOf(throughGateway.address), links.keys)
        // The other stays on disk, for when its permission is back.
        assertEquals(setOf(overBluetooth, throughGateway), file.read().map(KeptProbe::probe).toSet())
    }

    @Test
    fun `probe saved through a gateway`() {
        // Ended by the person away from its charger, as a Bluetooth probe that would wait to be back
        // in it: this one waits for nothing but the person.
        MonitorService.monitor(context, throughGateway)
        started()
        MonitorService.stop(context, throughGateway.address)
        command()
        tick()
        assertEquals(emptySet(), Monitors.probes.value.keys)
        assertFalse(context.getSharedPreferences("ended-probes", Context.MODE_PRIVATE).contains(throughGateway.address.uppercase()))

        // The app's process starts again, as it does when a charger appears.
        MonitorService.resume(context)

        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun `gateway unreachable, then reached again - the alert names the gateway, then is withdrawn`() {
        val link = followed()
        link.stream = StreamState.CLOSED
        link.alerts += AlertChange.ProbeLost
        tick()
        assertEquals("Gateway unreachable" to "Rotisseur keeps trying to reach it.", alert())

        link.stream = StreamState.OPEN
        link.alerts += AlertChange.ProbeLostWithdrawn
        tick()
        assertNull(alert())
    }

    @Test
    fun `gateway hears nothing from the probe - the alert says to bring the gateway closer`() {
        val link = followed()
        link.stream = StreamState.OPEN
        link.alerts += AlertChange.ProbeLost
        tick()

        assertEquals(
            "Probe lost" to "The gateway hears nothing from the probe. Bring the gateway closer to the charger.",
            alert(),
        )
    }

    @Test
    fun `password refused - the alert does not say that Rotisseur keeps trying`() {
        val link = followed()
        link.stream = StreamState.PASSWORD_REFUSED
        link.alerts += AlertChange.ProbeLost
        tick()

        assertEquals("Gateway unreachable" to "The gateway no longer accepts the password kept on this phone.", alert())
    }

    @Test
    fun `another link breaks while the alert is out - it names that one, without ringing again`() {
        val link = followed()
        link.stream = StreamState.OPEN
        link.alerts += AlertChange.ProbeLost
        tick()
        assertEquals("Probe lost", alert()?.first)
        assertFalse(rungOnce())

        link.stream = StreamState.CLOSED
        tick()
        assertEquals("Gateway unreachable" to "Rotisseur keeps trying to reach it.", alert())
        assertTrue(rungOnce())

        // Swiped away, it stays away.
        manager.cancel(throughGateway.address, ProbeNotice.PROBE_LOST.id)
        link.stream = StreamState.PASSWORD_REFUSED
        tick()
        assertNull(alert())
    }

    /** The link of the gateway's probe, its service running. */
    private fun followed(): IdleLink {
        MonitorService.monitor(context, throughGateway)
        started()
        return links.getValue(throughGateway.address)
    }

    /** The title and text of the alert E7 out for the gateway's probe, if any. */
    private fun alert(): Pair<String, String>? = lost()?.extras
        ?.let { it.getCharSequence(Notification.EXTRA_TITLE).toString() to it.getCharSequence(Notification.EXTRA_TEXT).toString() }

    /** Whether the alert out keeps quiet when posted over itself. */
    private fun rungOnce(): Boolean = assertNotNull(lost()).flags and Notification.FLAG_ONLY_ALERT_ONCE != 0

    private fun lost(): Notification? = shadowOf(manager).getNotification(throughGateway.address, ProbeNotice.PROBE_LOST.id)

    private val manager get() = context.getSystemService(NotificationManager::class.java)

    private lateinit var service: ServiceController<MonitorService>

    /** Runs the service that the app asked Android to start. */
    private fun started(): ServiceController<MonitorService> {
        val intent = assertNotNull(shadowOf(context).nextStartedService)
        service = Robolectric.buildService(MonitorService::class.java, intent).create().startCommand(0, 1)
        return service
    }

    /** Hands the running service the command that the app sent it. */
    private fun command() {
        val intent: Intent = assertNotNull(shadowOf(context).nextStartedService)
        service.get().onStartCommand(intent, 0, 2)
    }

    private fun tick() = shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
}
