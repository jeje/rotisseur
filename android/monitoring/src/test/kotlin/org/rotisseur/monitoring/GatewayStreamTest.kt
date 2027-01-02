// The `cook-monitoring › Reconnection to a gateway` scenarios, and the gateways found again at another
// address (`gateway-pairing › Saved gateway probes`), on a JDK with a test clock and no socket.
package org.rotisseur.monitoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.rotisseur.pairing.FakeBrowser
import org.rotisseur.pairing.FakeStreams
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.GatewayBrowser
import org.rotisseur.pairing.GatewayCredentials
import org.rotisseur.pairing.ServiceListener
import org.rotisseur.pairing.StreamEnd
import org.rotisseur.pairing.event

class GatewayStreamTest {
    private var now = START
    private val streams = FakeStreams()
    private val browser = FakeBrowser()
    private val moved = mutableListOf<GatewayAddress>()

    private fun gateway(credentials: GatewayCredentials? = null, address: GatewayAddress = ADDRESS) =
        GatewayStream(address, NAME, credentials, streams, browser, { now }, moved::add)

    private fun monitor() = CookMonitor(SENSOR, throughGateway = true)

    /** What a gateway lists of a probe in its charger. */
    private fun docked(): String = listOf(
        """{"id":"text_sensor/Link state","domain":"text_sensor","name":"Link state","value":"docked","state":"docked"}""",
        """{"id":"text_sensor/Driver","domain":"text_sensor","name":"Driver","value":"$SENSOR","state":"$SENSOR"}""",
    ).joinToString("") { event("state", it) }

    /** What a gateway lists on a new stream during a cook at [core]. */
    private fun listing(core: Double): String = listOf(
        """{"id":"sensor/Core temperature","domain":"sensor","name":"Core temperature","value":$core,"state":"$core °C"}""",
        """{"id":"sensor/Target temperature","domain":"sensor","name":"Target temperature","value":65,"state":"65.0 °C"}""",
        """{"id":"text_sensor/Cook state","domain":"text_sensor","name":"Cook state","value":"cooking","state":"cooking"}""",
        """{"id":"text_sensor/Link state","domain":"text_sensor","name":"Link state","value":"connected","state":"connected"}""",
        """{"id":"text_sensor/Driver","domain":"text_sensor","name":"Driver","value":"$SENSOR","state":"$SENSOR"}""",
    ).joinToString("") { event("state", it) }

    /** Lets [seconds] go by on the app's timer; each stream asked for then ends with [end]. */
    private fun GatewayStream.wait(seconds: Int, monitor: CookMonitor, end: StreamEnd? = null): List<Long> {
        val from = now
        val asked = mutableListOf<Long>()
        repeat(seconds) {
            now += 1000
            val before = streams.opened.size
            tick(now)
            monitor.tick(now)
            if (streams.opened.size > before) {
                asked += (now - from) / 1000
                end?.let(streams.opened.last()::end)
            }
        }
        return asked
    }

    @Test
    fun `stream closed during a cook - asked again at 1, 3, 8, 18 and 48 s, then the current values`() {
        val monitor = monitor()
        val gateway = gateway().apply { follow(device = null, monitor) }
        streams.opened.last().answer(listing(core = 40.0))

        // The gateway's web server closes the stream, then refuses connections for 20 s.
        streams.opened.last().end(StreamEnd.CLOSED)
        assertEquals(StreamState.CLOSED, monitor.state(now).stream)
        assertEquals(listOf(1L, 3, 8, 18), gateway.wait(20, monitor, StreamEnd.UNREACHABLE))
        assertEquals(listOf(28L), gateway.wait(28, monitor))

        streams.opened.last().answer(listing(core = 42.5))
        val state = monitor.state(now)
        assertEquals(StreamState.OPEN, state.stream)
        assertEquals(42.5f, state.values.coreCelsius)
        assertEquals(1, streams.open.size)
    }

    @Test
    fun `a gateway that stays out of reach - asked every 30 s from then on`() {
        val monitor = monitor()
        val gateway = gateway().apply { follow(device = null, monitor) }
        streams.opened.last().end(StreamEnd.UNREACHABLE)
        assertEquals(listOf(1L, 3, 8, 18, 48, 78, 108, 138), gateway.wait(140, monitor, StreamEnd.UNREACHABLE))
    }

    @Test
    fun `network back - the stream is asked for at once`() {
        val monitor = monitor()
        val gateway = gateway().apply { follow(device = null, monitor) }
        streams.opened.last().answer(listing(core = 40.0))
        streams.opened.last().end(StreamEnd.CLOSED)
        gateway.wait(25, monitor, StreamEnd.UNREACHABLE)
        val asked = streams.opened.size

        gateway.networkBack()
        assertEquals(asked + 1, streams.opened.size)
        streams.opened.last().answer(listing(core = 43.0))
        assertEquals(43.0f, monitor.state(now).values.coreCelsius)

        // A stream that is open stays as it is.
        gateway.networkBack()
        assertEquals(asked + 1, streams.opened.size)
    }

    @Test
    fun `password refused during a cook - no more requests, and the cook stays monitored`() {
        val monitor = monitor()
        val gateway = gateway(OLD_PASSWORD).apply { follow(device = null, monitor) }
        streams.opened.last().answer(listing(core = 40.0))
        streams.opened.last().end(StreamEnd.CLOSED)
        assertEquals(listOf(1L), gateway.wait(120, monitor, StreamEnd.PASSWORD_REFUSED))
        gateway.networkBack()
        assertEquals(2, streams.opened.size)
        val refused = monitor.state(now)
        assertEquals(StreamState.PASSWORD_REFUSED, refused.stream)
        assertNull(refused.ended)

        gateway.enter(NEW_PASSWORD)
        assertEquals(NEW_PASSWORD, streams.opened.last().credentials)
        streams.opened.last().answer(listing(core = 44.0))
        val state = monitor.state(now)
        assertEquals(StreamState.OPEN, state.stream)
        assertEquals(44.0f, state.values.coreCelsius)
    }

    @Test
    fun `password refused and left so for an hour - the cook still waits for the person`() {
        val monitor = monitor()
        val gateway = gateway(OLD_PASSWORD).apply { follow(device = null, monitor) }
        streams.opened.last().answer(listing(core = 40.0))
        streams.opened.last().end(StreamEnd.PASSWORD_REFUSED)
        gateway.wait(3600, monitor)
        assertNull(monitor.state(now).ended)
    }

    @Test
    fun `former address told first - looked for afresh, and followed at the new one`() {
        // As on Android 13 and earlier: each search tells one address, the first time the one the phone remembers.
        val told = mutableListOf(ADDRESS, ELSEWHERE)
        val once = object : GatewayBrowser {
            override fun browse(listener: ServiceListener) = AutoCloseable {}

            override fun locate(name: String, located: (GatewayAddress) -> Unit): AutoCloseable {
                told.removeFirstOrNull()?.let(located)
                return AutoCloseable {}
            }
        }
        val monitor = monitor()
        val gateway = GatewayStream(ADDRESS, NAME, null, streams, once, { now }, moved::add)
        gateway.follow(device = null, monitor)
        streams.opened.last().end(StreamEnd.UNREACHABLE)
        gateway.wait(20, monitor, StreamEnd.UNREACHABLE)
        assertEquals(listOf(ELSEWHERE), moved)
        assertEquals(ELSEWHERE, gateway.address)
    }

    @Test
    fun `probe opened in its charger - waited for, then followed until it is back in it`() {
        val monitor = monitor()
        gateway().follow(device = null, monitor)
        streams.opened.last().answer(docked())
        assertNull(monitor.ended)
        assertEquals(LinkView.Unheard(lastHeardMillis = null), monitor.state(now).link)

        streams.opened.last().answer(listing(core = 20.0))
        assertEquals(LinkView.Heard, monitor.state(now).link)

        streams.opened.last().answer(docked())
        assertEquals(Ending.DOCKED, monitor.ended)
    }

    @Test
    fun `cook restored, its probe back in its charger meanwhile - monitoring ends`() {
        val monitor = CookMonitor(SENSOR, startCoreCelsius = 20f, throughGateway = true)
        gateway().follow(device = null, monitor)
        streams.opened.last().answer(docked())

        assertEquals(Ending.DOCKED, monitor.ended)
    }

    @Test
    fun `gateway back at another address - followed at the new one`() {
        val monitor = monitor()
        val gateway = gateway().apply { follow(device = null, monitor) }
        streams.opened.last().end(StreamEnd.UNREACHABLE)
        browser.announce(NAME, ELSEWHERE)
        assertEquals(listOf(ELSEWHERE), moved)
        assertEquals(ELSEWHERE, gateway.address)
        assertEquals(ELSEWHERE, streams.open.single().address)

        streams.opened.last().answer(listing(core = 40.0))
        assertEquals(40.0f, monitor.state(now).values.coreCelsius)
        assertTrue(!browser.busy, "the app still looks for a gateway it follows")
    }

    @Test
    fun `a probe followed on a stream already open - one stream at a time, and both probes' values`() {
        val own = monitor()
        val second = monitor()
        val gateway = gateway().apply { follow(device = null, own) }
        streams.opened.last().answer(listing(core = 40.0))
        gateway.follow(device = "Second probe", second)
        assertEquals(1, streams.open.size)
        streams.opened.last().answer(
            listing(core = 41.0) + listing(core = 20.0)
                .replace("sensor/", "sensor/Second probe/")
                .replace("\"value\"", "\"device\":\"Second probe\",\"value\""),
        )
        assertEquals(41.0f, own.state(now).values.coreCelsius)
        assertEquals(20.0f, second.state(now).values.coreCelsius)
    }

    @Test
    fun `the last probe left - the stream closes and nothing is asked for again`() {
        val own = monitor()
        val gateway = gateway()
        val following = listOf(gateway.follow(device = null, own), gateway.follow("Second probe", monitor()))
        streams.opened.last().end(StreamEnd.UNREACHABLE)
        following.first().close()
        assertEquals(listOf(1L), gateway.wait(1, own))
        following.last().close()
        assertEquals(0, streams.open.size)
        assertTrue(!browser.busy, "the app still looks for a gateway it has left")
        assertEquals(emptyList(), gateway.wait(60, own))
        gateway.networkBack()
        assertEquals(0, streams.open.size)
    }

    private companion object {
        /** Any time on the phone's clock. */
        const val START = 1_000_000L
        const val NAME = "rotisseur-gateway"
        val ADDRESS = GatewayAddress("169.254.7.20")
        val ELSEWHERE = GatewayAddress("169.254.7.31")
        val OLD_PASSWORD = GatewayCredentials("cook", "old password")
        val NEW_PASSWORD = GatewayCredentials("cook", "new password")
    }
}
