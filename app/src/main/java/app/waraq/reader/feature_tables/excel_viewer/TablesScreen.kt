package app.waraq.reader.feature_tables.excel_viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.core.coach_bubbles.TimedCoachBubble
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.feature_library.EmptyShelf
import app.waraq.reader.feature_library.RecentRow
import app.waraq.reader.feature_tables.SheetData
import app.waraq.reader.feature_tables.TableExport
import app.waraq.reader.feature_tables.TableGridLogic

enum class TableExportFormat { TEXT, MARKDOWN, CSV, TSV }

/**
 * Tables tab (v4): no camera, no OCR — a professional sheet explorer.
 * Recent spreadsheets open into the full-height grid with sheet tabs,
 * instant search, smart sorting, frozen header + first column, cell
 * preview and filtered export. 100% offline, zero permissions.
 */
@Composable
fun TablesScreen(
    sheetRecents: List<RecentFile>,
    onOpenFile: () -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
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
                Text(
                    text = stringResource(R.string.table_sort_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
            hintId = "tables_pro_grid",
            text = stringResource(R.string.coach_tables),
            visible = true,
            forceShowForPreview = forceCoachBubble,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 104.dp)
        )
    }
}

/** Single-table convenience (DOCX tables, CSV/TSV/XLS): one unnamed sheet. */
@Composable
fun TableResultCard(
    title: String,
    rows: List<List<String>>,
    onCopyTable: (TableExportFormat, List<List<String>>) -> Unit,
    onShareTable: (List<List<String>>) -> Unit,
    modifier: Modifier = Modifier,
    fullHeight: Boolean = false
) {
    TableResultCard(
        title = title,
        sheets = listOf(SheetData("", rows)),
        onCopyTable = onCopyTable,
        onShareTable = onShareTable,
        modifier = modifier,
        fullHeight = fullHeight
    )
}

/**
 * Professional sheet card: sheet tabs, instant search with match count,
 * smart sort + numeric stats from the header, frozen header row and
 * first column, auto-fit widths, cell preview with copy cell/row, and
 * copy/share as text/Markdown/CSV/TSV with a filtered-only option.
 * Fills the available height; the grid virtualizes 10,000+ rows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TableResultCard(
    title: String,
    sheets: List<SheetData>,
    onCopyTable: (TableExportFormat, List<List<String>>) -> Unit,
    onShareTable: (List<List<String>>) -> Unit,
    modifier: Modifier = Modifier,
    fullHeight: Boolean = false,
    initialQuery: String = "",
    initialCellPreview: Pair<Int, Int>? = null
) {
    var sheetIndex by remember(sheets) { mutableIntStateOf(0) }
    val sheet = sheets.getOrNull(sheetIndex) ?: sheets.firstOrNull()
        ?: SheetData("", emptyList())
    val rows = sheet.rows
    var query by remember(sheet) { mutableStateOf(initialQuery) }
    var sortColumn by remember(sheet) { mutableIntStateOf(-1) }
    var sortAscending by remember(sheet) { mutableStateOf(true) }
    var exportFiltered by remember(sheet) { mutableStateOf(false) }
    var cellPreview by remember(sheet) {
        mutableStateOf(initialCellPreview)
    }

    val filteredBody = remember(rows, query) {
        TableGridLogic.filterRows(rows, query)
    }
    val visibleBody = remember(filteredBody, sortColumn, sortAscending) {
        if (sortColumn >= 0) {
            TableGridLogic.sortRows(filteredBody, sortColumn, sortAscending)
        } else {
            filteredBody
        }
    }
    val stats = remember(rows, sortColumn) {
        if (sortColumn >= 0) TableGridLogic.columnStats(rows, sortColumn) else null
    }
    val exportRows = remember(rows, visibleBody, exportFiltered, query) {
        if (exportFiltered && query.isNotBlank() && rows.isNotEmpty()) {
            listOf(rows.first()) + visibleBody
        } else {
            rows
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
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
            if (sheets.size > 1) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sheets.forEachIndexed { index, item ->
                        FilterChip(
                            selected = index == sheetIndex,
                            onClick = { sheetIndex = index },
                            label = { Text(item.name) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.table_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (query.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (visibleBody.isEmpty()) {
                        stringResource(R.string.table_no_matches)
                    } else {
                        stringResource(R.string.table_matches, visibleBody.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            stats?.let { columnStats ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.table_stats,
                        TableGridLogic.formatNumber(columnStats.sum),
                        TableGridLogic.formatNumber(columnStats.average),
                        columnStats.count
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Spacer(Modifier.height(12.dp))
            TableGrid(
                header = rows.firstOrNull().orEmpty(),
                body = visibleBody,
                sortColumn = sortColumn,
                sortAscending = sortAscending,
                onHeaderClick = { column ->
                    if (sortColumn == column) {
                        sortAscending = !sortAscending
                    } else {
                        sortColumn = column
                        sortAscending = true
                    }
                },
                onCellClick = { rowIndex, column ->
                    cellPreview = rowIndex to column
                },
                fullHeight = fullHeight,
                modifier = if (fullHeight) Modifier.weight(1f) else Modifier
            )
            Spacer(Modifier.height(14.dp))
            if (query.isNotBlank()) {
                FilterChip(
                    selected = exportFiltered,
                    onClick = { exportFiltered = !exportFiltered },
                    label = { Text(stringResource(R.string.export_filtered)) }
                )
                Spacer(Modifier.height(8.dp))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onCopyTable(TableExportFormat.TEXT, exportRows) }
                ) { Text(stringResource(R.string.copy_text_table)) }
                OutlinedButton(
                    onClick = { onCopyTable(TableExportFormat.MARKDOWN, exportRows) }
                ) { Text(stringResource(R.string.copy_markdown)) }
                OutlinedButton(
                    onClick = { onCopyTable(TableExportFormat.CSV, exportRows) }
                ) { Text(stringResource(R.string.copy_csv)) }
                OutlinedButton(
                    onClick = { onCopyTable(TableExportFormat.TSV, exportRows) }
                ) { Text(stringResource(R.string.copy_tsv)) }
                Button(onClick = { onShareTable(exportRows) }) {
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


    cellPreview?.let { (rowIndex, column) ->
        val row = visibleBody.getOrNull(rowIndex)
        val cell = row?.getOrElse(column) { "" }.orEmpty()
        val clipboard = LocalClipboardManager.current
        // Inline floating card (not a separate dialog window): captures
        // in previews and keeps the grid visible behind the preview.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f)
                )
                .clickable { cellPreview = null },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clickable { }
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = rows.firstOrNull()?.getOrElse(column) { "" }
                            ?.ifBlank {
                                stringResource(R.string.cell_preview_title)
                            }
                            ?: stringResource(R.string.cell_preview_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    SelectionContainer {
                        Text(
                            text = cell,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(cell))
                            cellPreview = null
                        }) { Text(stringResource(R.string.copy_cell)) }
                        Button(onClick = {
                            clipboard.setText(
                                AnnotatedString(
                                    TableExport.toTsv(listOf(row.orEmpty()))
                                )
                            )
                            cellPreview = null
                        }) { Text(stringResource(R.string.copy_row)) }
                        OutlinedButton(onClick = { cellPreview = null }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * Virtualized grid for 10,000+ rows: LazyColumn composes only visible
 * rows, the header row is frozen above the body, the first column is
 * frozen at the start, and one shared horizontal scroll state keeps
 * header and body in sync. Column widths auto-fit from a bounded sample.
 */
@Composable
fun TableGrid(
    header: List<String>,
    body: List<List<String>>,
    sortColumn: Int,
    sortAscending: Boolean,
    onHeaderClick: (Int) -> Unit,
    onCellClick: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    fullHeight: Boolean = false
) {
    if (header.isEmpty() && body.isEmpty()) return
    val width = maxOf(header.size, body.maxOfOrNull { it.size } ?: 0)
    val widths = remember(header, body) {
        TableGridLogic.columnWidthsDp(listOf(header) + body.take(200))
            .map { it.dp }
            .ifEmpty { List(width) { 104.dp } }
    }
    val horizontalState = rememberScrollState()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
        ) {
            // Frozen header: first cell pinned, the rest scrolls with body.
            Row(
                modifier = Modifier.background(
                    MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                if (width > 0) {
                    HeaderCell(
                        text = header.getOrElse(0) { "" },
                        width = widths.getOrElse(0) { 104.dp },
                        sorted = sortColumn == 0,
                        ascending = sortAscending,
                        onClick = { onHeaderClick(0) }
                    )
                }
                Row(modifier = Modifier.horizontalScroll(horizontalState)) {
                    for (column in 1 until width) {
                        HeaderCell(
                            text = header.getOrElse(column) { "" },
                            width = widths.getOrElse(column) { 104.dp },
                            sorted = sortColumn == column,
                            ascending = sortAscending,
                            onClick = { onHeaderClick(column) }
                        )
                    }
                }
            }
            LazyColumn(
                modifier = if (fullHeight) {
                    Modifier.fillMaxSize()
                } else {
                    // Embedded in a scrolling document (DOCX table):
                    // bounded height avoids nested-scroll crashes.
                    Modifier.fillMaxWidth().heightIn(max = 420.dp)
                }
            ) {
                itemsIndexed(
                    items = body,
                    key = { index, _ -> index }
                ) { rowIndex, row ->
                    Row(
                        modifier = Modifier.background(
                            if (rowIndex % 2 == 0) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.background
                            }
                        )
                    ) {
                        if (width > 0) {
                            GridCell(
                                text = row.getOrElse(0) { "" },
                                width = widths.getOrElse(0) { 104.dp },
                                bold = true,
                                onClick = { onCellClick(rowIndex, 0) }
                            )
                        }
                        Row(modifier = Modifier.horizontalScroll(horizontalState)) {
                            for (column in 1 until width) {
                                GridCell(
                                    text = row.getOrElse(column) { "" },
                                    width = widths.getOrElse(column) { 104.dp },
                                    bold = false,
                                    onClick = { onCellClick(rowIndex, column) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(
    text: String,
    width: Dp,
    sorted: Boolean,
    ascending: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, MaterialTheme.colorScheme.outline)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = if (sorted) {
                text + if (ascending) " ▲" else " ▼"
            } else {
                text
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2
        )
    }
}

@Composable
private fun GridCell(
    text: String,
    width: Dp,
    bold: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .border(0.5.dp, MaterialTheme.colorScheme.outline)
            .clickable(onClick = onClick)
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
