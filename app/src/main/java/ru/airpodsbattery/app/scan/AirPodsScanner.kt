package ru.airpodsbattery.app.scan

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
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
    private var flushRunnable: Runnable? = null
    private var onAd: ((ParsedAd) -> Unit)? = null
    private var onDiagnostics: ((ScanDiagnostics) -> Unit)? = null
    private var diagnostics = ScanDiagnostics()
    private val samplesByKey = LinkedHashMap<String, ApplePacketSample>()
    private val typeCounts = LinkedHashMap<Int, Int>()
    private val seenDevices = LinkedHashSet<String>()

    fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    @SuppressLint("MissingPermission")
    fun start(
        onAd: (ParsedAd) -> Unit,
        onDiagnostics: (ScanDiagnostics) -> Unit = {},
    ): Boolean {
        stop()
        val btAdapter = adapter ?: return false
        if (!hasScanPermissions(appContext)) return false
        val scanner = try {
            if (!btAdapter.isEnabled) return false
            btAdapter.bluetoothLeScanner
        } catch (_: SecurityException) {
            return false
        } ?: return false

        this.onAd = onAd
        this.onDiagnostics = onDiagnostics
        samplesByKey.clear()
        typeCounts.clear()
        seenDevices.clear()

        val offloadFiltering = try {
            btAdapter.isOffloadedFilteringSupported
        } catch (_: Exception) {
            false
        }
        val offloadBatching = try {
            btAdapter.isOffloadedScanBatchingSupported
        } catch (_: Exception) {
            false
        }
        diagnostics = ScanDiagnostics(
            offloadFilteringSupported = offloadFiltering,
            offloadBatchingSupported = offloadBatching,
            bondedDevices = readBondedDevices(btAdapter),
        )
        onDiagnostics(diagnostics)

        // Аппаратный ScanFilter не используем: на части телефонов (Samsung) офлоад-фильтр
        // и батчинг теряют или задерживают пакеты AirPods. Фильтруем по Company ID в коде
        // и периодически выталкиваем накопленные результаты через flushPendingScanResults().
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0L)
            .build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleResult(it) }
            }

            override fun onScanFailed(errorCode: Int) {
                mainHandler.post {
                    diagnostics = diagnostics.copy(lastErrorCode = errorCode)
                    onDiagnostics?.invoke(diagnostics)
                }
            }
        }

        return try {
            scanner.startScan(emptyList(), settings, callback)
            scanCallback = callback
            scanning = true
            val flush = object : Runnable {
                override fun run() {
                    if (!scanning) return
                    try {
                        scanner.flushPendingScanResults(callback)
                    } catch (_: Exception) {
                        // Сканер уже недоступен — просто ждём следующей попытки или stop().
                    }
                    mainHandler.postDelayed(this, FLUSH_INTERVAL_MS)
                }
            }
            flushRunnable = flush
            mainHandler.postDelayed(flush, FLUSH_INTERVAL_MS)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun readBondedDevices(btAdapter: BluetoothAdapter): List<String> = try {
        btAdapter.bondedDevices.orEmpty().mapNotNull { device ->
            try {
                val name = device.name?.takeIf { it.isNotBlank() } ?: "без имени"
                "$name (${device.address})"
            } catch (_: SecurityException) {
                null
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun handleResult(result: ScanResult) {
        val record = result.scanRecord
        val appleData = record?.manufacturerSpecificData?.get(AirPodsParser.APPLE_COMPANY_ID)
        val parsed = appleData?.let { AirPodsParser.parseManufacturerData(it) }
        val address = try {
            result.device.address
        } catch (_: Exception) {
            "?"
        }
        val rssi = result.rssi
        val deviceSample = "$address ($rssi dBm)"
        val appleHex = appleData?.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        val types = appleData?.let { messageTypes(it) }.orEmpty()

        mainHandler.post {
            if (!scanning) return@post
            var next = diagnostics.copy(allResults = diagnostics.allResults + 1)
            if (seenDevices.size < DEVICE_SAMPLE_LIMIT && seenDevices.add(deviceSample)) {
                next = next.copy(deviceSamples = seenDevices.toList())
            }
            if (appleHex != null) {
                next = next.copy(appleAds = next.appleAds + 1)
                if (parsed != null) next = next.copy(parsedAds = next.parsedAds + 1)
                types.forEach { type -> typeCounts[type] = (typeCounts[type] ?: 0) + 1 }
                next = next.copy(appleTypeCounts = typeCounts.toMap())
                val key = "$appleHex|$address"
                val existing = samplesByKey[key]
                if (existing != null) {
                    samplesByKey[key] = existing.copy(rssi = rssi, count = existing.count + 1)
                    next = next.copy(appleSamples = samplesByKey.values.toList())
                } else if (samplesByKey.size < SAMPLE_LIMIT) {
                    samplesByKey[key] = ApplePacketSample(hex = appleHex, address = address, rssi = rssi, count = 1)
                    next = next.copy(appleSamples = samplesByKey.values.toList())
                }
            }
            diagnostics = next
            onDiagnostics?.invoke(next)
            if (parsed != null) onAd?.invoke(parsed)
        }
    }

    private fun messageTypes(data: ByteArray): List<Int> {
        val types = mutableListOf<Int>()
        var offset = 0
        while (offset + 2 <= data.size) {
            val type = data[offset].toInt() and 0xFF
            val length = data[offset + 1].toInt() and 0xFF
            types += type
            val nextOffset = offset + 2 + length
            if (nextOffset > data.size) break
            offset = nextOffset
        }
        if (types.isEmpty() && data.isNotEmpty()) types += data[0].toInt() and 0xFF
        return types
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        flushRunnable?.let { mainHandler.removeCallbacks(it) }
        flushRunnable = null
        if (!scanning) return
        scanning = false
        val callback = scanCallback
        scanCallback = null
        if (callback == null) return
        try {
            if (hasScanPermissions(appContext)) {
                adapter?.bluetoothLeScanner?.stopScan(callback)
            }
        } catch (_: Exception) {
            // Сканер уже недоступен (например, Bluetooth выключили) — игнорируем.
        }
    }

    companion object {
        private const val FLUSH_INTERVAL_MS = 400L
        private const val SAMPLE_LIMIT = 6
        private const val DEVICE_SAMPLE_LIMIT = 8
    }
}
