package app.waraq.reader.core.coach_bubbles

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import kotlinx.coroutines.delay

/**
 * Reading-time model for coach bubbles: 1.5 s of visual attention plus
 * 300 ms per word (200 words per minute), clamped to a 3–6.5 s window.
 */
object CoachBubbleTiming {
    fun wordCount(text: String): Int =
        text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    fun durationMs(wordCount: Int): Long =
        (1500L + wordCount.coerceAtLeast(0) * 300L).coerceIn(3000L, 6500L)

    fun durationMsForText(text: String): Long = durationMs(wordCount(text))
}

/** Persists "do not show this hint again" per hint id. */
class CoachBubbleStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wasDismissed(hintId: String): Boolean = prefs.getBoolean(hintId, false)

    fun markDismissed(hintId: String) {
        prefs.edit().putBoolean(hintId, true).apply()
    }

    private companion object {
        const val PREFS = "coach_bubbles"
    }
}

/**
 * A contextual side bubble: appears only when [visible] in its context,
 * auto-hides after the computed reading duration, can be closed with the
 * manual × button, and never repeats once dismissed or timed out.
 */
@Composable
fun TimedCoachBubble(
    hintId: String,
    text: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
    forceShowForPreview: Boolean = false
) {
    val context = LocalContext.current
    val store = remember(context) { CoachBubbleStore(context) }
    var shown by remember(hintId) {
        mutableStateOf(forceShowForPreview || !store.wasDismissed(hintId))
    }

    LaunchedEffect(visible, shown, text) {
        if (visible && shown && !forceShowForPreview) {
            delay(CoachBubbleTiming.durationMsForText(text))
            shown = false
            store.markDismissed(hintId)
        }
    }

    AnimatedVisibility(
        visible = visible && shown,
        modifier = modifier,
        enter = fadeIn() + slideInHorizontally { it / 3 },
        exit = fadeOut() + slideOutHorizontally { it / 3 }
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        shown = false
                        store.markDismissed(hintId)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.dismiss_tip),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
