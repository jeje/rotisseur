// A client test of a probe monitor and of a gateway's listing fed by its event stream, written in
// Kotlin: events written as ESPHome's web server writes them cross the bindings as text, as
// Android reads them (openspec/specs/core-bindings, the event stream's scenarios; the whole
// recorded cook is replayed through the stream by the core's own tests).
package uniffi.rotisseur_uniffi

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SENSOR = "thermomix-sensor"
private const val SECOND = "Second probe"

/** The data of a sensor's event, on the gateway's own device unless [device] names another. */
private fun sensor(name: String, value: Number, device: String? = null): String =
    """{"id":"${id("sensor", name, device)}","value":$value,"state":"$value"}"""

/** The data of a text sensor's event, on the gateway's own device unless [device] names another. */
private fun textSensor(name: String, value: String, device: String? = null): String =
    """{"id":"${id("text_sensor", name, device)}","value":"$value","state":"$value"}"""

/** The data of a state sent on connection, which names the entity. */
private fun named(data: String): String = data.replaceFirst("{", """{"name":"an entity",""")

private fun id(domain: String, name: String, device: String?): String =
    if (device == null) "$domain/$name" else "$domain/$device/$name"

/** The events of the fixture of a gateway with two probes: each one's type and its data. */
private fun twoProbes(): List<Pair<String, String>> =
    File(System.getProperty("rotisseur.probes"), "thermomix-sensor/fixtures/gateway-two-probes.sse")
        .readText()
        .split("\r\n\r\n")
        .filter { it.isNotBlank() }
        .map { event ->
            val fields = event.lines().associate { it.substringBefore(": ") to it.substringAfter(": ") }
            fields.getValue("event") to fields.getValue("data")
        }

class EventStreamTest {
    @Test
    fun `probe named by its driver`() {
        assertEquals(
            GatewayProbe(SECOND, SENSOR),
            eventStreamProbe("state", textSensor("Driver", SENSOR, SECOND)),
        )
        assertEquals(GatewayProbe(null, SENSOR), eventStreamProbe("state", textSensor("Driver", SENSOR)))
        assertNull(eventStreamProbe("state", textSensor("Link state", "connected")))
        assertNull(eventStreamProbe("ping", ""))
    }

    @Test
    fun `values of the probe followed through the stream`() {
        ProbeMonitor(SENSOR).use { monitored ->
            assertEquals(emptyList(), monitored.onEventStreamOpened(null, 1000uL))
            for (data in listOf(
                textSensor("Link state", "connected"),
                textSensor("Cook state", "cooking"),
                sensor("Core temperature", 41.5),
                sensor("Link signal", -60),
            )) {
                assertEquals(emptyList(), monitored.onEventStreamEvent("state", data, 2000uL))
            }
            // Another probe's events, a log line and text that is not JSON change nothing.
            for ((event, data) in listOf(
                "state" to sensor("Core temperature", 72, SECOND),
                "state" to textSensor("Link state", "lost", SECOND),
                "log" to "[I][rotisseur]: probe connected",
                "state" to "not JSON",
            )) {
                assertEquals(emptyList(), monitored.onEventStreamEvent(event, data, 3000uL))
            }

            val snapshot = monitored.snapshot()
            assertEquals(41.5f, snapshot.channels.single { it.kind == ChannelKind.CORE }.celsius)
            assertEquals(CookState.Cooking, snapshot.cook?.state)
            assertEquals(LinkState.Connected, monitored.linkState(3000uL))
            assertEquals((-60).toByte(), monitored.linkSignal())

            monitored.onEventStreamClosed(4000uL)
            assertEquals(LinkState.Lost, monitored.linkState(4000uL))
            assertNull(monitored.linkSignal())
        }
    }

    @Test
    fun `no link signal on frames`() {
        ProbeMonitor(SENSOR).use { assertNull(it.linkSignal()) }
    }

    @Test
    fun `gateway with two probes`() {
        GatewayListing().use { listing ->
            listing.onOpened(1000uL)
            assertNull(listing.name())
            for ((event, data) in twoProbes()) listing.onEvent(event, data, 1000uL)

            assertTrue(listing.isComplete())
            assertEquals("Rotisseur gateway", listing.name())
            assertEquals(
                listOf(GatewayProbe(null, SENSOR), GatewayProbe(SECOND, SENSOR)),
                listing.probes(),
            )
            assertEquals(emptyList(), listing.unfollowedDevices())
        }
    }

    @Test
    fun `devices that cannot be followed, once the listing completes`() {
        GatewayListing().use { listing ->
            listing.onOpened(1000uL)
            listing.onEvent("state", named(textSensor("Driver", "unknown-probe", SECOND)), 1000uL)
            listing.onEvent("state", named(textSensor("Link state", "connected")), 1000uL)
            listing.tick(15_999uL)
            assertFalse(listing.isComplete())
            listing.tick(16_000uL)

            assertTrue(listing.isComplete())
            assertEquals(emptyList(), listing.probes())
            assertEquals(
                listOf(
                    UnfollowedDevice(SECOND, UnfollowedReason.UnknownDriver("unknown-probe")),
                    UnfollowedDevice(null, UnfollowedReason.NoDriverEntity),
                ),
                listing.unfollowedDevices(),
            )
        }
    }

    @Test
    fun `each probe of a gateway followed by its monitor`() {
        ProbeMonitor(SENSOR).use { cooking ->
            ProbeMonitor(SENSOR).use { second ->
                cooking.onEventStreamOpened(null, 1000uL)
                second.onEventStreamOpened(SECOND, 1000uL)
                val raised = twoProbes().flatMap { (event, data) ->
                    second.onEventStreamEvent(event, data, 2000uL)
                    cooking.onEventStreamEvent(event, data, 2000uL)
                }

                assertEquals(CookState.TargetReached, cooking.snapshot().cook?.state)
                assertEquals(1, raised.count { it is CookEvent.TargetReached })
                assertEquals(CookState.Cooking, second.snapshot().cook?.state)
            }
        }
    }
}
