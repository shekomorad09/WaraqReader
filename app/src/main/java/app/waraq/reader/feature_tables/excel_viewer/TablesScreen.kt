package app.waraq.reader.feature_tables.excel_viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.core.coach_bubbles.TimedCoachBubble
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.feature_library.EmptyShelf
import app.waraq.reader.feature_library.RecentRow

enum class TableExportFormat { TEXT, MARKDOWN, CSV }

@Composable
fun TablesScreen(
    sheetRecents: List<RecentFile>,
    scannedTable: List<List<String>>,
    onOpenFile: () -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
    onScanTable: () -> Unit,
    onCopyTable: (TableExportFormat) -> Unit,
    onShareTable: () -> Unit,
    modifier: Modifier = Modifier,
    forceCoachBubble: Boolean = false
) {
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { Spacer(Modifier.height(18.dp)) }
            item {
                Text(
                    text = stringResource(R.string.tab_tables),
                    style = MaterialTheme.typography.headlineMedium
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_camera),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.scan_table),
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.scan_table_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onScanTable,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_camera),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.scan_table))
                        }
                    }
                }
            }
            if (scannedTable.isNotEmpty()) {
                item {
                    TableResultCard(
                        title = stringResource(R.string.table_result),
                        rows = scannedTable,
                        onCopyTable = onCopyTable,
                        onShareTable = onShareTable
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.recent_files),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    OutlinedButton(onClick = onOpenFile, shape = RoundedCornerShape(16.dp)) {
                        Text(stringResource(R.string.open_file))
                    }
                }
            }
            if (sheetRecents.isEmpty()) {
                item {
                    EmptyShelf(
                        title = stringResource(R.string.tab_tables),
                        body = stringResource(R.string.tables_empty)
                    )
                }
            } else {
                items(sheetRecents, key = { it.uri }) { recent ->
                    RecentRow(recent = recent, onClick = { onOpenRecent(recent) })
                }
            }
            item { Spacer(Modifier.height(110.dp)) }
        }
        TimedCoachBubble(
            hintId = "tables_camera_scanner",
            text = stringResource(R.string.coach_tables),
            visible = scannedTable.isEmpty(),
            forceShowForPreview = forceCoachBubble,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 104.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TableResultCard(
    title: String,
    rows: List<List<String>>,
    onCopyTable: (TableExportFormat) -> Unit,
    onShareTable: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = stringResource(
                    R.string.sheet_rows,
                    rows.size,
                    rows.maxOfOrNull { it.size } ?: 0
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            TableGrid(rows = rows)
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { onCopyTable(TableExportFormat.TEXT) }) {
                    Text(stringResource(R.string.copy_text_table))
                }
                OutlinedButton(onClick = { onCopyTable(TableExportFormat.MARKDOWN) }) {
                    Text(stringResource(R.string.copy_markdown))
                }
                OutlinedButton(onClick = { onCopyTable(TableExportFormat.CSV) }) {
                    Text(stringResource(R.string.copy_csv))
                }
                Button(onClick = onShareTable) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.share_table))
                }
            }
        }
    }
}

/**
 * Virtualized 2D grid: only visible rows are composed (LazyColumn), the
 * header row stays frozen above the scrolling body, horizontal scrolling is
 * shared between header and body, and rows reveal in chunks so huge sheets
 * never compose thousands of cells at once on a 4 GB device.
 */
@Composable
fun TableGrid(rows: List<List<String>>, modifier: Modifier = Modifier) {
    if (rows.isEmpty()) return
    val width = rows.maxOf { it.size }
    val horizontalState = rememberScrollState()
    var revealedRows by remember(rows) {
        mutableIntStateOf(minOf(rows.size, 120))
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            val cellWidth = if (maxWidth / width >= 72.dp) maxWidth / width else 104.dp
            Column(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
            ) {
                // Frozen header row
                Row(
                    modifier = Modifier
                        .horizontalScroll(horizontalState)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    for (column in 0 until width) {
                        GridCell(
                            text = rows.first().getOrElse(column) { "" },
                            width = cellWidth,
                            bold = true
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(
                        count = (revealedRows - 1).coerceAtLeast(0),
                        key = { it }
                    ) { bodyIndex ->
                        val rowIndex = bodyIndex + 1
                        val row = rows[rowIndex]
                        Row(
                            modifier = Modifier
                                .horizontalScroll(horizontalState)
                                .background(
                                    if (rowIndex % 2 == 0) {
                                        MaterialTheme.colorScheme.surface
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    }
                                )
                        ) {
                            for (column in 0 until width) {
                                GridCell(
                                    text = row.getOrElse(column) { "" },
                                    width = cellWidth,
                                    bold = false
                                )
                            }
                        }
                    }
                    if (revealedRows < rows.size) {
                        item {
                            androidx.compose.runtime.LaunchedEffect(revealedRows) {
                                revealedRows = minOf(rows.size, revealedRows + 120)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridCell(text: String, width: androidx.compose.ui.unit.Dp, bold: Boolean) {
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, MaterialTheme.colorScheme.outline)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            maxLines = 3
        )
    }
}
