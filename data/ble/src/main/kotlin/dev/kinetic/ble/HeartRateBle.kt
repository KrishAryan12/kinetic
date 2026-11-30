package dev.kinetic.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID
import kotlin.math.sqrt

/** One Heart Rate Measurement notification (Bluetooth SIG Heart Rate Service 0x180D, characteristic 0x2A37). */
data class HrMeasurement(val bpm: Int, val contact: Boolean?, val energyKj: Int?, val rrMs: List<Double>, val atMs: Long)

/** Parser for 0x2A37 per the Heart Rate Profile spec. Pure; unit-tested. */
object HrParser {
    fun parse(b: ByteArray, atMs: Long): HrMeasurement? {
        if (b.isEmpty()) return null
        val flags = b[0].toInt() and 0xFF
        var o = 1
        fun u8() = (b[o].toInt() and 0xFF).also { o += 1 }
        fun u16() = ((b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)).also { o += 2 }
        return runCatching {
            val bpm = if (flags and 0x01 != 0) u16() else u8()
            val contact = if (flags and 0x04 != 0) flags and 0x02 != 0 else null // bit 2: contact feature supported
            val energy = if (flags and 0x08 != 0) u16() else null
            val rr = mutableListOf<Double>()
            if (flags and 0x10 != 0) while (o + 1 < b.size) rr += u16() * 1000.0 / 1024.0
            HrMeasurement(bpm, contact, energy, rr, atMs)
        }.getOrNull()?.takeIf { it.bpm in 25..250 }
    }

    /**
     * RMSSD of successive RR intervals (ms). A pair is used only if both beats are 300–2000 ms and differ by ≤ 20 %;
     * pairs touching an artefact are skipped rather than joined across the gap (which would invent a beat pair).
     */
    fun rmssd(rr: List<Double>): Double? {
        val ok = { v: Double -> v in 300.0..2000.0 }
        val diffs = rr.zipWithNext().filter { (a, b) -> ok(a) && ok(b) && kotlin.math.abs(b - a) / a <= 0.2 }.map { (a, b) -> b - a }
        if (diffs.size < 20) return null
        return sqrt(diffs.sumOf { it * it } / diffs.size)
    }
}

data class FoundDevice(val address: String, val name: String?, val rssi: Int)

sealed interface Link {
    data object Idle : Link
    data object Connecting : Link
    data class Connected(val name: String?) : Link
    data class Failed(val reason: String) : Link
}

/**
 * Minimal BLE client: scan for devices advertising 0x180D, connect, enable notifications on 0x2A37.
 * Runs only while collected (i.e. while the Live screen is open). Needs BLUETOOTH_SCAN and BLUETOOTH_CONNECT.
 */
@SuppressLint("MissingPermission")
class HeartRateBle(private val context: Context) {
    companion object {
        val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun available() = adapter?.isEnabled == true

    fun scan(): Flow<List<FoundDevice>> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner ?: run { trySend(emptyList()); close(); return@callbackFlow }
        val seen = LinkedHashMap<String, FoundDevice>()
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                seen[r.device.address] = FoundDevice(r.device.address, r.scanRecord?.deviceName ?: runCatching { r.device.name }.getOrNull(), r.rssi)
                trySend(seen.values.sortedByDescending { it.rssi })
            }
            override fun onScanFailed(errorCode: Int) { close(IllegalStateException("Scan failed ($errorCode)")) }
        }
        scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    /** Emits link state changes and measurements until the collector stops. */
    fun connect(address: String): Flow<Pair<Link, HrMeasurement?>> = callbackFlow {
        val device: BluetoothDevice = adapter?.getRemoteDevice(address) ?: run { trySend(Link.Failed("Bluetooth is off") to null); close(); return@callbackFlow }
        trySend(Link.Connecting to null)
        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> g.discoverServices()
                    BluetoothProfile.STATE_DISCONNECTED -> trySend(Link.Failed(if (status == 0) "Disconnected" else "Connection lost ($status)") to null)
                }
            }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val ch = g.getService(SERVICE)?.getCharacteristic(MEASUREMENT)
                if (ch == null) { trySend(Link.Failed("This device doesn't share heart rate (no 0x180D). On the band, turn on heart-rate sharing.") to null); return }
                g.setCharacteristicNotification(ch, true)
                ch.getDescriptor(CCCD)?.let { g.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
                trySend(Link.Connected(runCatching { device.name }.getOrNull()) to null)
            }
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
                if (ch.uuid == MEASUREMENT) HrParser.parse(value, System.currentTimeMillis())?.let { trySend(Link.Connected(runCatching { device.name }.getOrNull()) to it) }
            }
        }
        val gatt = device.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
        awaitClose { runCatching { gatt.disconnect(); gatt.close() } }
    }
}
