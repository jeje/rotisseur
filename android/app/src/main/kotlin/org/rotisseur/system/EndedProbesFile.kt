// The probes whose monitoring the person ended away from their charger, kept in the app's private
// storage so that their charger appearing again does not start monitoring on its own until the
// probe went back in it (`cook-monitoring` › Probe taken out of its charger).
package org.rotisseur.system

import android.content.Context
import androidx.core.content.edit

/**
 * The file of probes ended away from their charger: "Stop following", "Done", or the summary's
 * time up. Android cannot tell the app that a probe went back in its charger once monitoring
 * ended; a docked probe with its lid closed advertises nothing, so its charger disappears. A
 * charger gone for [BACK_IN_CHARGER_MILLIS] or more, then back, counts as the probe taken out of
 * it again. Addresses are kept in upper case, as [Association] keeps them: Android gives them in
 * either case. Its file name and keys never change, or an update would start a probe the person ended.
 */
class EndedProbesFile(context: Context) {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * Monitoring of the probe at [address] ended away from its charger: in sight, or out of it since
     * [chargerGoneSinceMillis], wall clock, when the probe was no longer heard. Android tells
     * nothing more of a charger already gone.
     */
    fun ended(address: String, chargerGoneSinceMillis: Long? = null) =
        preferences.edit { putLong(key(address), chargerGoneSinceMillis ?: PRESENT) }

    /** The probe at [address] is monitored again, back in its charger or forgotten. */
    fun clear(address: String) = preferences.edit { remove(key(address)) }

    /** The charger of the probe at [address] disappeared at [atMillis], wall clock. */
    fun disappeared(address: String, atMillis: Long) {
        val key = key(address)
        if (preferences.contains(key)) preferences.edit { putLong(key, atMillis) }
    }

    /**
     * The charger of the probe at [address] appeared at [atMillis], wall clock: whether monitoring
     * may start on its own. A probe never ended away from its charger may; one ended so may once it
     * was gone long enough to have been back in its charger, and is then no longer kept.
     */
    fun appeared(address: String, atMillis: Long): Boolean {
        val key = key(address)
        if (!preferences.contains(key)) return true
        val gone = preferences.getLong(key, PRESENT).takeUnless { it == PRESENT }
        val back = backInCharger(gone, atMillis)
        preferences.edit { if (back) remove(key) else putLong(key, PRESENT) }
        return back
    }

    private fun key(address: String) = address.uppercase()

    private companion object {
        const val FILE = "ended-probes"

        /** The charger seen since monitoring ended. */
        const val PRESENT = -1L
    }
}

/** How long a charger stays out of sight, at least, for its probe to count as back in it. */
const val BACK_IN_CHARGER_MILLIS = 5 * 60 * 1000L

/** Whether a charger gone since [goneSinceMillis] and back at [appearedAtMillis] had its probe back in. */
fun backInCharger(goneSinceMillis: Long?, appearedAtMillis: Long): Boolean =
    goneSinceMillis != null && appearedAtMillis - goneSinceMillis >= BACK_IN_CHARGER_MILLIS
