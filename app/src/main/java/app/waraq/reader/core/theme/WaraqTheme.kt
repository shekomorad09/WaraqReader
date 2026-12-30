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

/**
 * Waraq Editorial identity (v4.1): Forest Slate #1E2829, Warm Ivory
 * #F6F0E1, Emerald Ribbon #0D8A6F, Antique Gold #D4A843.
 */
object WaraqColors {
    val ForestSlate = Color(0xFF1E2829)
    val WarmIvory = Color(0xFFF6F0E1)
    val PaperSoft = Color(0xFFFAF6EC)
    val Emerald = Color(0xFF0D8A6F)
    val EmeraldSoft = Color(0xFFD9EDE4)
    val AntiqueGold = Color(0xFFD4A843)
    val GoldSoft = Color(0xFFF3E5C3)
    val InkSoft = Color(0xFF4A5557)
    val Line = Color(0xFFE3D9C4)
    val NightCard = Color(0xFF263334)
    val NightIvory = Color(0xFFF0EADC)
    val NightSoft = Color(0xFFB9C4BE)
    val NightLine = Color(0xFF3A4A4B)
    val EmeraldBright = Color(0xFF3EC6A5)
    val GoldBright = Color(0xFFE3BC63)
}

private val LightScheme = lightColorScheme(
    primary = WaraqColors.Emerald,
    onPrimary = Color.White,
    primaryContainer = WaraqColors.EmeraldSoft,
    onPrimaryContainer = WaraqColors.ForestSlate,
    secondary = WaraqColors.AntiqueGold,
    onSecondary = WaraqColors.ForestSlate,
    secondaryContainer = WaraqColors.GoldSoft,
    onSecondaryContainer = WaraqColors.ForestSlate,
    tertiary = WaraqColors.ForestSlate,
    onTertiary = WaraqColors.WarmIvory,
    background = WaraqColors.PaperSoft,
    onBackground = WaraqColors.ForestSlate,
    surface = WaraqColors.WarmIvory,
    onSurface = WaraqColors.ForestSlate,
    surfaceVariant = WaraqColors.EmeraldSoft,
    onSurfaceVariant = WaraqColors.InkSoft,
    outline = WaraqColors.Line,
    outlineVariant = WaraqColors.Line
)

private val DarkScheme = darkColorScheme(
    primary = WaraqColors.EmeraldBright,
    onPrimary = Color(0xFF04231C),
    primaryContainer = Color(0xFF12473B),
    onPrimaryContainer = WaraqColors.NightIvory,
    secondary = WaraqColors.GoldBright,
    onSecondary = Color(0xFF33260A),
    secondaryContainer = Color(0xFF4A3A16),
    onSecondaryContainer = WaraqColors.NightIvory,
    tertiary = WaraqColors.WarmIvory,
    onTertiary = WaraqColors.ForestSlate,
    background = WaraqColors.ForestSlate,
    onBackground = WaraqColors.NightIvory,
    surface = WaraqColors.NightCard,
    onSurface = WaraqColors.NightIvory,
    surfaceVariant = Color(0xFF2E3F40),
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
