// `probe-pairing` › System pairing dialog and Saved probes, on Android: the request for the picked
// device, the dialog's result saved without a bond, and the associations behind forgetting and
// the clean-up at start, against Robolectric's Companion Device Manager.
package org.rotisseur.system

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AssociationInfoBuilder
import org.robolectric.util.ReflectionHelpers
import org.rotisseur.pairing.Association
import org.rotisseur.pairing.Associations
import org.rotisseur.pairing.SavedProbe
import org.rotisseur.pairing.SavedProbeStore
import org.rotisseur.pairing.SavedProbes
import org.rotisseur.pairing.SavedProbesSerializer

private const val THERMOMIX = "thermomix-sensor"

/**
 * The core's address key, an address in upper case, for the store: Robolectric's Android never
 * loads the core's native library. `:pairing` tests the store with the core's own.
 */
private val ADDRESS_KEY: (String) -> String = String::uppercase

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class CompanionPairingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(CompanionDeviceManager::class.java)
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter

    @Before
    fun grantNearbyDevices() {
        shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    }

    @Test
    fun `request for the picked device`() {
        val request = associationRequest(madeUpAddress(0xAB).lowercase())

        val filters = ReflectionHelpers.callInstanceMethod<List<*>>(request, "getDeviceFilters")
        val filter = ReflectionHelpers.callInstanceMethod<android.bluetooth.le.ScanFilter>(
            filters.single() as BluetoothLeDeviceFilter,
            "getScanFilter",
        )
        assertEquals(madeUpAddress(0xAB), filter.deviceAddress)
        assertNull(filter.deviceName)
        assertNull(filter.serviceUuid)
        assertTrue(ReflectionHelpers.callInstanceMethod<Boolean>(request, "isSingleDevice"))
    }

    @Test
    fun `association`() = runTest {
        val address = madeUpAddress(1)
        val store = SavedProbeStore(dataStore(backgroundScope), CompanionAssociations(manager), ADDRESS_KEY)
        val sender = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender

        // Android finds the device and hands over its dialog.
        val dialog = async(start = CoroutineStart.UNDISPATCHED) { manager.awaitDialog(associationRequest(address)) }
        assertEquals(address, requestedAddress(shadowOf(manager).lastAssociationRequest))
        foundDevice(shadowOf(manager).lastAssociationCallback, sender)
        assertEquals(sender, dialog.await())

        // The person approves: Android records the association and returns it.
        val association = checkNotNull(associationFromResult(Activity.RESULT_OK, approval(address, id = 7)))
        assertEquals(address, association.address)
        assertEquals(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 7 else null, association.id)
        val probe = SavedProbe(THERMOMIX, association.address, associationId = association.id)
        store.save(probe)

        assertEquals(listOf(probe), store.cleanUp(), "the clean-up at start finds the association")
        assertTrue(adapter.bondedDevices.isEmpty())
        assertEquals(BluetoothDevice.BOND_NONE, adapter.getRemoteDevice(address).bondState)
    }

    @Test
    fun `a cancelled dialog saves nothing`() {
        assertNull(associationFromResult(Activity.RESULT_CANCELED, null))
        assertNull(associationFromResult(Activity.RESULT_CANCELED, approval(madeUpAddress(1), id = 7)))
    }

    @Test
    fun `forget a probe`() = runTest {
        val probe = SavedProbe(THERMOMIX, madeUpAddress(1), associationId = 1)
        val other = SavedProbe(THERMOMIX, madeUpAddress(2), associationId = 2)
        recordAssociation(probe.address, id = 1)
        recordAssociation(other.address, id = 2)
        val associations = CompanionAssociations(manager)
        val store = SavedProbeStore(dataStore(backgroundScope), associations, ADDRESS_KEY)
        store.save(probe)
        store.save(other)

        // Saved in lower case, the address still finds its association.
        store.forget(probe.copy(address = probe.address.lowercase()))

        assertEquals(listOf(other), store.probes.first())
        assertEquals(listOf(other.address), associations.current().map(Association::address))
    }

    @Test
    fun `forget a probe whose association the system settings removed meanwhile`() = runTest {
        val probe = SavedProbe(THERMOMIX, madeUpAddress(1), associationId = 1)
        recordAssociation(probe.address, id = 1)
        val system = CompanionAssociations(manager)
        val read = system.current()
        system.release(read.single())
        // The store still holds the associations it read before the system settings removed it.
        val store = SavedProbeStore(
            dataStore(backgroundScope),
            object : Associations by system {
                override suspend fun current() = read
            },
            ADDRESS_KEY,
        )
        store.save(probe)

        store.forget(probe)

        assertEquals(emptyList(), store.probes.first())
    }

    @Test
    fun `association removed outside the app`() = runTest {
        val kept = SavedProbe(THERMOMIX, madeUpAddress(1), associationId = 1)
        val removed = SavedProbe(THERMOMIX, madeUpAddress(2), associationId = 2)
        recordAssociation(kept.address, id = 1)
        val store = SavedProbeStore(dataStore(backgroundScope), CompanionAssociations(manager), ADDRESS_KEY)
        store.save(kept)
        store.save(removed)

        assertEquals(listOf(kept), store.cleanUp())
    }

    private fun dataStore(scope: CoroutineScope): DataStore<SavedProbes> =
        DataStoreFactory.create(SavedProbesSerializer, scope = scope) { folder.newFile("saved-probes.json").also { it.delete() } }

    /** The association Android records once the person approves the device at [address]. */
    private fun recordAssociation(address: String, id: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowOf(manager).addAssociation(associationInfo(address, id))
        } else {
            shadowOf(manager).addAssociation(address)
        }
    }

    /** The dialog's result once the person approves the device at [address], recorded with [id]. */
    private fun approval(address: String, id: Int): Intent {
        recordAssociation(address, id)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent().putExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, associationInfo(address, id))
        } else {
            // A Bluetooth LE filter's result: the scan result Android matched.
            @Suppress("DEPRECATION")
            Intent().putExtra(
                CompanionDeviceManager.EXTRA_DEVICE,
                scanResult(adapter.getRemoteDevice(address), advertisingPacket(services = listOf(MADE_UP_SERVICE))),
            )
        }
    }

    private fun associationInfo(address: String, id: Int) =
        AssociationInfoBuilder.newBuilder()
            .setId(id)
            .setUserId(0)
            .setPackageName(context.packageName)
            .setDeviceMacAddress(address)
            .build()

    private fun requestedAddress(request: AssociationRequest): String {
        val filter = ReflectionHelpers.callInstanceMethod<List<*>>(request, "getDeviceFilters").single()
        return checkNotNull(ReflectionHelpers.callInstanceMethod<android.bluetooth.le.ScanFilter>(filter, "getScanFilter").deviceAddress)
    }

    /** Android's callback once it finds the device: renamed in API 33. */
    private fun foundDevice(callback: CompanionDeviceManager.Callback, sender: android.content.IntentSender) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            callback.onAssociationPending(sender)
        } else {
            @Suppress("DEPRECATION")
            callback.onDeviceFound(sender)
        }
    }
}
