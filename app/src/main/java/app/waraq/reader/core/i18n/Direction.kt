package app.waraq.reader.core.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Chooses the reading direction from the content itself: text whose first
 * strong directional character is Arabic/Hebrew reads right-to-left, Latin
 * text reads left-to-right, and neutral content keeps the ambient direction.
 * Mixed Arabic + English + numbers keep correct BiDi ordering inside the text.
 */
fun directionForText(text: String, fallback: LayoutDirection): LayoutDirection {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE -> return LayoutDirection.Rtl
            Character.DIRECTIONALITY_LEFT_TO_RIGHT,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE -> return LayoutDirection.Ltr
        }
    }
    return fallback
}

@Composable
fun ContentOrRtl(text: String, content: @Composable () -> Unit) {
    val ambient = LocalLayoutDirection.current
    CompositionLocalProvider(
        LocalLayoutDirection provides directionForText(text, ambient),
        content = content
    )
}
