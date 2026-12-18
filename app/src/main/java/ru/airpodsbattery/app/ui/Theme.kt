package ru.airpodsbattery.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgColor = Color(0xFF0B0E13)
val CardColor = Color(0xFF161B26)
val CardStroke = Color(0xFF232B3A)
val TextPrimary = Color(0xFFF2F5FA)
val TextSecondary = Color(0xFF8F99AA)
val TextMuted = Color(0xFF6F7A8C)
val AccentGreen = Color(0xFF2BD6A4)
val BatteryGreen = Color(0xFF30D158)
val BatteryYellow = Color(0xFFFFD60A)
val BatteryRed = Color(0xFFFF453A)

@Composable
fun AirPodsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentGreen,
            onPrimary = Color(0xFF04140E),
            background = BgColor,
            surface = CardColor,
            onBackground = TextPrimary,
            onSurface = TextPrimary,
        ),
        content = content,
    )
}

fun batteryColor(percent: Int?): Color = when {
    percent == null -> Color(0xFF2A3242)
    percent > 50 -> BatteryGreen
    percent > 20 -> BatteryYellow
    else -> BatteryRed
}
