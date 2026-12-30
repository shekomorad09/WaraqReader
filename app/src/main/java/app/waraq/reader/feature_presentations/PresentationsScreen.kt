package app.waraq.reader.feature_presentations

import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.feature_library.EmptyShelf
import app.waraq.reader.feature_library.RecentRow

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
 * Slide stage: horizontal 16:9 stage, thumbnail strip, and the four slide
 * actions (notes, quote text, full screen, share). Used by the reader when
 * the opened document is a presentation.
 */
@Composable
fun SlideStage(
    title: String,
    slides: List<IrBlock.SlideBlock>,
    onQuoteSlide: (IrBlock.SlideBlock, Int) -> Unit,
    onShareSlide: (IrBlock.SlideBlock, Int) -> Unit,
    modifier: Modifier = Modifier,
    initialIndex: Int = 0
) {
    var index by remember(title) { mutableIntStateOf(initialIndex) }
    var showNotes by remember(title) { mutableStateOf(false) }
    var fullscreen by remember(title) { mutableStateOf(false) }
    val slide = slides.getOrNull(index) ?: return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SlideCard(
            slide = slide,
            modifier = if (fullscreen) {
                Modifier.fillMaxWidth().aspectRatio(16f / 10f)
            } else {
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = { if (index > 0) index-- },
                enabled = index > 0
            ) { Text(stringResource(R.string.previous_slide)) }
            Text(
                text = stringResource(R.string.slide_of, index + 1, slides.size),
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedButton(
                onClick = { if (index < slides.lastIndex) index++ },
                enabled = index < slides.lastIndex
            ) { Text(stringResource(R.string.next_slide)) }
        }

        // Thumbnail strip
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
                        .clickable { index = thumbIndex }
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

        // Slide actions: notes · quote text · full screen · share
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
                onClick = { fullscreen = !fullscreen },
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_fullscreen),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    stringResource(
                        if (fullscreen) R.string.exit_fullscreen else R.string.fullscreen
                    ),
                    maxLines = 1
                )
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
                        text = slide.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                slide.bullets.forEach { bullet ->
                    Row {
                        Text(
                            text = "•  ",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
