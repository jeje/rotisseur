// A client test of the bindings, written in Kotlin: the generated code and the host library,
// fed the key frames of the Thermomix Sensor fixtures (openspec/specs/core-bindings).
package uniffi.rotisseur_uniffi

import java.io.File
import java.util.UUID
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

private const val DRIVER = "thermomix-sensor"
private const val FIXTURES = "thermomix-sensor/fixtures"

/**
 * The characteristics that `expected.json` names, from docs/PROTOCOL.md § 3. The bindings carry no
 * names, so the table checks itself against the fixtures and the driver's connection script.
 */
private val CHARACTERISTICS: Map<String, UUID> = mapOf(
    "EstimatorCookSetup" to UUID.fromString("42b01798-5e6e-49dd-9a30-2bd98eaa95d5"),
    "EstimatorCookStatus" to UUID.fromString("eebdfbf7-3125-495f-9a70-7e36799c9a65"),
    "M+Battery" to UUID.fromString("22db81c4-d125-4e8f-99a4-3609e4c9a017"),
    "ProbeTemp" to UUID.fromString("7edda774-045e-4bbf-909b-45d1991a2876"),
)

class BindingsTest {
    @Test
    fun `key frames from a client test`() {
        for (frame in keyFrames()) {
            val characteristic = CHARACTERISTICS[frame.characteristic]
                ?: fail("${frame.context}: not in the table of characteristic names")
            ProbeSession(DRIVER).use { session ->
                try {
                    session.onFrame(characteristic, frame.value, frame.atMillis)
                } catch (error: FrameException) {
                    fail("${frame.context}: frame refused", error)
                }
                frame.expect.check(frame.characteristic, session.snapshot())
            }
        }
    }

    @Test
    fun `characteristic names match the fixtures and the connection script`() {
        assertEquals(
            CHARACTERISTICS.keys,
            keyFrames().map { it.characteristic }.toSet(),
            "the table names exactly the characteristics of expected.json",
        )
        val driver = drivers().singleOrNull { it.key == DRIVER } ?: fail("no driver $DRIVER")
        val scripted = driver.connectionScript.map { operation ->
            when (operation) {
                is GattOperation.Read -> operation.characteristic.characteristic
                is GattOperation.Subscribe -> operation.characteristic.characteristic
                is GattOperation.Write -> operation.characteristic.characteristic
            }
        }
        for ((name, uuid) in CHARACTERISTICS) {
            assertTrue(uuid in scripted, "$name: $uuid is not in the connection script of $DRIVER")
        }
    }

    @Test
    fun `unknown driver key`() {
        val error = assertFailsWith<BindingException.UnknownDriver> { ProbeSession("retired-probe") }
        assertEquals("retired-probe", error.key)
        // An exception like any other: the bindings still serve the next call.
        ProbeSession(DRIVER).use { assertEquals(emptyList(), it.snapshot().channels) }
    }
}

/** One key frame of `expected.json`. */
private class KeyFrame(json: JsonObject) {
    val characteristic: String = json.getValue("char").jsonPrimitive.content
    val value: ByteArray = json.getValue("hex").jsonPrimitive.content.hexToByteArray()

    /** The recorded time, in seconds, given in milliseconds as the core's tests give it. */
    val atMillis: ULong = (json.getValue("t").jsonPrimitive.double * 1000).roundToLong().toULong()

    val context: String =
        "${json.getValue("file").jsonPrimitive.content} t=${json.getValue("t")} $characteristic"
    val expect = Expected(json.getValue("expect").jsonObject, context)
}

private fun keyFrames(): List<KeyFrame> {
    val probes = checkNotNull(System.getProperty("rotisseur.probes")) {
        "rotisseur.probes is not set: run the tests through Gradle"
    }
    val frames = Json.parseToJsonElement(File(probes, "$FIXTURES/expected.json").readText())
        .jsonObject.getValue("frames").jsonArray
        .map { KeyFrame(it.jsonObject) }
    assertTrue(frames.isNotEmpty(), "expected.json lists no key frame")
    return frames
}

/** The values a key frame's snapshot must hold, under the keys its characteristic defines. */
private class Expected(private val values: JsonObject, private val context: String) {
    fun check(characteristic: String, snapshot: Snapshot) {
        when (characteristic) {
            "EstimatorCookStatus" -> {
                keys(
                    "state", "core_c", "ambient_c", "remaining_s", "cooking_elapsed_s",
                    "since_setup_s", "signal_dbm", "checksum_ok",
                )
                val cook = snapshot.cook ?: fail("$context: no cook")
                val state = when (val name = string("state")) {
                    "idle" -> CookState.Idle
                    "target set" -> CookState.TargetSet
                    "cooking" -> CookState.Cooking
                    "target reached" -> CookState.TargetReached
                    else -> fail("$context: state $name")
                }
                assertEquals(state, cook.state, context)
                assertEquals(double("core_c"), snapshot.celsius(ChannelKind.CORE), context)
                assertEquals(double("ambient_c"), snapshot.celsius(ChannelKind.AMBIENT), context)
                assertEquals(long("remaining_s"), cook.remainingSeconds?.toLong(), context)
                assertEquals(long("cooking_elapsed_s"), cook.elapsedCookingSeconds?.toLong(), context)
                assertEquals(long("signal_dbm"), snapshot.signalDbm?.toLong(), context)
                // The session accepted the frame, which it does only when the checksum matches.
                assertEquals(true, boolean("checksum_ok"), context)
                // `since_setup_s` is in no snapshot, since no client shows it: the core's test
                // checks it against the frame's bytes.
            }
            "EstimatorCookSetup" -> {
                keys("state_raw", "target_c")
                val cook = snapshot.cook ?: fail("$context: no cook")
                val state = when (val raw = long("state_raw")) {
                    0L -> CookState.Idle
                    2L -> CookState.Cooking
                    6L -> CookState.TargetReached
                    else -> fail("$context: state $raw")
                }
                assertEquals(state, cook.state, context)
                assertEquals(double("target_c"), cook.targetCelsius?.toDouble(), context)
            }
            "ProbeTemp" -> {
                keys("core_c", "ambient_c")
                assertEquals(double("core_c"), snapshot.celsius(ChannelKind.CORE), context)
                assertEquals(double("ambient_c"), snapshot.celsius(ChannelKind.AMBIENT), context)
            }
            "M+Battery" -> {
                keys("probe")
                assertEquals("docked", string("probe"), context)
                assertEquals(true, snapshot.docked, context)
            }
            else -> fail("$context: no expectation for $characteristic")
        }
    }

    /** Fails unless the frame lists exactly `keys`: another key would go unchecked. */
    private fun keys(vararg keys: String) = assertEquals(keys.toSet(), values.keys, context)

    private fun primitive(key: String): JsonPrimitive? =
        values.getValue(key).jsonPrimitive.takeUnless { it is JsonNull }

    private fun string(key: String): String? = primitive(key)?.content
    private fun double(key: String): Double? = primitive(key)?.double
    private fun long(key: String): Long? = primitive(key)?.long
    private fun boolean(key: String): Boolean? = primitive(key)?.boolean

    private fun Snapshot.celsius(kind: ChannelKind): Double =
        channels.singleOrNull { it.kind == kind }?.celsius?.toDouble() ?: fail("$context: no $kind")
}
