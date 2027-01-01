// A client test of a probe monitor fed by a gateway's event stream, written in Kotlin: events
// written as ESPHome's web server writes them cross the bindings as text, as Android reads them
// (openspec/specs/core-bindings, the event stream's scenarios; the recorded cook is replayed
// through the stream by the core's own tests).
package uniffi.rotisseur_uniffi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val SENSOR = "thermomix-sensor"
private const val SECOND = "Second probe"

/** The data of a sensor's event, on the gateway's own device unless [device] names another. */
private fun sensor(name: String, value: Number, device: String? = null): String =
    """{"id":"${id("sensor", name, device)}","value":$value,"state":"$value"}"""

/** The data of a text sensor's event, on the gateway's own device unless [device] names another. */
private fun textSensor(name: String, value: String, device: String? = null): String =
    """{"id":"${id("text_sensor", name, device)}","value":"$value","state":"$value"}"""

private fun id(domain: String, name: String, device: String?): String =
    if (device == null) "$domain/$name" else "$domain/$device/$name"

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
}
