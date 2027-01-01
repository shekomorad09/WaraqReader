package app.waraq.reader.feature_reader

import android.graphics.BitmapFactory
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState as rememberHorizontalScrollState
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.waraq.reader.R
import app.waraq.reader.core.coach_bubbles.TimedCoachBubble
import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.document.IrImage
import app.waraq.reader.core.document.TextSpan
import app.waraq.reader.core.i18n.Bidi
import app.waraq.reader.core.file_router.ContainerKind
import app.waraq.reader.core.file_router.DiagnosticReason
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileDiagnostic
import app.waraq.reader.core.i18n.ContentOrRtl
import app.waraq.reader.feature_presentations.SlideStage
import app.waraq.reader.feature_tables.excel_viewer.TableExportFormat
import app.waraq.reader.feature_tables.excel_viewer.TableResultCard

/**
 * Reader for every non-PDF format. Content arrives as DocumentIR blocks;
 * presentations get the slide stage, tables the virtualized grid, books
 * chapter paging, and quote always opens a preview before sharing.
 */
@Composable
fun ReaderScreen(
    content: ReaderContent,
    onBack: () -> Unit,
    onQuoteText: (QuoteCard) -> Unit,
    onQuoteImage: (QuoteCard) -> Unit,
    onCopyTable: (TableExportFormat, List<List<String>>) -> Unit,
    onShareTable: (List<List<String>>) -> Unit,
    modifier: Modifier = Modifier,
    forceCoachBubble: Boolean = false,
    onShareRecordImage: (String, List<Pair<String, String>>, Boolean) -> Unit =
        { _, _, _ -> }
) {
    var selection by remember(content.title) { mutableStateOf("") }
    var chapterIndex by remember(content.title) { mutableIntStateOf(0) }
    var quoteCard by remember(content.title) { mutableStateOf<QuoteCard?>(null) }
    var expandedTable by remember(content.title) {
        mutableStateOf<List<List<String>>?>(null)
    }
    val chapters = content.chapters
    val currentChapter = chapters.getOrNull(chapterIndex)

    fun openQuote(page: Int? = null, text: String = "") {
        quoteCard = QuoteCardFactory.fromSelection(
            bookTitle = content.title,
            pageNumber = page,
            selection = text.ifBlank { selection },
            fallbackSummary = currentChapter?.text?.take(600) ?: content.summary()
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ReaderTopBar(
                title = content.title,
                onBack = {
                    if (expandedTable != null) expandedTable = null else onBack()
                },
                onQuoteShare = { openQuote() }
            )
            val expanded = expandedTable
            if (expanded != null) {
                // Embedded DOCX table opened in the full table viewer.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    TableResultCard(
                        title = content.title,
                        rows = expanded,
                        onCopyTable = onCopyTable,
                        onShareTable = onShareTable,
                        onShareRecordImage = onShareRecordImage,
                        fullHeight = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (content.kind.isSheet) {
                // Pure sheet file (XLSX/XLS/CSV/TSV) only: full-height
                // grid. DOCX/HTML/documents with an embedded table fall
                // through to the sequential blocks below (v5.1 fix: a
                // DOCX used to collapse to its table alone).
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (content.legacyOffice) {
                        LegacyBadge()
                    }
                    TableResultCard(
                        title = content.title,
                        sheets = content.sheets.ifEmpty {
                            listOf(
                                app.waraq.reader.feature_tables.SheetData(
                                    "", content.table
                                )
                            )
                        },
                        onCopyTable = onCopyTable,
                        onShareTable = onShareTable,
                        onShareRecordImage = onShareRecordImage,
                        fullHeight = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (content.legacyOffice) {
                    item { LegacyBadge() }
                }

                when {
                    content.html != null -> item {
                        HtmlReader(
                            html = content.html,
                            charsetName = content.charsetName
                        )
                    }
                    content.slides.isNotEmpty() -> item {
                        SlideStage(
                            title = content.title,
                            slides = content.slides,
                            onQuoteSlide = { slide, slideIndex ->
                                openQuote(
                                    page = slideIndex + 1,
                                    text = (listOf(slide.title) + slide.bullets)
                                        .filter { it.isNotBlank() }
                                        .joinToString("\n")
                                )
                            },
                            onShareSlide = { slide, slideIndex ->
                                openQuote(
                                    page = slideIndex + 1,
                                    text = (listOf(slide.title) + slide.bullets)
                                        .filter { it.isNotBlank() }
                                        .joinToString("\n")
                                )
                            }
                        )
                    }
                    currentChapter != null -> {
                        item {
                            ChapterPager(
                                index = chapterIndex,
                                count = chapters.size,
                                isBook = content.kind == DocKind.EPUB,
                                onPrevious = {
                                    if (chapterIndex > 0) chapterIndex--
                                },
                                onNext = {
                                    if (chapterIndex < chapters.lastIndex) {
                                        chapterIndex++
                                    }
                                }
                            )
                        }
                        if (currentChapter.title.isNotBlank()) {
                            item {
                                Text(
                                    text = Bidi.isolateLatinRuns(
                                        currentChapter.title
                                    ),
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            }
                        }
                        item {
                            SelectableReaderText(
                                text = currentChapter.text,
                                onSelectionChange = { selection = it }
                            )
                        }
                    }
                    content.blocks.isNotEmpty() -> {
                        // Sequential document flow (v5.1): headings,
                        // formatted paragraphs, lists, embedded tables
                        // and images in file order.
                        items(content.blocks) { block ->
                            IrBlockView(
                                block = block,
                                onSelectionChange = { selection = it },
                                onOpenFullTable = { rows ->
                                    expandedTable = rows
                                }
                            )
                        }
                    }
                    content.text.isNotBlank() -> item {
                        SelectableReaderText(
                            text = content.text,
                            onSelectionChange = { selection = it }
                        )
                    }
                    else -> item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(20.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.read_error_title
                                    ),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(
                                        R.string.read_error_body
                                    ),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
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

    quoteCard?.let { card ->
        QuotePreviewDialog(
            card = card,
            onDismiss = { quoteCard = null },
            onShareText = { quoteCard = null; onQuoteText(it) },
            onShareImage = { quoteCard = null; onQuoteImage(it) }
        )
    }
}

@Composable
fun LegacyBadge() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                text = stringResource(R.string.legacy_text_mode_badge),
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

@Composable
private fun IrBlockView(
    block: IrBlock,
    onSelectionChange: (String) -> Unit,
    onOpenFullTable: (List<List<String>>) -> Unit = {}
) {
    when (block) {
        is IrBlock.Paragraph -> {
            if (block.headingLevel > 0) {
                Text(
                    text = annotatedSpans(block.spans, block.text),
                    style = when (block.headingLevel) {
                        1 -> MaterialTheme.typography.headlineMedium
                        2 -> MaterialTheme.typography.headlineSmall
                        else -> MaterialTheme.typography.titleLarge
                    },
                    fontWeight = FontWeight.Bold
                )
            } else {
                SelectableReaderText(
                    text = block.text,
                    spans = block.spans,
                    onSelectionChange = onSelectionChange
                )
            }
        }
        is IrBlock.ListBlock -> Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                block.items.forEachIndexed { index, item ->
                    Row {
                        Text(
                            text = if (block.ordered) Bidi.isolate("${index + 1}.") + "  " else "•  ",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = Bidi.isolateLatinRuns(item),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        is IrBlock.TableBlock -> Column(
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = { onOpenFullTable(block.rows) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.open_in_full_table),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            EmbeddedTable(rows = block.rows)
        }
        is IrBlock.ImageBlock -> EmbeddedImageView(image = block.image)
        is IrBlock.SlideBlock -> Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = Bidi.isolateLatinRuns(block.title),
                    style = MaterialTheme.typography.titleLarge
                )
                block.bullets.forEachIndexed { index, bullet ->
                    Row(
                        modifier = Modifier.padding(
                            start = (block.levelOf(index) * 18).dp
                        )
                    ) {
                        Text(
                            text = "•  ",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = Bidi.isolateLatinRuns(bullet),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                block.tables.forEach { table -> EmbeddedTable(rows = table) }
                block.images.forEach { image -> EmbeddedImageView(image = image) }
            }
        }
    }
}

/** Builds an AnnotatedString from DOCX spans (bold/italic/underline). */
fun annotatedSpans(spans: List<TextSpan>, fallback: String): AnnotatedString {
    if (spans.isEmpty()) return AnnotatedString(Bidi.isolateLatinRuns(fallback))
    return buildAnnotatedString {
        spans.forEach { span ->
            withStyle(
                SpanStyle(
                    fontWeight = if (span.bold) FontWeight.Bold else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                    textDecoration = if (span.underline) {
                        TextDecoration.Underline
                    } else {
                        null
                    }
                )
            ) {
                append(Bidi.isolateLatinRuns(span.text))
            }
        }
    }
}

/**
 * Compact embedded table inside a document/slide (v5.1): header row
 * shaded, horizontal scroll for wide tables, no nested lazy grid.
 */
@Composable
fun EmbeddedTable(rows: List<List<String>>, modifier: Modifier = Modifier) {
    if (rows.isEmpty()) return
    val width = rows.maxOf { it.size }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
      androidx.compose.foundation.layout.BoxWithConstraints {
        // Cells share the available width (min 84dp, then scroll) so a
        // 4-column slide table never loses its last column (v5.1).
        val cellWidth = maxOf(84.dp, maxWidth / width)
        Column(
            modifier = Modifier.horizontalScroll(rememberHorizontalScrollState())
        ) {
            rows.forEachIndexed { rowIndex, row ->
                Row(
                    modifier = Modifier.background(
                        when {
                            rowIndex == 0 ->
                                MaterialTheme.colorScheme.primaryContainer
                            rowIndex % 2 == 0 -> MaterialTheme.colorScheme.surface
                            else -> MaterialTheme.colorScheme.background
                        }
                    )
                ) {
                    for (column in 0 until width) {
                        Text(
                            text = Bidi.isolate(row.getOrElse(column) { "" }),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (rowIndex == 0) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            },
                            maxLines = 3,
                            modifier = Modifier
                                .width(cellWidth)
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
      }
    }
}

/**
 * Embedded image in a clean frame (v5.1). Decoding is sampled so the
 * bitmap width never exceeds 1280px; undecodable formats show a calm
 * placeholder instead of crashing.
 */
@Composable
fun EmbeddedImageView(image: IrImage, modifier: Modifier = Modifier) {
    val bitmap = remember(image) { decodeCapped(image.bytes, maxWidth = 1280) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = image.alt.ifBlank {
                        stringResource(R.string.embedded_image)
                    },
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(
                            bitmap.width.toFloat() /
                                bitmap.height.coerceAtLeast(1)
                        )
                )
            } else {
                Text(
                    text = stringResource(R.string.image_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
            if (image.alt.isNotBlank()) {
                Text(
                    text = Bidi.isolateLatinRuns(image.alt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Bounds-first decode with power-of-two sampling to [maxWidth]. */
fun decodeCapped(bytes: ByteArray, maxWidth: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

/**
 * Arabic diagnostic card for a file that could not be opened: detected type,
 * container, magic-bytes evidence, size, and whether it is protected,
 * corrupt, or not supported yet — never a blind error.
 */
@Composable
fun DiagnosticScreen(
    diagnostic: FileDiagnostic,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        ReaderTopBar(title = diagnostic.title, onBack = onBack, onQuoteShare = null)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.diagnostic_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = Bidi.isolate(diagnostic.title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DiagnosticRow(
                        stringResource(
                            R.string.diagnostic_detected,
                            stringResource(diagnostic.detectedKind.labelRes)
                        )
                    )
                    DiagnosticRow(
                        stringResource(
                            R.string.diagnostic_container,
                            stringResource(containerLabelRes(diagnostic.container))
                        )
                    )
                    DiagnosticRow(
                        stringResource(R.string.diagnostic_evidence, diagnostic.evidence)
                    )
                    DiagnosticRow(
                        stringResource(
                            R.string.diagnostic_size,
                            formatSize(diagnostic.sizeBytes)
                        )
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(reasonLabelRes(diagnostic.reason)),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    Button(onClick = onBack, shape = RoundedCornerShape(16.dp)) {
                        Text(stringResource(R.string.back))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge)
}

private fun containerLabelRes(container: ContainerKind): Int = when (container) {
    ContainerKind.PDF -> R.string.container_pdf
    ContainerKind.ZIP -> R.string.container_zip
    ContainerKind.OLE2 -> R.string.container_ole2
    ContainerKind.HTML -> R.string.container_html
    ContainerKind.RTF -> R.string.container_rtf
    ContainerKind.TEXT -> R.string.container_text
    ContainerKind.UNKNOWN -> R.string.container_unknown
}

private fun reasonLabelRes(reason: DiagnosticReason): Int = when (reason) {
    DiagnosticReason.PROTECTED -> R.string.diagnostic_reason_protected
    DiagnosticReason.CORRUPT -> R.string.diagnostic_reason_corrupt
    DiagnosticReason.UNSUPPORTED -> R.string.diagnostic_reason_unsupported
    DiagnosticReason.EMPTY -> R.string.diagnostic_reason_empty
    DiagnosticReason.UNREADABLE -> R.string.diagnostic_reason_unreadable
}

fun formatSize(bytes: Long): String {
    val raw = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 ->
            "%.1f KB".format(java.util.Locale.US, bytes / 1024.0)
        else -> "%.2f MB".format(java.util.Locale.US, bytes / (1024.0 * 1024.0))
    }
    // LTR isolate so the unit never flips to the front in Arabic text.
    return "\u2066$raw\u2069"
}

@Composable
fun ReaderTopBar(title: String, onBack: () -> Unit, onQuoteShare: (() -> Unit)?) {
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
                text = Bidi.isolate(title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onQuoteShare != null) {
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
}

/**
 * Read-only text field so the reader can select a passage and quote exactly
 * that selection; direction follows the content (Arabic RTL, Latin LTR).
 */
@Composable
fun SelectableReaderText(
    text: String,
    onSelectionChange: (String) -> Unit,
    spans: List<TextSpan> = emptyList()
) {
    val display = remember(text, spans) { annotatedSpans(spans, text) }
    var value by remember(display) {
        mutableStateOf(TextFieldValue(display))
    }
    ContentOrRtl(text) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            BasicTextField(
                value = value,
                onValueChange = { updated ->
                    // Read-only: keep the original text, track only selection.
                    value = updated.copy(annotatedString = display)
                    val selection = updated.selection
                    onSelectionChange(
                        if (selection.collapsed) {
                            ""
                        } else {
                            Bidi.stripIsolates(
                                display.text.substring(
                                    selection.min.coerceIn(0, display.length),
                                    selection.max.coerceIn(0, display.length)
                                )
                            )
                        }
                    )
                },
                readOnly = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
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
