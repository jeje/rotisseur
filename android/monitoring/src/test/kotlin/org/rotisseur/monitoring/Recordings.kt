// The probe recordings, replayed into a probe monitor on a test clock, with the app's timer called
// every second, as the service does.
package org.rotisseur.monitoring

import java.io.File
import java.util.UUID
import kotlin.math.roundToLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import uniffi.rotisseur_uniffi.CookEvent

/** The Thermomix Sensor driver's key. */
const val SENSOR = "thermomix-sensor"

/** The recorded cook: a target of 65 °C, reached, then the probe docked. */
const val COOK = "thermomix-sensor/fixtures/2026-12-16-tm7-cook.jsonl"

/** A probe on a desk, then docked. */
const val DESK = "thermomix-sensor/fixtures/2026-12-16-desk.jsonl"

/** The probe out of its charger's reach for about 5 minutes, connection open, then docked. */
const val OUT_OF_REACH = "thermomix-sensor/fixtures/2026-12-18-out-of-reach.jsonl"

/** The characteristics of the recordings, from docs/PROTOCOL.md § 3. */
private val NAMED: Map<String, UUID> = mapOf(
    "EstimatorCookSetup" to UUID.fromString("42b01798-5e6e-49dd-9a30-2bd98eaa95d5"),
    "EstimatorCookStatus" to UUID.fromString("eebdfbf7-3125-495f-9a70-7e36799c9a65"),
    "M+Battery" to UUID.fromString("22db81c4-d125-4e8f-99a4-3609e4c9a017"),
    "ProbeTemp" to UUID.fromString("7edda774-045e-4bbf-909b-45d1991a2876"),
)

/** One line of a recording: a frame, or the end of the connection when [characteristic] is null. */
class Recorded(val atMillis: Long, val name: String?, val value: ByteArray) {
    /** The characteristic, null for one the cook screen does not read. */
    val characteristic: UUID? get() = name?.let(NAMED::get)
}

fun recording(path: String): List<Recorded> {
    val probes = checkNotNull(System.getProperty("rotisseur.probes")) {
        "rotisseur.probes is not set: run the tests through Gradle"
    }
    return File(probes, path).readLines().filter { it.isNotBlank() }.map { line ->
        val json = Json.parseToJsonElement(line).jsonObject
        Recorded(
            atMillis = (json.getValue("t").jsonPrimitive.double * 1000).roundToLong(),
            name = json["char"]?.jsonPrimitive?.content,
            value = json["hex"]?.jsonPrimitive?.content?.hexToByteArray() ?: ByteArray(0),
        )
    }
}

/**
 * Plays a monitoring on a test clock: the timer every second, frames and connections between ticks,
 * and what each one raised, in order.
 */
class Player(val monitoring: CookMonitor, startMillis: Long) {
    var now: Long = startMillis
        private set
    private var nextTick = startMillis / 1000 * 1000
    val raised = mutableListOf<CookEvent>()
    val steps = mutableListOf<NextStep>()

    /** Runs the timer up to [atMillis], then sets the clock there. */
    fun advance(atMillis: Long) {
        while (nextTick <= atMillis) {
            raised += monitoring.tick(nextTick)
            nextTick += 1000
        }
        now = atMillis
    }

    /** Plays [line]: a frame, or the end of the connection. */
    fun play(line: Recorded) {
        advance(line.atMillis)
        if (line.name == null) {
            steps += monitoring.disconnected(line.atMillis)
            return
        }
        val characteristic = line.characteristic ?: return
        raised += monitoring.frame(characteristic, line.value, line.atMillis)
    }

    fun state(): MonitorState = monitoring.state(now)
}
