// Which stream each monitored probe reads (`cook-monitoring` › Monitoring through a gateway, Reconnection to a
// gateway), against saved probes in real files, and streams, a browser, a network and a clock of memory.
package org.rotisseur.monitoring

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.rotisseur.pairing.FakeBrowser
import org.rotisseur.pairing.FakeCipher
import org.rotisseur.pairing.FakeStreams
import org.rotisseur.pairing.FoundGateway
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayCredentials
import org.rotisseur.pairing.GatewayPasswords
import org.rotisseur.pairing.GatewayProbeStore
import org.rotisseur.pairing.SavedGatewayProbe
import org.rotisseur.pairing.SavedGatewayProbes
import org.rotisseur.pairing.SavedGatewayProbesSerializer
import org.rotisseur.pairing.SealedPasswordsSerializer
import org.rotisseur.pairing.StreamEnd
import org.rotisseur.pairing.event
import uniffi.rotisseur_uniffi.GatewayProbe

@OptIn(ExperimentalCoroutinesApi::class)
class GatewayStreamsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var now = START
    private val opener = FakeStreams()
    private val browser = FakeBrowser()
    private val network = FakeNetwork()

    @Test
    fun `two probes on one gateway - one stream, open until the last one is left`() = runTest {
        val store = store()
        val (first, second) = store.saved(FIRST, SECOND)
        val gateways = gateways(store)
        val monitors = listOf(monitor(), monitor())
        val one = gateways.follow(first.key, monitors[0]).also { runCurrent() }
        val two = gateways.follow(second.key, monitors[1]).also { runCurrent() }

        assertEquals(1, opener.open.size)
        opener.opened.last().answer(listing(device = null, core = 40.0) + listing(device = "Second probe", core = 50.0))
        assertEquals(listOf<Float?>(40f, 50f), monitors.map { it.state(now).values.coreCelsius })

        one.close()
        opener.opened.last().send(listing(device = "Second probe", core = 51.0))
        assertEquals(51f, monitors[1].state(now).values.coreCelsius)
        two.close()
        assertEquals(0, opener.open.size)
        assertEquals(0, network.watched)
    }

    @Test
    fun `phone back on the Wi-Fi - the stream is asked for at once`() = runTest {
        val store = store()
        val (probe) = store.saved(FIRST)
        val monitor = monitor()
        val followed = gateways(store).follow(probe.key, monitor).also { runCurrent() }
        opener.opened.last().answer(listing(device = null, core = 40.0))

        // The phone loses the network for three minutes: each attempt fails at once.
        opener.opened.last().end(StreamEnd.UNREACHABLE)
        repeat(180) {
            now += 1000
            followed.tick(now)
            monitor.tick(now)
            opener.open.forEach { it.end(StreamEnd.UNREACHABLE) }
        }
        assertEquals(StreamState.CLOSED, monitor.state(now).stream)
        val asked = opener.opened.size

        network.join()
        assertEquals(asked + 1, opener.opened.size)
        opener.opened.last().answer(listing(device = null, core = 48.0))
        val state = monitor.state(now)
        assertEquals(StreamState.OPEN, state.stream)
        assertEquals(48f, state.values.coreCelsius)
    }

    @Test
    fun `password refused during a cook - asked again only with what the person entered`() = runTest {
        val store = store()
        val (probe) = store.saved(FIRST, credentials = GatewayCredentials("rotisseur", "first password"))
        val monitor = monitor()
        val followed = gateways(store).follow(probe.key, monitor).also { runCurrent() }
        assertEquals(GatewayCredentials("rotisseur", "first password"), opener.opened.last().credentials)
        opener.opened.last().answer(listing(device = null, core = 40.0))

        opener.opened.last().end(StreamEnd.CLOSED)
        now += 1000
        followed.tick(now)
        opener.opened.last().end(StreamEnd.PASSWORD_REFUSED)
        val asked = opener.opened.size
        repeat(120) {
            now += 1000
            followed.tick(now)
            monitor.tick(now)
        }
        network.join()
        assertEquals(asked, opener.opened.size)
        assertEquals(StreamState.PASSWORD_REFUSED, monitor.state(now).stream)
        assertNull(monitor.state(now).ended)

        store.keepCredentials(probe, GatewayCredentials("rotisseur", "second password"))
        followed.enterAgain()
        runCurrent()
        assertEquals(asked + 1, opener.opened.size)
        assertEquals(GatewayCredentials("rotisseur", "second password"), opener.opened.last().credentials)
        assertEquals(StreamState.CLOSED, monitor.state(now).stream)
        opener.opened.last().answer(listing(device = null, core = 41.0))
        assertEquals(StreamState.OPEN, monitor.state(now).stream)
    }

    @Test
    fun `gateway back at another address - saved for the next cook`() = runTest {
        val store = store()
        val (probe) = store.saved(FIRST)
        gateways(store).follow(probe.key, monitor())
        runCurrent()
        opener.opened.last().end(StreamEnd.UNREACHABLE)
        browser.announce("rotisseur-gateway", ELSEWHERE)
        runCurrent()
        assertEquals(ELSEWHERE, opener.opened.last().address)
        assertEquals(ELSEWHERE, store.probes.first().single().address)
    }

    @Test
    fun `probe heard - its row tells when it was last followed`() = runTest {
        val store = store()
        val (probe) = store.saved(FIRST)
        val monitor = monitor()
        val followed = gateways(store).follow(probe.key, monitor).also { runCurrent() }
        followed.tick(now)
        runCurrent()
        assertNull(store.probes.first().single().lastFollowedMillis)

        opener.opened.last().answer(listing(device = null, core = 40.0))
        followed.tick(now)
        runCurrent()
        assertEquals(NOON, store.probes.first().single().lastFollowedMillis)
    }

    @Test
    fun `probe left before its gateway is known - nothing is asked for`() = runTest {
        val store = store()
        val (probe) = store.saved(FIRST)
        gateways(store).follow(probe.key, monitor()).close()
        runCurrent()
        assertEquals(0, opener.opened.size)
        assertEquals(0, network.watched)
    }

    @Test
    fun `phone full or its storage unreadable - the cook goes on, and its probe is read again`() = runTest {
        val storage = FaultyStorage(DataStoreFactory.create(SavedGatewayProbesSerializer, scope = backgroundScope) { file() })
        val store = store(storage)
        val (probe) = store.saved(FIRST)
        val monitor = monitor()
        storage.broken = true
        val followed = gateways(store).follow(probe.key, monitor).also { runCurrent() }
        followed.tick(now)
        runCurrent()
        assertEquals(0, opener.opened.size)
        assertNull(monitor.state(now).ended)

        storage.broken = false
        followed.tick(now)
        runCurrent()
        opener.opened.single().answer(listing(device = null, core = 40.0))

        // Neither when the probe was heard nor the gateway's new address can be written.
        storage.broken = true
        followed.tick(now)
        opener.opened.last().end(StreamEnd.UNREACHABLE)
        browser.announce("rotisseur-gateway", ELSEWHERE)
        runCurrent()
        opener.opened.last().answer(listing(device = null, core = 45.0))
        assertEquals(45f, monitor.state(now).values.coreCelsius)
    }

    @Test
    fun `probe no longer saved - its monitoring ends`() = runTest {
        val store = store()
        val (probe) = store.saved(FIRST)
        store.forget(probe)
        val monitor = monitor()
        gateways(store).follow(probe.key, monitor)
        runCurrent()
        assertEquals(Ending.STOPPED, monitor.state(now).ended)
        assertEquals(0, opener.opened.size)
    }

    private fun monitor() = CookMonitor(SENSOR, throughGateway = true)

    private fun TestScope.gateways(store: GatewayProbeStore) =
        GatewayStreams(store, opener, browser, network, backgroundScope, { now }, { NOON })

    private fun file() = File(folder.root, "gateway-probes.json")

    private fun TestScope.store(
        probes: DataStore<SavedGatewayProbes> =
            DataStoreFactory.create(SavedGatewayProbesSerializer, scope = backgroundScope) { file() },
    ): GatewayProbeStore {
        val passwords = DataStoreFactory.create(SealedPasswordsSerializer, scope = backgroundScope) {
            File(folder.root, "gateway-passwords.json")
        }
        return GatewayProbeStore(probes, GatewayPasswords(passwords, FakeCipher()))
    }

    private suspend fun GatewayProbeStore.saved(
        vararg devices: GatewayProbe,
        credentials: GatewayCredentials? = null,
    ): List<SavedGatewayProbe> {
        val gateway = FoundGateway(ADDRESS, "rotisseur-gateway", credentials, name = "Rotisseur gateway")
        devices.forEach { save(gateway, it) }
        return probes.first()
    }

    /** What a gateway lists of [device]'s probe during a cook, at [core]. */
    private fun listing(device: String?, core: Double): String = listOf(
        entity(device, "sensor", "Core temperature", "$core"),
        entity(device, "sensor", "Target temperature", "65"),
        entity(device, "text_sensor", "Cook state", "\"cooking\""),
        entity(device, "text_sensor", "Link state", "\"connected\""),
        entity(device, "text_sensor", "Driver", "\"$SENSOR\""),
    ).joinToString("")

    private fun entity(device: String?, domain: String, name: String, value: String): String {
        val path = listOfNotNull(domain, device, name).joinToString("/")
        val owner = device?.let { ""","device":"$it"""" }.orEmpty()
        val state = value.trim('"')
        return event("state", """{"id":"$path","domain":"$domain","name":"$name"$owner,"value":$value,"state":"$state"}""")
    }

    /** [kept] on a phone that fails to read and write it at the test's word. */
    private class FaultyStorage(private val kept: DataStore<SavedGatewayProbes>) : DataStore<SavedGatewayProbes> {
        var broken = false
        override val data = kept.data.onStart { check() }

        override suspend fun updateData(transform: suspend (SavedGatewayProbes) -> SavedGatewayProbes): SavedGatewayProbes {
            check()
            return kept.updateData(transform)
        }

        private fun check() {
            if (broken) throw IOException("No space left on device")
        }
    }

    /** A phone whose network comes and goes at the test's word. */
    private class FakeNetwork : NetworkWatch {
        private val watches = mutableListOf<() -> Unit>()
        val watched: Int
            get() = watches.size

        fun join() = watches.toList().forEach { it() }

        override fun watch(onBack: () -> Unit): AutoCloseable {
            watches += onBack
            return AutoCloseable { watches -= onBack }
        }
    }

    private companion object {
        const val START = 1_000_000L
        const val NOON = 1_800_014_400_000
        val ADDRESS = GatewayAddress("169.254.7.40")
        val ELSEWHERE = GatewayAddress("169.254.7.41")
        val FIRST = GatewayProbe(device = null, driverKey = SENSOR)
        val SECOND = GatewayProbe(device = "Second probe", driverKey = SENSOR)
    }
}
