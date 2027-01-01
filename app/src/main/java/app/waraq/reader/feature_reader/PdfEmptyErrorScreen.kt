package app.waraq.reader.feature_reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.core.i18n.Bidi

/**
 * Terminal PDF state screen (v5.1.1): shown instead of an endless
 * spinner when the file is empty (0 bytes / 0 pages) or corrupt /
 * protected. Back returns to the library; the diagnostic button opens
 * the real diagnostic log screen.
 */
@Composable
fun PdfEmptyErrorScreen(
    state: PdfLoadState<*>,
    title: String,
    onBack: () -> Unit,
    onShowDiagLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEmpty = state is PdfLoadState.Empty
    val headline = stringResource(
        if (isEmpty) R.string.pdf_empty_title else R.string.pdf_error_title
    )
    val body = stringResource(
        when (state) {
            is PdfLoadState.Empty -> when (state.reason) {
                PdfEmptyReason.ZERO_BYTES -> R.string.pdf_empty_zero_bytes
                PdfEmptyReason.ZERO_PAGES -> R.string.pdf_empty_zero_pages
            }
            else -> R.string.pdf_error_message
        }
    )
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = Bidi.isolate(title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        Button(onClick = onBack) {
            Text(stringResource(R.string.back))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onShowDiagLogs) {
            Text(stringResource(R.string.pdf_show_diag_logs))
        }
    }
}
