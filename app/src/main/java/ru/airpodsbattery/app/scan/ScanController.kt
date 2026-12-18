package ru.airpodsbattery.app.scan

import android.content.Context
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.airpodsbattery.app.App
import ru.airpodsbattery.app.data.BatteryStore
import ru.airpodsbattery.app.model.AirPodsSnapshot
import ru.airpodsbattery.app.widget.BatteryWidgetProvider

data class UiState(
    val scanning: Boolean = false,
    val snapshot: AirPodsSnapshot? = null,
    val error: String? = null,
    val notFound: Boolean = false,
    val diagnostics: ScanDiagnostics? = null,
    val locationEnabled: Boolean? = null,
    val aapStatus: String? = null,
    val lastCrash: String? = null,
)

fun isLocationEnabled(context: Context): Boolean = try {
    context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
} catch (_: Exception) {
    false
}

class ScanController(context: Context) {
    private val appContext = context.applicationContext
    private val scanner = AirPodsScanner(appContext)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var accumulator = ScanAccumulator()
    private var stopRunnable: Runnable? = null
    private var scanJob: Job? = null

    var state by mutableStateOf(
        UiState(
            snapshot = BatteryStore.load(appContext),
            lastCrash = App.lastCrash(appContext),
        ),
    )
        private set

    fun isBluetoothEnabled(): Boolean = scanner.isBluetoothEnabled()

    fun clearLastCrash() {
        App.clearLastCrash(appContext)
        state = state.copy(lastCrash = null)
    }

    fun scan() {
        if (state.scanning) return
        if (!hasScanPermissions(appContext)) {
            state = state.copy(error = "Нет разрешения на поиск Bluetooth-устройств")
            return
        }
        if (!scanner.isBluetoothEnabled()) {
            state = state.copy(error = "Bluetooth выключен")
            return
        }

        accumulator = ScanAccumulator()
        state = state.copy(
            scanning = true,
            error = null,
            notFound = false,
            diagnostics = null,
            aapStatus = null,
            locationEnabled = isLocationEnabled(appContext),
        )

        // Шаг 1: прямое подключение AAP (Android 17+, сопряжённые AirPods) — точность 1%.
        // Шаг 2 (если AAP не сработал): обычный BLE-скан рекламы.
        scanJob?.cancel()
        scanJob = scope.launch {
            val aap = AapBatteryClient.readBattery(appContext)
            if (!state.scanning) return@launch
            val snapshot = aap.snapshot
            if (snapshot != null) {
                BatteryStore.save(appContext, snapshot)
                BatteryWidgetProvider.updateAll(appContext)
                state = state.copy(
                    scanning = false,
                    snapshot = snapshot,
                    notFound = false,
                    aapStatus = aap.note,
                    locationEnabled = isLocationEnabled(appContext),
                )
            } else {
                state = state.copy(aapStatus = aap.note)
                startBleScan()
            }
        }
    }

    private fun startBleScan() {
        if (!state.scanning) return
        accumulator = ScanAccumulator()
        var firstAdHandled = false
        state = state.copy(diagnostics = null)

        val stopTask = Runnable {
            stopRunnable = null
            scanner.stop()
            val found = accumulator.current
            state = state.copy(
                scanning = false,
                snapshot = found ?: state.snapshot,
                notFound = found == null,
                locationEnabled = isLocationEnabled(appContext),
            )
        }
        stopRunnable = stopTask

        val started = scanner.start(
            onAd = { ad ->
                val snapshot = accumulator.merge(ad)
                BatteryStore.save(appContext, snapshot)
                BatteryWidgetProvider.updateAll(appContext)
                state = state.copy(snapshot = snapshot, notFound = false)
                if (!firstAdHandled) {
                    firstAdHandled = true
                    handler.removeCallbacks(stopTask)
                    handler.postDelayed(stopTask, EARLY_FINISH_MS)
                }
            },
            onDiagnostics = { diagnostics ->
                state = state.copy(diagnostics = diagnostics)
            },
        )
        if (!started) {
            stopRunnable = null
            state = state.copy(scanning = false, error = "Не удалось запустить сканирование")
            return
        }
        handler.postDelayed(stopTask, SCAN_DURATION_MS)
    }

    fun release() {
        scanJob?.cancel()
        scope.cancel()
        stopRunnable?.let { handler.removeCallbacks(it) }
        stopRunnable = null
        scanner.stop()
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        const val SCAN_DURATION_MS = 15000L
        private const val EARLY_FINISH_MS = 700L
    }
}
