package app.waraq.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileRouter
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.core.file_router.RecentFilesStore
import app.waraq.reader.core.file_router.takeReadPermission
import app.waraq.reader.feature_library.CollectionScreen
import app.waraq.reader.feature_library.LibraryScreen
import app.waraq.reader.feature_reader.DocumentParsers
import app.waraq.reader.feature_reader.PdfReaderScreen
import app.waraq.reader.feature_reader.ReaderContent
import app.waraq.reader.feature_reader.ReaderScreen
import app.waraq.reader.feature_tables.TableExport
import app.waraq.reader.feature_tables.camera_table_scanner.CameraTableScannerScreen
import app.waraq.reader.feature_tables.excel_viewer.TableExportFormat
import app.waraq.reader.feature_tables.excel_viewer.TablesScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class WaraqTab(val labelRes: Int, val iconRes: Int) {
    LIBRARY(R.string.tab_library, R.drawable.ic_library),
    DOCUMENTS(R.string.tab_documents, R.drawable.ic_documents),
    TABLES(R.string.tab_tables, R.drawable.ic_tables),
    BOOKS(R.string.tab_books, R.drawable.ic_books)
}

private sealed interface OpenDocument {
    data class Loading(val title: String) : OpenDocument
    data class Pdf(val title: String, val uri: Uri) : OpenDocument
    data class Parsed(val content: ReaderContent) : OpenDocument
    data class Failed(val title: String) : OpenDocument
}

@Composable
fun WaraqApp(incomingUri: Uri?, onIncomingHandled: () -> Unit) {
    val context = LocalContext.current
    val recentStore = remember(context) { RecentFilesStore(context) }
    var recents by remember { mutableStateOf(recentStore.load()) }
    var tab by remember { mutableStateOf(WaraqTab.LIBRARY) }
    var openDocument by remember { mutableStateOf<OpenDocument?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var scannedTable by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var pendingParse by remember { mutableStateOf<PendingParse?>(null) }

    fun openUri(uri: Uri) {
        context.takeReadPermission(uri)
        val name = FileRouter.displayName(context, uri)
        val kind = FileRouter.kindFor(name, FileRouter.mimeTypeOf(context, uri))
        recents = recentStore.record(
            RecentFile(uri = uri.toString(), name = name, kind = kind, openedAt = System.currentTimeMillis())
        )
        openDocument = if (kind == DocKind.PDF) {
            OpenDocument.Pdf(name, uri)
        } else {
            OpenDocument.Loading(name)
        }
        if (kind != DocKind.PDF) {
            // Parsing runs in the effect below, keyed by the loading state.
            pendingParse = PendingParse(uri, name, kind)
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) openUri(uri) }

    fun pickFile() {
        documentPicker.launch(
            arrayOf(
                "application/pdf",
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "text/csv",
                "application/vnd.ms-powerpoint",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/epub+zip",
                "text/plain",
                "text/html",
                "text/markdown",
                "application/rtf",
                "application/octet-stream"
            )
        )
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            openUri(incomingUri)
            onIncomingHandled()
        }
    }

    val loading = openDocument as? OpenDocument.Loading
    LaunchedEffect(loading?.title, pendingParse) {
        val pending = pendingParse ?: return@LaunchedEffect
        if (loading == null) return@LaunchedEffect
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(pending.uri)
                    ?.use { it.readBytes() }
                    ?: error("unreadable")
                DocumentParsers.parse(pending.name, pending.kind, bytes)
            }.getOrNull()
        }
        pendingParse = null
        openDocument = if (parsed == null) {
            OpenDocument.Failed(pending.name)
        } else {
            OpenDocument.Parsed(parsed)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when {
            scanning -> CameraTableScannerScreen(
                onTableScanned = { rows ->
                    scannedTable = rows
                    scanning = false
                    tab = WaraqTab.TABLES
                },
                onClose = { scanning = false }
            )
            openDocument != null -> when (val doc = openDocument!!) {
                is OpenDocument.Loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.loading),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 14.dp)
                        )
                    }
                }
                is OpenDocument.Pdf -> PdfReaderScreen(
                    title = doc.title,
                    uri = doc.uri,
                    onBack = { openDocument = null },
                    onQuoteShare = { quote -> shareText(context, doc.title, quote) },
                    onSharePageImage = { file -> shareImage(context, file) }
                )
                is OpenDocument.Parsed -> ReaderScreen(
                    content = doc.content,
                    onBack = { openDocument = null },
                    onQuoteShare = { quote ->
                        shareText(
                            context,
                            doc.content.title,
                            context.getString(R.string.quote_from, doc.content.title, quote)
                        )
                    },
                    onCopyTable = { format, rows -> copyTable(context, format, rows) },
                    onShareTable = { rows ->
                        shareText(context, doc.content.title, TableExport.toMarkdown(rows))
                    }
                )
                is OpenDocument.Failed -> ReaderScreen(
                    content = ReaderContent(title = doc.title, kind = DocKind.UNKNOWN),
                    onBack = { openDocument = null },
                    onQuoteShare = { },
                    onCopyTable = { _, _ -> },
                    onShareTable = { }
                )
            }
            else -> {
                when (tab) {
                    WaraqTab.LIBRARY -> LibraryScreen(
                        recents = recents,
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openUri(Uri.parse(it.uri)) }
                    )
                    WaraqTab.DOCUMENTS -> CollectionScreen(
                        title = stringResource(R.string.tab_documents),
                        emptyBody = stringResource(R.string.documents_empty),
                        recents = recents.filterNot { it.kind.isSheet || it.kind.isBook },
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openUri(Uri.parse(it.uri)) }
                    )
                    WaraqTab.TABLES -> TablesScreen(
                        sheetRecents = recents.filter { it.kind.isSheet },
                        scannedTable = scannedTable,
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openUri(Uri.parse(it.uri)) },
                        onScanTable = { scanning = true },
                        onCopyTable = { format -> copyTable(context, format, scannedTable) },
                        onShareTable = {
                            shareText(
                                context,
                                context.getString(R.string.table_result),
                                TableExport.toMarkdown(scannedTable)
                            )
                        }
                    )
                    WaraqTab.BOOKS -> CollectionScreen(
                        title = stringResource(R.string.tab_books),
                        emptyBody = stringResource(R.string.books_empty),
                        recents = recents.filter { it.kind.isBook },
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openUri(Uri.parse(it.uri)) }
                    )
                }
                FloatingNavBar(
                    selected = tab,
                    onSelect = { tab = it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                )
            }
        }
    }
}

private data class PendingParse(val uri: Uri, val name: String, val kind: DocKind)

@Composable
private fun FloatingNavBar(
    selected: WaraqTab,
    onSelect: (WaraqTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth(0.92f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            WaraqTab.entries.forEach { item ->
                val isSelected = item == selected
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface
                        )
                        .clickable { onSelect(item) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = stringResource(item.labelRes),
                        tint = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun shareText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.share_chooser))
    )
}

private fun shareImage(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(
        context,
        context.packageName + ".fileprovider",
        file
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.share_chooser))
    )
}

private fun copyTable(context: Context, format: TableExportFormat, rows: List<List<String>>) {
    val text = when (format) {
        TableExportFormat.TEXT -> TableExport.toTextTable(rows)
        TableExportFormat.MARKDOWN -> TableExport.toMarkdown(rows)
        TableExportFormat.CSV -> TableExport.toCsv(rows)
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.table_result), text))
    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}
