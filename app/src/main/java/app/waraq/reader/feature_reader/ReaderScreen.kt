package app.waraq.reader.feature_reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.waraq.reader.R
import app.waraq.reader.core.coach_bubbles.TimedCoachBubble
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.i18n.ContentOrRtl
import app.waraq.reader.feature_tables.excel_viewer.TableExportFormat
import app.waraq.reader.feature_tables.excel_viewer.TableResultCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun ReaderScreen(
    content: ReaderContent,
    onBack: () -> Unit,
    onQuoteShare: (String) -> Unit,
    onCopyTable: (TableExportFormat, List<List<String>>) -> Unit,
    onShareTable: (List<List<String>>) -> Unit,
    modifier: Modifier = Modifier,
    forceCoachBubble: Boolean = false
) {
    var selection by remember(content.title) { mutableStateOf("") }
    var chapterIndex by remember(content.title) { mutableIntStateOf(0) }
    val chapters = content.chapters
    val currentChapter = chapters.getOrNull(chapterIndex)

    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ReaderTopBar(
                title = content.title,
                onBack = onBack,
                onQuoteShare = {
                    onQuoteShare(selection.ifBlank { currentChapter?.text?.take(600) ?: content.summary() })
                }
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (content.legacyOffice) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text(
                                text = stringResource(R.string.legacy_office_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.legacy_office_body),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }

                when {
                    content.html != null -> HtmlReader(
                        html = content.html,
                        charsetName = content.charsetName
                    )
                    content.table.isNotEmpty() -> TableResultCard(
                        title = content.title,
                        rows = content.table,
                        onCopyTable = { format -> onCopyTable(format, content.table) },
                        onShareTable = { onShareTable(content.table) }
                    )
                    currentChapter != null -> {
                        ChapterPager(
                            index = chapterIndex,
                            count = chapters.size,
                            isBook = content.kind == DocKind.EPUB,
                            onPrevious = { if (chapterIndex > 0) chapterIndex-- },
                            onNext = { if (chapterIndex < chapters.lastIndex) chapterIndex++ }
                        )
                        if (currentChapter.title.isNotBlank()) {
                            Text(
                                text = currentChapter.title,
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                        SelectableReaderText(
                            text = currentChapter.text,
                            onSelectionChange = { selection = it }
                        )
                    }
                    content.text.isNotBlank() -> SelectableReaderText(
                        text = content.text,
                        onSelectionChange = { selection = it }
                    )
                    else -> Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text(
                                text = stringResource(R.string.read_error_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.read_error_body),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
                Spacer(Modifier.height(90.dp))
            }
        }
        TimedCoachBubble(
            hintId = if (content.kind == DocKind.EPUB) "books_chapters" else "reader_quote",
            text = stringResource(
                if (content.kind == DocKind.EPUB) R.string.coach_books else R.string.coach_reader
            ),
            visible = true,
            forceShowForPreview = forceCoachBubble,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 24.dp)
        )
    }
}

@Composable
fun ReaderTopBar(title: String, onBack: () -> Unit, onQuoteShare: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.back)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onQuoteShare, shape = RoundedCornerShape(16.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_quote),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.quote_share))
            }
        }
    }
}

/**
 * Read-only text field so the reader can select a passage and quote exactly
 * that selection; direction follows the content (Arabic RTL, Latin LTR).
 */
@Composable
fun SelectableReaderText(text: String, onSelectionChange: (String) -> Unit) {
    var value by remember(text) { mutableStateOf(TextFieldValue(text)) }
    ContentOrRtl(text) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicTextField(
                value = value,
                onValueChange = { updated ->
                    // Read-only: keep the original text, track only selection.
                    value = updated.copy(text = text)
                    val selection = updated.selection
                    onSelectionChange(
                        if (selection.collapsed) "" else text.substring(
                            selection.min.coerceIn(0, text.length),
                            selection.max.coerceIn(0, text.length)
                        )
                    )
                },
                readOnly = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
            )
        }
    }
}

@Composable
private fun ChapterPager(
    index: Int,
    count: Int,
    isBook: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        OutlinedButton(onClick = onPrevious, enabled = index > 0) {
            Text(
                stringResource(
                    if (isBook) R.string.previous_chapter else R.string.previous_page
                )
            )
        }
        Text(
            text = stringResource(
                if (isBook) R.string.chapter_of else R.string.page_of,
                index + 1,
                count
            ),
            style = MaterialTheme.typography.titleMedium
        )
        OutlinedButton(onClick = onNext, enabled = index < count - 1) {
            Text(
                stringResource(
                    if (isBook) R.string.next_chapter else R.string.next_page
                )
            )
        }
    }
}

/** Safe HTML display: JavaScript and file access are fully disabled. */
@Composable
fun HtmlReader(html: String, charsetName: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.html_safe_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .height(560.dp)
        ) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.domStorageEnabled = false
                        settings.loadsImagesAutomatically = false
                        loadDataWithBaseURL(
                            null,
                            html,
                            "text/html",
                            charsetName ?: "UTF-8",
                            null
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * PDF reading through the platform PdfRenderer: page by page, pinch zoom,
 * quote/share summary, and sharing the rendered page as an image.
 */
@Composable
fun PdfReaderScreen(
    title: String,
    uri: Uri,
    onBack: () -> Unit,
    onQuoteShare: (String) -> Unit,
    onSharePageImage: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pageIndex by remember(uri) { mutableIntStateOf(0) }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(uri) { mutableFloatStateOf(0f) }

    val rendererState = produceState<PdfSession?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: return@runCatching null
                PdfSession(descriptor, PdfRenderer(descriptor))
            }.getOrNull()
        }
    }
    val session = rendererState.value
    DisposableEffect(session) {
        onDispose { session?.close() }
    }

    Column(modifier = modifier.fillMaxSize()) {
        val pageCount = session?.renderer?.pageCount ?: 0
        ReaderTopBar(
            title = title,
            onBack = onBack,
            onQuoteShare = {
                onQuoteShare(
                    context.getString(
                        R.string.pdf_quote_summary,
                        title,
                        pageIndex + 1,
                        pageCount.coerceAtLeast(1)
                    )
                )
            }
        )
        if (session == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        val bitmapState = produceState<Bitmap?>(initialValue = null, session, pageIndex) {
            value = withContext(Dispatchers.IO) {
                runCatching { session.renderPage(pageIndex) }.getOrNull()
            }
        }
        val bitmap = bitmapState.value

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap == null) {
                CircularProgressIndicator()
            } else {
                val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                    scale = (scale * zoomChange).coerceIn(1f, 5f)
                    offsetX += panChange.x
                    offsetY += panChange.y
                }
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(
                        R.string.page_of, pageIndex + 1, pageCount
                    ),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY
                        )
                        .transformable(transformState)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = { if (pageIndex > 0) pageIndex-- },
                enabled = pageIndex > 0
            ) {
                Text(stringResource(R.string.previous_page))
            }
            Text(
                text = stringResource(R.string.page_of, pageIndex + 1, pageCount),
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedButton(
                onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                enabled = pageIndex < pageCount - 1
            ) {
                Text(stringResource(R.string.next_page))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            OutlinedButton(onClick = { scale = (scale / 1.25f).coerceAtLeast(1f) }) {
                Text(stringResource(R.string.zoom_out))
            }
            OutlinedButton(onClick = { scale = (scale * 1.25f).coerceAtMost(5f) }) {
                Text(stringResource(R.string.zoom_in))
            }
            Button(
                onClick = {
                    val current = bitmap ?: return@Button
                    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                    val file = File(dir, "waraq-page-${pageIndex + 1}.png")
                    FileOutputStream(file).use { out ->
                        current.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    onSharePageImage(file)
                },
                enabled = bitmap != null
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.share_page_image))
            }
        }
    }
}

private class PdfSession(
    private val descriptor: ParcelFileDescriptor,
    val renderer: PdfRenderer
) {
    @Synchronized
    fun renderPage(index: Int): Bitmap {
        val page = renderer.openPage(index.coerceIn(0, renderer.pageCount - 1))
        try {
            val width = 1240
            val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    fun close() {
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}
