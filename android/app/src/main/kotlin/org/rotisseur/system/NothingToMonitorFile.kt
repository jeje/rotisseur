// The probes whose monitoring ended after a while with nothing to monitor, kept in the app's private
// storage so that the list still says so once Android ended the app's process
// (`cook-monitoring` › Nothing to monitor ends monitoring).
package org.rotisseur.system

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/**
 * The file of probes whose monitoring ended with nothing to monitor, why, and the probe whose
 * message the person has not seen yet. A probe stays in it until it is monitored again or
 * forgotten, and its message goes with it. Addresses are kept in upper case, as [Association]
 * keeps them: Android gives them in either case.
 */
class NothingToMonitorFile(context: Context) {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Monitoring of the probe at [address] ended with nothing to monitor, for [cause]; its message is owed. */
    fun ended(address: String, cause: NothingToMonitor.Cause) = preferences.edit {
        putBoolean(key(address), cause == NothingToMonitor.Cause.NO_SIGNAL)
        putString(UNSEEN, address.uppercase())
    }

    /** The probe at [address] is monitored again, or forgotten: neither its row nor its message says so. */
    fun clear(address: String) = preferences.edit {
        remove(key(address))
        if (preferences.getString(UNSEEN, null) == address.uppercase()) remove(UNSEEN)
    }

    /** The message of the probe at [address] showed; another probe's, owed since, still is. */
    fun seen(address: String) = preferences.edit {
        if (preferences.getString(UNSEEN, null) == address.uppercase()) remove(UNSEEN)
    }

    /** What the file holds now, then on every change. */
    fun changes(): Flow<NothingToMonitor> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        send(read())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    /** What the file holds. */
    fun read(): NothingToMonitor {
        val probes = preferences.all.filterKeys { it.startsWith(PREFIX) }.map { (key, noSignal) ->
            key.removePrefix(PREFIX) to if (noSignal == true) NothingToMonitor.Cause.NO_SIGNAL else NothingToMonitor.Cause.NO_COOK
        }.toMap()
        return NothingToMonitor(probes, preferences.getString(UNSEEN, null)?.takeIf { it in probes })
    }

    private fun key(address: String) = PREFIX + address.uppercase()

    private companion object {
        const val FILE = "nothing-to-monitor"
        const val PREFIX = "probe:"
        const val UNSEEN = "unseen"
    }
}

/**
 * The probes, by their addresses in upper case, whose monitoring ended with nothing to monitor, with
 * its cause, and the address of the probe whose message is still [unseen], if any.
 */
data class NothingToMonitor(val probes: Map<String, Cause>, val unseen: String?) {
    /** Why the probe at [address] ended so, or null when it did not. */
    operator fun get(address: String): Cause? = probes[address.uppercase()]

    /** Why monitoring had nothing to monitor when it ended. */
    enum class Cause {
        /** The probe heard, with no cook under way and no target set. */
        NO_COOK,

        /** The probe unheard, out of reach or lost. */
        NO_SIGNAL,
    }
}
