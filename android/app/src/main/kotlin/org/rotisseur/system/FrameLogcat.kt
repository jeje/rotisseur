// The raw frame log, on Android: the core's lines written to logcat under one tag, only while adb
// has raised that tag to debug level (`frame-log` › Off unless enabled from outside the app, One
// line per frame). docs/DIAGNOSTICS.md gives the commands.
package org.rotisseur.system

import android.util.Log
import java.util.UUID
import uniffi.rotisseur_uniffi.FrameLogInterface

/**
 * The log's tag. Android leaves every tag at `INFO`, so the log is off until
 * `adb shell setprop log.tag.RotisseurFrames DEBUG`; `INFO` turns it off again, and so does a
 * restart.
 */
const val FRAME_LOG_TAG = "RotisseurFrames"

/**
 * Writes the core's frame log of one probe to logcat while the tag allows debug level, read on
 * each line, so the log starts and stops in the middle of a cook. While it is off, only the
 * connections reach the core: the first one is the origin of every time, whenever the log is
 * turned on. Times are on the monotonic clock `:monitoring` is given.
 *
 * A connection that ends without having opened, a failed attempt, writes no line: the capture
 * pairs each disconnection with its connection, as a recording does.
 *
 * Its calls may come from any thread; once [close] has run, they do nothing, and [lines] is
 * freed if it holds native memory.
 */
class FrameLogcat(
    private val lines: FrameLogInterface,
    private val enabled: () -> Boolean = { Log.isLoggable(FRAME_LOG_TAG, Log.DEBUG) },
    private val write: (String) -> Unit = { Log.d(FRAME_LOG_TAG, it) },
) : AutoCloseable {
    private var closed = false

    /** Whether a connection is open: from [connected] until [disconnected]. */
    private var open = false

    /** A connection opened at [atMillis]. */
    @Synchronized
    fun connected(atMillis: Long) {
        if (closed) return
        open = true
        val line = lines.connected(atMillis.toULong())
        if (enabled()) write(line)
    }

    /** The probe granted [mtu] at [atMillis]. */
    @Synchronized
    fun mtu(mtu: Int, atMillis: Long) {
        if (closed || !enabled()) return
        write(lines.mtu(mtu.toUShort(), atMillis.toULong()))
    }

    /** [value] received from [characteristic] at [atMillis]. */
    @Synchronized
    fun frame(characteristic: UUID, value: ByteArray, atMillis: Long) {
        if (closed || !enabled()) return
        write(lines.frame(characteristic, value, atMillis.toULong()))
    }

    /** The connection ended, failed or was closed by the app at [atMillis]. */
    @Synchronized
    fun disconnected(atMillis: Long) {
        if (closed || !open) return
        open = false
        if (enabled()) write(lines.disconnected(atMillis.toULong()))
    }

    @Synchronized
    override fun close() {
        closed = true
        (lines as? AutoCloseable)?.close()
    }
}
