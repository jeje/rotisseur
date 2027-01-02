// The `cook-monitoring › Monitoring through a gateway` scenarios on a JDK: a mock web server streams
// what a gateway publishes, on a test clock. Also a saved gateway that left the local network
// (`gateway-pairing › Local network only`).
package org.rotisseur.monitoring

import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.rotisseur.pairing.FakeBrowser
import org.rotisseur.pairing.GatewayAddress
import org.rotisseur.pairing.MockGateway
import org.rotisseur.pairing.StreamEnd
import org.rotisseur.pairing.StreamListener
import org.rotisseur.pairing.StreamOpener
import org.rotisseur.pairing.event
import org.rotisseur.pairing.recordedEvents

class GatewayMonitoringTest {
    /** The time on the test clock. */
    @Volatile
    private var now = 0L

    /** What the phone has received from the mock gateway. */
    private val received = Semaphore(0)

    /** Opens the streams of [gateway], and counts what they bring once it is handled. */
    private fun counted(gateway: MockGateway, names: Map<String, String>) = StreamOpener { address, credentials, listener ->
        gateway.client(names).open(address, credentials, object : StreamListener {
            override fun opened() = listener.opened()

            override fun event(name: String, data: String) {
                listener.event(name, data)
                received.release()
            }

            override fun ended(end: StreamEnd) {
                listener.ended(end)
                received.release()
            }
        })
    }

    private fun stream(gateway: MockGateway, address: GatewayAddress = ADDRESS, names: Map<String, String> = emptyMap()) =
        GatewayStream(address, announcedName = null, credentials = null, counted(gateway, names), FakeBrowser(), { now })

    /** Waits until the phone has handled the [events] the gateway sent. */
    private fun handled(events: String) {
        val count = recordedEvents(events).size
        assertTrue(received.tryAcquire(count, 10, SECONDS), "the phone never received $count events")
    }

    /** The core, air and target temperatures the phone shows. */
    private fun CookMonitor.temperatures(): List<Float?> =
        state(now).values.run { listOf(coreCelsius, ambientCelsius, targetCelsius) }

    /** The last temperatures that the recording of two probes gives under [prefix]. */
    private fun recorded(prefix: String): List<Float?> =
        listOf("Core temperature", "Ambient temperature", "Target temperature").map { name ->
            Regex(""""id":"${Regex.escape("sensor/$prefix$name")}".*?"value":([-0-9.]+)""")
                .findAll(MockGateway.TWO_PROBES).last().groupValues[1].toFloat()
        }

    /** What the notification shows, one value after another, the time of the end to the minute. */
    private fun CookNotification.shown(): List<Any?> = when (this) {
        is CookNotification.Ongoing -> listOf(
            coreCelsius,
            targetCelsius,
            (line as? NotificationLine.Countdown)?.run { copy(endsAtMillis = endsAtMillis / 60_000) } ?: line,
            progress,
            chip,
            ambientCelsius,
            elapsedMinutes,
        )
        is CookNotification.Ended -> listOf(this)
    }

    @Test
    fun `recorded cook through a gateway - the notification, the alert and the summary of direct mode`() {
        val lines = recording(COOK)
        val direct = Player(CookMonitor(SENSOR), lines.first().atMillis)
        val followed = CookMonitor(SENSOR, throughGateway = true)
        val expected = mutableListOf<MonitorState>()
        val shown = mutableListOf<MonitorState>()
        now = lines.first().atMillis
        MockGateway(greeting = PING).use { server ->
            stream(server).follow(device = null, followed)
            handled(PING)
            RecordedGateway().use { gateway ->
                var left = lines
                while (left.isNotEmpty()) {
                    val (due, later) = left.partition { it.atMillis <= now }
                    left = later
                    due.forEach {
                        direct.play(it)
                        gateway.hear(it)
                    }
                    direct.advance(now)
                    val events = gateway.publish(now)
                    server.send(events)
                    handled(events)
                    followed.tick(now)
                    expected += direct.state()
                    shown += followed.state(now)
                    now += 1000
                }
            }
        }
        // A gateway publishes once a second: a value it gives may come a second apart from direct mode.
        shown.forEachIndexed { second, state ->
            val values = state.notification().shown()
            val around = expected
                .subList((second - 1).coerceAtLeast(0), (second + 2).coerceAtMost(expected.size))
                .map { it.notification().shown() }
            assertTrue(
                values.withIndex().all { (index, value) -> around.any { it.size == values.size && it[index] == value } },
                "after $second s: $values for $around",
            )
        }
        val alerts = followed.takeAlerts()
        assertEquals(AlertChange.TargetReached(65), alerts.first())
        assertEquals(direct.monitoring.takeAlerts(), alerts)
        val summaries = listOf(expected, shown).map { assertIs<CookStage.Ended>(it.last().stage).summary }
        assertEquals(summaries.first(), summaries.last())
    }

    @Test
    fun `two probes of one gateway - one stream, and each probe shows its own values`() {
        val own = CookMonitor(SENSOR, throughGateway = true)
        val second = CookMonitor(SENSOR, throughGateway = true)
        MockGateway(MockGateway.TWO_PROBES).use { server ->
            val stream = stream(server)
            // Both are followed before the gateway's listing is read, as when the app starts again.
            synchronized(stream) {
                stream.follow(device = null, own)
                stream.follow(SECOND_PROBE, second)
            }
            handled(MockGateway.TWO_PROBES)
            assertEquals(1, server.streamsOpened)
        }
        assertEquals(recorded(""), own.temperatures())
        assertEquals(recorded("$SECOND_PROBE/"), second.temperatures())
        assertNotEquals(own.temperatures(), second.temperatures())
    }

    @Test
    fun `a probe followed after another on the same gateway shows none of its cook`() {
        val second = CookMonitor(SENSOR, throughGateway = true)
        val absent = CookMonitor(SENSOR, throughGateway = true)
        MockGateway(MockGateway.TWO_PROBES).use { server ->
            val stream = stream(server)
            stream.follow(device = null, CookMonitor(SENSOR, throughGateway = true)).use { handled(MockGateway.TWO_PROBES) }
            stream.follow(SECOND_PROBE, second).use { handled(MockGateway.TWO_PROBES) }
            stream.follow("Removed probe", absent).use { handled(MockGateway.TWO_PROBES) }
        }
        assertEquals(recorded("$SECOND_PROBE/"), second.temperatures())
        assertEquals(listOf(null, null, null), absent.temperatures())
        assertEquals(CookStage.NoCook, absent.state(now).stage)
    }

    @Test
    fun `phone locked during a cook through a gateway - each value published is shown for 30 minutes`() {
        val lines = recording(COOK)
        val followed = CookMonitor(SENSOR, throughGateway = true)
        var published = 0
        now = lines.first().atMillis
        val end = now + 30 * 60_000
        MockGateway(greeting = PING).use { server ->
            stream(server).follow(device = null, followed)
            handled(PING)
            RecordedGateway().use { gateway ->
                var left = lines
                while (now < end) {
                    val (due, later) = left.partition { it.atMillis <= now }
                    left = later
                    due.forEach(gateway::hear)
                    val events = gateway.publish(now)
                    server.send(events)
                    // A locked phone runs nothing but the monitoring: the stream, and its timer.
                    handled(events)
                    followed.tick(now)
                    CORE.findAll(events).forEach {
                        published++
                        assertEquals(it.groupValues[1].toFloat(), followed.state(now).values.coreCelsius, "at $now ms")
                    }
                    now += 1000
                }
            }
            assertEquals(1, server.streamsOpened)
        }
        assertTrue(published > 100, "only $published core temperatures published")
    }

    @Test
    fun `saved gateway whose name now resolves outside - nothing is reached, and the gateway is unreachable`() {
        val followed = CookMonitor(SENSOR, throughGateway = true)
        MockGateway(MockGateway.TWO_PROBES).use { server ->
            val saved = GatewayAddress("gateway.local")
            stream(server, saved, names = mapOf("gateway.local" to "203.0.113.7")).follow(device = null, followed)
            assertTrue(received.tryAcquire(10, SECONDS), "the stream never ended")
            assertEquals(emptyList(), server.reached)
        }
        assertEquals(StreamState.CLOSED, followed.state(now).stream)
        assertEquals(listOf(null, null, null), followed.temperatures())
    }

    private companion object {
        const val SECOND_PROBE = "Second probe"

        /** The core temperature that an event publishes. */
        val CORE = Regex(""""id":"sensor/Core temperature".*?"value":([0-9.]+)""")
        val ADDRESS = GatewayAddress("169.254.7.20")
        val PING = event("ping", """{"title":"Rotisseur gateway","comment":"","ota":false,"log":false,"lang":"en"}""")
    }
}
