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

/** Editorial Reading Studio identity: warm paper, navy ink, calm teal, terracotta. */
object WaraqColors {
    val Paper = Color(0xFFFAF6EE)
    val PaperCard = Color(0xFFFFFCF4)
    val Ink = Color(0xFF14213D)
    val InkSoft = Color(0xFF46536B)
    val Teal = Color(0xFF0E7C7B)
    val TealSoft = Color(0xFFDDEEEC)
    val Terracotta = Color(0xFFC75B39)
    val CoralSoft = Color(0xFFF7E3D8)
    val Line = Color(0xFFE3D9C6)
    val NightPaper = Color(0xFF101827)
    val NightCard = Color(0xFF1A2438)
    val NightInk = Color(0xFFF2EBDD)
    val NightSoft = Color(0xFFB9C2D4)
    val NightLine = Color(0xFF2C3A55)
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
    primary = Color(0xFF4FB8B5),
    onPrimary = Color(0xFF062B2B),
    primaryContainer = Color(0xFF16403F),
    onPrimaryContainer = WaraqColors.NightInk,
    secondary = Color(0xFFE08A63),
    onSecondary = Color(0xFF3A1708),
    secondaryContainer = Color(0xFF4A2A1C),
    onSecondaryContainer = WaraqColors.NightInk,
    background = WaraqColors.NightPaper,
    onBackground = WaraqColors.NightInk,
    surface = WaraqColors.NightCard,
    onSurface = WaraqColors.NightInk,
    surfaceVariant = Color(0xFF22314C),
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
