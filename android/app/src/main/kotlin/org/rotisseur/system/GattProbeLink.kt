// A probe's connection, on Android: the driver's connection script, read and subscribe only, the
// frames it brings to `:monitoring`, and what `:monitoring` says to do once it ends (`cook-monitoring`
// › Automatic reconnection, Charger slots explained, Docking ends monitoring).
package org.rotisseur.system

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanFilter
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.rotisseur.cook.MonitoredProbe
import org.rotisseur.cook.ProbeLink
import org.rotisseur.monitoring.AlertChange
import org.rotisseur.monitoring.CookMonitor
import org.rotisseur.monitoring.Ending
import org.rotisseur.monitoring.MonitorState
import org.rotisseur.monitoring.NextStep
import uniffi.rotisseur_uniffi.FrameLog
import uniffi.rotisseur_uniffi.GattOperation
import uniffi.rotisseur_uniffi.drivers

/** The descriptor that turns a characteristic's notifications on: the only one Rotisseur writes. */
private val CLIENT_CHARACTERISTIC_CONFIGURATION: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

/** How long the charger is listened to, after a failed connection, to tell D8 from out of reach. */
private const val ADVERTISING_LISTEN_MILLIS = 10_000L

/** The log's tag: `adb logcat -s GattProbeLink` shows the frames the driver rejects. */
private const val TAG = "GattProbeLink"

/** How often the connection's signal is read once the script has run. */
private const val SIGNAL_MILLIS = 5_000L

/**
 * The ATT MTU asked for before the connection script: the largest the protocol allows, 512 bytes
 * of value plus headers, which Android 14 and later ask for whatever the value given. A
 * notification carries at most the MTU less 3 bytes: at the default MTU of 23, a 31-byte
 * `EstimatorCookStatus` frame arrives cut to 20 bytes, and the driver drops it (docs/PROTOCOL.md
 * § 3, § 4.2). The charger answers with what it accepts, 185 on the Mac bench.
 */
private const val ATT_MTU = 517

/**
 * How long the MTU's answer is waited for before the script runs at whatever MTU the connection
 * has: an exchange takes a few connection events, and the link reads as silent 10 s after the
 * connection opens.
 */
private const val MTU_WAIT_MILLIS = 2_000L

/**
 * One probe monitored over Bluetooth, [acknowledged] when the person said "Got it" before Android
 * restarted the service, and [startCoreCelsius] the core its cook started from, kept by then. It connects with `autoConnect`, so Android connects once the
 * charger is in reach and keeps no scan running, asks for a larger MTU so that no frame arrives
 * cut, then runs its driver's connection script one operation at a time. The MTU exchange is an
 * ATT request, not a write: it never writes a characteristic and never bonds (docs/PROTOCOL.md § 5).
 *
 * The service checks `BLUETOOTH_CONNECT` before it builds a link: Android's calls here need it.
 */
@SuppressLint("MissingPermission")
class GattProbeLink(
    private val context: Context,
    override val probe: MonitoredProbe,
    acknowledged: Boolean = false,
    startCoreCelsius: Float? = null,
) : ProbeLink {
    private val monitoring = CookMonitor(probe.driverKey, acknowledged, startCoreCelsius) { rejected ->
        // For adb: the screen shows a problem once three frames of one content are rejected.
        Log.w(TAG, rejected.description)
    }

    /** The raw frame log, off until adb enables it (docs/DIAGNOSTICS.md). */
    private val frameLog = FrameLogcat(FrameLog(probe.driverKey))
    private val script: List<GattOperation> =
        drivers().firstOrNull { it.key == probe.driverKey }?.connectionScript.orEmpty()
    private val adapter = checkNotNull(context.getSystemService(BluetoothManager::class.java).adapter) {
        "The manifest requires Bluetooth LE"
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()
    private var gatt: BluetoothGatt? = null

    /** Whether `:monitoring` wants the connection: from the start until D8 or the end. */
    private var wanted = false

    /** Whether the service let the link go: nothing connects any more, whatever comes late. */
    private var closed = false
    private var pending: ArrayDeque<GattOperation> = ArrayDeque()
    private var scriptDone = false

    /** Whether the connection waits for its MTU exchange before its script starts. */
    private var awaitingMtu = false

    /**
     * Whether a failed connection's charger is being listened to. Nothing connects meanwhile: a
     * connection opened then would be closed by the step the listening ends with.
     */
    private var checking = false

    /** When the timer last asked for the connection's signal strength. */
    private var signalReadMillis: Long? = null

    override fun start() = connect()

    override fun tick(atMillis: Long) {
        monitoring.tick(atMillis)
        val connection = synchronized(lock) { gatt.takeIf { scriptDone } } ?: return
        if (signalReadMillis?.let { atMillis - it < SIGNAL_MILLIS } == true) return
        signalReadMillis = atMillis
        connection.readRemoteRssi()
    }

    override fun state(atMillis: Long): MonitorState = monitoring.state(atMillis)

    override fun takeAlerts(): List<AlertChange> = monitoring.takeAlerts()

    override fun acknowledge() = monitoring.acknowledge()

    override fun retry() = act(monitoring.retry())

    override fun stop(ending: Ending) = act(monitoring.stop(ending))

    override fun bluetoothOn() {
        if (!synchronized(lock) { wanted }) return
        // A connection asked for before Bluetooth went off would never complete.
        disconnect()
        connect()
    }

    override fun wake() {
        val (wants, asked) = synchronized(lock) { wanted to (gatt != null) }
        when {
            !wants -> retry()
            !asked -> connect()
        }
    }

    override fun close() {
        scope.cancel()
        synchronized(lock) {
            closed = true
            wanted = false
        }
        disconnect()
        monitoring.close()
        frameLog.close()
    }

    /**
     * Asks Android for the connection; with Bluetooth off, [bluetoothOn] asks once it is back, and
     * while the charger is listened to, the step the listening ends with does.
     */
    private fun connect() {
        val device: BluetoothDevice = adapter.getRemoteDevice(probe.address)
        synchronized(lock) {
            // A connection that drops as the link closes says reconnect on Android's thread.
            if (closed) return
            wanted = true
            if (gatt != null || checking || !adapter.isEnabled) return
            scriptDone = false
            awaitingMtu = false
            pending = ArrayDeque(script)
            // The one call that connects with autoConnect on every API level the app supports.
            @Suppress("DEPRECATION")
            gatt = device.connectGatt(context, true, callback, BluetoothDevice.TRANSPORT_LE)
        }
    }

    private fun disconnect() {
        val connection = synchronized(lock) { gatt.also { gatt = null } } ?: return
        connection.disconnect()
        connection.close()
        // Once closed, Android calls back no more: the end of the connection is written here.
        frameLog.disconnected(SystemClock.elapsedRealtime())
    }

    /** Does what `:monitoring` said: Android's own reconnection, or wait, or end. */
    private fun act(step: NextStep) {
        disconnect()
        when (step) {
            NextStep.Reconnect -> connect()
            NextStep.WaitForPerson, is NextStep.End -> synchronized(lock) { wanted = false }
        }
    }

    /** Whether [connection] is the one the link holds, not one it dropped. */
    private fun current(connection: BluetoothGatt): Boolean = synchronized(lock) { gatt === connection }

    /**
     * Asks for a larger MTU, then runs the script once Android answers, or after [MTU_WAIT_MILLIS]
     * without an answer. A phone that refuses runs the script at the MTU it has: the temperatures
     * still come, from `ProbeTemp`.
     */
    private fun exchangeMtu(connection: BluetoothGatt) {
        synchronized(lock) {
            if (gatt !== connection) return
            awaitingMtu = true
        }
        if (!connection.requestMtu(ATT_MTU)) {
            startScript(connection)
            return
        }
        scope.launch {
            delay(MTU_WAIT_MILLIS)
            startScript(connection)
        }
    }

    /** Starts the script of a connection waiting for its MTU; once only, whoever calls first. */
    private fun startScript(connection: BluetoothGatt) {
        val waiting = synchronized(lock) {
            // A timer left by a closed connection must not clear the flag of the one after it.
            (gatt === connection && awaitingMtu).also { if (it) awaitingMtu = false }
        }
        if (waiting) next(connection)
    }

    /** The next operation of the script, or the script's end; a dropped connection has none. */
    private fun next(connection: BluetoothGatt) {
        val operation = synchronized(lock) {
            if (gatt !== connection) return
            pending.removeFirstOrNull().also { if (it == null) scriptDone = true }
        } ?: return
        val started = when (operation) {
            is GattOperation.Read -> characteristic(connection, operation.characteristic.service, operation.characteristic.characteristic)
                ?.let(connection::readCharacteristic) ?: false
            is GattOperation.Subscribe -> subscribe(connection, operation.characteristic.service, operation.characteristic.characteristic)
            // The app writes nothing yet: no driver it offers asks for a write (`appDrivers`).
            is GattOperation.Write -> false
        }
        // An operation that cannot start ends the connection: the script runs whole or not at all.
        if (!started) connection.disconnect()
    }

    /** Notifications on: Android's side, then the probe's own descriptor 0x2902. */
    private fun subscribe(connection: BluetoothGatt, service: UUID, uuid: UUID): Boolean {
        val characteristic = characteristic(connection, service, uuid) ?: return false
        val descriptor = characteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIGURATION) ?: return false
        if (!connection.setCharacteristicNotification(characteristic, true)) return false
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            connection.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.setValue(value) && connection.writeDescriptor(descriptor)
        }
    }

    private fun characteristic(connection: BluetoothGatt, service: UUID, uuid: UUID): BluetoothGattCharacteristic? =
        connection.getService(service)?.getCharacteristic(uuid)

    /** The connection ended or failed: before its script ran, the charger may have refused it. */
    private fun ended(connection: BluetoothGatt) {
        val wasScriptDone = synchronized(lock) {
            if (gatt !== connection) return
            if (!scriptDone) checking = true
            scriptDone
        }
        val now = SystemClock.elapsedRealtime()
        frameLog.disconnected(now)
        if (wasScriptDone) {
            act(monitoring.disconnected(now))
        } else {
            disconnect()
            scope.launch {
                val advertising = try {
                    chargerAdvertising()
                } finally {
                    synchronized(lock) { checking = false }
                }
                act(monitoring.connectionFailed(SystemClock.elapsedRealtime(), advertising))
            }
        }
    }

    /**
     * Whether the charger advertises: it is in reach, and refused the phone (D8). With Bluetooth
     * off, Android gives no scanner, and the charger reads as out of reach, never as D8.
     */
    private suspend fun chargerAdvertising(): Boolean {
        val scanner = adapter.bluetoothLeScanner ?: return false
        delay(scanStarts.reserve())
        val filter = ScanFilter.Builder().setDeviceAddress(probe.address).build()
        return withTimeoutOrNull(ADVERTISING_LISTEN_MILLIS) {
            scanner.sightings(listOf(filter)).catch { }.firstOrNull()
        } != null
    }

    private fun frame(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        val now = SystemClock.elapsedRealtime()
        frameLog.frame(characteristic.uuid, value, now)
        monitoring.frame(characteristic.uuid, value, now)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                // A connection dropped meanwhile, its callback already on its way, opens nothing.
                if (!current(gatt)) return
                val now = SystemClock.elapsedRealtime()
                frameLog.connected(now)
                monitoring.connected(now)
                if (!gatt.discoverServices()) gatt.disconnect()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                ended(gatt)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) exchangeMtu(gatt) else gatt.disconnect()
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && current(gatt)) frameLog.mtu(mtu, SystemClock.elapsedRealtime())
            // Whatever the outcome: at the default MTU, the script still brings the temperatures.
            startScript(gatt)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) frame(characteristic, value)
            next(gatt)
        }

        @Deprecated("Android 12 calls this one; 13 and later call the one with the value.")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value?.let { frame(characteristic, it) }
            next(gatt)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            frame(characteristic, value)
        }

        @Deprecated("Android 12 calls this one; 13 and later call the one with the value.")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            characteristic.value?.let { frame(characteristic, it) }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) next(gatt) else gatt.disconnect()
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            // As Android reported it: `:monitoring` reads 127, "not available", as no level.
            monitoring.signal(rssi.takeIf { status == BluetoothGatt.GATT_SUCCESS })
        }
    }
}
