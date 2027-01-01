package app.waraq.reader.feature_tables.excel_viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import app.waraq.reader.core.coach_bubbles.TimedCoachBubble
import app.waraq.reader.core.diag.WaraqDiag
import app.waraq.reader.core.i18n.Bidi
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.feature_library.EmptyShelf
import app.waraq.reader.feature_library.RecentRow
import app.waraq.reader.feature_tables.IndexedRow
import app.waraq.reader.feature_tables.SheetData
import app.waraq.reader.feature_tables.TableExport
import app.waraq.reader.feature_tables.TableGridLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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
    fullHeight: Boolean = false,
    onShareRecordImage: (String, List<Pair<String, String>>, Boolean) -> Unit =
        { _, _, _ -> }
) {
    TableResultCard(
        title = title,
        sheets = listOf(SheetData("", rows)),
        onCopyTable = onCopyTable,
        onShareTable = onShareTable,
        modifier = modifier,
        fullHeight = fullHeight,
        onShareRecordImage = onShareRecordImage
    )
}

/**
 * Professional sheet card (v4.1): sheet tabs, instant search, smart
 * sort, frozen header, optional pinned first column (default only when
 * narrow, capped at 38% of the screen), smart RTL/LTR from content,
 * quick-filter chips, per-column statistics (min/max/sum/avg/count),
 * vertical record view on long-press, pinned comparison row, cell
 * preview, and copy/share with a filtered-only option.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TableResultCard(
    title: String,
    sheets: List<SheetData>,
    onCopyTable: (TableExportFormat, List<List<String>>) -> Unit,
    onShareTable: (List<List<String>>) -> Unit,
    modifier: Modifier = Modifier,
    fullHeight: Boolean = false,
    initialQuery: String = "",
    initialCellPreview: Pair<Int, Int>? = null,
    initialRecordIndex: Int? = null,
    initialStatsColumn: Int? = null,
    onShareRecordImage: (String, List<Pair<String, String>>, Boolean) -> Unit =
        { _, _, _ -> }
) {
    var sheetIndex by remember(sheets) { mutableIntStateOf(0) }
    val sheet = sheets.getOrNull(sheetIndex) ?: sheets.firstOrNull()
        ?: SheetData("", emptyList())
    val rows = sheet.rows
    val header = rows.firstOrNull().orEmpty()
    var query by remember(sheet) { mutableStateOf(initialQuery) }
    var sortColumn by remember(sheet) { mutableIntStateOf(-1) }
    var sortAscending by remember(sheet) { mutableStateOf(true) }
    var statsColumn by remember(sheet) {
        mutableIntStateOf(initialStatsColumn ?: -1)
    }
    var exportFiltered by remember(sheet) { mutableStateOf(false) }
    var cellPreview by remember(sheet) { mutableStateOf(initialCellPreview) }
    var recordIndex by remember(sheet) { mutableStateOf(initialRecordIndex) }
    var pinnedRow by remember(sheet) { mutableStateOf<List<String>?>(null) }
    val widthsDp = remember(rows) { TableGridLogic.columnWidthsDp(rows) }
    var pinFirstColumn by remember(sheet) {
        mutableStateOf(
            TableGridLogic.defaultPinFirstColumn(widthsDp.firstOrNull() ?: 0)
        )
    }
    val autoRtl = remember(rows) { TableGridLogic.isArabicSheet(rows) }
    var rtlOverride by remember(sheet) { mutableStateOf<Boolean?>(null) }
    val tableRtl = rtlOverride ?: autoRtl
    var quickValue by remember(sheet) { mutableStateOf<String?>(null) }
    var showSearch by remember(sheet) { mutableStateOf(initialQuery.isNotBlank()) }
    var showFilterSheet by remember(sheet) { mutableStateOf(false) }
    var showExportSheet by remember(sheet) { mutableStateOf(false) }

    // v4.2: heavy table work off the Main thread (produceState +
    // Dispatchers.Default), 150ms search debounce, bounded sampling.
    var debouncedQuery by remember(sheet) { mutableStateOf(initialQuery) }
    LaunchedEffect(query) {
        delay(150)
        debouncedQuery = query
    }
    val numericColumnsState = produceState<Set<Int>>(
        if (rows.size <= 2000) TableGridLogic.summableColumns(rows)
        else emptySet(), rows
    ) {
        value = withContext(Dispatchers.Default) {
            TableGridLogic.summableColumns(rows)
        }
    }
    val numericColumns = numericColumnsState.value
    val quickFilterState =
        produceState<Pair<Int, List<String>>?>(
            if (rows.size <= 2000) TableGridLogic.quickFilterColumn(rows)
            else null, rows
        ) {
            value = withContext(Dispatchers.Default) {
                TableGridLogic.quickFilterColumn(rows, sampleLimit = 1000)
            }
        }
    val quickFilter = quickFilterState.value
    var processing by remember(sheet) { mutableStateOf(false) }
    fun computeVisible(): List<IndexedRow> {
        val searched = TableGridLogic.filterIndexedRows(
            TableGridLogic.indexedBody(rows), debouncedQuery
        )
        val value = quickValue
        val column = quickFilter?.first
        val filtered = if (value != null && column != null) {
            searched.filter {
                it.cells.getOrElse(column) { "" }.trim() == value
            }
        } else {
            searched
        }
        return if (sortColumn >= 0) {
            TableGridLogic.sortIndexedRows(filtered, sortColumn, sortAscending)
        } else {
            filtered
        }
    }
    val visibleState = produceState<List<IndexedRow>>(
        initialValue = if (rows.size <= 2000) computeVisible()
        else emptyList(),
        rows, debouncedQuery, quickFilter, quickValue, sortColumn, sortAscending
    ) {
        if (rows.size > 2000) processing = true
        value = withContext(Dispatchers.Default) { computeVisible() }
        processing = false
    }
    val visibleIndexed = visibleState.value
    val visibleBody = visibleIndexed.map { it.cells }
    // v4.2 P0-2: statistics always reflect the filtered rows on
    // screen, never the whole sheet; hidden when nothing is visible.
    val statsState = produceState<TableGridLogic.ColumnStats?>(
        if (statsColumn >= 0 && visibleIndexed.isNotEmpty() &&
            rows.size <= 2000
        ) {
            TableGridLogic.columnStats(listOf(header) + visibleBody, statsColumn)
        } else {
            null
        },
        visibleIndexed, statsColumn
    ) {
        value = if (statsColumn >= 0 && visibleIndexed.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                TableGridLogic.columnStats(
                    listOf(header) + visibleBody, statsColumn
                )
            }
        } else {
            null
        }
    }
    val stats = statsState.value
    val context = LocalContext.current
    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val csv = TableExport.toCsv(
                if (exportFiltered &&
                    (query.isNotBlank() || quickValue != null) &&
                    rows.isNotEmpty()
                ) {
                    listOf(rows.first()) + visibleBody
                } else {
                    rows
                }
            )
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(csv.toByteArray(Charsets.UTF_8))
                } ?: error("no output stream")
            }.onSuccess {
                WaraqDiag.info(
                    "export",
                    "csv saved rows=${csv.lines().size} bytes=" +
                        csv.toByteArray(Charsets.UTF_8).size
                )
            }.onFailure { error ->
                WaraqDiag.error("export", "csv save failed", error)
            }
        }
    }
    val exportRows = remember(rows, visibleBody, exportFiltered, query, quickValue) {
        if (exportFiltered && (query.isNotBlank() || quickValue != null) &&
            rows.isNotEmpty()
        ) {
            listOf(rows.first()) + visibleBody
        } else {
            rows
        }
    }

    val isEmptySheet = TableGridLogic.isEmptySheet(rows)
    val activeFilters = (if (query.isNotBlank()) 1 else 0) +
        (if (quickValue != null) 1 else 0)

    Box(
        modifier = if (fullHeight) {
            modifier.fillMaxSize()
        } else {
            modifier.fillMaxWidth()
        }
    ) {
        Surface(
            shape = RoundedCornerShape(if (fullHeight) 16.dp else 24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp,
            modifier = if (fullHeight) {
                Modifier.fillMaxSize()
            } else {
                Modifier.fillMaxWidth()
            }
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = if (fullHeight) 8.dp else 14.dp,
                    vertical = if (fullHeight) 4.dp else 12.dp
                )
            ) {
                // Compact 44dp toolbar (v5.1): the grid below takes
                // 75-85% of the screen instead of the old ~25%.
                Row(
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = Bidi.isolate(title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                R.string.sheet_rows,
                                rows.size,
                                rows.maxOfOrNull { it.size } ?: 0
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    if (!isEmptySheet) {
                        IconButton(onClick = { showSearch = !showSearch }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = stringResource(R.string.search),
                                tint = if (showSearch) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Box {
                            IconButton(onClick = { showFilterSheet = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_filter),
                                    contentDescription = stringResource(
                                        R.string.table_filter
                                    ),
                                    tint = if (activeFilters > 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (activeFilters > 0) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Text(
                                        text = activeFilters.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondary,
                                        modifier = Modifier.padding(
                                            horizontal = 5.dp, vertical = 1.dp
                                        )
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { pinFirstColumn = !pinFirstColumn }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pin),
                                contentDescription = stringResource(
                                    if (pinFirstColumn) {
                                        R.string.unpin_first_column
                                    } else {
                                        R.string.pin_first_column
                                    }
                                ),
                                tint = if (pinFirstColumn) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Text(
                            text = if (tableRtl) "RTL" else "LTR",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { rtlOverride = !tableRtl }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        )
                        IconButton(onClick = { showExportSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_share),
                                contentDescription = stringResource(
                                    R.string.table_export_share
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!isEmptySheet && showSearch) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.table_search_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (query.isNotBlank() || quickValue != null) {
                        Text(
                            text = if (visibleBody.isEmpty()) {
                                stringResource(R.string.table_no_matches)
                            } else {
                                stringResource(
                                    R.string.table_matches, visibleBody.size
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (processing && rows.size > 2000) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                }

                stats?.let { columnStats ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = 12.dp, vertical = 6.dp
                            )
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.table_stats_full,
                                    TableGridLogic.formatNumber(columnStats.min),
                                    TableGridLogic.formatNumber(columnStats.max),
                                    TableGridLogic.formatNumber(columnStats.sum),
                                    TableGridLogic.formatNumber(columnStats.average),
                                    columnStats.count
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (query.isNotBlank() || quickValue != null) {
                                Text(
                                    text = stringResource(
                                        R.string.table_stats_filtered,
                                        visibleBody.size,
                                        (rows.size - 1).coerceAtLeast(0)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSecondaryContainer
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (isEmptySheet) {
                    // Calm empty-sheet card; search/filter/export are
                    // hidden above, the sheet bar below stays so the
                    // reader can switch to a sheet with data (v5.1).
                    Box(
                        modifier = if (fullHeight) {
                            Modifier.weight(1f).fillMaxWidth()
                        } else {
                            Modifier.fillMaxWidth().height(180.dp)
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.empty_sheet_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = stringResource(R.string.empty_sheet_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    TableGrid(
                        header = header,
                        body = visibleIndexed,
                        numericColumns = numericColumns,
                        sortColumn = sortColumn,
                        sortAscending = sortAscending,
                        pinFirstColumn = pinFirstColumn,
                        tableRtl = tableRtl,
                        pinnedRow = pinnedRow,
                        onUnpinRow = { pinnedRow = null },
                        onHeaderClick = { column ->
                            if (sortColumn == column) {
                                sortAscending = !sortAscending
                            } else {
                                sortColumn = column
                                sortAscending = true
                            }
                        },
                        onStatsClick = { column ->
                            statsColumn = if (statsColumn == column) -1 else column
                        },
                        onCellClick = { rowIndex, column ->
                            cellPreview = rowIndex to column
                        },
                        onRowLongPress = { rowIndex -> recordIndex = rowIndex },
                        fullHeight = fullHeight,
                        modifier = if (fullHeight) Modifier.weight(1f) else Modifier
                    )
                }

                // Slim 40dp sheet bar pinned at the bottom (v5.1).
                if (sheets.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(sheets) { index, _ ->
                            FilterChip(
                                selected = index == sheetIndex,
                                onClick = { sheetIndex = index },
                                label = {
                                    Text(
                                        Bidi.isolate(sheets[index].name),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.height(32.dp)
                            )
                        }
                    }
                }
            }
        }

        if (showFilterSheet && !isEmptySheet) {
            ModalBottomSheet(onDismissRequest = { showFilterSheet = false }) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.table_filter) +
                            if (activeFilters > 0) {
                                " · " + stringResource(
                                    R.string.table_active_filters, activeFilters
                                )
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.titleLarge
                    )
                    quickFilter?.let { (_, values) ->
                        Text(
                            text = stringResource(R.string.quick_filter),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            values.forEach { value ->
                                FilterChip(
                                    selected = quickValue == value,
                                    onClick = {
                                        quickValue =
                                            if (quickValue == value) null else value
                                    },
                                    label = { Text(Bidi.isolate(value)) }
                                )
                            }
                        }
                    }
                    if (query.isNotBlank() || quickValue != null) {
                        FilterChip(
                            selected = exportFiltered,
                            onClick = { exportFiltered = !exportFiltered },
                            label = { Text(stringResource(R.string.export_filtered)) }
                        )
                        OutlinedButton(onClick = {
                            query = ""
                            quickValue = null
                        }) { Text(stringResource(R.string.clear_filter)) }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }

        if (showExportSheet && !isEmptySheet) {
            ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.table_export_share),
                        style = MaterialTheme.typography.titleLarge
                    )
                    OutlinedButton(
                        onClick = {
                            showExportSheet = false
                            onCopyTable(TableExportFormat.TEXT, exportRows)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.copy_text_table)) }
                    OutlinedButton(
                        onClick = {
                            showExportSheet = false
                            onCopyTable(TableExportFormat.CSV, exportRows)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.copy_csv)) }
                    OutlinedButton(
                        onClick = {
                            showExportSheet = false
                            onCopyTable(TableExportFormat.TSV, exportRows)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.copy_tsv)) }
                    OutlinedButton(
                        onClick = {
                            showExportSheet = false
                            onCopyTable(TableExportFormat.MARKDOWN, exportRows)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.copy_markdown)) }
                    OutlinedButton(
                        onClick = {
                            showExportSheet = false
                            val base = title.substringBeforeLast('.')
                                .ifBlank { "waraq-table" }
                            saveCsvLauncher.launch("$base.csv")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.export_csv_file)) }
                    Button(
                        onClick = {
                            showExportSheet = false
                            onShareTable(exportRows)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.share_table))
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }

    cellPreview?.let { (rowIndex, column) ->
        val row = visibleBody.getOrNull(rowIndex)
        val cell = row?.getOrElse(column) { "" }.orEmpty()
        val clipboard = LocalClipboardManager.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f))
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
                        text = header.getOrElse(column) { "" }
                            .ifBlank { stringResource(R.string.cell_preview_title) },
                        style = MaterialTheme.typography.titleLarge
                    )
                    SelectionContainer {
                        Text(text = cell, style = MaterialTheme.typography.bodyLarge)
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
                        OutlinedButton(onClick = {
                            recordIndex = rowIndex
                            cellPreview = null
                        }) { Text(stringResource(R.string.record_view)) }
                        OutlinedButton(onClick = { cellPreview = null }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }

    recordIndex?.let { index ->
        val row = visibleBody.getOrNull(index)
        if (row != null) {
            val clipboard = LocalClipboardManager.current
            val pairs = remember(header, row) {
                val width = maxOf(header.size, row.size)
                (0 until width).map { column ->
                    header.getOrElse(column) { "" }
                        .ifBlank { (column + 1).toString() } to
                        row.getOrElse(column) { "" }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f))
                    .clickable { recordIndex = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                        .clickable { }
                ) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.record_of, index + 1, visibleBody.size
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    recordIndex = (index - 1).coerceAtLeast(0)
                                },
                                enabled = index > 0
                            ) { Text(stringResource(R.string.previous_page)) }
                            OutlinedButton(
                                onClick = {
                                    recordIndex = (index + 1)
                                        .coerceAtMost(visibleBody.lastIndex)
                                },
                                enabled = index < visibleBody.lastIndex
                            ) { Text(stringResource(R.string.next_page)) }
                        }
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            lazyItems(pairs) { (name, value) ->
                                Column {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    SelectionContainer {
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = {
                                clipboard.setText(
                                    AnnotatedString(
                                        TableGridLogic.recordText(header, row)
                                    )
                                )
                            }) { Text(stringResource(R.string.copy_record)) }
                            OutlinedButton(onClick = {
                                pinnedRow = row
                                recordIndex = null
                            }) { Text(stringResource(R.string.pin_row)) }
                            Button(onClick = {
                                onShareRecordImage(title, pairs, tableRtl)
                            }) { Text(stringResource(R.string.share_record_image)) }
                            OutlinedButton(onClick = { recordIndex = null }) {
                                Text(stringResource(R.string.cancel))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * Virtualized grid for 10,000+ rows. Header frozen above the body;
 * first column optionally pinned at the start edge (right in RTL,
 * left in LTR) with a 1.5dp divider, capped at 38% of the width.
 * One shared horizontal scroll state keeps header and body in sync.
 * Long-press a row for the vertical record view.
 */
@Composable
fun TableGrid(
    header: List<String>,
    body: List<IndexedRow>,
    numericColumns: Set<Int> = emptySet(),
    sortColumn: Int,
    sortAscending: Boolean,
    onHeaderClick: (Int) -> Unit,
    onCellClick: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    fullHeight: Boolean = false,
    pinFirstColumn: Boolean = true,
    tableRtl: Boolean = false,
    pinnedRow: List<String>? = null,
    onUnpinRow: () -> Unit = {},
    onStatsClick: (Int) -> Unit = {},
    onRowLongPress: (Int) -> Unit = {}
) {
    if (header.isEmpty() && body.isEmpty()) return
    val width = maxOf(header.size, body.maxOfOrNull { it.cells.size } ?: 0)
    val widths = remember(header, body) {
        TableGridLogic.columnWidthsDp(
            listOf(header) + body.take(200).map { it.cells }
        )
            .map { it.dp }
            .ifEmpty { List(width) { 104.dp } }
    }
    val horizontalState = rememberScrollState()
    val direction = if (tableRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
        ) {
            val availableDp = maxWidth.value.toInt()
            val pinnedWidth = TableGridLogic.pinnedColumnWidthDp(
                widths.firstOrNull()?.value?.toInt() ?: 104, availableDp
            ).dp
            Column {
                // Frozen header.
                Row(
                    modifier = Modifier.background(
                        MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    if (pinFirstColumn && width > 0) {
                        HeaderCell(
                            text = header.getOrElse(0) { "" },
                            width = pinnedWidth,
                            sorted = sortColumn == 0,
                            ascending = sortAscending,
                            onClick = { onHeaderClick(0) },
                            onStatsClick = { onStatsClick(0) },
                            isNumeric = 0 in numericColumns,
                            dividerEnd = true
                        )
                    }
                    Row(modifier = Modifier.horizontalScroll(horizontalState)) {
                        val start = if (pinFirstColumn) 1 else 0
                        for (column in start until width) {
                            HeaderCell(
                                text = header.getOrElse(column) { "" },
                                width = widths.getOrElse(column) { 104.dp },
                                sorted = sortColumn == column,
                                ascending = sortAscending,
                                onClick = { onHeaderClick(column) },
                                onStatsClick = { onStatsClick(column) },
                                isNumeric = column in numericColumns
                            )
                        }
                    }
                }
                // Pinned comparison row, directly under the header.
                pinnedRow?.let { pinned ->
                    Row(
                        modifier = Modifier.background(
                            MaterialTheme.colorScheme.secondaryContainer
                        ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pinFirstColumn && width > 0) {
                            GridCell(
                                text = pinned.getOrElse(0) { "" },
                                width = pinnedWidth,
                                bold = true,
                                dividerEnd = true,
                                onClick = {},
                                onLongPress = {}
                            )
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(horizontalState),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val start = if (pinFirstColumn) 1 else 0
                            for (column in start until width) {
                                GridCell(
                                    text = pinned.getOrElse(column) { "" },
                                    width = widths.getOrElse(column) { 104.dp },
                                    bold = true,
                                    onClick = {},
                                    onLongPress = {}
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.unpin_row),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable(onClick = onUnpinRow)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                LazyColumn(
                    modifier = if (fullHeight) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.fillMaxWidth().heightIn(max = 420.dp)
                    }
                ) {
                    itemsIndexed(
                        items = body,
                        key = { _, item -> item.originalId }
                    ) { rowIndex, indexedRow ->
                        val row = indexedRow.cells
                        Row(
                            modifier = Modifier.background(
                                if (rowIndex % 2 == 0) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.background
                                }
                            )
                        ) {
                            if (pinFirstColumn && width > 0) {
                                GridCell(
                                    text = row.getOrElse(0) { "" },
                                    width = pinnedWidth,
                                    bold = true,
                                    dividerEnd = true,
                                    onClick = { onCellClick(rowIndex, 0) },
                                    onLongPress = { onRowLongPress(rowIndex) }
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(horizontalState)
                            ) {
                                val start = if (pinFirstColumn) 1 else 0
                                for (column in start until width) {
                                    GridCell(
                                        text = row.getOrElse(column) { "" },
                                        width = widths.getOrElse(column) { 104.dp },
                                        bold = false,
                                        onClick = { onCellClick(rowIndex, column) },
                                        onLongPress = { onRowLongPress(rowIndex) }
                                    )
                                }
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
    onClick: () -> Unit,
    onStatsClick: () -> Unit = {},
    dividerEnd: Boolean = false,
    isNumeric: Boolean = false
) {
    Row(
        modifier = Modifier
            .width(width)
            .border(
                width = if (dividerEnd) 1.5.dp else 0.5.dp,
                color = if (dividerEnd) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (sorted) {
                text + if (ascending) " ▲" else " ▼"
            } else {
                text
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
                .padding(vertical = 3.dp)
        )
        if (isNumeric) Text(
            text = "Σ",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onStatsClick)
                .padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(
    text: String,
    width: Dp,
    bold: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {},
    dividerEnd: Boolean = false
) {
    Box(
        modifier = Modifier
            .width(width)
            .border(
                width = if (dividerEnd) 1.5.dp else 0.5.dp,
                color = if (dividerEnd) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            maxLines = 3
        )
    }
}
