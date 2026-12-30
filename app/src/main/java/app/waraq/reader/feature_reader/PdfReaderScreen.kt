package app.waraq.reader.feature_reader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.requiredSize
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
import app.waraq.reader.core.search.SearchHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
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
    forceToolbarVisible: Boolean = true,
    initialScale: Float = 1f,
    initialOffsetY: Float = 0f,
    onDeepProgress: (page: Int, total: Int, scale: Float, offsetY: Float) -> Unit =
        { _, _, _, _ -> },
    onSearchText: (String) -> List<SearchHit> = { emptyList() },
    previewLoupe: Boolean = false,
    previewFilmstrip: Boolean = false,
    previewLoupeYFraction: Float = 0.30f
) {
    val context = LocalContext.current
    var immersive by remember(uri) { mutableStateOf(!forceToolbarVisible) }
    var showSearch by remember { mutableStateOf(false) }
    var showIndex by remember { mutableStateOf(false) }
    var cropMode by remember { mutableStateOf(false) }
    var quoteCard by remember { mutableStateOf<QuoteCard?>(null) }
    var fitPage by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    var pageFilter by remember { mutableStateOf(PdfPageFilter.NONE) }
    var autoCrop by remember { mutableStateOf(false) }
    var peekPage by remember { mutableStateOf<Int?>(null) }
    var currentScale by remember { mutableFloatStateOf(initialScale) }
    var currentOffsetY by remember { mutableFloatStateOf(initialOffsetY) }
    var fitSignal by remember { mutableStateOf(0) }
    var showFilmstrip by remember { mutableStateOf(previewFilmstrip) }
    var columnSnap by remember { mutableStateOf(PdfColumnSnap.OFF) }
    var loupeFactor by remember { mutableFloatStateOf(PdfLoupe.LOUPE_SCALE) }
    val scope = rememberCoroutineScope()
    val paceStore = remember(context) { ReadingPaceStore(context) }
    var pageEnteredAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var pace by remember { mutableStateOf<ReadingPaceLogic.Pace?>(null) }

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
    var lastSeenPage by remember { mutableStateOf(initialPage) }
    LaunchedEffect(currentPage) {
        if (currentPage != lastSeenPage) {
            lastSeenPage = currentPage
            currentScale = 1f
            currentOffsetY = 0f
            if (previewBitmap == null) {
                val seconds =
                    (System.currentTimeMillis() - pageEnteredAt) / 1000
                paceStore.recordPage(seconds)
            }
            pageEnteredAt = System.currentTimeMillis()
        }
        pace = paceStore.pace((pageCount - currentPage - 1).coerceAtLeast(0))
    }

    LaunchedEffect(currentPage, pageCount, currentScale, currentOffsetY) {
        if (pageCount > 0) {
            delay(400)
            onDeepProgress(currentPage, pageCount, currentScale, currentOffsetY)
        }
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
                // v3 arbitration: zoomed page pans, it never flips.
                userScrollEnabled = !cropMode &&
                    PdfPagerArbitration.userScrollEnabled(currentScale)
            ) { page ->
                PdfPage(
                    session = session,
                    previewBitmap = previewBitmap,
                    pageIndex = page,
                    pageCount = pageCount,
                    fitPage = fitPage,
                    cropMode = cropMode && page == currentPage,
                    pageFilter = pageFilter,
                    autoCrop = autoCrop,
                    initialScale = if (page == initialPage) initialScale else 1f,
                    initialOffsetY = if (page == initialPage) initialOffsetY else 0f,
                    fitSignal = fitSignal,
                    columnSnap = if (page == currentPage) columnSnap
                    else PdfColumnSnap.OFF,
                    previewLoupe = previewLoupe && page == currentPage,
                    previewLoupeYFraction = previewLoupeYFraction,
                    loupeFactor = loupeFactor,
                    onTransformChange = { newScale, _, newOffsetY ->
                        if (page == currentPage) {
                            currentScale = newScale
                            currentOffsetY = newOffsetY
                        }
                    },
                    onTap = { immersive = !immersive },
                    onEdgeHandoff = { delta ->
                        scope.launch {
                            pagerState.animateScrollToPage(
                                (currentPage + delta).coerceIn(0, pageCount - 1)
                            )
                        }
                    },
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

        AnimatedVisibility(
            visible = !immersive,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
                    )
                    .statusBarsPadding()
            ) {
            Row(
                modifier = Modifier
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
                // Tap the page indicator for the filmstrip scrubber.
                Text(
                    text = stringResource(R.string.page_of, currentPage + 1, pageCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showFilmstrip = !showFilmstrip }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            )
            }
        }

        AnimatedVisibility(
            visible = !immersive && showFilmstrip && pageCount > 0,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp)
        ) {
            FilmstripScrubber(
                session = session,
                previewBitmap = previewBitmap,
                pageCount = pageCount,
                currentPage = currentPage,
                onPageSelected = { page ->
                    showFilmstrip = false
                    scope.launch { pagerState.animateScrollToPage(page) }
                }
            )
        }

        AnimatedVisibility(
            visible = !immersive,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
        ) {
            FloatingReaderToolbar(
                onSearch = { showSearch = true },
                onQuote = { cropMode = true },
                onAppearance = { showAppearance = true },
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
                }
            )
        }

        // v4.1 critical fix: the zoom/navigation bar also hides in
        // immersive mode (it used to float over the text), is slimmer,
        // and sits directly above the floating toolbar.
        AnimatedVisibility(
            visible = !immersive &&
                PdfPagerArbitration.isZoomed(currentScale) && !cropMode &&
                !showFilmstrip,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                modifier = Modifier.border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(18.dp)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    (currentPage - 1).coerceAtLeast(0)
                                )
                            }
                        },
                        enabled = currentPage > 0,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout
                            .PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(stringResource(R.string.previous_page))
                    }
                    Text(
                        text = "\u2066%.1f×\u2069".format(java.util.Locale.US, currentScale),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedButton(
                        onClick = { fitSignal++ },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout
                            .PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(stringResource(R.string.zoom_fit))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    (currentPage + 1).coerceAtMost(pageCount - 1)
                                )
                            }
                        },
                        enabled = currentPage < pageCount - 1,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout
                            .PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(stringResource(R.string.next_page))
                    }
                }
            }
        }

        // v4.2 reading-progress hairline: always visible, even in
        // immersive mode — 2dp, gold on a 12% track, no text/buttons.
        if (pageCount > 0) {
            val dark = isSystemInDarkTheme()
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        (if (dark) androidx.compose.ui.graphics.Color(0xFFF6F0E1)
                        else androidx.compose.ui.graphics.Color(0xFF1E2829))
                            .copy(alpha = 0.12f)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(
                            (currentPage + 1f) / pageCount.coerceAtLeast(1)
                        )
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.secondary)
                )
            }
        }

        peekPage?.let { peek ->
            ReferencePeekCard(
                session = session,
                previewBitmap = previewBitmap,
                pageIndex = peek,
                pageCount = pageCount,
                onPrevious = { peekPage = (peek - 1).coerceAtLeast(0) },
                onNext = { peekPage = (peek + 1).coerceAtMost(pageCount - 1) },
                onClose = { peekPage = null },
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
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


    if (showAppearance) {
        AlertDialog(
            onDismissRequest = { showAppearance = false },
            title = { Text(stringResource(R.string.appearance_pdf_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !fitPage,
                            onClick = { fitPage = false },
                            label = { Text(stringResource(R.string.fit_width)) }
                        )
                        FilterChip(
                            selected = fitPage,
                            onClick = { fitPage = true },
                            label = { Text(stringResource(R.string.fit_page)) }
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            PdfPageFilter.NONE to R.string.pdf_filter_none,
                            PdfPageFilter.WARM_PAPER to R.string.pdf_filter_warm
                        ).forEach { (filter, label) ->
                            FilterChip(
                                selected = pageFilter == filter,
                                onClick = { pageFilter = filter },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            PdfPageFilter.NIGHT to R.string.pdf_filter_night,
                            PdfPageFilter.HIGH_CONTRAST to R.string.pdf_filter_contrast
                        ).forEach { (filter, label) ->
                            FilterChip(
                                selected = pageFilter == filter,
                                onClick = { pageFilter = filter },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Switch(checked = autoCrop, onCheckedChange = { autoCrop = it })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pdf_autocrop),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.pdf_autocrop_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.loupe_factor),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PdfLoupe.FACTORS.forEach { factor ->
                            FilterChip(
                                selected = loupeFactor == factor,
                                onClick = { loupeFactor = factor },
                                label = {
                                    Text(
                                        "\u2066" + factor.toString()
                                            .removeSuffix(".0") + "×\u2069"
                                    )
                                }
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.column_snap),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            PdfColumnSnap.OFF to R.string.column_off,
                            PdfColumnSnap.RIGHT to R.string.column_right,
                            PdfColumnSnap.LEFT to R.string.column_left
                        ).forEach { (snap, label) ->
                            FilterChip(
                                selected = columnSnap == snap,
                                onClick = { columnSnap = snap },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.smart_loupe_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    pace?.let { currentPace ->
                        Text(
                            text = stringResource(R.string.reading_pace),
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (currentPace.averageSecondsPerPage > 0) {
                            Text(
                                text = stringResource(
                                    R.string.pace_today, currentPace.pagesToday
                                ) + " · " + stringResource(
                                    R.string.pace_average,
                                    currentPace.averageSecondsPerPage
                                ) + (currentPace.minutesLeft?.let {
                                    " · " + stringResource(R.string.pace_remaining, it)
                                } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.pace_none),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(onClick = onToggleAppearance) {
                        Text(stringResource(R.string.appearance))
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showAppearance = false }) {
                    Text(stringResource(R.string.go))
                }
            }
        )
    }

    if (showSearch) {
        var input by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }
        var textQuery by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
        var searched by remember { mutableStateOf(false) }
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
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = textQuery,
                        onValueChange = { textQuery = it },
                        label = { Text(stringResource(R.string.search_text_hint)) },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        hits = onSearchText(textQuery)
                        searched = true
                    }) { Text(stringResource(R.string.search)) }
                    if (searched && hits.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.search_no_results),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    hits.take(8).forEach { hit ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSearch = false
                                    scope.launch {
                                        pagerState.animateScrollToPage(
                                            (hit.page - 1).coerceIn(0, pageCount - 1)
                                        )
                                    }
                                }
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.page_of, hit.page, pageCount
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = hit.snippet,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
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
                                },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = {
                                showIndex = false
                                peekPage = pageNumber - 1
                            }) {
                                Text(stringResource(R.string.peek_title))
                            }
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
        modifier = modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            shape = RoundedCornerShape(30.dp)
        )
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
    onEdgeHandoff: (Int) -> Unit = {},
    onCrop: (Float, Float, Float, Float, Bitmap) -> Unit,
    pageFilter: PdfPageFilter = PdfPageFilter.NONE,
    autoCrop: Boolean = false,
    initialScale: Float = 1f,
    initialOffsetY: Float = 0f,
    fitSignal: Int = 0,
    onTransformChange: (Float, Float, Float) -> Unit = { _, _, _ -> },
    columnSnap: PdfColumnSnap = PdfColumnSnap.OFF,
    previewLoupe: Boolean = false,
    previewLoupeYFraction: Float = 0.30f,
    loupeFactor: Float = PdfLoupe.LOUPE_SCALE
) {
    // Fast first paint at low resolution, then the full render replaces it.
    val bitmapState = produceState<Bitmap?>(initialValue = previewBitmap, session, pageIndex) {
        if (previewBitmap != null) {
            value = previewBitmap
            return@produceState
        }
        val active = session ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { active.renderPageQuick(pageIndex) }.getOrNull()
        }
        val full = withContext(Dispatchers.IO) {
            runCatching { active.renderPage(pageIndex) }.getOrNull()
        }
        if (full != null) value = full
    }
    var hiResBitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    val rawBitmap = hiResBitmap ?: bitmapState.value
    val bitmap = remember(rawBitmap, autoCrop) {
        val source = rawBitmap ?: return@remember null
        if (!autoCrop) {
            source
        } else {
            val bounds = autoCropBoundsOf(source)
            if (bounds.isFullPage) {
                source
            } else {
                val left = (bounds.left * source.width).toInt().coerceIn(0, source.width - 1)
                val top = (bounds.top * source.height).toInt().coerceIn(0, source.height - 1)
                val width = (bounds.widthFraction * source.width).toInt()
                    .coerceIn(1, source.width - left)
                val height = (bounds.heightFraction * source.height).toInt()
                    .coerceIn(1, source.height - top)
                Bitmap.createBitmap(source, left, top, width, height)
            }
        }
    }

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
        val baseWidth = if (fitPage) {
            minOf(viewportW, viewportH / pageAspect)
        } else {
            viewportW
        }
        val baseHeight = baseWidth * pageAspect

        var scale by remember(pageIndex, fitPage) {
            mutableFloatStateOf(PdfViewport.clampScale(initialScale))
        }
        var offsetX by remember(pageIndex, fitPage) { mutableFloatStateOf(0f) }
        var offsetY by remember(pageIndex, fitPage) { mutableFloatStateOf(initialOffsetY) }
        var containerSize by remember { mutableStateOf(IntSize.Zero) }
        var dragStart by remember { mutableStateOf<Offset?>(null) }
        var dragCurrent by remember { mutableStateOf<Offset?>(null) }
        var loupeAt by remember(pageIndex, previewLoupe) {
            mutableStateOf(
                if (previewLoupe) Offset(baseWidth * 0.5f, baseHeight * previewLoupeYFraction)
                else null
            )
        }

        LaunchedEffect(scale, offsetX, offsetY) {
            onTransformChange(scale, offsetX, offsetY)
        }
        LaunchedEffect(columnSnap, baseWidth, baseHeight) {
            if (columnSnap != PdfColumnSnap.OFF) {
                val (snapScale, snapX, snapY) = PdfColumnSnapLogic.snapTransform(
                    column = columnSnap,
                    baseWidth = baseWidth,
                    baseHeight = baseHeight,
                    viewportWidth = viewportW,
                    viewportHeight = viewportH
                )
                scale = snapScale
                offsetX = snapX
                offsetY = snapY
            }
        }
        LaunchedEffect(fitSignal) {
            if (fitSignal > 0) {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
                hiResBitmap = null
            }
        }
        // v4: ONE atomic bitmap per page. Once zoom settles, the same
        // single bitmap is swapped for a higher-resolution render of the
        // whole page — never a second Image layer on top (that tile
        // overlay split/duplicated the page ~350 ms after finger lift).
        // Width is capped by PdfGestureArbitration (<=2000x2800 px).
        LaunchedEffect(scale, session, pageIndex) {
            val active = session ?: return@LaunchedEffect
            if (scale <= 1.3f || previewBitmap != null) {
                hiResBitmap = null
                return@LaunchedEffect
            }
            delay(350)
            val targetWidth = PdfGestureArbitration.hiResWidth(
                PdfSession.FULL_WIDTH, scale
            )
            if (hiResBitmap?.width == targetWidth) return@LaunchedEffect
            val sharper = withContext(Dispatchers.IO) {
                runCatching {
                    active.renderPageAtWidth(pageIndex, targetWidth)
                }.getOrNull()
            }
            if (sharper != null) hiResBitmap = sharper
        }

        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
        val colorFilter = pageFilter.matrix()?.let {
            ColorFilter.colorMatrix(ComposeColorMatrix(it))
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
                            .pointerInput(pageIndex, baseWidth, baseHeight) {
                                // Unified gesture handler (v4 root fix):
                                // at scale <= 1.02 single-finger drags are
                                // NOT consumed, so HorizontalPager flips
                                // from anywhere on the page; pinch always
                                // zooms; while zoomed, pan is free and
                                // dragging past a clamped edge hands off
                                // to the neighbouring page.
                                awaitPointerEventScope {
                                    var overscrollX = 0f
                                    var handedOff = false
                                    while (true) {
                                        val event = awaitPointerEvent(
                                            PointerEventPass.Main
                                        )
                                        val pressed = event.changes
                                            .filter { it.pressed }
                                        if (pressed.isEmpty()) {
                                            overscrollX = 0f
                                            handedOff = false
                                            continue
                                        }
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val isPinch = pressed.size >= 2
                                        if (!isPinch &&
                                            !PdfGestureArbitration.canPan(scale)
                                        ) {
                                            // Fit scale: leave the drag to
                                            // the pager, consume nothing.
                                            continue
                                        }
                                        if (zoomChange == 1f &&
                                            panChange == Offset.Zero
                                        ) {
                                            continue
                                        }
                                        val centroid = event.calculateCentroid()
                                        // Pinch focal point: keep the page
                                        // point under the fingers fixed.
                                        val focalX = if (isPinch) {
                                            val ratio = PdfViewport
                                                .clampScale(scale * zoomChange) /
                                                scale
                                            val cx = centroid.x - baseWidth / 2f
                                            cx - (cx - offsetX) * ratio - offsetX
                                        } else {
                                            0f
                                        }
                                        val focalY = if (isPinch) {
                                            val ratio = PdfViewport
                                                .clampScale(scale * zoomChange) /
                                                scale
                                            val cy = centroid.y - baseHeight / 2f
                                            cy - (cy - offsetY) * ratio - offsetY
                                        } else {
                                            0f
                                        }
                                        val (newScale, newX, newY) =
                                            PdfViewport.applyGesture(
                                                scale = scale,
                                                offsetX = offsetX,
                                                offsetY = offsetY,
                                                zoomChange = zoomChange,
                                                panChangeX = panChange.x + focalX,
                                                panChangeY = panChange.y + focalY,
                                                baseWidth = baseWidth,
                                                baseHeight = baseHeight,
                                                viewportWidth = viewportW,
                                                viewportHeight = viewportH
                                            )
                                        if (!isPinch &&
                                            PdfGestureArbitration.canPan(scale)
                                        ) {
                                            // Drag distance the clamp ate:
                                            // accumulate toward edge handoff.
                                            val eatenX =
                                                (offsetX + panChange.x) - newX
                                            overscrollX =
                                                if (eatenX == 0f) 0f
                                                else overscrollX + eatenX
                                            val delta =
                                                PdfGestureArbitration
                                                    .edgeHandoffDelta(
                                                        overscrollX,
                                                        pageIndex,
                                                        pageCount
                                                    )
                                            if (delta != 0 && !handedOff) {
                                                handedOff = true
                                                overscrollX = 0f
                                                onEdgeHandoff(delta)
                                            }
                                        }
                                        scale = newScale
                                        offsetX = newX
                                        offsetY = newY
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) {
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            }
                            .pointerInput(pageIndex, baseWidth, baseHeight) {
                                detectTapGestures(
                                    // Smart Loupe arbitration: a long
                                    // press shows the 2.5x loupe and
                                    // consumes nothing else; releasing
                                    // hides it. Tap/double-tap/pan/pinch
                                    // keep their v4 behaviour because
                                    // the loupe only appears after the
                                    // long-press timeout and never
                                    // changes page scale or offset.
                                    onPress = {
                                        tryAwaitRelease()
                                        loupeAt = null
                                    },
                                    onLongPress = { press -> loupeAt = press },
                                    onTap = { onTap() },
                                    onDoubleTap = { tap ->
                                        val (newScale, newX, newY) =
                                            PdfGestureArbitration.doubleTapZoom(
                                                scale = scale,
                                                tapX = tap.x,
                                                tapY = tap.y,
                                                baseWidth = baseWidth,
                                                baseHeight = baseHeight,
                                                viewportWidth = viewportW,
                                                viewportHeight = viewportH
                                            )
                                        scale = newScale
                                        offsetX = newX
                                        offsetY = newY
                                    }
                                )
                            }
                    }
                )
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = stringResource(
                    R.string.page_of, pageIndex + 1, pageCount
                ),
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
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
                            .pointerInput(pageIndex, baseWidth, baseHeight) {
                                // Unified gesture handler (v4 root fix):
                                // at scale <= 1.02 single-finger drags are
                                // NOT consumed, so HorizontalPager flips
                                // from anywhere on the page; pinch always
                                // zooms; while zoomed, pan is free and
                                // dragging past a clamped edge hands off
                                // to the neighbouring page.
                                awaitPointerEventScope {
                                    var overscrollX = 0f
                                    var handedOff = false
                                    while (true) {
                                        val event = awaitPointerEvent(
                                            PointerEventPass.Main
                                        )
                                        val pressed = event.changes
                                            .filter { it.pressed }
                                        if (pressed.isEmpty()) {
                                            overscrollX = 0f
                                            handedOff = false
                                            continue
                                        }
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val isPinch = pressed.size >= 2
                                        if (!isPinch &&
                                            !PdfGestureArbitration.canPan(scale)
                                        ) {
                                            // Fit scale: leave the drag to
                                            // the pager, consume nothing.
                                            continue
                                        }
                                        if (zoomChange == 1f &&
                                            panChange == Offset.Zero
                                        ) {
                                            continue
                                        }
                                        val centroid = event.calculateCentroid()
                                        // Pinch focal point: keep the page
                                        // point under the fingers fixed.
                                        val focalX = if (isPinch) {
                                            val ratio = PdfViewport
                                                .clampScale(scale * zoomChange) /
                                                scale
                                            val cx = centroid.x - baseWidth / 2f
                                            cx - (cx - offsetX) * ratio - offsetX
                                        } else {
                                            0f
                                        }
                                        val focalY = if (isPinch) {
                                            val ratio = PdfViewport
                                                .clampScale(scale * zoomChange) /
                                                scale
                                            val cy = centroid.y - baseHeight / 2f
                                            cy - (cy - offsetY) * ratio - offsetY
                                        } else {
                                            0f
                                        }
                                        val (newScale, newX, newY) =
                                            PdfViewport.applyGesture(
                                                scale = scale,
                                                offsetX = offsetX,
                                                offsetY = offsetY,
                                                zoomChange = zoomChange,
                                                panChangeX = panChange.x + focalX,
                                                panChangeY = panChange.y + focalY,
                                                baseWidth = baseWidth,
                                                baseHeight = baseHeight,
                                                viewportWidth = viewportW,
                                                viewportHeight = viewportH
                                            )
                                        if (!isPinch &&
                                            PdfGestureArbitration.canPan(scale)
                                        ) {
                                            // Drag distance the clamp ate:
                                            // accumulate toward edge handoff.
                                            val eatenX =
                                                (offsetX + panChange.x) - newX
                                            overscrollX =
                                                if (eatenX == 0f) 0f
                                                else overscrollX + eatenX
                                            val delta =
                                                PdfGestureArbitration
                                                    .edgeHandoffDelta(
                                                        overscrollX,
                                                        pageIndex,
                                                        pageCount
                                                    )
                                            if (delta != 0 && !handedOff) {
                                                handedOff = true
                                                overscrollX = 0f
                                                onEdgeHandoff(delta)
                                            }
                                        }
                                        scale = newScale
                                        offsetX = newX
                                        offsetY = newY
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) {
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            }
                            .pointerInput(pageIndex, baseWidth, baseHeight) {
                                detectTapGestures(
                                    // Smart Loupe arbitration: a long
                                    // press shows the 2.5x loupe and
                                    // consumes nothing else; releasing
                                    // hides it. Tap/double-tap/pan/pinch
                                    // keep their v4 behaviour because
                                    // the loupe only appears after the
                                    // long-press timeout and never
                                    // changes page scale or offset.
                                    onPress = {
                                        tryAwaitRelease()
                                        loupeAt = null
                                    },
                                    onLongPress = { press -> loupeAt = press },
                                    onTap = { onTap() },
                                    onDoubleTap = { tap ->
                                        val (newScale, newX, newY) =
                                            PdfGestureArbitration.doubleTapZoom(
                                                scale = scale,
                                                tapX = tap.x,
                                                tapY = tap.y,
                                                baseWidth = baseWidth,
                                                baseHeight = baseHeight,
                                                viewportWidth = viewportW,
                                                viewportHeight = viewportH
                                            )
                                        scale = newScale
                                        offsetX = newX
                                        offsetY = newY
                                    }
                                )
                            }
                    }
                )
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = stringResource(
                    R.string.page_of, pageIndex + 1, pageCount
                ),
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
            loupeAt?.let { touch ->
                val diameterDp = 150.dp
                val diameterPx = with(density) { diameterDp.toPx() } / scale
                // Draw only the magnified source region of the page
                // bitmap into the circle (2.5x), centred on the touch.
                androidx.compose.foundation.Canvas(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (touch.x - diameterPx / 2f).roundToInt(),
                                (touch.y - diameterPx * 1.15f).roundToInt()
                            )
                        }
                        .size(with(density) { diameterPx.toDp() })
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.secondary,
                            shape = CircleShape
                        )
                ) {
                    val srcWidth = (bitmap.width *
                        diameterPx / (baseWidth * PdfLoupe.LOUPE_SCALE))
                        .toInt().coerceIn(1, bitmap.width)
                    val srcHeight = (bitmap.height *
                        diameterPx / (baseHeight * PdfLoupe.LOUPE_SCALE))
                        .toInt().coerceIn(1, bitmap.height)
                    val centerX = (touch.x / baseWidth * bitmap.width).toInt()
                    val centerY = (touch.y / baseHeight * bitmap.height).toInt()
                    val srcX = (centerX - srcWidth / 2)
                        .coerceIn(0, bitmap.width - srcWidth)
                    val srcY = (centerY - srcHeight / 2)
                        .coerceIn(0, bitmap.height - srcHeight)
                    drawImage(
                        image = bitmap.asImageBitmap(),
                        srcOffset = androidx.compose.ui.unit.IntOffset(srcX, srcY),
                        srcSize = androidx.compose.ui.unit.IntSize(srcWidth, srcHeight),
                        dstSize = androidx.compose.ui.unit.IntSize(
                            size.width.toInt(), size.height.toInt()
                        ),
                        colorFilter = colorFilter
                    )
                }
            }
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
        // v4.2: Smart Loupe in a separate overlay OUTSIDE the page
        // graphicsLayer — fixed 150dp diameter and 2dp gold border at
        // any page zoom, clamped to the screen, flipping below the
        // finger near the top edge.
        loupeAt?.let { touch ->
            val diameterPx = with(density) { 150.dp.toPx() }
            val pageLeft = (viewportW - baseWidth) / 2f
            val pageTop = (viewportH - baseHeight) / 2f
            val touchViewportX = pageLeft + baseWidth / 2f + offsetX +
                (touch.x - baseWidth / 2f) * scale
            val touchViewportY = pageTop + baseHeight / 2f + offsetY +
                (touch.y - baseHeight / 2f) * scale
            val center = PdfLoupe.loupeOverlayCenter(
                touchViewportX, touchViewportY, diameterPx, viewportW, viewportH
            )
            val src = PdfLoupe.loupeSourceRect(
                touchPageX = touch.x,
                touchPageY = touch.y,
                bitmapW = bitmap.width,
                bitmapH = bitmap.height,
                baseW = baseWidth,
                baseH = baseHeight,
                pageScale = scale,
                loupeFactor = loupeFactor,
                diameterPx = diameterPx
            )
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (center.x - diameterPx / 2f).roundToInt(),
                            (center.y - diameterPx / 2f).roundToInt()
                        )
                    }
                    .size(150.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.secondary,
                        shape = CircleShape
                    )
            ) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = androidx.compose.ui.unit.IntOffset(src.x, src.y),
                    srcSize = androidx.compose.ui.unit.IntSize(src.width, src.height),
                    dstSize = androidx.compose.ui.unit.IntSize(
                        size.width.toInt(), size.height.toInt()
                    ),
                    colorFilter = colorFilter
                )
            }
        }
    }
}

/** Samples page luminance on a coarse grid and finds content bounds. */
private fun autoCropBoundsOf(bitmap: Bitmap): CropBounds {
    val cols = 90
    val rows = (cols * bitmap.height / bitmap.width.coerceAtLeast(1)).coerceIn(20, 160)
    val grid = Array(rows) { r ->
        val y = (r * bitmap.height / rows).coerceAtMost(bitmap.height - 1)
        IntArray(cols) { c ->
            val x = (c * bitmap.width / cols).coerceAtMost(bitmap.width - 1)
            val pixel = bitmap.getPixel(x, y)
            val red = (pixel shr 16) and 0xFF
            val green = (pixel shr 8) and 0xFF
            val blue = pixel and 0xFF
            (red * 299 + green * 587 + blue * 114) / 1000
        }
    }
    return PdfAutoCrop.bounds(grid)
}

/**
 * Reference Peek: a floating look at another page (index jump target,
 * previous/next) without losing the current page or its zoom.
 */
@Composable
private fun ReferencePeekCard(
    session: PdfSession?,
    previewBitmap: Bitmap?,
    pageIndex: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bitmapState = produceState<Bitmap?>(initialValue = previewBitmap, session, pageIndex) {
        if (previewBitmap != null) {
            value = previewBitmap
            return@produceState
        }
        val active = session ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { active.renderPageQuick(pageIndex) }.getOrNull()
        }
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 14.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.peek_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.page_of, pageIndex + 1, pageCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.peek_close)
                    )
                }
            }
            val bitmap = bitmapState.value
            if (bitmap == null) {
                Box(
                    Modifier.fillMaxWidth().height(220.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            } else {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(
                        R.string.page_of, pageIndex + 1, pageCount
                    ),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                )
            }
            Text(
                text = stringResource(R.string.peek_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onPrevious) {
                    Text(stringResource(R.string.peek_previous))
                }
                OutlinedButton(onClick = onNext) {
                    Text(stringResource(R.string.peek_next))
                }
            }
        }
    }
}

/**
 * Filmstrip scrubber: low-resolution page thumbnails loaded on demand
 * (only composed items render) and dropped from memory when scrolled
 * away or closed — nothing is cached beyond the visible strip.
 */
@Composable
private fun FilmstripScrubber(
    session: PdfSession?,
    previewBitmap: Bitmap?,
    pageCount: Int,
    currentPage: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = stringResource(R.string.filmstrip_title),
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(pageCount) { page ->
                    val thumbState = produceState<Bitmap?>(
                        initialValue = previewBitmap, session, page
                    ) {
                        if (previewBitmap != null) {
                            value = previewBitmap
                            return@produceState
                        }
                        val active = session ?: return@produceState
                        try {
                            val rendered = withContext(Dispatchers.IO) {
                                runCatching { active.renderThumbnail(page) }
                                    .getOrNull()
                            }
                            // Never assign a thumbnail for a page that
                            // already scrolled away (v4.2).
                            if (isActive) value = rendered
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPageSelected(page) }
                            .padding(4.dp)
                    ) {
                        val thumb = thumbState.value
                        Box(
                            modifier = Modifier
                                .size(width = 54.dp, height = 76.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(
                                    width = if (page == currentPage) 2.dp else 0.5.dp,
                                    color = if (page == currentPage) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumb != null && !thumb.isRecycled) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = stringResource(
                                        R.string.page_of, page + 1, pageCount
                                    ),
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Text(
                            text = "${page + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (page == currentPage) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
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
        val bitmap = renderAtWidth(index, FULL_WIDTH)
        cache.put(index, bitmap)
        return bitmap
    }

    /** Low-resolution first paint so opening feels instant. */
    @Synchronized
    fun renderPageQuick(index: Int): Bitmap {
        cache.get(index)?.let { return it }
        return renderAtWidth(index, QUICK_WIDTH)
    }

    private fun renderAtWidth(index: Int, width: Int): Bitmap {
        val page = renderer.openPage(index.coerceIn(0, renderer.pageCount - 1))
        try {
            val (bitmapWidth, bitmapHeight) = PdfRenderSizing.bitmapSize(
                page.width, page.height, width
            )
            val bitmap = Bitmap.createBitmap(
                bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888
            )
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    /**
     * Whole-page render at [width] for the atomic bitmap swap, with hard
     * caps (<=2000x2800 px, ~22 MB ARGB) so zooming never blows the
     * 4 GB device's memory. Not cached: exactly one such bitmap lives
     * at a time, replacing the base page bitmap in the same Image.
     */
    @Synchronized
    fun renderPageAtWidth(index: Int, width: Int): Bitmap {
        val page = renderer.openPage(index.coerceIn(0, renderer.pageCount - 1))
        try {
            // One unified scale factor: caps never stretch long pages.
            val (bitmapWidth, bitmapHeight) = PdfRenderSizing.bitmapSize(
                page.width, page.height, width.coerceAtLeast(200)
            )
            val bitmap = Bitmap.createBitmap(
                bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888
            )
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    /** Tiny uncached thumbnail for the filmstrip; caller drops it. */
    @Synchronized
    fun renderThumbnail(index: Int): Bitmap = renderAtWidth(index, THUMB_WIDTH)

    companion object {
        const val THUMB_WIDTH = 180
        const val FULL_WIDTH = 1240
        const val QUICK_WIDTH = 620
    }

    fun close() {
        cache.evictAll()
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}
