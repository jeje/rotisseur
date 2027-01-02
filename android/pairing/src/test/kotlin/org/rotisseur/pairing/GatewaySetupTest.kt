// gateway-pairing › Local network permission, Gateways found on the local network and Gateway by its address: what the
// gateway screens say, with announcements, streams and a clock that the tests drive.
package org.rotisseur.pairing

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class GatewaySetupTest {
    private val browser = FakeBrowser()
    private val streams = FakeStreams()
    private var now = 1_000L
    private val setup = GatewaySetup(browser, streams) { now }

    private val state get() = setup.state.value

    @AfterTest
    fun close() = setup.close()

    private fun after(millis: Long) {
        now += millis
        setup.tick()
    }

    @Test
    fun `Permission refused`() {
        setup.show(permitted = false)
        browser.announce("gateway", GATEWAY)
        setup.connect(GATEWAY)
        after(60_000)

        assertEquals(GatewaySearchPhase.BLOCKED, state.phase)
        assertEquals(0, browser.browsed)
        assertTrue(streams.opened.isEmpty())
        assertNull(state.chosen)
    }

    @Test
    fun `permission granted later starts the search`() {
        setup.show(permitted = false)
        setup.show(permitted = true)

        assertEquals(GatewaySearchPhase.SEARCHING, state.phase)
        assertEquals(1, browser.browsed)
    }

    @Test
    fun `Gateway and device without a web server`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        browser.announce("air-sensor", address = null)
        assertTrue(state.gateways.isEmpty(), "listed before its web server has answered")

        streams.open.single().answer(GREETING)
        after(3_000)

        assertEquals(listOf("Rotisseur gateway"), state.gateways.map(FoundGateway::label))
        assertEquals(listOf("air-sensor"), state.webServersOff)
    }

    @Test
    fun `Nothing found`() {
        setup.show(permitted = true)
        after(14_999)
        assertEquals(GatewaySearchPhase.SEARCHING, state.phase)
        assertFalse(state.nothingFound)

        after(1)
        assertEquals(GatewaySearchPhase.SETTLED, state.phase)
        assertTrue(state.nothingFound)
    }

    @Test
    fun `gateway found after the search has settled`() {
        setup.show(permitted = true)
        after(20_000)
        browser.announce("gateway", GATEWAY)
        streams.open.single().answer(GREETING)

        assertFalse(state.nothingFound)
        assertEquals(1, state.gateways.size)
    }

    @Test
    fun `web server that is no ESPHome device is left alone`() {
        setup.show(permitted = true)
        browser.announceWebServer("printer")
        after(15_000)

        assertTrue(streams.opened.isEmpty())
        assertTrue(state.nothingFound)
    }

    @Test
    fun `web server announced late is not off`() {
        setup.show(permitted = true)
        browser.announce("gateway", address = null)
        after(3_000)
        assertEquals(listOf("gateway"), state.webServersOff)

        browser.announce("gateway", GATEWAY)
        assertTrue(state.webServersOff.isEmpty())
    }

    @Test
    fun `gateway with a password is listed with its lock`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().end(StreamEnd.PASSWORD_NEEDED)

        val found = state.gateways.single()
        assertEquals("gateway", found.label)
        assertTrue(found.locked)
    }

    @Test
    fun `device without an event stream is not listed`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().end(StreamEnd.NO_EVENT_STREAM)

        assertTrue(state.gateways.isEmpty())
    }

    @Test
    fun `gateway that leaves the network`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().answer(GREETING)
        browser.withdraw("gateway")

        assertTrue(state.gateways.isEmpty())
        assertTrue(streams.open.isEmpty())
    }

    @Test
    fun `gateway found again at another address`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        browser.announce("gateway", ELSEWHERE)

        assertEquals(listOf(ELSEWHERE), streams.open.map(FakeStream::address))
    }

    @Test
    fun `gateway that missed its visit - asked again while it is announced`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().end(StreamEnd.UNREACHABLE)
        after(4_000)
        assertTrue(streams.open.isEmpty())

        after(1_000)
        streams.open.single().answer(MockGateway.TWO_PROBES)
        assertEquals(listOf(GATEWAY), state.gateways.map(FoundGateway::address))

        after(5_000)
        assertTrue(streams.open.isEmpty())
    }

    @Test
    fun `gateway cut off while it names its probes - stays in the list`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().answer(GREETING)
        streams.open.single().end(StreamEnd.CLOSED)
        after(6_000)

        assertEquals(listOf(GATEWAY), state.gateways.map(FoundGateway::address))
        assertTrue(streams.open.isEmpty())
    }

    @Test
    fun `gateway read in full keeps no stream open`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().answer(MockGateway.TWO_PROBES)

        assertTrue(state.gateways.single().complete)
        assertTrue(streams.open.isEmpty())
    }

    @Test
    fun `hidden screen neither browses nor keeps a stream`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        setup.hide()

        assertEquals(GatewaySearchPhase.IDLE, state.phase)
        assertFalse(browser.busy)
        assertTrue(streams.open.isEmpty())
    }

    @Test
    fun `listed gateway chosen is not asked twice`() {
        setup.show(permitted = true)
        browser.announce("gateway", GATEWAY)
        streams.open.single().answer(MockGateway.TWO_PROBES)
        setup.connect(GATEWAY, announcedName = "gateway")

        val chosen = assertNotNull(state.chosen)
        assertEquals(listOf("Rotisseur gateway", "Second probe"), chosen.probes.map(chosen::labelOf))
        assertEquals(1, streams.opened.size)
        assertFalse(browser.busy)
    }

    @Test
    fun `Local address typed`() {
        setup.show(permitted = true)
        setup.connect(assertNotNull(GatewayAddress.parse("169.254.7.40:8080")))
        val stream = streams.open.single()
        assertEquals(GatewayAddress("169.254.7.40", 8080), stream.address)

        stream.answer(MockGateway.TWO_PROBES)
        assertEquals("Rotisseur gateway", state.chosen?.label)
        assertEquals(2, state.chosen?.probes?.size)
    }

    @Test
    fun `Address outside the local network`() {
        MockGateway(MockGateway.TWO_PROBES).use { gateway ->
            val client = gateway.client(mapOf("outside.example" to "203.0.113.7"))
            listOf("203.0.113.7", "outside.example").forEach { typed ->
                GatewaySetup(browser, client) { now }.use { setup ->
                    setup.show(permitted = true)
                    setup.connect(assertNotNull(GatewayAddress.parse(typed)))

                    assertEquals(StreamEnd.OUTSIDE_LOCAL_NETWORK, setup.chosenOnceEnded().end, typed)
                }
            }
            assertTrue(gateway.reached.isEmpty())
        }
    }

    @Test
    fun `local name nobody answers asks for the IP address`() {
        setup.show(permitted = true)
        setup.connect(GatewayAddress("gateway.local"))
        after(4_999)
        assertNull(state.chosen?.end)

        after(1)
        assertEquals(StreamEnd.UNRESOLVED, state.chosen?.end)
        assertTrue(streams.open.isEmpty())
    }

    @Test
    fun `local name that answered is left alone`() {
        setup.show(permitted = true)
        setup.connect(GatewayAddress("gateway.local"))
        streams.open.single().answer(GREETING)
        after(10_000)

        assertNull(state.chosen?.end)
    }

    @Test
    fun `going back from a gateway closes its stream`() {
        setup.show(permitted = true)
        setup.connect(GATEWAY)
        setup.leave()

        assertNull(state.chosen)
        assertTrue(streams.open.isEmpty())
    }

    /** The gateway chosen, once its stream has ended on the client's own threads. */
    private fun GatewaySetup.chosenOnceEnded(): FoundGateway = runBlocking {
        withTimeout(10.seconds) { assertNotNull(state.first { it.chosen?.end != null }.chosen) }
    }

    private companion object {
        val GATEWAY = GatewayAddress("169.254.7.40")
        val ELSEWHERE = GatewayAddress("169.254.7.41")
        val GREETING = event("ping", """{"title":"Rotisseur gateway","comment":"","ota":true,"log":true,"lang":"en"}""")
    }
}
