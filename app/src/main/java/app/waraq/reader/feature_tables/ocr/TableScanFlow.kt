package app.waraq.reader.feature_tables.ocr

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.feature_reader.formatSize
import kotlin.math.roundToInt

/** Pack state card: missing / downloading / ready / failed with retry. */
@Composable
fun OcrPackCard(
    state: OcrPackState,
    language: OcrLanguage,
    onLanguageChange: (OcrLanguage) -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.ocr_pack_title),
                style = MaterialTheme.typography.titleLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = language == OcrLanguage.ARABIC,
                    onClick = { onLanguageChange(OcrLanguage.ARABIC) },
                    label = { Text(stringResource(R.string.ocr_language_arabic)) }
                )
                FilterChip(
                    selected = language == OcrLanguage.BOTH,
                    onClick = { onLanguageChange(OcrLanguage.BOTH) },
                    label = { Text(stringResource(R.string.ocr_language_both)) }
                )
                FilterChip(
                    selected = language == OcrLanguage.ENGLISH,
                    onClick = { onLanguageChange(OcrLanguage.ENGLISH) },
                    label = { Text(stringResource(R.string.ocr_language_english)) }
                )
            }
            Text(
                text = stringResource(R.string.ocr_pack_size, formatSize(language.packBytes)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when (state) {
                OcrPackState.Ready -> Text(
                    text = stringResource(R.string.ocr_pack_ready),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                OcrPackState.Missing -> {
                    Text(
                        text = stringResource(R.string.ocr_pack_missing),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Button(onClick = onDownload, shape = RoundedCornerShape(16.dp)) {
                        Text(stringResource(R.string.ocr_pack_download))
                    }
                }
                is OcrPackState.Downloading -> {
                    Text(
                        text = stringResource(R.string.ocr_pack_downloading),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    LinearProgressIndicator(
                        progress = { state.fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is OcrPackState.Failed -> {
                    Text(
                        text = stringResource(R.string.ocr_pack_failed),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                    Button(onClick = onDownload, shape = RoundedCornerShape(16.dp)) {
                        Text(stringResource(R.string.ocr_pack_retry))
                    }
                }
            }
        }
    }
}

/**
 * Crop overlay with four draggable corners framing the table before
 * recognition. Returns fractions (left, top, right, bottom).
 */
@Composable
fun TableCropOverlay(
    photo: Bitmap,
    onConfirm: (Float, Float, Float, Float) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var left by remember { mutableFloatStateOf(0.06f) }
    var top by remember { mutableFloatStateOf(0.12f) }
    var right by remember { mutableFloatStateOf(0.94f) }
    var bottom by remember { mutableFloatStateOf(0.82f) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.crop_table_hint),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = stringResource(R.string.crop_region),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            // Frame
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (left * widthPx).roundToInt(),
                            (top * heightPx).roundToInt()
                        )
                    }
                    .size(
                        width = with(density) { ((right - left) * widthPx).toDp() },
                        height = with(density) { ((bottom - top) * heightPx).toDp() }
                    )
                    .border(3.dp, MaterialTheme.colorScheme.secondary)
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f))
            )
            // Corner handles
            val corners = listOf(
                Triple(left, top, 0),
                Triple(right, top, 1),
                Triple(left, bottom, 2),
                Triple(right, bottom, 3)
            )
            corners.forEach { (fx, fy, index) ->
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (fx * widthPx).roundToInt() - 18,
                                (fy * heightPx).roundToInt() - 18
                            )
                        }
                        .size(36.dp)
                        .background(MaterialTheme.colorScheme.secondary, CircleShape)
                        .border(2.dp, Color.White, CircleShape)
                        .pointerInput(index) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                val dx = drag.x / widthPx
                                val dy = drag.y / heightPx
                                when (index) {
                                    0 -> {
                                        left = (left + dx).coerceIn(0f, right - 0.1f)
                                        top = (top + dy).coerceIn(0f, bottom - 0.1f)
                                    }
                                    1 -> {
                                        right = (right + dx).coerceIn(left + 0.1f, 1f)
                                        top = (top + dy).coerceIn(0f, bottom - 0.1f)
                                    }
                                    2 -> {
                                        left = (left + dx).coerceIn(0f, right - 0.1f)
                                        bottom = (bottom + dy).coerceIn(top + 0.1f, 1f)
                                    }
                                    else -> {
                                        right = (right + dx).coerceIn(left + 0.1f, 1f)
                                        bottom = (bottom + dy).coerceIn(top + 0.1f, 1f)
                                    }
                                }
                            }
                        }
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { onConfirm(left, top, right, bottom) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.crop_confirm)) }
            OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(16.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

/**
 * Fast cell review/edit screen shown before copy or CSV/Markdown export.
 * Every cell is editable; the confirmed grid is what leaves the scanner.
 */
@Composable
fun TableReviewScreen(
    initialRows: List<List<String>>,
    onConfirm: (List<List<String>>) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    previewPhoto: Bitmap? = null
) {
    var rows by remember(initialRows) { mutableStateOf(initialRows) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.review_table_title),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = stringResource(R.string.review_table_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (previewPhoto != null) {
            Image(
                bitmap = previewPhoto.asImageBitmap(),
                contentDescription = stringResource(R.string.crop_region),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 150.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(rows) { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { colIndex, cell ->
                        OutlinedTextField(
                            value = cell,
                            onValueChange = { value ->
                                rows = rows.mapIndexed { r, cells ->
                                    if (r != rowIndex) {
                                        cells
                                    } else {
                                        cells.mapIndexed { c, old ->
                                            if (c == colIndex) value else old
                                        }
                                    }
                                }
                            },
                            label = {
                                Text(
                                    stringResource(
                                        R.string.cell_row_column,
                                        rowIndex + 1,
                                        colIndex + 1
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = false
                        )
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { onConfirm(rows) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.review_done)) }
            OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(16.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** Small busy overlay while cells are being read. */
@Composable
fun OcrBusyOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White)
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.ocr_reading_cells),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}
