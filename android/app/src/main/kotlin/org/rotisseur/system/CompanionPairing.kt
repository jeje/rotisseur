// Pairing through Android's companion-device dialog, without a bond: the request for the probe
// picked in the app's list, the dialog's result, and this app's associations
// (`probe-pairing` › System pairing dialog, Saved probes).
package org.rotisseur.system

import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Parcelable
import androidx.annotation.RequiresApi
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.rotisseur.pairing.Association
import org.rotisseur.pairing.Associations

/**
 * The request for the probe at [address] alone: Android looks for that one device again, and asks
 * the person to approve it. The app's own scan already chose it with the drivers' filters.
 */
fun associationRequest(address: String): AssociationRequest =
    AssociationRequest.Builder()
        .addDeviceFilter(
            BluetoothLeDeviceFilter.Builder()
                // Android matches an address in upper case only.
                .setScanFilter(ScanFilter.Builder().setDeviceAddress(address.uppercase()).build())
                .build(),
        )
        .setSingleDevice(true)
        .build()

/** Android could not show its dialog, with its reason. */
class AssociationFailedException(reason: CharSequence?) : Exception("Association failed: $reason")

/** The dialog that asks the person to approve [request], once Android has found the device. */
suspend fun CompanionDeviceManager.awaitDialog(request: AssociationRequest): IntentSender =
    suspendCancellableCoroutine { continuation ->
        val callback = object : CompanionDeviceManager.Callback() {
            // From API 33 on.
            override fun onAssociationPending(intentSender: IntentSender) {
                if (continuation.isActive) continuation.resume(intentSender)
            }

            // Before API 33.
            @Deprecated("Android calls onAssociationPending from API 33 on")
            override fun onDeviceFound(intentSender: IntentSender) {
                if (continuation.isActive) continuation.resume(intentSender)
            }

            override fun onFailure(error: CharSequence?) {
                if (continuation.isActive) continuation.resumeWithException(AssociationFailedException(error))
            }
        }
        // A null handler: Android calls back on the main thread.
        associate(request, callback, null)
    }

/**
 * The association the dialog created, from its result, or null when the person cancelled. Its id
 * is null before API 33, which identifies an association by its address.
 */
fun associationFromResult(resultCode: Int, data: Intent?): Association? {
    if (resultCode != Activity.RESULT_OK || data == null) return null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val info = data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
        return info?.association()
    }
    @Suppress("DEPRECATION")
    return when (val device = data.getParcelableExtra<Parcelable>(CompanionDeviceManager.EXTRA_DEVICE)) {
        // A Bluetooth LE filter yields a scan result; a classic one, a device.
        is ScanResult -> Association(null, device.device.address)
        is BluetoothDevice -> Association(null, device.address)
        else -> null
    }
}

/** This app's associations, as the Companion Device Manager holds them. */
class CompanionAssociations(private val manager: CompanionDeviceManager) : Associations {
    override suspend fun current(): List<Association> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.myAssociations.mapNotNull { it.association() }
        } else {
            // As Android holds them: before API 33, it releases an association by this string.
            @Suppress("DEPRECATION")
            manager.associations.map { Association(null, it) }
        }

    override suspend fun release(association: Association) {
        val id = association.id
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && id != null) {
                manager.disassociate(id)
            } else {
                @Suppress("DEPRECATION")
                manager.disassociate(association.address)
            }
        } catch (refused: IllegalArgumentException) {
            // Android throws for an association it no longer holds: removed from the system
            // settings since current() read it, it is released already. Any other refusal stands.
            if (association in current()) throw refused
        }
    }
}

/**
 * This association, or null when it holds no device address. A `MacAddress` prints in lower case,
 * a `BluetoothDevice` in upper case: the address takes the device's.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun AssociationInfo.association(): Association? =
    deviceMacAddress?.let { Association(id, it.toString().uppercase()) }
