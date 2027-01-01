// Receives the phone's cooks, then refreshes the watch's surfaces (`watch-companion` › When the phone
// sends).
package org.rotisseur.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import org.rotisseur.watchmessage.WatchPaths
import org.rotisseur.watchmessage.decodeWatchCooks

/** Keeps each message of cooks that is newer than the one held, and shows it on every surface. */
class CookListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchPaths.COOKS) return
        val cooks = decodeWatchCooks(event.data) ?: return
        val store = WatchStore.of(this)
        val now = System.currentTimeMillis()
        if (store.put(cooks, now)) refreshSurfaces(this, store.received.value, now)
    }
}
