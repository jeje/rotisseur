// What the app offers to follow on a gateway, from the events it publishes (gateway-pairing ›
// Probes of a gateway chosen, Probes the app cannot follow).
package org.rotisseur.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProbeChoiceTest {
    @Test
    fun `two probes on one gateway`() {
        val gateway = listed(MockGateway.TWO_PROBES)

        val choices = gateway.choices(saved = emptyList())

        assertEquals(listOf("Rotisseur gateway", "Second probe"), choices.map { it.label })
        assertEquals(listOf(THERMOMIX, THERMOMIX), choices.map { it.probe.driverKey })
        assertTrue(choices.none { it.alreadySaved })
        assertNull(gateway.noProbe)
    }

    @Test
    fun `probe already saved`() {
        val gateway = listed(MockGateway.TWO_PROBES)
        val second = SavedGatewayProbe(
            driverKey = THERMOMIX,
            device = "Second probe",
            address = GATEWAY,
            gatewayName = "Rotisseur gateway",
        )

        val choices = gateway.choices(saved = listOf(second))

        assertEquals(listOf(false, true), choices.map { it.alreadySaved })
    }

    @Test
    fun `gateway too old`() {
        val states = recordedEvents(MockGateway.TWO_PROBES).filterNot { (_, data) -> "Driver\"" in data }

        val gateway = listed(states.joinToString("") { (name, data) -> event(name, data) })

        assertEquals(emptyList(), gateway.choices(saved = emptyList()))
        assertEquals(NoProbe.GATEWAY_TOO_OLD, gateway.noProbe)
    }

    @Test
    fun `driver the app does not have`() {
        val unknown = MockGateway.TWO_PROBES.replace(
            Regex("""(text_sensor/Second probe/Driver.*)$THERMOMIX(.*)$THERMOMIX"""),
            "$1unknown-probe$2unknown-probe",
        )

        val gateway = listed(unknown)

        assertEquals(listOf("Rotisseur gateway"), gateway.choices(saved = emptyList()).map { it.label })
        assertEquals(listOf("Second probe"), gateway.needingAnAppUpdate)
        assertNull(gateway.noProbe)
    }

    @Test
    fun `device with no probe`() {
        val relay = """{"id":"switch/Relay","domain":"switch","name":"Relay","value":false,"state":"OFF"}"""
        val later = """{"id":"switch/Relay","value":true,"state":"ON"}"""

        val gateway = listed(event("ping", """{"title":"Relay board"}""") + event("state", relay) + event("state", later))

        assertEquals(emptyList(), gateway.choices(saved = emptyList()))
        assertEquals(NoProbe.FOLLOWS_NO_PROBE, gateway.noProbe)
    }

    @Test
    fun `nothing said before the listing is complete`() {
        val gateway = listed(event("ping", """{"title":"Rotisseur gateway"}"""), complete = false)

        assertNull(gateway.noProbe)
    }

    /** What the app holds of a gateway that sent [events]. */
    private fun listed(events: String, complete: Boolean = true): FoundGateway {
        val streams = FakeStreams()
        return GatewaySetup(FakeBrowser(), streams) { 0 }.use { setup ->
            setup.show(permitted = true)
            setup.connect(GATEWAY)
            streams.open.single().answer(events)
            assertNotNull(setup.state.value.chosen).also { assertEquals(complete, it.complete) }
        }
    }

    private companion object {
        val GATEWAY = GatewayAddress("169.254.7.40")
    }
}
