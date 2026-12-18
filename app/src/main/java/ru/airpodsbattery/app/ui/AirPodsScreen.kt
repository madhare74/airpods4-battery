package ru.airpodsbattery.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.airpodsbattery.app.model.AirPodsSnapshot
import ru.airpodsbattery.app.model.LidState
import ru.airpodsbattery.app.scan.ScanDiagnostics
import ru.airpodsbattery.app.scan.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AirPodsScreen(
    state: UiState,
    hasPermissions: Boolean,
    bluetoothEnabled: Boolean,
    onScanClick: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onDismissCrash: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Text("AirPods Battery", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Text(
            "Заряд наушников по запросу",
            fontSize = 13.sp,
            color = TextSecondary,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(18.dp))

        when {
            !hasPermissions -> MessageCard(
                title = "Нужен доступ к устройствам рядом",
                text = "Приложение ищет AirPods по Bluetooth-рекламе. Разрешите доступ к устройствам рядом — интернет и геолокация не используются.",
                actionLabel = "Разрешить доступ",
                onAction = onRequestPermissions,
            )

            !bluetoothEnabled -> MessageCard(
                title = "Bluetooth выключен",
                text = "Включите Bluetooth, чтобы приложение могло найти AirPods.",
                actionLabel = "Включить Bluetooth",
                onAction = onEnableBluetooth,
            )

            else -> ScanContent(state)
        }

        if (state.lastCrash != null) {
            Spacer(Modifier.height(12.dp))
            LastCrashCard(state.lastCrash, onDismissCrash)
        }

        Spacer(Modifier.height(20.dp))

        if (hasPermissions && bluetoothEnabled) {
            ScanButton(scanning = state.scanning, onClick = onScanClick)
            Spacer(Modifier.height(12.dp))
        }
        Text(
            text = "Заряд по прямому подключению — с точностью 1%, по BLE-рекламе — шаг 10%.",
            fontSize = 11.sp,
            color = TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun ScanContent(state: UiState) {
    val snapshot = state.snapshot
    if (state.error != null) {
        MessageCard(title = "Не получилось", text = state.error, actionLabel = null, onAction = null)
        Spacer(Modifier.height(12.dp))
    }
    if (snapshot == null) {
        when {
            state.scanning -> SearchingCard()
            state.notFound -> MessageCard(
                title = "AirPods не найдены",
                text = "Откройте кейс или наденьте наушник и нажмите «Сканировать снова». AirPods видны по Bluetooth, пока кейс открыт или наушники вне кейса.",
                actionLabel = null,
                onAction = null,
            )
        }
        if (!state.scanning && state.diagnostics != null) {
            Spacer(Modifier.height(12.dp))
            DiagnosticsCard(state.diagnostics, state.locationEnabled, state.aapStatus)
        }
    } else {
        DeviceHeader(snapshot, state.scanning)
        Spacer(Modifier.height(14.dp))
        BatteryCard(
            title = "Левый наушник",
            percent = snapshot.leftPercent,
            status = podStatus(snapshot.leftInEar, snapshot.bothInCase, snapshot.leftCharging),
            charging = snapshot.leftCharging,
        )
        Spacer(Modifier.height(12.dp))
        BatteryCard(
            title = "Правый наушник",
            percent = snapshot.rightPercent,
            status = podStatus(snapshot.rightInEar, snapshot.bothInCase, snapshot.rightCharging),
            charging = snapshot.rightCharging,
        )
        Spacer(Modifier.height(12.dp))
        BatteryCard(
            title = "Зарядный кейс",
            percent = snapshot.casePercent,
            status = caseStatus(snapshot),
            charging = snapshot.caseCharging,
        )
        if (state.notFound && !state.scanning) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Сейчас AirPods не найдены — показаны последние сохранённые данные.",
                fontSize = 12.sp,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun DeviceHeader(snapshot: AirPodsSnapshot, scanning: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                snapshot.title,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            val timeText = rememberRelativeTime(snapshot.updatedAt)
            Text(
                text = if (scanning) "Сканирую… · обновлено $timeText" else "Обновлено $timeText",
                fontSize = 12.sp,
                color = TextSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (scanning) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = AccentGreen,
                strokeWidth = 2.dp,
            )
        }
    }
}

@Composable
private fun BatteryCard(title: String, percent: Int?, status: String, charging: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CardColor)
            .border(1.dp, CardStroke, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                )
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = status,
                        fontSize = 12.sp,
                        color = if (charging) AccentGreen else TextSecondary,
                        fontWeight = if (charging) FontWeight.SemiBold else FontWeight.Normal,
                        lineHeight = 16.sp,
                        maxLines = 2,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = percent?.toString() ?: "—",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    lineHeight = 42.sp,
                    maxLines = 1,
                )
                if (percent != null) {
                    Text(
                        text = "%",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF252D3C)),
        ) {
            if (percent != null && percent > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(percent / 100f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(batteryColor(percent)),
                )
            }
        }
    }
}

@Composable
private fun LastCrashCard(crash: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CardColor)
            .border(1.dp, Color(0xFF4A2A2E), RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Text(
            "Последняя ошибка приложения",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = crash.take(700),
            fontSize = 10.sp,
            color = TextSecondary,
            fontFamily = FontFamily.Monospace,
            lineHeight = 14.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row {
            Button(
                onClick = {
                    try {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("AirPods Battery crash", crash))
                        Toast.makeText(context, "Ошибка скопирована", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2A3242),
                    contentColor = TextPrimary,
                ),
            ) {
                Text("Скопировать", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2A3242),
                    contentColor = TextPrimary,
                ),
            ) {
                Text("Скрыть", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun MessageCard(title: String, text: String, actionLabel: String?, onAction: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CardColor)
            .border(1.dp, CardStroke, RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(text, fontSize = 13.sp, color = TextSecondary, lineHeight = 19.sp)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentGreen,
                    contentColor = Color(0xFF04140E),
                ),
            ) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SearchingCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CardColor)
            .border(1.dp, CardStroke, RoundedCornerShape(24.dp))
            .padding(vertical = 28.dp, horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = AccentGreen, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(14.dp))
        Text("Ищу AirPods…", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            "Откройте кейс или наденьте наушник — сканирование займёт несколько секунд.",
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp,
        )
    }
}

@Composable
private fun ScanButton(scanning: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !scanning,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentGreen,
            contentColor = Color(0xFF04140E),
            disabledContainerColor = Color(0xFF1E3A33),
            disabledContentColor = Color(0xFF9FC9BD),
        ),
    ) {
        if (scanning) {
            CircularProgressIndicator(
                color = Color(0xFF9FC9BD),
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text("Сканирую…", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Text("Сканировать снова", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun podStatus(inEar: Boolean, bothInCase: Boolean, charging: Boolean): String {
    val parts = mutableListOf<String>()
    if (charging) parts += "заряжается"
    parts += when {
        bothInCase -> "в кейсе"
        inEar -> "в ухе"
        else -> "не в ухе"
    }
    return parts.joinToString(" · ")
}

private fun caseStatus(snapshot: AirPodsSnapshot): String {
    val parts = mutableListOf<String>()
    if (snapshot.caseCharging) parts += "заряжается"
    when (snapshot.caseLid) {
        LidState.OPEN -> parts += "кейс открыт"
        LidState.CLOSED -> parts += "кейс закрыт"
        LidState.NOT_IN_CASE -> parts += "кейс не рядом"
        LidState.UNKNOWN -> Unit
    }
    return parts.joinToString(" · ")
}

@Composable
fun rememberRelativeTime(updatedAt: Long): String {
    val text by produceState(initialValue = relativeTime(updatedAt), key1 = updatedAt) {
        while (true) {
            value = relativeTime(updatedAt)
            delay(500L)
        }
    }
    return text
}

fun relativeTime(at: Long): String {
    val diff = System.currentTimeMillis() - at
    return when {
        diff < 3000 -> "только что"
        diff < 60_000 -> "${diff / 1000} сек назад"
        diff < 3_600_000 -> "${diff / 60_000} мин назад"
        diff < 86_400_000 -> "${diff / 3_600_000} ч назад"
        else -> SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(at))
    }
}

@Composable
private fun DiagnosticsCard(diagnostics: ScanDiagnostics, locationEnabled: Boolean?, aapStatus: String?) {
    val context = LocalContext.current
    val report = remember(diagnostics, locationEnabled, aapStatus) {
        buildDiagnosticsReport(diagnostics, locationEnabled, aapStatus)
    }
    val copyReport = {
        try {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("AirPods Battery", report))
            Toast.makeText(context, "Диагностика скопирована", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CardColor)
            .border(1.dp, CardStroke, RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Диагностика",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = copyReport,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2A3242),
                    contentColor = TextPrimary,
                ),
            ) {
                Text("Скопировать", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Телефон увидел BLE-устройств: ${diagnostics.allResults} · пакетов Apple: ${diagnostics.appleAds} · распознано AirPods: ${diagnostics.parsedAds}",
            fontSize = 12.sp,
            color = TextSecondary,
            lineHeight = 17.sp,
        )
        if (diagnostics.appleTypeCounts.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            val types = diagnostics.appleTypeCounts.entries.joinToString(" · ") { (type, count) ->
                "0x%02X ×%d".format(type, count)
            }
            Text(
                "Типы сообщений Apple: $types",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 17.sp,
            )
        }
        if (aapStatus != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Прямое подключение к AirPods (AAP): $aapStatus",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 17.sp,
            )
        }
        if (locationEnabled == false) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Геолокация выключена. На Samsung для BLE-поиска она иногда должна быть включена (разрешение на геолокацию приложению не нужно).",
                fontSize = 12.sp,
                color = BatteryYellow,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (_: Exception) {
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF2A3242),
                    contentColor = TextPrimary,
                ),
            ) {
                Text("Открыть настройки геолокации", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        diagnostics.lastErrorCode?.let {
            Spacer(Modifier.height(6.dp))
            Text("Ошибка сканера: код $it", fontSize = 12.sp, color = BatteryRed)
        }
        if (diagnostics.appleSamples.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Пакеты Apple, которые увидел телефон:", fontSize = 11.sp, color = TextMuted)
            Spacer(Modifier.height(2.dp))
            diagnostics.appleSamples.forEach { sample ->
                Text(
                    "${sample.address} (${sample.rssi} dBm): ${sample.hex} ×${sample.count}",
                    fontSize = 10.sp,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 14.sp,
                )
            }
        }
        if (diagnostics.bondedDevices.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Сопряжённые устройства: ${diagnostics.bondedDevices.joinToString("; ")}",
                fontSize = 11.sp,
                color = TextMuted,
                lineHeight = 15.sp,
            )
        }
    }
}

private fun buildDiagnosticsReport(d: ScanDiagnostics, locationEnabled: Boolean?, aapStatus: String?): String = buildString {
    appendLine("AirPods Battery — диагностика")
    if (aapStatus != null) appendLine("Прямое подключение (AAP): $aapStatus")
    appendLine("BLE-устройств рядом: ${d.allResults}")
    appendLine("Пакетов Apple (0x004C): ${d.appleAds}")
    appendLine("Распознано пакетов AirPods: ${d.parsedAds}")
    if (d.appleTypeCounts.isNotEmpty()) {
        appendLine(
            "Типы сообщений Apple: " + d.appleTypeCounts.entries.joinToString(", ") { (type, count) ->
                "0x%02X x%d".format(type, count)
            },
        )
    }
    appendLine(
        "Геолокация включена: " + when (locationEnabled) {
            true -> "да"
            false -> "нет"
            null -> "неизвестно"
        },
    )
    appendLine(
        "Аппаратный фильтр: ${if (d.offloadFilteringSupported) "да" else "нет"}, " +
            "аппаратный батчинг: ${if (d.offloadBatchingSupported) "да" else "нет"}",
    )
    d.lastErrorCode?.let { appendLine("Ошибка сканера: код $it") }
    if (d.bondedDevices.isNotEmpty()) appendLine("Сопряжённые: ${d.bondedDevices.joinToString("; ")}")
    if (d.deviceSamples.isNotEmpty()) appendLine("Устройства (первые): ${d.deviceSamples.joinToString("; ")}")
    if (d.appleSamples.isNotEmpty()) {
        appendLine("Пакеты Apple:")
        d.appleSamples.forEach { appendLine("${it.address} (${it.rssi} dBm): ${it.hex} x${it.count}") }
    }
}.trim()
