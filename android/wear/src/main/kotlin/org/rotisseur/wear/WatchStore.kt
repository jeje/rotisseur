// The last cooks the phone relayed, and when the watch received them, on the watch's wall clock
// (`watch-companion` › Stale values say so). Kept in a file, so that the cook screen shows them,
// dimmed once stale, after the app or the watch restarts.
package org.rotisseur.wear

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.decodeWatchCooks
import org.rotisseur.watchmessage.encode
import org.rotisseur.watchmessage.keeps

/** The phone's [cooks], received at [receivedAtMillis] on the watch's wall clock. */
data class Received(val cooks: WatchCooks, val receivedAtMillis: Long)

/** The last cooks received, in [file]. */
class WatchStore(file: File) {
    private val file = AtomicFile(file)
    private val state = MutableStateFlow(read())

    /** The last cooks received, or null before the first message. */
    val received: StateFlow<Received?> = state.asStateFlow()

    /**
     * Keeps [cooks], received at [receivedAtMillis], unless they are older than the fresh ones held,
     * as [keeps] orders them. Returns whether it kept them.
     */
    @Synchronized
    fun put(cooks: WatchCooks, receivedAtMillis: Long): Boolean {
        val held = state.value
        if (!keeps(held?.cooks, held?.receivedAtMillis ?: 0, cooks, receivedAtMillis)) return false
        val received = Received(cooks, receivedAtMillis)
        write(received)
        state.value = received
        return true
    }

    private fun read(): Received? = try {
        val bytes = file.readFully()
        if (bytes.size < Long.SIZE_BYTES) {
            null
        } else {
            val receivedAtMillis = ByteBuffer.wrap(bytes, 0, Long.SIZE_BYTES).long
            decodeWatchCooks(bytes.copyOfRange(Long.SIZE_BYTES, bytes.size))?.let { Received(it, receivedAtMillis) }
        }
    } catch (_: IOException) {
        // No file yet, or one that cannot be read: nothing received.
        null
    }

    private fun write(received: Received) {
        var stream: FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(received.receivedAtMillis).array())
            stream.write(received.cooks.encode())
            file.finishWrite(stream)
        } catch (e: IOException) {
            stream?.let(file::failWrite)
            // The cook screen still shows it until the app stops.
            Log.w(TAG, "Could not keep the phone's cooks", e)
        }
    }

    companion object {
        @Volatile
        private var instance: WatchStore? = null

        /** The app's store, in its files. */
        fun of(context: Context): WatchStore = instance ?: synchronized(this) {
            instance ?: WatchStore(File(context.applicationContext.filesDir, FILE_NAME)).also { instance = it }
        }

        private const val FILE_NAME = "watch-cooks"
    }
}

/** The tag of the watch companion's logs. */
internal const val TAG = "RotisseurWatch"
