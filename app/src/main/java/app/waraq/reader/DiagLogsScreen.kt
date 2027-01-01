package app.waraq.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.waraq.reader.core.diag.DiagEntry
import app.waraq.reader.core.diag.DiagLevel
import app.waraq.reader.core.diag.WaraqDiag
import app.waraq.reader.core.diag.WaraqDiagLogger
import java.io.File

/**
 * Diagnostic log screen (v5.1): filter all/warnings/errors, monospace
 * lines, copy, share/save as .txt (FileProvider + SAF), clear.
 * Metadata only — the logger never receives document content.
 */
@Composable
fun DiagLogsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    logger: WaraqDiagLogger = WaraqDiag.logger,
    previewEntries: List<DiagEntry>? = null
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf<DiagLevel?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val allEntries = remember(refresh, previewEntries) {
        previewEntries ?: logger.entries()
    }
    val visible = remember(allEntries, filter) {
        allEntries.filter { filter == null || it.level == filter }
            .asReversed()
    }
    fun exportText(): String =
        (previewEntries ?: logger.entries())
            .filter { filter == null || it.level == filter }
            .joinToString("\n") { it.format() }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(exportText().toByteArray(Charsets.UTF_8))
                } ?: error("no output stream")
            }.onSuccess {
                WaraqDiag.info("diag", "log saved as txt")
            }.onFailure { error ->
                WaraqDiag.error("diag", "log save failed", error)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.back)
                )
            }
            Text(
                text = stringResource(R.string.diag_title),
                style = MaterialTheme.typography.headlineMedium
            )
        }
        Text(
            text = stringResource(R.string.diag_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filter == null,
                onClick = { filter = null },
                label = { Text(stringResource(R.string.diag_filter_all)) }
            )
            FilterChip(
                selected = filter == DiagLevel.WARN,
                onClick = { filter = DiagLevel.WARN },
                label = { Text(stringResource(R.string.diag_filter_warnings)) }
            )
            FilterChip(
                selected = filter == DiagLevel.ERROR,
                onClick = { filter = DiagLevel.ERROR },
                label = { Text(stringResource(R.string.diag_filter_errors)) }
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                onClick = {
                val clipboard = context.getSystemService(
                    Context.CLIPBOARD_SERVICE
                ) as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newPlainText(
                        context.getString(R.string.diag_title), exportText()
                    )
                )
                Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT)
                    .show()
            }) { Text(stringResource(R.string.diag_copy), maxLines = 1) }
            OutlinedButton(
                onClick = { shareDiagLog(context, exportText()) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            ) { Text(stringResource(R.string.diag_share), maxLines = 1) }
            OutlinedButton(
                onClick = { saveLauncher.launch("waraq-diag.txt") },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            ) { Text(stringResource(R.string.diag_save_txt), maxLines = 1) }
            OutlinedButton(
                onClick = { confirmClear = true },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
            ) { Text(stringResource(R.string.diag_clear), maxLines = 1) }
        }
        Spacer(Modifier.height(10.dp))
        if (visible.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.diag_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(18.dp)
                )
            }
        } else {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(visible) { entry ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when (entry.level) {
                            DiagLevel.ERROR ->
                                MaterialTheme.colorScheme.errorContainer
                            DiagLevel.WARN ->
                                MaterialTheme.colorScheme.secondaryContainer
                            DiagLevel.INFO -> MaterialTheme.colorScheme.surface
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = entry.format(),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            modifier = Modifier.padding(
                                horizontal = 10.dp, vertical = 7.dp
                            )
                        )
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.diag_clear_title)) },
            text = { Text(stringResource(R.string.diag_clear_body)) },
            confirmButton = {
                Button(onClick = {
                    logger.clear()
                    refresh++
                    confirmClear = false
                }) { Text(stringResource(R.string.diag_clear), maxLines = 1) }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

private fun shareDiagLog(context: Context, text: String) {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, "waraq-diag.txt")
    runCatching { file.writeText(text, Charsets.UTF_8) }
        .onFailure { error ->
            WaraqDiag.error("diag", "log share file failed", error)
            return
        }
    val uri = FileProvider.getUriForFile(
        context,
        context.packageName + ".fileprovider",
        file
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.diag_share))
    )
}
