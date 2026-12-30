package app.waraq.reader.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** v2 identity: ivory paper #FAF7F2, charcoal ink #1E2028, warm brick #B85A3A, sage #4F7768. */
object WaraqColors {
    val Paper = Color(0xFFFAF7F2)
    val PaperCard = Color(0xFFFFFFFF)
    val Ink = Color(0xFF1E2028)
    val InkSoft = Color(0xFF5A5E6B)
    val Teal = Color(0xFF4F7768)
    val TealSoft = Color(0xFFE2EBE5)
    val Terracotta = Color(0xFFB85A3A)
    val CoralSoft = Color(0xFFF6E3D9)
    val Line = Color(0xFFE7DFD2)
    val NightPaper = Color(0xFF17181E)
    val NightCard = Color(0xFF22242E)
    val NightInk = Color(0xFFF2EBDD)
    val NightSoft = Color(0xFFB9C2D4)
    val NightLine = Color(0xFF383B49)
}

private val LightScheme = lightColorScheme(
    primary = WaraqColors.Teal,
    onPrimary = Color.White,
    primaryContainer = WaraqColors.TealSoft,
    onPrimaryContainer = WaraqColors.Ink,
    secondary = WaraqColors.Terracotta,
    onSecondary = Color.White,
    secondaryContainer = WaraqColors.CoralSoft,
    onSecondaryContainer = WaraqColors.Ink,
    background = WaraqColors.Paper,
    onBackground = WaraqColors.Ink,
    surface = WaraqColors.PaperCard,
    onSurface = WaraqColors.Ink,
    surfaceVariant = WaraqColors.TealSoft,
    onSurfaceVariant = WaraqColors.InkSoft,
    outline = WaraqColors.Line,
    outlineVariant = WaraqColors.Line
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF8FB8A6),
    onPrimary = Color(0xFF062B2B),
    primaryContainer = Color(0xFF2C443A),
    onPrimaryContainer = WaraqColors.NightInk,
    secondary = Color(0xFFD98A68),
    onSecondary = Color(0xFF3A1708),
    secondaryContainer = Color(0xFF4A2A1C),
    onSecondaryContainer = WaraqColors.NightInk,
    background = WaraqColors.NightPaper,
    onBackground = WaraqColors.NightInk,
    surface = WaraqColors.NightCard,
    onSurface = WaraqColors.NightInk,
    surfaceVariant = Color(0xFF2B2D38),
    onSurfaceVariant = WaraqColors.NightSoft,
    outline = WaraqColors.NightLine,
    outlineVariant = WaraqColors.NightLine
)

private fun waraqTypography(): Typography {
    val family = FontFamily.Serif
    return Typography(
        displaySmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 42.sp),
        headlineMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 36.sp),
        headlineSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
        titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 29.sp),
        bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 24.sp),
        bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 19.sp),
        labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
        labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
    )
}

@Composable
fun WaraqTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = waraqTypography(),
        content = content
    )
}
