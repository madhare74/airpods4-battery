package ru.airpodsbattery.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.airpodsbattery.app.data.BatteryStore
import ru.airpodsbattery.app.model.AirPodsSnapshot
import ru.airpodsbattery.app.scan.AapBatteryClient
import ru.airpodsbattery.app.scan.AirPodsScanner
import ru.airpodsbattery.app.scan.ScanAccumulator
import ru.airpodsbattery.app.scan.hasScanPermissions
import ru.airpodsbattery.app.ui.AirPodsTheme
import ru.airpodsbattery.app.ui.QuickScanCard
import ru.airpodsbattery.app.widget.BatteryWidgetProvider

data class QuickScanState(
    val snapshot: AirPodsSnapshot? = null,
    val message: String? = null,
    val done: Boolean = false,
)

/**
 * «Тихое обновление» из виджета: прозрачное окно с небольшой карточкой,
 * сначала пробует прямое подключение AAP (Android 17+), затем BLE-скан,
 * обновляет виджет и закрывается. Не является фоновой службой.
 */
class QuickScanActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scanner = AirPodsScanner(this)
    private var accumulator = ScanAccumulator()
    private var state by mutableStateOf(QuickScanState())
    private var stopping = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AirPodsTheme {
                QuickScanCard(state = state, onDismiss = { finishIfNeeded() })
            }
        }

        if (!hasScanPermissions(this)) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        if (!scanner.isBluetoothEnabled()) {
            state = QuickScanState(message = "Bluetooth выключен")
            handler.postDelayed({ finishIfNeeded() }, 1600)
            return
        }

        scope.launch {
            try {
                val aap = AapBatteryClient.readBattery(this@QuickScanActivity)
                val snapshot = aap.snapshot
                if (snapshot != null) {
                    BatteryStore.save(this@QuickScanActivity, snapshot)
                    BatteryWidgetProvider.updateAll(this@QuickScanActivity)
                    state = QuickScanState(snapshot = snapshot, done = true)
                    handler.postDelayed({ finishIfNeeded() }, 600)
                } else if (!isFinishing && !isDestroyed) {
                    startBleScan()
                }
            } catch (t: Throwable) {
                showError("Ошибка: ${t.javaClass.simpleName}: ${t.message}")
            }
        }
    }

    private fun startBleScan() {
        val started = try {
            scanner.start(
                onAd = { ad ->
                    val snapshot = accumulator.merge(ad)
                    BatteryStore.save(this, snapshot)
                    BatteryWidgetProvider.updateAll(this)
                    state = state.copy(snapshot = snapshot)
                    handler.postDelayed({ finishScan() }, 1200)
                },
            )
        } catch (t: Throwable) {
            showError("Ошибка сканирования: ${t.javaClass.simpleName}: ${t.message}")
            return
        }
        if (!started) {
            showError("Не удалось запустить сканирование")
            return
        }
        handler.postDelayed({ finishScan() }, SCAN_DURATION_MS)
    }

    private fun showError(message: String) {
        if (isFinishing || isDestroyed) return
        state = QuickScanState(message = message)
        handler.postDelayed({ finishIfNeeded() }, 2600)
    }

    override fun onDestroy() {
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        scanner.stop()
        super.onDestroy()
    }

    private fun finishScan() {
        if (stopping) return
        stopping = true
        scanner.stop()
        val found = accumulator.current
        if (found != null) {
            state = state.copy(snapshot = found, done = true)
            handler.postDelayed({ finishIfNeeded() }, 900)
        } else {
            state = state.copy(done = true, message = "AirPods не найдены")
            handler.postDelayed({ finishIfNeeded() }, 1400)
        }
    }

    private fun finishIfNeeded() {
        if (!isFinishing && !isDestroyed) finish()
    }

    companion object {
        private const val SCAN_DURATION_MS = 6000L
    }
}
