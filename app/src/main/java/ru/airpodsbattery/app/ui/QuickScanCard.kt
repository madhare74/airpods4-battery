package ru.airpodsbattery.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.airpodsbattery.app.QuickScanState

@Composable
fun QuickScanCard(state: QuickScanState, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .padding(start = 22.dp, end = 22.dp, bottom = 104.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xF21A1F2B))
                .border(1.dp, CardStroke, RoundedCornerShape(28.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            val snapshot = state.snapshot
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (snapshot == null && state.message == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = AccentGreen,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = when {
                        snapshot != null -> snapshot.model.displayName
                        state.message != null -> state.message
                        else -> "Поиск AirPods…"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (state.done && snapshot != null) {
                    Text(
                        "обновлено",
                        fontSize = 10.sp,
                        color = AccentGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (snapshot != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    QuickStat("Левый", snapshot.leftPercent, Modifier.weight(1f))
                    QuickStat("Правый", snapshot.rightPercent, Modifier.weight(1f))
                    QuickStat("Кейс", snapshot.casePercent, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (state.done) "Готово" else "Сканирую…",
                    fontSize = 10.sp,
                    color = TextSecondary,
                )
            } else if (state.message == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Откройте кейс или наденьте наушник",
                    fontSize = 11.sp,
                    color = TextSecondary,
                )
            } else {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Откройте кейс и попробуйте снова",
                    fontSize = 11.sp,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun QuickStat(label: String, percent: Int?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x14FFFFFF))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = percent?.let { "$it%" } ?: "—",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Text(label, fontSize = 9.sp, color = TextSecondary)
    }
}
