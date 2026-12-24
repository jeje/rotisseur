// The ThermoPro TP904 through the bindings, from a client test written in Kotlin: its recorded
// advertisement finds its driver, whose session decodes the key frames of its fixtures
// (openspec/changes/add-thermopro-tp904-driver).
package uniffi.rotisseur_uniffi

import java.io.File
import java.util.UUID
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TP904 = "thermopro-tp904"
private const val TP904_FIXTURES = "thermopro-tp904/fixtures"

/** The TP904's service and its two characteristics, from the probe's README. */
private val SERVICE: UUID = UUID.fromString("1086fff0-3343-4817-8bb2-b32206336ce8")
private val COMMAND: UUID = UUID.fromString("1086fff1-3343-4817-8bb2-b32206336ce8")
private val REPLY: UUID = UUID.fromString("1086fff2-3343-4817-8bb2-b32206336ce8")

class ThermoproTp904Test {
    @Test
    fun `a session opened from the scan decodes the key frames`() {
        // A passive scan receives the advertising packet alone, which must be enough.
        val key = claimant(advertisingPacket()) ?: fail("no driver claims the TP904's advertisement")
        assertEquals(TP904, key)
        for (frame in tp904KeyFrames()) {
            ProbeSession(key).use { session ->
                try {
                    session.onFrame(REPLY, frame.value, frame.atMillis)
                } catch (error: FrameException) {
                    fail("${frame.context}: frame refused", error)
                }
                val snapshot = session.snapshot()
                assertEquals(frame.coreCelsius, snapshot.celsius(ChannelKind.CORE, frame.context))
                assertEquals(frame.ambientCelsius, snapshot.celsius(ChannelKind.AMBIENT, frame.context))
            }
        }
    }

    @Test
    fun `the connection script subscribes, then writes the login`() {
        val driver = drivers().singleOrNull { it.key == TP904 } ?: fail("no driver $TP904")
        val script = driver.connectionScript
        assertEquals(2, script.size, "subscribe, then one write")
        val subscribe = script[0] as? GattOperation.Subscribe ?: fail("first step: ${script[0]}")
        assertEquals(CharacteristicId(SERVICE, REPLY), subscribe.characteristic)
        val write = script[1] as? GattOperation.Write ?: fail("second step: ${script[1]}")
        assertEquals(CharacteristicId(SERVICE, COMMAND), write.characteristic)
        // The login command, its length byte, and its checksum: the sum of the bytes before it.
        val login = write.value
        assertEquals(0x01, login.first().toInt(), "login command")
        assertEquals(login.size - 3, login[1].toInt(), "length byte")
        val sum = login.dropLast(1).sumOf { it.toInt() and 0xFF } and 0xFF
        assertEquals(sum, login.last().toInt() and 0xFF, "checksum")
    }

    @Test
    fun `a refused login reaches the client as such`() {
        // The answer the probe's README documents for a refused login; no fixture holds it.
        val refused = "01020F2638".hexToByteArray()
        ProbeSession(TP904).use { session ->
            session.onFrame(REPLY, refused, 1_000uL)
            assertTrue(session.snapshot().loginRefused, "login refused in the snapshot")
            assertEquals(Disconnection.LOGIN_REFUSED, session.onDisconnected(2_000uL))
        }
    }
}

/** The advertising packet of the TP904's recorded advertisement, without its scan response. */
private fun advertisingPacket(): Advertisement {
    val packet = Json.parseToJsonElement(probeFile("advertisement-tp904.json").readText())
        .jsonObject.getValue("advertising").jsonObject
    return Advertisement(
        localName = packet["name"]?.jsonPrimitive?.content,
        serviceUuids = packet["service_uuids"]?.jsonArray.orEmpty()
            .map { UUID.fromString(it.jsonPrimitive.content) },
        manufacturerData = emptyList(),
    )
}

/** One key frame of the TP904's `expected.json`. */
private class Tp904KeyFrame(json: JsonObject) {
    val value: ByteArray = json.getValue("hex").jsonPrimitive.content.hexToByteArray()
    val atMillis: ULong = (json.getValue("t").jsonPrimitive.double * 1000).roundToLong().toULong()
    val context: String =
        "${json.getValue("file").jsonPrimitive.content} t=${json.getValue("t")}"

    private val expect: JsonObject = json.getValue("expect").jsonObject.also {
        // Another key would go unchecked.
        assertEquals(setOf("core_c", "ambient_c"), it.keys, context)
        assertEquals("fff2", json.getValue("char").jsonPrimitive.content, context)
    }
    // The core reports `f32` degrees: a tenth is compared at that precision.
    val coreCelsius: Float = expect.getValue("core_c").jsonPrimitive.float
    val ambientCelsius: Float = expect.getValue("ambient_c").jsonPrimitive.float
}

private fun tp904KeyFrames(): List<Tp904KeyFrame> {
    val frames = Json.parseToJsonElement(probeFile("expected.json").readText())
        .jsonObject.getValue("frames").jsonArray
        .map { Tp904KeyFrame(it.jsonObject) }
    assertTrue(frames.isNotEmpty(), "expected.json lists no key frame")
    return frames
}

private fun probeFile(name: String): File {
    val probes = checkNotNull(System.getProperty("rotisseur.probes")) {
        "rotisseur.probes is not set: run the tests through Gradle"
    }
    return File(probes, "$TP904_FIXTURES/$name")
}

private fun Snapshot.celsius(kind: ChannelKind, context: String): Float =
    channels.singleOrNull { it.kind == kind }?.celsius ?: fail("$context: no $kind")
