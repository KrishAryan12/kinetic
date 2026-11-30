package dev.kinetic.probe

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import java.io.File
import java.time.Instant
import java.util.UUID

data class BleSeen(val device: BluetoothDevice, val name: String?, val rssi: Int, val advertisesHrs: Boolean)

/** Phase 0 BLE check: Heart Rate Service 0x180D, RR-interval flag, Battery Service 0x180F. Permissions checked by caller. */
@SuppressLint("MissingPermission")
class BleProbe(private val context: Context, private val outFile: File, private val log: (String) -> Unit) {
    companion object {
        private fun u16(x: Int) = UUID.fromString("%08x-0000-1000-8000-00805f9b34fb".format(x))
        val HRS: UUID = u16(0x180D); val HRM: UUID = u16(0x2A37)
        val BAS: UUID = u16(0x180F); val BATT: UUID = u16(0x2A19)
        val CCCD: UUID = u16(0x2902)
    }

    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private var gatt: BluetoothGatt? = null
    private var scanCb: ScanCallback? = null
    var notifications = 0; private set
    var withRr = 0; private set
    private var firstAt: Instant? = null

    fun scan(onSeen: (BleSeen) -> Unit) {
        val scanner = adapter?.bluetoothLeScanner ?: return log("Bluetooth off or unavailable")
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val hrs = r.scanRecord?.serviceUuids?.contains(ParcelUuid(HRS)) == true
                onSeen(BleSeen(r.device, r.scanRecord?.deviceName ?: r.device.name, r.rssi, hrs))
            }
            override fun onScanFailed(errorCode: Int) = log("Scan failed: $errorCode")
        }
        scanCb = cb
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        log("Scanning… (unfiltered; devices advertising 0x180D are marked HRS)")
    }

    fun stopScan() { scanCb?.let { adapter?.bluetoothLeScanner?.stopScan(it) }; scanCb = null }

    fun connect(d: BluetoothDevice) {
        stopScan()
        notifications = 0; withRr = 0; firstAt = null
        log("Connecting to ${d.address}…")
        gatt = d.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                log("Connection state=$newState status=$status")
                if (newState == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val services = g.services.joinToString { it.uuid.toString().substring(4, 8) }
                log("Services: $services")
                append("services ${d.address}: $services")
                val hrm = g.getService(HRS)?.getCharacteristic(HRM)
                if (hrm == null) { log("No Heart Rate Measurement characteristic"); return }
                g.setCharacteristicNotification(hrm, true)
                hrm.getDescriptor(CCCD)?.let { g.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
            }

            override fun onDescriptorWrite(g: BluetoothGatt, desc: BluetoothGattDescriptor, status: Int) {
                log("HR notifications enabled (status $status)")
                g.getService(BAS)?.getCharacteristic(BATT)?.let { g.readCharacteristic(it) } ?: log("No Battery Service")
            }

            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (c.uuid == BATT) { val pct = value.firstOrNull()?.toInt()?.and(0xFF); log("Battery: $pct%"); append("battery $pct") }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                if (c.uuid != HRM) return
                val m = HrParser.parse(value) ?: return
                val now = Instant.now()
                if (firstAt == null) firstAt = now
                notifications++
                if (m.rrMs.isNotEmpty()) withRr++
                append("$now hr=${m.bpm} contact=${m.sensorContact} rr=${m.rrMs.joinToString(",") { "%.0f".format(it) }} raw=${value.joinToString("") { "%02x".format(it) }}")
                if (notifications % 5 == 1) log("HR ${m.bpm} bpm, RR=${m.rrMs.map { it.toInt() }} (n=$notifications, withRR=$withRr)")
            }
        })
    }

    fun disconnect() { gatt?.disconnect(); gatt?.close(); gatt = null; log("Disconnected. notifications=$notifications withRR=$withRr") }

    private fun append(line: String) = synchronized(this) { outFile.appendText(line + "\n") }
}
