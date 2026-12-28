// `frame-log` › Off unless enabled from outside the app, on Android: no line while the tag stays at
// its default level, one line per frame once adb raises it, and the first connection kept as the
// origin either way; a failed attempt closes nothing.
package org.rotisseur.system

import android.util.Log
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import uniffi.rotisseur_uniffi.FrameLogInterface

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class FrameLogcatTest {
    private val core = MadeUpFrameLog()
    private val log = FrameLogcat(core)
    private val frame = byteArrayOf(0x0a, 0x1b, 0x2c, 0x3d)

    private fun lines(): List<String> = ShadowLog.getLogsForTag(FRAME_LOG_TAG).map { it.msg }

    @Test
    fun `the tag is off until adb raises it`() {
        assertFalse(Log.isLoggable(FRAME_LOG_TAG, Log.DEBUG))
    }

    @Test
    fun `log off writes no line, yet the first connection is the origin`() {
        log.connected(10_000)
        log.mtu(247, 10_120)
        log.frame(MADE_UP_SERVICE, frame, 557_215)
        log.disconnected(600_000)

        assertEquals(emptyList(), lines())
        assertEquals(listOf("connected 10000"), core.calls)
    }

    @Test
    fun `log enabled writes the core's line of each frame, at debug level`() {
        ShadowLog.setLoggable(FRAME_LOG_TAG, Log.DEBUG)
        log.connected(10_000)
        log.mtu(247, 10_120)
        log.frame(MADE_UP_SERVICE, frame, 557_215)
        log.disconnected(600_000)

        assertEquals(
            listOf("connected 10000", "mtu 247 10120", "frame $MADE_UP_SERVICE 4 557215", "disconnected 600000"),
            lines(),
        )
        assertTrue(ShadowLog.getLogsForTag(FRAME_LOG_TAG).all { it.type == Log.DEBUG })
    }

    @Test
    fun `log enabled in the middle of a cook counts from the first connection`() {
        log.connected(10_000)
        ShadowLog.setLoggable(FRAME_LOG_TAG, Log.DEBUG)
        log.frame(MADE_UP_SERVICE, frame, 557_215)
        ShadowLog.setLoggable(FRAME_LOG_TAG, Log.INFO)
        log.frame(MADE_UP_SERVICE, frame, 558_215)

        assertEquals(listOf("frame $MADE_UP_SERVICE 4 557215"), lines())
        assertEquals(listOf("connected 10000", "frame $MADE_UP_SERVICE 4 557215"), core.calls)
    }

    @Test
    fun `a failed attempt writes no disconnection`() {
        ShadowLog.setLoggable(FRAME_LOG_TAG, Log.DEBUG)
        log.disconnected(5_000)
        log.connected(10_000)
        log.disconnected(600_000)
        log.disconnected(610_000)

        assertEquals(listOf("connected 10000", "disconnected 600000"), lines())
    }

    @Test
    fun `once closed, a late callback reaches neither the core nor the log`() {
        ShadowLog.setLoggable(FRAME_LOG_TAG, Log.DEBUG)
        log.close()
        log.connected(10_000)
        log.frame(MADE_UP_SERVICE, frame, 557_215)

        assertTrue(core.closed)
        assertEquals(emptyList(), core.calls)
        assertEquals(emptyList(), lines())
    }
}

/** The core's frame log, made up: each line names the call it answers. */
private class MadeUpFrameLog : FrameLogInterface, AutoCloseable {
    val calls = mutableListOf<String>()
    var closed = false

    private fun line(text: String): String = text.also { calls += it }

    override fun connected(atMillis: ULong): String = line("connected $atMillis")

    override fun disconnected(atMillis: ULong): String = line("disconnected $atMillis")

    override fun frame(characteristic: UUID, value: ByteArray, atMillis: ULong): String =
        line("frame $characteristic ${value.size} $atMillis")

    override fun mtu(mtu: UShort, atMillis: ULong): String = line("mtu $mtu $atMillis")

    override fun close() {
        closed = true
    }
}
