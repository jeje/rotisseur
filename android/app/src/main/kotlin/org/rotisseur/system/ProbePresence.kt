// Monitoring that starts on its own: Android watches the saved probes' chargers, which advertise
// once their probe is out, and tells the app when one appears (`cook-monitoring` › Probe taken out
// of its charger). The person turns it off in Settings.
package org.rotisseur.system

import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.rotisseur.cook.MonitorService
import org.rotisseur.cook.Monitors
import org.rotisseur.cook.probeToMonitor
import org.rotisseur.pairing.Association

/** Settings' "Follow automatically", on unless the person turned it off. */
class MonitorAutomatically(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var on: Boolean
        get() = preferences.getBoolean(KEY, true)
        set(value) = preferences.edit { putBoolean(KEY, value) }

    private companion object {
        const val KEY = "follow-automatically"
    }
}

/**
 * Asks Android to watch every probe this app is associated with, and to call
 * [ProbePresenceService] when one appears. Android keeps the request with the association, across
 * restarts, and drops it with the association, when the probe is forgotten; asking again changes
 * nothing.
 */
suspend fun CompanionDeviceManager.observeProbes() {
    for (association in CompanionAssociations(this).current()) {
        val id = association.id
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && id != null) {
                startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(id).build())
            } else {
                @Suppress("DEPRECATION")
                startObservingDevicePresence(association.address)
            }
        } catch (refused: Exception) {
            // Released since current() read it, or refused: the other probes are still watched.
            Log.w(TAG, "Android refused to watch a probe", refused)
        }
    }
}

/**
 * Called by Android when a watched probe's charger appears or disappears. On appearing, it first
 * monitors again the probes kept on disk that Android ended with the app's process, whatever the
 * setting. Then it monitors the probe that appeared, as opening it in the list would, when "Follow
 * automatically" is on, the app may connect, and the person did not end its monitoring away from
 * its charger since it was last back in it ([EndedProbesFile]). Without the permission, it does
 * nothing: the list already leads the person to it (D2, D2b). A probe already monitored, whatever
 * the setting, is woken: one that waits for the person (D8) or lost its connection asks again.
 */
class ProbePresenceService : CompanionDeviceService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // API 31 and 32.
    @Deprecated("Android calls onDeviceAppeared(AssociationInfo) from API 33 on")
    override fun onDeviceAppeared(address: String) = appeared(address)

    @Deprecated("Android calls onDeviceDisappeared(AssociationInfo) from API 33 on")
    override fun onDeviceDisappeared(address: String) = disappeared(address)

    // API 33 to 35.
    @Deprecated("Android calls onDevicePresenceEvent from API 36 on")
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        associationInfo.deviceMacAddress?.let { appeared(it.toString()) }
    }

    @Deprecated("Android calls onDevicePresenceEvent from API 36 on")
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        associationInfo.deviceMacAddress?.let { disappeared(it.toString()) }
    }

    // API 36 on.
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        val presence: (String) -> Unit = when (event.event) {
            DevicePresenceEvent.EVENT_BLE_APPEARED -> ::appeared
            DevicePresenceEvent.EVENT_BLE_DISAPPEARED -> ::disappeared
            else -> return
        }
        scope.launch {
            val manager = getSystemService(CompanionDeviceManager::class.java)
            CompanionAssociations(manager).current()
                .firstOrNull { it.id == event.associationId }
                ?.let(Association::address)
                ?.let(presence)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun appeared(address: String) {
        MonitorService.resume(this)
        // Read whatever the setting, so that a probe back in its charger is known as such.
        val mayStart = EndedProbesFile(this).appeared(address, System.currentTimeMillis())
        val automatically = MonitorAutomatically(this).on && mayStart
        if (!automatically && Monitors.probes.value.isEmpty()) return
        scope.launch {
            val probe = probeToMonitor(address, savedProbes.data.first().probes) ?: return@launch
            // Android lets an associated app start its foreground service from here. A probe
            // already monitored is woken: its charger is back in reach.
            if (automatically || probe.address in Monitors.probes.value) {
                MonitorService.monitor(this@ProbePresenceService, probe)
            }
        }
    }

    private fun disappeared(address: String) = EndedProbesFile(this).disappeared(address, System.currentTimeMillis())
}

private const val TAG = "ProbePresence"
