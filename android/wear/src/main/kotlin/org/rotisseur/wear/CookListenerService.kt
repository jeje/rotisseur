// Receives the phone's cooks (`watch-companion` › When the phone sends).
package org.rotisseur.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import org.rotisseur.watchmessage.WatchPaths
import org.rotisseur.watchmessage.decodeWatchCooks

/** Keeps each message of cooks that is newer than the one held. */
class CookListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchPaths.COOKS) return
        val cooks = decodeWatchCooks(event.data) ?: return
        WatchStore.of(this).put(cooks, System.currentTimeMillis())
    }
}
