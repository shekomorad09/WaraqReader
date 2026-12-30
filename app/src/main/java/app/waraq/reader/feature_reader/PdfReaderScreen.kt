package app.waraq.reader.feature_reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Immersive PDF reader (v2 root-cause fix):
 *  - HorizontalPager page by page, page always centred (fitWidth/fitPage).
 *  - LruCache of exactly 3 rendered pages.
 *  - Pinch/pan clamped arithmetically by [PdfViewport] so the page can
 *    never escape the screen.
 *  - Tap toggles immersive mode; one collapsible floating toolbar with
 *    5 icons only (search, quote, appearance, index, share).
 *  - Quote opens a preview (crop a region or page summary) before sharing.
 */
@Composable
fun PdfReaderScreen(
    title: String,
    uri: Uri,
    initialPage: Int = 0,
    onBack: () -> Unit,
    onQuoteText: (QuoteCard) -> Unit,
    onQuoteImage: (QuoteCard) -> Unit,
    onProgress: (page: Int, total: Int) -> Unit = { _, _ -> },
    onToggleAppearance: () -> Unit = {},
    modifier: Modifier = Modifier,
    previewBitmap: Bitmap? = null,
    previewPageCount: Int = 0,
    forceToolbarVisible: Boolean = true
) {
    val context = LocalContext.current
    var immersive by remember(uri) { mutableStateOf(!forceToolbarVisible) }
    var showSearch by remember { mutableStateOf(false) }
    var showIndex by remember { mutableStateOf(false) }
    var cropMode by remember { mutableStateOf(false) }
    var quoteCard by remember { mutableStateOf<QuoteCard?>(null) }
    var fitPage by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val sessionState = produceState<PdfSession?>(initialValue = null, uri) {
        if (previewBitmap != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: return@runCatching null
                PdfSession(descriptor, PdfRenderer(descriptor))
            }.getOrNull()
        }
    }
    val session = sessionState.value
    DisposableEffect(session) { onDispose { session?.close() } }

    val pageCount = when {
        previewBitmap != null -> previewPageCount.coerceAtLeast(1)
        else -> session?.renderer?.pageCount ?: 0
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
        pageCount = { pageCount.coerceAtLeast(1) }
    )
    val currentPage = pagerState.currentPage

    LaunchedEffect(currentPage, pageCount) {
        if (pageCount > 0) onProgress(currentPage, pageCount)
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (pageCount == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = !cropMode
            ) { page ->
                PdfPage(
                    session = session,
                    previewBitmap = previewBitmap,
                    pageIndex = page,
                    pageCount = pageCount,
                    fitPage = fitPage,
                    cropMode = cropMode && page == currentPage,
                    onTap = { immersive = !immersive },
                    onCrop = { left, top, right, bottom, bitmap ->
                        val cropped = QuoteCardFactory.cropRegion(
                            bitmap, left, top, right, bottom
                        )
                        cropMode = false
                        if (cropped != null) {
                            quoteCard = QuoteCardFactory.fromCrop(title, page + 1, cropped)
                        }
                    }
                )
            }
        }

        if (!immersive) {
            // Slim title row + ONE floating toolbar: nothing else crowds
            // the reading surface.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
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
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.page_of, currentPage + 1, pageCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FloatingReaderToolbar(
                onSearch = { showSearch = true },
                onQuote = { cropMode = true },
                onAppearance = {
                    fitPage = !fitPage
                    onToggleAppearance()
                },
                onIndex = { showIndex = true },
                onShare = {
                    quoteCard = QuoteCardFactory.fromSelection(
                        bookTitle = title,
                        pageNumber = currentPage + 1,
                        selection = "",
                        fallbackSummary = context.getString(
                            R.string.pdf_quote_summary, title, currentPage + 1, pageCount
                        )
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
            )
        }

        if (cropMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 20.dp, end = 20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_crop),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.crop_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = { cropMode = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        }
    }

    if (showSearch) {
        var input by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showSearch = false },
            title = { Text(stringResource(R.string.search)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                        label = { Text(stringResource(R.string.search_page_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    if (error) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.page_search_invalid, pageCount),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = input.toIntOrNull()
                    if (target == null || target !in 1..pageCount) {
                        error = true
                    } else {
                        showSearch = false
                        scope.launch { pagerState.animateScrollToPage(target - 1) }
                    }
                }) { Text(stringResource(R.string.go)) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showSearch = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showIndex) {
        AlertDialog(
            onDismissRequest = { showIndex = false },
            title = { Text(stringResource(R.string.index)) },
            text = {
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items((1..pageCount).toList()) { pageNumber ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showIndex = false
                                    scope.launch {
                                        pagerState.animateScrollToPage(pageNumber - 1)
                                    }
                                }
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.page_of, pageNumber, pageCount
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (pageNumber - 1 == currentPage) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showIndex = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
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

/** The single collapsible floating toolbar: 5 icons, nothing more. */
@Composable
fun FloatingReaderToolbar(
    onSearch: () -> Unit,
    onQuote: () -> Unit,
    onAppearance: () -> Unit,
    onIndex: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarIcon(R.drawable.ic_search, R.string.search, onSearch)
            ToolbarIcon(R.drawable.ic_quote, R.string.quote_share, onQuote)
            ToolbarIcon(R.drawable.ic_appearance, R.string.appearance, onAppearance)
            ToolbarIcon(R.drawable.ic_index, R.string.index, onIndex)
            ToolbarIcon(R.drawable.ic_share, R.string.share_now, onShare)
        }
    }
}

@Composable
private fun ToolbarIcon(iconRes: Int, labelRes: Int, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = stringResource(labelRes),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun PdfPage(
    session: PdfSession?,
    previewBitmap: Bitmap?,
    pageIndex: Int,
    pageCount: Int,
    fitPage: Boolean,
    cropMode: Boolean,
    onTap: () -> Unit,
    onCrop: (Float, Float, Float, Float, Bitmap) -> Unit
) {
    val bitmapState = produceState<Bitmap?>(initialValue = previewBitmap, session, pageIndex) {
        if (previewBitmap != null) {
            value = previewBitmap
            return@produceState
        }
        val active = session ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { active.renderPage(pageIndex) }.getOrNull()
        }
    }
    val bitmap = bitmapState.value

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 56.dp),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap == null) {
            CircularProgressIndicator()
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val viewportW = with(density) { maxWidth.toPx() }
        val viewportH = with(density) { maxHeight.toPx() }
        val pageAspect = bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)
        // Fit size: page centred, never wider/taller than the viewport.
        val baseWidth = if (fitPage) {
            minOf(viewportW, viewportH / pageAspect)
        } else {
            viewportW
        }
        val baseHeight = baseWidth * pageAspect

        var scale by remember(pageIndex, fitPage) { mutableFloatStateOf(1f) }
        var offsetX by remember(pageIndex, fitPage) { mutableFloatStateOf(0f) }
        var offsetY by remember(pageIndex, fitPage) { mutableFloatStateOf(0f) }
        var containerSize by remember { mutableStateOf(IntSize.Zero) }
        var dragStart by remember { mutableStateOf<Offset?>(null) }
        var dragCurrent by remember { mutableStateOf<Offset?>(null) }

        val transformState = rememberTransformableState { zoomChange, panChange, _ ->
            val (newScale, newX, newY) = PdfViewport.applyGesture(
                scale = scale,
                offsetX = offsetX,
                offsetY = offsetY,
                zoomChange = zoomChange,
                panChangeX = panChange.x,
                panChangeY = panChange.y,
                baseWidth = baseWidth,
                baseHeight = baseHeight,
                viewportWidth = viewportW,
                viewportHeight = viewportH
            )
            scale = newScale
            offsetX = newX
            offsetY = newY
        }

        Box(
            modifier = Modifier
                .size(
                    width = with(density) { baseWidth.toDp() },
                    height = with(density) { baseHeight.toDp() }
                )
                .onSizeChanged { containerSize = it }
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
                .then(
                    if (cropMode) {
                        Modifier.pointerInput(pageIndex) {
                            detectDragGestures(
                                onDragStart = { dragStart = it; dragCurrent = it },
                                onDrag = { change, _ -> dragCurrent = change.position },
                                onDragEnd = {
                                    val start = dragStart
                                    val current = dragCurrent
                                    if (start != null && current != null &&
                                        containerSize.width > 0
                                    ) {
                                        onCrop(
                                            start.x / containerSize.width,
                                            start.y / containerSize.height,
                                            current.x / containerSize.width,
                                            current.y / containerSize.height,
                                            bitmap
                                        )
                                    }
                                    dragStart = null
                                    dragCurrent = null
                                }
                            )
                        }
                    } else {
                        Modifier
                            .transformable(transformState)
                            .pointerInput(pageIndex) {
                                detectTapGestures(
                                    onTap = { onTap() },
                                    onDoubleTap = {
                                        if (scale > 1f) {
                                            scale = 1f; offsetX = 0f; offsetY = 0f
                                        } else {
                                            scale = 2f
                                        }
                                    }
                                )
                            }
                    }
                )
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(
                    R.string.page_of, pageIndex + 1, pageCount
                ),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            val start = dragStart
            val current = dragCurrent
            if (cropMode && start != null && current != null) {
                val left = minOf(start.x, current.x)
                val top = minOf(start.y, current.y)
                val rectWidth = kotlin.math.abs(current.x - start.x)
                val rectHeight = kotlin.math.abs(current.y - start.y)
                Box(
                    modifier = Modifier
                        .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                        .size(
                            width = with(density) { rectWidth.toDp() },
                            height = with(density) { rectHeight.toDp() }
                        )
                        .background(
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)
                        )
                )
            }
        }
    }
}

/**
 * PdfRenderer session with an LruCache of exactly 3 pages, so memory stays
 * bounded on the 4 GB target device.
 */
class PdfSession(
    private val descriptor: ParcelFileDescriptor,
    val renderer: PdfRenderer
) {
    private val cache = LruCache<Int, Bitmap>(3)

    @Synchronized
    fun renderPage(index: Int): Bitmap {
        cache.get(index)?.let { return it }
        val page = renderer.openPage(index.coerceIn(0, renderer.pageCount - 1))
        try {
            val width = 1240
            val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            cache.put(index, bitmap)
            return bitmap
        } finally {
            page.close()
        }
    }

    fun close() {
        cache.evictAll()
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}
