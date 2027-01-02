// What the Robolectric tests share: the SDKs they run on, made-up addresses, and the Android
// objects a scan delivers, built from synthetic advertising packets.
package org.rotisseur.system

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import android.os.Build
import java.util.UUID
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The oldest SDK the app supports, before the companion-device API changed, and a recent one. */
const val MIN_SDK = 31
const val RECENT_SDK = 36

/** The first Android that asks for the local network, Android 17. */
const val LOCAL_NETWORK_SDK = 37

/** A made-up address, from the range RFC 7042 reserves for documentation. */
fun madeUpAddress(n: Int): String = "00:00:5E:00:53:%02X".format(n)

/** A made-up service, standing for a driver's. */
val MADE_UP_SERVICE: UUID = UUID.fromString("6d0c3d6e-5b1a-4c43-9b7e-2f1d8a0c4e11")

/** One advertising packet: an optional name, 128-bit services, manufacturer data by company. */
fun advertisingPacket(
    name: String? = null,
    services: List<UUID> = emptyList(),
    manufacturerData: Map<Int, ByteArray> = emptyMap(),
): ByteArray {
    val structures = buildList {
        add(byteArrayOf(0x01, 0x06)) // Flags: LE General Discoverable, BR/EDR not supported.
        name?.let { add(byteArrayOf(0x09) + it.toByteArray()) }
        if (services.isNotEmpty()) add(byteArrayOf(0x07) + services.flatMap { it.littleEndian() })
        manufacturerData.forEach { (company, data) ->
            add(byteArrayOf(0xFF.toByte(), company.toByte(), (company shr 8).toByte()) + data)
        }
    }
    return structures.fold(byteArrayOf()) { packet, structure -> packet + structure.size.toByte() + structure }
}

private fun UUID.littleEndian(): List<Byte> =
    (0 until 8).map { (leastSignificantBits shr (8 * it)).toByte() } +
        (0 until 8).map { (mostSignificantBits shr (8 * it)).toByte() }

/**
 * A device at [address] with a random address type, as a scan hands it over: Android tells the
 * type from API 33 on, and the app reads it from API 35 on.
 */
fun BluetoothAdapter.randomAddressDevice(address: String): BluetoothDevice =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getRemoteLeDevice(address, BluetoothDevice.ADDRESS_TYPE_RANDOM)
    } else {
        getRemoteDevice(address)
    }

/** The scan result of [device] advertising [packet]. */
fun scanResult(device: BluetoothDevice, packet: ByteArray, rssi: Int = -60): ScanResult {
    // ScanRecord has no public constructor: Android parses it from the packet's bytes.
    val record = ReflectionHelpers.callStaticMethod<ScanRecord>(
        ScanRecord::class.java,
        "parseFromBytes",
        ClassParameter.from(ByteArray::class.java, packet),
    )
    return ScanResult(
        device,
        0,
        BluetoothDevice.PHY_LE_1M,
        ScanResult.PHY_UNUSED,
        ScanResult.SID_NOT_PRESENT,
        ScanResult.TX_POWER_NOT_PRESENT,
        rssi,
        ScanResult.PERIODIC_INTERVAL_NOT_PRESENT,
        record,
        0L,
    )
}
