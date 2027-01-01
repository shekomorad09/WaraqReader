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
import androidx.compose.material3.Button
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
import app.waraq.reader.core.file_router.DiagnosticReason
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileDiagnostic
import app.waraq.reader.core.file_router.MagicBytesDetector
import app.waraq.reader.core.file_router.FileRouter
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.core.file_router.RecentFilesStore
import app.waraq.reader.core.file_router.takeReadPermission
import app.waraq.reader.core.diag.WaraqDiag
import app.waraq.reader.core.resume.RecentCacheStore
import app.waraq.reader.core.resume.ResumeError
import app.waraq.reader.core.resume.ResumeErrors
import app.waraq.reader.core.resume.takePersistableReadPermission
import app.waraq.reader.core.search.SearchIndex
import java.io.FileNotFoundException
import app.waraq.reader.feature_library.CollectionScreen
import app.waraq.reader.feature_library.LibraryScreen
import app.waraq.reader.feature_presentations.PresentationsScreen
import app.waraq.reader.feature_reader.DiagnosticScreen
import app.waraq.reader.feature_reader.DocumentParseException
import app.waraq.reader.feature_reader.DocumentParsers
import app.waraq.reader.feature_reader.QuoteCard
import app.waraq.reader.feature_reader.QuoteCardFactory
import app.waraq.reader.feature_reader.RecordCardFactory
import app.waraq.reader.feature_reader.PdfReaderScreen
import app.waraq.reader.feature_reader.ReaderContent
import app.waraq.reader.feature_reader.ReaderScreen
import app.waraq.reader.feature_tables.TableExport
import app.waraq.reader.feature_tables.excel_viewer.TableExportFormat
import app.waraq.reader.feature_tables.excel_viewer.TablesScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class WaraqTab(val labelRes: Int, val iconRes: Int) {
    LIBRARY(R.string.tab_library, R.drawable.ic_library),
    DOCUMENTS(R.string.tab_documents, R.drawable.ic_documents),
    TABLES(R.string.tab_tables, R.drawable.ic_tables),
    PRESENTATIONS(R.string.tab_presentations, R.drawable.ic_presentations),
    BOOKS(R.string.tab_books, R.drawable.ic_books)
}

private sealed interface OpenDocument {
    data class Loading(val title: String) : OpenDocument
    data class Pdf(val title: String, val uri: Uri) : OpenDocument
    data class Parsed(val content: ReaderContent) : OpenDocument
    data class Failed(val diagnostic: FileDiagnostic) : OpenDocument

    /** Explicit resume failure: expired grant or missing file + re-link. */
    data class ResumeFailed(
        val recent: RecentFile,
        val error: ResumeError
    ) : OpenDocument
}

@Composable
fun WaraqApp(
    incomingUri: Uri?,
    onIncomingHandled: () -> Unit,
    incomingGrantFlags: Int = 0,
    language: String = "ar",
    appearance: String = "system",
    onLanguageChange: (String) -> Unit = {},
    onAppearanceChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val recentStore = remember(context) { RecentFilesStore(context) }
    val cacheStore = remember(context) { RecentCacheStore(context) }
    val searchIndex = remember(context) { SearchIndex(context) }
    var recents by remember { mutableStateOf(recentStore.load()) }
    var tab by remember { mutableStateOf(WaraqTab.LIBRARY) }
    var openDocument by remember { mutableStateOf<OpenDocument?>(null) }
    var pendingParse by remember { mutableStateOf<PendingParse?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var currentUri by remember { mutableStateOf<Uri?>(null) }

    fun openUri(uri: Uri, grantFlags: Int = 0, recent: RecentFile? = null) {
        val persistable = context.takePersistableReadPermission(uri, grantFlags)
        currentUri = uri
        val name = recent?.name ?: FileRouter.displayName(context, uri)
        WaraqDiag.info(
            "open",
            "attempt name=$name mime=${FileRouter.mimeTypeOf(context, uri)} " +
                "persistable=$persistable"
        )
        openDocument = OpenDocument.Loading(name)
        pendingParse = PendingParse(uri, name, persistable, recent)
    }

    fun openRecent(recent: RecentFile) {
        // Mirror first when the original grant is likely dead: the local
        // read-only copy always opens, the original is never touched.
        val cacheName = recent.cacheName
        if (cacheName != null && cacheStore.exists(cacheName)) {
            val mirror = cacheStore.mirrorFile(cacheName)
            currentUri = Uri.parse(recent.uri)
            openDocument = OpenDocument.Loading(recent.name)
            pendingParse = PendingParse(
                uri = Uri.fromFile(mirror),
                name = recent.name,
                persistable = true,
                recent = recent,
                fromMirror = true
            )
        } else {
            openUri(Uri.parse(recent.uri), recent = recent)
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) openUri(uri) }

    var relinkTarget by remember { mutableStateOf<RecentFile?>(null) }
    val relinkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = relinkTarget
        relinkTarget = null
        if (uri != null && target != null) {
            val persistable = context.takePersistableReadPermission(uri)
            recents = recentStore.relink(target.uri, uri.toString(), target.cacheName)
            openUri(
                uri,
                recent = target.copy(uri = uri.toString())
            )
            if (!persistable) {
                // Mirror will be stored during parse (persistable=false
                // is recomputed there from the fresh grant state).
            }
        }
    }

    fun pickFile() {
        // v5.1: full CSV/TSV legacy MIME list so Android 9 / Samsung
        // Files never greys a .csv out of the picker.
        documentPicker.launch(FileRouter.pickerMimeTypes)
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            openUri(incomingUri, grantFlags = incomingGrantFlags)
            onIncomingHandled()
        }
    }

    val loading = openDocument as? OpenDocument.Loading
    LaunchedEffect(loading?.title, pendingParse) {
        val pending = pendingParse ?: return@LaunchedEffect
        if (loading == null) return@LaunchedEffect
        val parseStartedAt = System.currentTimeMillis()
        val outcome = withContext(Dispatchers.IO) {
            try {
                val bytes = try {
                    // Streaming copy in 64 KB chunks: huge files never
                    // spike memory the way a single readBytes() can.
                    context.contentResolver.openInputStream(pending.uri)
                        ?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                            }
                            out.toByteArray()
                        }
                        ?: throw FileNotFoundException(pending.name)
                } catch (e: SecurityException) {
                    // Grant expired: fall back to the local mirror if any.
                    val mirrorBytes = pending.recent?.cacheName
                        ?.let { cacheStore.read(it) }
                    mirrorBytes ?: throw e
                } catch (e: FileNotFoundException) {
                    val mirrorBytes = pending.recent?.cacheName
                        ?.let { cacheStore.read(it) }
                    mirrorBytes ?: throw e
                }
                // Real type from magic bytes, never from the name alone.
                val detection = MagicBytesDetector.detect(
                    bytes,
                    pending.name,
                    FileRouter.mimeTypeOf(context, pending.uri)
                )
                val kind = detection.kind
                WaraqDiag.info(
                    "detect",
                    "name=${pending.name} size=${bytes.size} kind=$kind " +
                        "container=${detection.container} " +
                        "evidence=${detection.evidence}"
                )
                // No persistable grant (typical ACTION_VIEW): mirror a
                // read-only copy so continue-reading survives restarts.
                val cacheName = if (!pending.persistable && !pending.fromMirror) {
                    cacheStore.store(bytes, FileRouter.extensionOf(pending.name))
                } else {
                    pending.recent?.cacheName
                }
                val recordUri = pending.recent?.uri ?: pending.uri.toString()
                withContext(Dispatchers.Main) {
                    recents = recentStore.record(
                        RecentFile(
                            uri = recordUri,
                            name = pending.name,
                            kind = kind,
                            openedAt = System.currentTimeMillis(),
                            cacheName = cacheName,
                            sizeBytes = bytes.size.toLong()
                        )
                    )
                }
                if (bytes.isEmpty()) {
                    // v5.1.1: a 0-byte file (incl. an empty .pdf) goes
                    // straight to the empty diagnostic — never routed
                    // to the PDF reader to spin forever.
                    WaraqDiag.warn(
                        "pdf",
                        "empty name=${pending.name} size=0 " +
                            "reason=ZERO_BYTES kind=$kind"
                    )
                    OpenDocument.Failed(
                        FileDiagnostic(
                            title = pending.name,
                            detectedKind = kind,
                            container = detection.container,
                            evidence = detection.evidence,
                            sizeBytes = 0,
                            reason = DiagnosticReason.EMPTY
                        )
                    )
                } else if (kind == DocKind.PDF) {
                    // PDF opens from the mirror file when we have one, so
                    // a dead grant can never break page rendering.
                    val pdfUri = when {
                        pending.fromMirror -> pending.uri
                        cacheName != null && cacheStore.exists(cacheName) ->
                            Uri.fromFile(cacheStore.mirrorFile(cacheName))
                        else -> pending.uri
                    }
                    WaraqDiag.info(
                        "parse",
                        "name=${pending.name} parser=PDF " +
                            "durationMs=${System.currentTimeMillis() - parseStartedAt}"
                    )
                    OpenDocument.Pdf(pending.name, pdfUri)
                } else {
                    val content = DocumentParsers.parseDetected(
                        pending.name, detection, bytes,
                        arabic = language == "ar"
                    )
                    content.warnings.forEach { warning ->
                        WaraqDiag.warn("parse", "name=${pending.name} $warning")
                    }
                    WaraqDiag.info(
                        "parse",
                        "name=${pending.name} parser=$kind " +
                            "durationMs=${System.currentTimeMillis() - parseStartedAt} " +
                            "blocks=${content.blocks.size} " +
                            "slides=${content.slides.size} " +
                            "sheets=${content.sheets.size} " +
                            "chapters=${content.chapters.size}"
                    )
                    // FTS4 index of extracted text for instant search.
                    runCatching {
                        val pages = content.chapters.map { it.text }
                            .ifEmpty { listOf(content.summary()) }
                        searchIndex.indexDocument(recordUri, pending.name, pages)
                    }
                    OpenDocument.Parsed(content)
                }
            } catch (e: Exception) {
                WaraqDiag.error(
                    "open",
                    "failed name=${pending.name} " +
                        "durationMs=${System.currentTimeMillis() - parseStartedAt}",
                    e
                )
                val resumeError = ResumeErrors.classify(e)
                val recent = pending.recent
                if (recent != null && resumeError != ResumeError.UNREADABLE) {
                    OpenDocument.ResumeFailed(recent, resumeError)
                } else if (resumeError != ResumeError.UNREADABLE) {
                    OpenDocument.ResumeFailed(
                        RecentFile(
                            uri = pending.uri.toString(),
                            name = pending.name,
                            kind = DocKind.UNKNOWN,
                            openedAt = System.currentTimeMillis()
                        ),
                        resumeError
                    )
                } else {
                    val diagnostic = (e as? DocumentParseException)?.diagnostic
                        ?: FileDiagnostic(
                            title = pending.name,
                            detectedKind = DocKind.UNKNOWN,
                            container = app.waraq.reader.core.file_router.ContainerKind.UNKNOWN,
                            evidence = "-",
                            sizeBytes = 0,
                            reason = DiagnosticReason.CORRUPT
                        )
                    OpenDocument.Failed(diagnostic)
                }
            }
        }
        pendingParse = null
        openDocument = outcome
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when {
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
                is OpenDocument.Pdf -> {
                    val recentForPdf = recents.firstOrNull {
                        it.uri == currentUri?.toString()
                    }
                    PdfReaderScreen(
                    title = doc.title,
                    uri = doc.uri,
                    initialPage = recentForPdf?.lastPage ?: 0,
                    initialScale = recentForPdf?.lastScale ?: 1f,
                    initialOffsetY = recentForPdf?.lastOffsetY ?: 0f,
                    onBack = {
                        WaraqDiag.info("close", "name=${doc.title} kind=PDF")
                        openDocument = null
                    },
                    onQuoteText = { card -> shareQuoteText(context, card) },
                    onQuoteImage = { card -> shareQuoteImage(context, card) },
                    onProgress = { page, total ->
                        currentUri?.toString()?.let { key ->
                            recents = recentStore.updateProgress(key, page, total)
                        }
                    },
                    onDeepProgress = { page, total, scale, offsetY ->
                        currentUri?.toString()?.let { key ->
                            recents = recentStore.updateDeepProgress(
                                key, page, total, scale, offsetY
                            )
                        }
                    },
                    documentUri = currentUri?.toString() ?: doc.uri.toString(),
                    onSearchText = { query, allLibrary ->
                        if (allLibrary) {
                            searchIndex.search(query)
                        } else {
                            searchIndex.search(
                                query,
                                uriFilter = currentUri?.toString()
                            )
                        }
                    },
                    onToggleAppearance = {
                        onAppearanceChange(
                            if (appearance == "dark") "light" else "dark"
                        )
                    }
                    )
                }
                is OpenDocument.Parsed -> ReaderScreen(
                    content = doc.content,
                    onBack = {
                        WaraqDiag.info(
                            "close",
                            "name=${doc.content.title} kind=${doc.content.kind}"
                        )
                        openDocument = null
                    },
                    onQuoteText = { card -> shareQuoteText(context, card) },
                    onQuoteImage = { card -> shareQuoteImage(context, card) },
                    onCopyTable = { format, rows -> copyTable(context, format, rows) },
                    onShareTable = { rows ->
                        shareText(context, doc.content.title, TableExport.toMarkdown(rows))
                    },
                    onShareRecordImage = { title, pairs, rtl ->
                        shareRecordImage(context, title, pairs, rtl)
                    }
                )
                is OpenDocument.Failed -> DiagnosticScreen(
                    diagnostic = doc.diagnostic,
                    onBack = { openDocument = null }
                )
                is OpenDocument.ResumeFailed -> ResumeErrorScreen(
                    recent = doc.recent,
                    error = doc.error,
                    onRelink = {
                        relinkTarget = doc.recent
                        relinkPicker.launch(arrayOf("*/*"))
                    },
                    onBack = { openDocument = null }
                )
            }
            else -> {
                when (tab) {
                    WaraqTab.LIBRARY -> if (showSettings) {
                        SettingsScreen(
                            language = language,
                            appearance = appearance,
                            onLanguageChange = onLanguageChange,
                            onAppearanceChange = onAppearanceChange,
                            onBack = { showSettings = false },
                            cacheBytes = cacheStore.totalSizeBytes(),
                            cacheFiles = cacheStore.fileCount(),
                            onClearCache = { cacheStore.clearAll() }
                        )
                    } else {
                        LibraryScreen(
                            recents = recents,
                            onOpenFile = ::pickFile,
                            onOpenRecent = { openRecent(it) },
                            onOpenSettings = { showSettings = true },
                            onSearchDocuments = { query ->
                                searchIndex.search(query)
                            },
                            onOpenSearchHit = { hit ->
                                val target = recents.firstOrNull {
                                    it.uri == hit.uri
                                }
                                if (target != null) {
                                    openRecent(target)
                                } else {
                                    openUri(Uri.parse(hit.uri))
                                }
                            },
                            onTogglePin = { recent ->
                                recents = recentStore.togglePin(recent.uri)
                            },
                            onRemoveRecent = { recent ->
                                val (updated, removed) =
                                    recentStore.remove(recent.uri)
                                // Mirror copy only; the original file of
                                // the user is never touched.
                                cacheStore.deleteMirror(removed?.cacheName)
                                recents = updated
                            }
                        )
                    }
                    WaraqTab.DOCUMENTS -> CollectionScreen(
                        title = stringResource(R.string.tab_documents),
                        emptyBody = stringResource(R.string.documents_empty),
                        recents = recents.filter { it.kind.isDocument },
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openRecent(it) }
                    )
                    WaraqTab.TABLES -> TablesScreen(
                        sheetRecents = recents.filter { it.kind.isSheet },
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openRecent(it) }
                    )
                    WaraqTab.PRESENTATIONS -> PresentationsScreen(
                        presentationRecents = recents.filter { it.kind.isPresentation },
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openRecent(it) }
                    )
                    WaraqTab.BOOKS -> CollectionScreen(
                        title = stringResource(R.string.tab_books),
                        emptyBody = stringResource(R.string.books_empty),
                        recents = recents.filter { it.kind.isBook },
                        onOpenFile = ::pickFile,
                        onOpenRecent = { openRecent(it) }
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

private data class PendingParse(
    val uri: Uri,
    val name: String,
    val persistable: Boolean = true,
    val recent: RecentFile? = null,
    val fromMirror: Boolean = false
)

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
        TableExportFormat.TSV -> TableExport.toTsv(rows)
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.table_result), text))
    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}

private fun shareRecordImage(
    context: Context,
    title: String,
    pairs: List<Pair<String, String>>,
    rtl: Boolean
) {
    val dir = File(context.cacheDir, "shared")
    val file = RecordCardFactory.saveRecordImage(title, pairs, rtl, dir)
    shareImage(context, file)
}

private fun shareQuoteText(context: Context, card: QuoteCard) {
    val text = card.toShareText(
        fromLabel = context.getString(R.string.quote_card_from, card.bookTitle),
        pageLabel = card.pageNumber?.let {
            context.getString(R.string.quote_card_page, it)
        },
        sharedLabel = context.getString(R.string.shared_with_waraq)
    )
    shareText(context, card.bookTitle, text)
}

private fun shareQuoteImage(context: Context, card: QuoteCard) {
    val dir = File(context.cacheDir, "shared")
    val file = QuoteCardFactory.saveCardImage(
        card = card,
        fromLabel = context.getString(R.string.quote_card_from, card.bookTitle),
        pageLabel = card.pageNumber?.let {
            context.getString(R.string.quote_card_page, it)
        },
        dir = dir
    )
    shareImage(context, file)
}

/**
 * Explicit resume failure (v3): expired grant and missing file are
 * different states with a re-link action — never a blind error.
 */
@androidx.compose.runtime.Composable
fun ResumeErrorScreen(
    recent: RecentFile,
    error: ResumeError,
    onRelink: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.back)
                )
            }
            Text(
                text = recent.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1
            )
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(
                        when (error) {
                            ResumeError.ACCESS_EXPIRED -> R.string.resume_access_expired
                            ResumeError.NOT_FOUND -> R.string.resume_not_found
                            ResumeError.UNREADABLE -> R.string.read_error_title
                        }
                    ),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = stringResource(
                        when (error) {
                            ResumeError.ACCESS_EXPIRED ->
                                R.string.resume_access_expired_hint
                            ResumeError.NOT_FOUND -> R.string.resume_not_found_hint
                            ResumeError.UNREADABLE -> R.string.read_error_body
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onRelink, shape = RoundedCornerShape(16.dp)) {
                    Text(stringResource(R.string.resume_relink))
                }
            }
        }
    }
}
