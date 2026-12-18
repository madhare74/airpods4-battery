package ru.airpodsbattery.app.scan

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import ru.airpodsbattery.app.protocol.AirPodsParser
import ru.airpodsbattery.app.protocol.ParsedAd

fun hasScanPermissions(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

class AirPodsScanner(context: Context) {
    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        appContext.getSystemService(BluetoothManager::class.java)?.adapter
    private val mainHandler = Handler(Looper.getMainLooper())
    private var scanning = false
    private var scanCallback: ScanCallback? = null

    fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    @SuppressLint("MissingPermission")
    fun start(onAd: (ParsedAd) -> Unit): Boolean {
        stop()
        val btAdapter = adapter ?: return false
        if (!hasScanPermissions(appContext)) return false
        val scanner = try {
            if (!btAdapter.isEnabled) return false
            btAdapter.bluetoothLeScanner
        } catch (_: SecurityException) {
            return false
        } ?: return false

        val filterData = ByteArray(27).apply {
            this[0] = 0x07
            this[1] = 0x19
        }
        val filterMask = ByteArray(27).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xFF.toByte()
        }
        val filter = ScanFilter.Builder()
            .setManufacturerData(AirPodsParser.APPLE_COMPANY_ID, filterData, filterMask)
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                val data = record.manufacturerSpecificData?.get(AirPodsParser.APPLE_COMPANY_ID) ?: return
                val parsed = AirPodsParser.parseManufacturerData(data) ?: return
                mainHandler.post { onAd(parsed) }
            }
        }

        return try {
            scanner.startScan(listOf(filter), settings, callback)
            scanCallback = callback
            scanning = true
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        if (!scanning) return
        scanning = false
        val callback = scanCallback
        scanCallback = null
        try {
            if (hasScanPermissions(appContext)) {
                adapter?.bluetoothLeScanner?.stopScan(callback)
            }
        } catch (_: Exception) {
            // Сканер уже недоступен (например, Bluetooth выключили) — игнорируем.
        }
    }
}
