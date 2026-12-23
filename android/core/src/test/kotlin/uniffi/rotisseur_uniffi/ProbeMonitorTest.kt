// A client test of the probe monitor, written in Kotlin: the recorded cook of the Thermomix
// Sensor, replayed frame by frame with the client's timer called every second, as Android does
// (openspec/specs/core-bindings, scenario "Recorded cook through the bindings").
package uniffi.rotisseur_uniffi

import java.io.File
import java.util.UUID
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val SENSOR = "thermomix-sensor"
private const val COOK = "thermomix-sensor/fixtures/2026-12-16-tm7-cook.jsonl"

/** The characteristics of the recording, from docs/PROTOCOL.md § 3, as in [BindingsTest]. */
private val NAMED: Map<String, UUID> = mapOf(
    "EstimatorCookSetup" to UUID.fromString("42b01798-5e6e-49dd-9a30-2bd98eaa95d5"),
    "EstimatorCookStatus" to UUID.fromString("eebdfbf7-3125-495f-9a70-7e36799c9a65"),
    "M+Battery" to UUID.fromString("22db81c4-d125-4e8f-99a4-3609e4c9a017"),
    "ProbeTemp" to UUID.fromString("7edda774-045e-4bbf-909b-45d1991a2876"),
)

/** One line of a recording: a frame, or the end of the connection when [characteristic] is null. */
private class Recorded(val atMillis: ULong, val characteristic: String?, val value: ByteArray)

private fun recording(path: String): List<Recorded> {
    val probes = System.getProperty("rotisseur.probes") ?: fail("rotisseur.probes is not set")
    return File(probes, path).readLines().filter { it.isNotBlank() }.map { line ->
        val json = Json.parseToJsonElement(line).jsonObject
        val at = (json.getValue("t").jsonPrimitive.double * 1000).roundToLong().toULong()
        val characteristic = json["char"]?.jsonPrimitive?.content
        Recorded(at, characteristic, json["hex"]?.jsonPrimitive?.content?.hexToByteArray() ?: ByteArray(0))
    }
}

class ProbeMonitorTest {
    @Test
    fun `recorded cook through a probe monitor`() {
        val monitored = ProbeMonitor(SENSOR)
        val raised = mutableListOf<CookEvent>()
        var precise = false
        var tick: ULong? = null
        for (line in recording(COOK)) {
            var next = tick ?: (line.atMillis / 1000uL * 1000uL)
            while (next <= line.atMillis) {
                raised += monitored.tick(next)
                next += 1000uL
            }
            tick = next
            val name = line.characteristic
            if (name == null) {
                assertEquals(Disconnection.PROBE_DOCKED, monitored.onDisconnected(line.atMillis))
                continue
            }
            // A characteristic the table does not name is one the cook screen does not read.
            val uuid = NAMED[name] ?: continue
            raised += try {
                monitored.onFrame(uuid, line.value, line.atMillis)
            } catch (error: FrameException) {
                fail("$COOK at ${line.atMillis} ms: frame refused", error)
            }
            val remaining = monitored.remainingTime(line.atMillis)
            if (remaining is RemainingTime.Precise) {
                assertEquals(line.atMillis + remaining.remainingSeconds.toULong() * 1000uL, remaining.endsAtMillis)
                precise = true
            }
        }
        assertTrue(CookEvent.TargetReached in raised, "$raised")
        val ended = raised.filterIsInstance<CookEvent.CookEnded>().singleOrNull() ?: fail("$raised")
        assertEquals(65f, ended.summary.targetCelsius)
        assertTrue(ended.summary.targetReached)
        assertTrue(precise, "the recorded cook never showed a precise remaining time")
        assertEquals(LinkState.Docked, monitored.linkState(tick!!))
    }

    @Test
    fun `unknown driver key`() {
        val error = assertFailsWith<BindingException.UnknownDriver> { ProbeMonitor("retired-probe") }
        assertEquals("retired-probe", error.key)
    }

    @Test
    fun `no connection to end`() {
        ProbeMonitor(SENSOR).use { monitored ->
            assertNull(monitored.onDisconnected(1000uL))
            assertEquals(LinkState.Waiting, monitored.linkState(1000uL))
        }
    }
}
