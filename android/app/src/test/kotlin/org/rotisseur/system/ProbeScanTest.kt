// `probe-pairing` › Supported probes only, on Android: the drivers' rules as Android's scan
// filters, and what a scan result hands the pairing module.
package org.rotisseur.system

import android.Manifest
import android.bluetooth.BluetoothManager
import android.os.Build
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.rotisseur.pairing.AddressType
import org.rotisseur.pairing.ScanFilterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [MIN_SDK, RECENT_SDK])
class ProbeScanTest {
    private val context = RuntimeEnvironment.getApplication()
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter

    @Before
    fun grantNearbyDevices() {
        shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    }

    @Test
    fun `only a device that passes a driver's rule reaches the app`() = runTest {
        val scanner = checkNotNull(adapter.bluetoothLeScanner)
        val unrelated = scanResult(adapter.getRemoteDevice(madeUpAddress(1)), advertisingPacket(name = "Speaker"))
        val probe = scanResult(adapter.getRemoteDevice(madeUpAddress(2)), advertisingPacket(services = listOf(MADE_UP_SERVICE)))
        shadowOf(scanner).addScanResult(unrelated)
        shadowOf(scanner).addScanResult(probe)

        val filters = androidScanFilters(listOf(ScanFilterSpec(name = null, serviceUuid = MADE_UP_SERVICE)))
        val sighting = scanner.sightings(filters).first()

        assertEquals(madeUpAddress(2), sighting.address)
        assertTrue(shadowOf(scanner).activeScans.isEmpty(), "the scan stops with its collector")
    }

    @Test
    fun `a name rule and a service rule are each one filter`() {
        val filters = androidScanFilters(
            listOf(ScanFilterSpec(name = "Probe", serviceUuid = null), ScanFilterSpec(name = null, serviceUuid = MADE_UP_SERVICE)),
        )

        assertEquals(listOf("Probe", null), filters.map { it.deviceName })
        assertEquals(listOf(null, MADE_UP_SERVICE), filters.map { it.serviceUuid?.uuid })
    }

    @Test
    fun `a sighting carries the name, the services, the manufacturer data and the address type`() {
        val packet = advertisingPacket(
            name = "Probe",
            services = listOf(MADE_UP_SERVICE),
            manufacturerData = mapOf(0xFFFF to byteArrayOf(0x01, 0x02)),
        )

        val sighting = scanResult(adapter.randomAddressDevice(madeUpAddress(3)), packet, rssi = -48).toSighting()

        assertEquals(madeUpAddress(3), sighting.address)
        assertEquals(-48, sighting.rssi)
        assertEquals("Probe", sighting.advertisement.localName)
        assertEquals(listOf(MADE_UP_SERVICE), sighting.advertisement.serviceUuids)
        val data = sighting.advertisement.manufacturerData.single()
        assertEquals<UShort>(0xFFFFu, data.companyId)
        assertTrue(data.data.contentEquals(byteArrayOf(0x01, 0x02)))
        val expected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) AddressType.RANDOM else null
        assertEquals(expected, sighting.addressType)
    }

    // `probe-pairing` › Scan list, "Signal not measured": Android's 127 reaches the core as it is.
    @Test
    fun `a signal Android could not measure goes on as reported`() {
        val device = adapter.randomAddressDevice(madeUpAddress(4))
        val packet = advertisingPacket(name = "Probe")

        assertEquals(127, scanResult(device, packet, rssi = 127).toSighting().rssi)
    }
}
