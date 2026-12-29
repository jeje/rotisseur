// The one message the watch sends: a request for the phone's cooks, when the cook screen opens
// (`watch-companion` › The watch asks when it opens). The phone answers through its relay.
package org.rotisseur.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Wearable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await
import org.rotisseur.watchmessage.WatchPaths

/** Asks the nearby phone for its cooks; does nothing without Google Play services or a phone. */
suspend fun requestCooks(context: Context) {
    try {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await().filter { it.isNearby }
        val messages = Wearable.getMessageClient(context)
        nodes.forEach { messages.sendMessage(it.id, WatchPaths.REQUEST, ByteArray(0)).await() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // No Google Play services, no phone: the watch keeps what it holds.
        Log.d(TAG, "Could not ask the phone for its cooks", e)
    }
}
