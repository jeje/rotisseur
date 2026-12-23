// The probes the service monitors, kept in the app's private storage so that a service Android
// killed comes back with them (`cook-monitoring` › Monitoring survives the app's process).
package org.rotisseur.system

import android.content.Context
import androidx.core.content.edit
import org.json.JSONException
import org.json.JSONObject
import org.rotisseur.cook.MonitoredProbe

/**
 * A probe monitored, whether the person said "Got it" for its cook, and the core its cook started
 * from, which the progress bar counts from.
 */
data class KeptProbe(val probe: MonitoredProbe, val acknowledged: Boolean, val startCoreCelsius: Float? = null)

/**
 * The monitored probes' file. It is read when Android restarts the service, the app's process
 * starts or a watched probe's charger appears, and written
 * whenever a probe starts or ends being monitored, or its "Got it" or starting core changes. The file name and keys
 * never change, or an update would lose the probes of a cook under way.
 */
class MonitoredProbesFile(context: Context) {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The probes kept, in no particular order; an entry that cannot be read is dropped. */
    fun read(): List<KeptProbe> = preferences.all.mapNotNull { (address, value) ->
        try {
            val json = JSONObject(value as? String ?: return@mapNotNull null)
            KeptProbe(
                MonitoredProbe(address, json.getString(LABEL), json.getString(DRIVER)),
                json.optBoolean(ACKNOWLEDGED, false),
                json.optDouble(START_CORE).takeUnless(Double::isNaN)?.toFloat(),
            )
        } catch (_: JSONException) {
            null
        }
    }

    fun keep(kept: KeptProbe) {
        val json = JSONObject()
            .put(LABEL, kept.probe.label)
            .put(DRIVER, kept.probe.driverKey)
            .put(ACKNOWLEDGED, kept.acknowledged)
        kept.startCoreCelsius?.let { json.put(START_CORE, it.toDouble()) }
        preferences.edit { putString(kept.probe.address, json.toString()) }
    }

    fun forget(address: String) {
        preferences.edit { remove(address) }
    }

    private companion object {
        const val FILE = "followed-probes"
        const val LABEL = "label"
        const val DRIVER = "driver"
        const val ACKNOWLEDGED = "acknowledged"
        const val START_CORE = "start_core"
    }
}
