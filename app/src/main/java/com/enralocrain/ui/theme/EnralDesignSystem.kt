package com.enralocrain.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private val EnralNavy = Color(0xFF14233D)
private val EnralLight = Color(0xFFF4F7FD)

private fun accentColor(name: String): Color = when (name.lowercase(Locale.ROOT)) {
    "violet" -> Color(0xFF7655D9)
    "teal" -> Color(0xFF087F8C)
    "rose" -> Color(0xFFC04470)
    "amber" -> Color(0xFFB66A08)
    else -> Color(0xFF536DFE)
}

private fun darkAccentColor(name: String): Color = when (name.lowercase(Locale.ROOT)) {
    "violet" -> Color(0xFFC2B2FF)
    "teal" -> Color(0xFF83DDE3)
    "rose" -> Color(0xFFFFB1CA)
    "amber" -> Color(0xFFFFC77D)
    else -> Color(0xFF9EADFF)
}

private fun lightColors(accent: Color) = lightColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = accent.copy(alpha = 0.14f),
    onPrimaryContainer = EnralNavy,
    secondary = Color(0xFF536985),
    background = EnralLight,
    onBackground = EnralNavy,
    surface = Color.White,
    onSurface = EnralNavy,
    surfaceVariant = Color(0xFFE9EEF7),
    onSurfaceVariant = Color(0xFF596A83),
    error = Color(0xFFBA3548)
)

private fun darkColors(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = Color(0xFF17244A),
    primaryContainer = accent.copy(alpha = 0.30f),
    onPrimaryContainer = Color(0xFFE9E8FF),
    secondary = Color(0xFFB7C8E8),
    background = Color(0xFF0D1524),
    onBackground = Color(0xFFE8EDF8),
    surface = Color(0xFF172338),
    onSurface = Color(0xFFE8EDF8),
    surfaceVariant = Color(0xFF26354D),
    onSurfaceVariant = Color(0xFFBBC8DC),
    error = Color(0xFFFFB4AB)
)

/** Shared ENRAL OCRAIN Material 3 theme with a persistent user-selected accent. */
@Composable
fun EnralTheme(
    darkTheme: Boolean = false,
    accentName: String = "Blue",
    content: @Composable () -> Unit
) {
    val accent = if (darkTheme) darkAccentColor(accentName) else accentColor(accentName)
    MaterialTheme(
        colorScheme = if (darkTheme) darkColors(accent) else lightColors(accent),
        typography = Typography(),
        content = content
    )
}

/** Lightweight, screen-visible countdown for the next scheduled alarm. */
@Composable
fun NextAlarmCountdown(
    triggerAtMillis: Long,
    modifier: Modifier = Modifier
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(triggerAtMillis) {
        while (now < triggerAtMillis) {
            now = System.currentTimeMillis()
            if (now < triggerAtMillis) delay(1_000L)
        }
    }

    val remainingMillis = (triggerAtMillis - now).coerceAtLeast(0L)
    val totalSeconds = remainingMillis / 1_000L
    val days = totalSeconds / 86_400L
    val hours = (totalSeconds % 86_400L) / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    val value = if (remainingMillis == 0L) {
        "Starting now"
    } else if (days > 0L) {
        String.format(Locale.getDefault(), "Starts in %dd %02dh %02dm", days, hours, minutes)
    } else {
        String.format(Locale.getDefault(), "Starts in %02dh %02dm %02ds", hours, minutes, seconds)
    }

    Text(
        text = value,
        modifier = modifier,
        color = Color(0xFFE0E6FF),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
}
