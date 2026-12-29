// The watch relay: the phone sends the cooks it follows, as its core computed them, to the watch
// app on a nearby watch, and answers the watch app when it asks (`watch-companion` › The phone
// relays the cooks to a nearby watch). Messages only, never data items: they reach connected
// watches and are forgotten once delivered. A phone with no watch, or without Google Play
// services, follows its cooks just the same: every error of the Data Layer is caught here.
package org.rotisseur.system

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.rotisseur.cook.Monitors
import org.rotisseur.cook.watchCooksOf
import org.rotisseur.watchmessage.RelayRun
import org.rotisseur.watchmessage.RelaySchedule
import org.rotisseur.watchmessage.WatchCook
import org.rotisseur.watchmessage.WatchCooks
import org.rotisseur.watchmessage.WatchPaths
import org.rotisseur.watchmessage.encode

object WatchRelay {
    private val started = AtomicBoolean(false)

    /**
     * Starts relaying for the life of the process; a second call changes nothing. Whatever fails in
     * the relay stops all of it, so that the watch sees its values go stale, and the app follows its
     * cooks as without a watch.
     */
    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        val stopped = CoroutineExceptionHandler { _, failed -> Log.w(TAG, "The watch relay stopped", failed) }
        val scope = CoroutineScope(Job() + Dispatchers.Default + stopped)
        val requests = MutableStateFlow(0)
        val link = try {
            DataLayer(app).also { it.onRequest { requests.update { count -> count + 1 } } }
        } catch (failed: Exception) {
            Log.d(TAG, "No Data Layer to relay the cooks through", failed)
            return
        }
        val cooks = Monitors.probes.map { watchCooksOf(it.values) }.stateIn(scope, SharingStarted.Eagerly, emptyList())
        scope.launch {
            // A process restarted in the middle of a cook: the service restores its probes from
            // disk within a few seconds, and the watch hears nothing before that.
            val restoring = MonitoredProbesFile(app).read().isNotEmpty()
            val restoringUntil = if (restoring) SystemClock.elapsedRealtime() + RESTORING_MILLIS else null
            relay(cooks, requests, link, RelaySchedule(restoringUntil))
        }
    }

    /**
     * Sends on a change, on the watch's request, and 30 seconds after the last send while a cook
     * is followed ([schedule]), each message numbered in this process's [RelayRun]; waits in between
     * for whichever comes first.
     */
    private suspend fun relay(
        cooks: StateFlow<List<WatchCook>>,
        requests: StateFlow<Int>,
        link: DataLayer,
        schedule: RelaySchedule,
    ) {
        val run = RelayRun()
        var answered = requests.value
        while (true) {
            val current = cooks.value
            val request = requests.value
            if (schedule.shouldSend(current, SystemClock.elapsedRealtime(), requested = request != answered)) {
                link.send(run.message(System.currentTimeMillis(), current))
            }
            answered = request
            val change = merge(
                cooks.filter { it != current }.map { },
                requests.filter { it != request }.map { },
            )
            val due = schedule.untilDue(SystemClock.elapsedRealtime())
            if (due == null) change.first() else withTimeoutOrNull(due) { change.first() }
        }
    }
}

/** The Data Layer's messages, each error caught and logged once. */
private class DataLayer(context: Context) {
    private val messages: MessageClient = Wearable.getMessageClient(context)
    private val capabilities: CapabilityClient = Wearable.getCapabilityClient(context)
    private val warned = AtomicBoolean(false)

    /**
     * Calls [requested] each time a watch app asks for the cooks, and each time the watches in reach
     * that have it change, while the process lives: a watch back in reach may have missed the last
     * message, "nothing followed" among them.
     */
    fun onRequest(requested: () -> Unit) {
        messages.addListener { event -> if (event.path == WatchPaths.REQUEST) requested() }
            .addOnFailureListener(::warn)
        capabilities.addListener({ requested() }, WatchPaths.CAPABILITY)
            .addOnFailureListener(::warn)
    }

    /** Sends [cooks] to every nearby watch that has the watch app, each apart from the others. */
    suspend fun send(cooks: WatchCooks) {
        val bytes = cooks.encode()
        val watches = attempt {
            capabilities.getCapability(WatchPaths.CAPABILITY, CapabilityClient.FILTER_REACHABLE).await()
                .nodes.filter { it.isNearby }
        } ?: return
        for (watch in watches) attempt { messages.sendMessage(watch.id, WatchPaths.COOKS, bytes).await() }
    }

    /**
     * Runs [call], or logs its failure and returns null: no Google Play services, no Wear OS app, a
     * watch just gone, a task cancelled on Google Play services' side, or one that does not end in
     * [CALL_TIMEOUT_MILLIS] and would hold the relay. Only the relay's own cancellation goes through.
     */
    private suspend fun <T> attempt(call: suspend () -> T): T? = try {
        withTimeout(CALL_TIMEOUT_MILLIS) { call() }
    } catch (failed: Exception) {
        currentCoroutineContext().ensureActive()
        warn(failed)
        null
    }

    private fun warn(failed: Exception) {
        if (warned.compareAndSet(false, true)) Log.d(TAG, "No watch to relay the cooks to", failed)
    }
}

private const val TAG = "WatchRelay"

/** How long one Data Layer call may take, well under the 30-second heartbeat. */
private const val CALL_TIMEOUT_MILLIS = 10_000L

/**
 * How long the relay waits, after the process starts with probes to restore, before it tells the
 * watch that no cook is followed: the service publishes a restored probe on its first tick, a
 * second after it starts, and restores none without the permission to connect.
 */
private const val RESTORING_MILLIS = 10_000L
