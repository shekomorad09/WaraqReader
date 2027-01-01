package app.waraq.reader.feature_presentations

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.theme.WaraqColors
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.feature_library.EmptyShelf
import app.waraq.reader.feature_library.RecentRow
import app.waraq.reader.core.i18n.Bidi
import app.waraq.reader.feature_reader.EmbeddedImageView
import app.waraq.reader.feature_reader.EmbeddedTable

/** Presentations tab: PPT/PPTX collection. */
@Composable
fun PresentationsScreen(
    presentationRecents: List<RecentFile>,
    onOpenFile: () -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Spacer(Modifier.height(18.dp)) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.tab_presentations),
                    style = MaterialTheme.typography.headlineMedium
                )
                Button(onClick = onOpenFile, shape = RoundedCornerShape(16.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.open_file))
                }
            }
        }
        if (presentationRecents.isEmpty()) {
            item {
                EmptyShelf(
                    title = stringResource(R.string.tab_presentations),
                    body = stringResource(R.string.presentations_empty)
                )
            }
        } else {
            items(presentationRecents, key = { it.uri }) { recent ->
                RecentRow(recent = recent, onClick = { onOpenRecent(recent) })
            }
        }
        item { Spacer(Modifier.height(110.dp)) }
    }
}


/**
 * Slide stage (v5.0): HorizontalPager of slides synced with the counter
 * and thumbnail strip (RTL-aware), plus a real immersive fullscreen
 * dialog. Used by the reader when the document is a presentation.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SlideStage(
    title: String,
    slides: List<IrBlock.SlideBlock>,
    onQuoteSlide: (IrBlock.SlideBlock, Int) -> Unit,
    onShareSlide: (IrBlock.SlideBlock, Int) -> Unit,
    modifier: Modifier = Modifier,
    initialIndex: Int = 0,
    previewFullscreen: Boolean = false
) {
    if (slides.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, slides.lastIndex),
        pageCount = { slides.size }
    )
    val index = pagerState.currentPage
    val slide = slides[index]
    var showNotes by remember(title) { mutableStateOf(false) }
    var fullscreen by remember(title) { mutableStateOf(previewFullscreen) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth(),
            pageSpacing = 12.dp
        ) { page ->
            SlideCard(
                slide = slides[page],
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((index - 1).coerceAtLeast(0))
                    }
                },
                enabled = index > 0
            ) { Text(stringResource(R.string.previous_slide)) }
            Text(
                text = stringResource(R.string.slide_of, index + 1, slides.size),
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(
                            (index + 1).coerceAtMost(slides.lastIndex)
                        )
                    }
                },
                enabled = index < slides.lastIndex
            ) { Text(stringResource(R.string.next_slide)) }
        }

        // Thumbnail strip, synced both ways with the pager.
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(slides) { thumbIndex, thumb ->
                val selected = thumbIndex == index
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shadowElevation = if (selected) 3.dp else 1.dp,
                    modifier = Modifier
                        .size(width = 118.dp, height = 72.dp)
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(thumbIndex) }
                        }
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            text = "${thumbIndex + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = thumb.title.ifBlank { thumb.bullets.firstOrNull().orEmpty() },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Slide actions: notes · quote text · full screen · share.
        // Icons sit beside visible text inside merging buttons, so they
        // are decorative for TalkBack (contentDescription = null).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = { showNotes = !showNotes }, modifier = Modifier.weight(1f)) {
                Icon(
                    painter = painterResource(R.drawable.ic_notes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.speaker_notes), maxLines = 1)
            }
            OutlinedButton(
                onClick = { onQuoteSlide(slide, index) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_quote),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.quote_slide_text), maxLines = 1)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { fullscreen = true },
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_fullscreen),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.fullscreen), maxLines = 1)
            }
            Button(onClick = { onShareSlide(slide, index) }, modifier = Modifier.weight(1f)) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.share_now), maxLines = 1)
            }
        }

        if (showNotes) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        text = stringResource(R.string.speaker_notes),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = slide.notes.ifBlank {
                            stringResource(R.string.no_speaker_notes)
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }

    if (fullscreen && previewFullscreen) {
        // Inline stage so Roborazzi can capture it (a Dialog lives in a
        // separate window/root the recorder cannot capture).
        SlidesFullscreenStage(
            slides = slides,
            initialIndex = index,
            onDismiss = { fullscreen = false }
        )
    } else if (fullscreen) {
        SlidesFullscreenDialog(
            slides = slides,
            initialIndex = index,
            onDismiss = { finalIndex ->
                fullscreen = false
                scope.launch { pagerState.scrollToPage(finalIndex) }
            }
        )
    }
}

/**
 * Real immersive fullscreen (v5.0): full-screen Dialog on Forest Slate,
 * system bars hidden, closing restores orientation and bars. The stage
 * itself is a separate composable so previews can render it inline.
 */
@Composable
private fun SlidesFullscreenDialog(
    slides: List<IrBlock.SlideBlock>,
    initialIndex: Int,
    onDismiss: (Int) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity) {
        val window = activity?.window
        val previousOrientation = activity?.requestedOrientation
            ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val controller = window?.let {
            WindowInsetsControllerCompat(it, it.decorView)
        }
        val previousLightStatus = controller?.isAppearanceLightStatusBars
        val previousLightNav = controller?.isAppearanceLightNavigationBars
        if (controller != null) {
            controller.apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                // Transient bars reappear over the ivory/gold slide:
                // dark icons stay readable there (v5.1 M30s fix).
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        onDispose {
            if (controller != null) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                previousLightStatus?.let {
                    controller.isAppearanceLightStatusBars = it
                }
                previousLightNav?.let {
                    controller.isAppearanceLightNavigationBars = it
                }
            }
            activity?.requestedOrientation = previousOrientation
        }
    }
    Dialog(
        onDismissRequest = { onDismiss(initialIndex) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SlidesFullscreenStage(
            slides = slides,
            initialIndex = initialIndex,
            onDismiss = onDismiss,
            activity = activity
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SlidesFullscreenStage(
    slides: List<IrBlock.SlideBlock>,
    initialIndex: Int,
    onDismiss: (Int) -> Unit,
    activity: Activity? = null
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, slides.lastIndex),
        pageCount = { slides.size }
    )
    val index = pagerState.currentPage
    var barVisible by remember { mutableStateOf(true) }
    var showNotesSheet by remember { mutableStateOf(false) }
    var landscape by remember { mutableStateOf(false) }
    var slideZoomed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WaraqColors.ForestSlate)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 16.dp,
            contentPadding = PaddingValues(16.dp),
            // Paging only at 1x; a zoomed slide pans inside itself.
            userScrollEnabled = !slideZoomed
        ) { page ->
            ZoomableSlide(
                slide = slides[page],
                onTap = { barVisible = !barVisible },
                onZoomChanged = { slideZoomed = it }
            )
        }

        AnimatedVisibility(
            visible = barVisible,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = WaraqColors.NightCard,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = { onDismiss(index) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(
                                R.string.exit_fullscreen
                            ),
                            tint = WaraqColors.WarmIvory
                        )
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    (index - 1).coerceAtLeast(0)
                                )
                            }
                        },
                        enabled = index > 0,
                        contentPadding = PaddingValues(
                            horizontal = 8.dp, vertical = 8.dp
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.previous_slide),
                            maxLines = 1,
                            color = if (index > 0) {
                                WaraqColors.AntiqueGold
                            } else {
                                WaraqColors.WarmIvory.copy(alpha = 0.35f)
                            }
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.slide_of, index + 1, slides.size
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = WaraqColors.WarmIvory
                    )
                    TextButton(
                        contentPadding = PaddingValues(
                            horizontal = 8.dp, vertical = 8.dp
                        ),
                        onClick = {
                        landscape = !landscape
                        activity?.requestedOrientation = if (landscape) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_rotate),
                                contentDescription = stringResource(
                                    R.string.rotate_screen
                                ),
                                tint = WaraqColors.AntiqueGold
                            )
                            Text(
                                text = stringResource(R.string.rotate_short),
                                maxLines = 1,
                                color = WaraqColors.AntiqueGold,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    IconButton(onClick = { showNotesSheet = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_notes),
                            contentDescription = stringResource(
                                R.string.speaker_notes
                            ),
                            tint = WaraqColors.WarmIvory
                        )
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    (index + 1).coerceAtMost(slides.lastIndex)
                                )
                            }
                        },
                        enabled = index < slides.lastIndex,
                        contentPadding = PaddingValues(
                            horizontal = 8.dp, vertical = 8.dp
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.next_slide),
                            maxLines = 1,
                            color = WaraqColors.AntiqueGold
                        )
                    }
                }
            }
        }
    }

    if (showNotesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showNotesSheet = false },
            containerColor = WaraqColors.NightCard
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(
                    text = stringResource(R.string.slides_notes_sheet),
                    style = MaterialTheme.typography.titleMedium,
                    color = WaraqColors.AntiqueGold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = slides[index].notes.ifBlank {
                        stringResource(R.string.no_speaker_notes)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = WaraqColors.WarmIvory
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

/** One fullscreen slide with pinch + double-tap (1x ↔ 2x) zoom. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZoomableSlide(
    slide: IrBlock.SlideBlock,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    var scale by remember(slide) { mutableFloatStateOf(1f) }
    var offset by remember(slide) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 3f)
        offset = if (scale <= 1.02f) Offset.Zero else offset + panChange
        onZoomChanged(scale > 1.02f)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(slide) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        scale = if (scale > 1.02f) 1f else 2f
                        if (scale <= 1.02f) offset = Offset.Zero
                        onZoomChanged(scale > 1.02f)
                    }
                )
            }
            .transformable(
                state = transformState,
                canPan = { scale > 1.02f }
            ),
        contentAlignment = Alignment.Center
    ) {
        SlideCard(
            slide = slide,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? Activity
}

@Composable
private fun SlideCard(slide: IrBlock.SlideBlock, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.secondary)
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (slide.title.isNotBlank()) {
                    Text(
                        text = Bidi.isolateLatinRuns(slide.title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                slide.bullets.forEachIndexed { bulletIndex, bullet ->
                    val level = slide.levelOf(bulletIndex)
                    Row(
                        modifier = Modifier.padding(start = (level * 22).dp)
                    ) {
                        Text(
                            text = if (level == 0) "•  " else "–  ",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = Bidi.isolateLatinRuns(bullet),
                            style = if (level == 0) {
                                MaterialTheme.typography.bodyLarge
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                            color = if (level == 0) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                // Structured slide tables and images (v5.1): real grid
                // and framed picture instead of flattened/dropped cells.
                slide.tables.forEach { table -> EmbeddedTable(rows = table) }
                slide.images.forEach { image -> EmbeddedImageView(image = image) }
            }
        }
    }
}
