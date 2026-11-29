package com.beatforge.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Studio {
    val Background = Color(0xFF121417)
    val Panel = Color(0xFF1C2026)
    val Card = Color(0xFF242932)
    val Divider = Color(0xFF2F3642)
    val Accent = Color(0xFFFF7A00)
    val Green = Color(0xFF22C55E)
    val Yellow = Color(0xFFFACC15)
    val Red = Color(0xFFEF4444)
    val Text = Color(0xFFE6E8EB)
    val TextDim = Color(0xFF8A93A3)
    val GridLine = Color(0xFF262B33)
    val GridBar = Color(0xFF3A4250)
    val KeyWhite = Color(0xFFD9DCE1)
    val KeyBlack = Color(0xFF1A1D22)
}

private val scheme = darkColorScheme(
    primary = Studio.Accent,
    onPrimary = Color.Black,
    secondary = Studio.Green,
    background = Studio.Background,
    onBackground = Studio.Text,
    surface = Studio.Panel,
    onSurface = Studio.Text,
    surfaceVariant = Studio.Card,
    onSurfaceVariant = Studio.TextDim,
    outline = Studio.Divider,
    error = Studio.Red,
    surfaceContainer = Studio.Panel,
    surfaceContainerHigh = Studio.Card,
    surfaceContainerHighest = Studio.Card,
    surfaceContainerLow = Studio.Panel
)

private val typography = Typography(
    bodyMedium = TextStyle(fontSize = 13.sp, color = Studio.Text),
    bodySmall = TextStyle(fontSize = 11.sp, color = Studio.TextDim),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
)

val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)

@Composable
fun BeatForgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
