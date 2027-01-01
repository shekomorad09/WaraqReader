package app.waraq.reader.feature_library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.waraq.reader.core.coach_bubbles.TimedCoachBubble
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.core.i18n.Bidi
import app.waraq.reader.core.search.SearchHit
import app.waraq.reader.core.theme.WaraqColors
import app.waraq.reader.feature_reader.formatSize
import java.text.DateFormat
import java.util.Date
import java.util.Locale

enum class LibraryFilter(val labelRes: Int) {
    ALL(R.string.filter_all),
    PDF(R.string.filter_pdf),
    DOCUMENTS(R.string.filter_documents),
    TABLES(R.string.filter_tables),
    PRESENTATIONS(R.string.filter_presentations),
    BOOKS(R.string.filter_books)
}

fun LibraryFilter.matches(recent: RecentFile): Boolean = when (this) {
    LibraryFilter.ALL -> true
    LibraryFilter.PDF -> recent.kind == DocKind.PDF
    LibraryFilter.DOCUMENTS -> recent.kind.isDocument && recent.kind != DocKind.PDF
    LibraryFilter.TABLES -> recent.kind.isSheet
    LibraryFilter.PRESENTATIONS -> recent.kind.isPresentation
    LibraryFilter.BOOKS -> recent.kind.isBook
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    recents: List<RecentFile>,
    onOpenFile: () -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
    modifier: Modifier = Modifier,
    forceCoachBubble: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onSearchDocuments: (String) -> List<SearchHit> = { emptyList() },
    onOpenSearchHit: (SearchHit) -> Unit = {},
    onTogglePin: (RecentFile) -> Unit = {},
    onRemoveRecent: (RecentFile) -> Unit = {},
    initialQuery: String = "",
    initialSort: LibrarySort = LibrarySort.RECENT
) {
    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var query by remember { mutableStateOf(initialQuery) }
    var sort by remember { mutableStateOf(initialSort) }
    var showSearch by remember { mutableStateOf(initialQuery.isNotBlank()) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    val visibleRecents = LibraryLogic.sortRecents(
        LibraryLogic.filterByName(recents.filter { filter.matches(it) }, query),
        sort
    )
    val insideHits = remember(query) {
        if (query.trim().length >= 2) onSearchDocuments(query) else emptyList()
    }
    val continueFile = recents.firstOrNull { it.lastPage > 0 && it.totalPages > 1 }
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(Modifier.height(12.dp)) }
            // Compact editorial header: name + search + settings, one line.
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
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
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = stringResource(R.string.settings)
                        )
                    }
                }
            }
            item {
                // Coach bubble lives in the flow, far from every file card:
                // it can never cover a recent/continue card (v3 fix).
                TimedCoachBubble(
                    hintId = "library_open_from_files",
                    text = stringResource(R.string.coach_library),
                    visible = true,
                    forceShowForPreview = forceCoachBubble
                )
            }
            if (showSearch) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = {
                            Text(stringResource(R.string.library_search_hint))
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = stringResource(R.string.search)
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (continueFile != null) {
                item {
                    // Compact horizontal continue card + 2dp emerald bar.
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenRecent(continueFile) }
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = 14.dp, vertical = 10.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                KindBadge(continueFile.kind)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            R.string.continue_reading
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme
                                            .onSecondaryContainer
                                    )
                                    Text(
                                        text = Bidi.isolate(continueFile.name),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.continue_at_page,
                                            continueFile.lastPage + 1,
                                            continueFile.totalPages
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSecondaryContainer
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = {
                                    LibraryLogic.progressFraction(
                                        continueFile.lastPage,
                                        continueFile.totalPages
                                    )
                                },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                            )
                        }
                    }
                }
            }
            // One-line filter chips + small sort menu (v5.1).
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(LibraryFilter.entries) { item ->
                            FilterChip(
                                selected = filter == item,
                                onClick = { filter = item },
                                label = {
                                    Text(
                                        text = stringResource(item.labelRes),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.height(34.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Box {
                        OutlinedButton(
                            onClick = { sortMenuOpen = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.sort_by) + ": " +
                                    stringResource(
                                        when (sort) {
                                            LibrarySort.RECENT -> R.string.sort_recent
                                            LibrarySort.NAME -> R.string.sort_name
                                            LibrarySort.KIND -> R.string.sort_kind
                                            LibrarySort.SIZE -> R.string.sort_size
                                        }
                                    ),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false }
                        ) {
                            listOf(
                                LibrarySort.RECENT to R.string.sort_recent,
                                LibrarySort.NAME to R.string.sort_name,
                                LibrarySort.KIND to R.string.sort_kind,
                                LibrarySort.SIZE to R.string.sort_size
                            ).forEach { (option, labelRes) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(labelRes)) },
                                    onClick = {
                                        sort = option
                                        sortMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (insideHits.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.library_inside_results),
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                items(insideHits, key = { it.uri + "#" + it.page }) { hit ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSearchHit(hit) }
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                text = Bidi.isolate(hit.title),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Bidi.isolateLatinRuns(hit.snippet),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = onOpenFile,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.open_file))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.open_file_hint),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            item {
                Text(
                    text = stringResource(R.string.recent_files),
                    style = MaterialTheme.typography.titleLarge
                )
            }
            if (visibleRecents.isEmpty()) {
                item {
                    EmptyShelf(
                        title = stringResource(R.string.recent_empty_title),
                        body = if (query.isNotBlank()) {
                            stringResource(R.string.library_no_matches)
                        } else {
                            stringResource(R.string.recent_empty_body)
                        }
                    )
                }
            } else {
                items(visibleRecents, key = { it.uri }) { recent ->
                    RecentRow(
                        recent = recent,
                        onClick = { onOpenRecent(recent) },
                        onTogglePin = { onTogglePin(recent) },
                        onRemove = { onRemoveRecent(recent) }
                    )
                }
            }
            item { Spacer(Modifier.height(110.dp)) }
        }
    }
}

/** Coloured type badge (PDF/XLSX/PPTX/EPUB/DOCX…) for recent rows. */
@Composable
fun KindBadge(kind: DocKind) {
    val container = when {
        kind.isSheet -> MaterialTheme.colorScheme.primaryContainer
        kind.isPresentation -> MaterialTheme.colorScheme.secondaryContainer
        kind.isBook -> MaterialTheme.colorScheme.secondaryContainer
        kind == DocKind.PDF -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = container
    ) {
        Text(
            text = Bidi.isolate(LibraryLogic.kindBadge(kind)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun CollectionScreen(
    title: String,
    emptyBody: String,
    recents: List<RecentFile>,
    onOpenFile: () -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = title, style = MaterialTheme.typography.headlineMedium)
                Button(onClick = onOpenFile, shape = RoundedCornerShape(16.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.open_file))
                }
            }
        }
        if (recents.isEmpty()) {
            item { EmptyShelf(title = title, body = emptyBody) }
        } else {
            items(recents, key = { it.uri }) { recent ->
                RecentRow(recent = recent, onClick = { onOpenRecent(recent) })
            }
        }
        item { Spacer(Modifier.height(110.dp)) }
    }
}

@Composable
fun EmptyShelf(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(22.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun RecentRow(
    recent: RecentFile,
    onClick: () -> Unit,
    onTogglePin: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null
) {
    var menuOpen by remember(recent.uri) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KindBadge(recent.kind)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = Bidi.isolate(recent.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    add(stringResource(recent.kind.labelRes))
                    if (recent.sizeBytes > 0) add(formatSize(recent.sizeBytes))
                    if (recent.openedAt > 0) {
                        add(
                            DateFormat.getDateInstance(
                                DateFormat.SHORT, Locale.getDefault()
                            ).format(Date(recent.openedAt))
                        )
                    }
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (recent.pinned) {
                Icon(
                    painter = painterResource(R.drawable.ic_pin),
                    contentDescription = stringResource(R.string.pinned_recent),
                    tint = WaraqColors.AntiqueGold,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (onTogglePin != null || onRemove != null) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_vert),
                            contentDescription = stringResource(
                                R.string.recent_actions
                            )
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        if (onTogglePin != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (recent.pinned) {
                                                R.string.unpin_recent
                                            } else {
                                                R.string.pin_recent
                                            }
                                        )
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onTogglePin()
                                }
                            )
                        }
                        if (onRemove != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.remove_recent))
                                },
                                onClick = {
                                    menuOpen = false
                                    onRemove()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

fun iconForKind(kind: DocKind): Int = when {
    kind.isSheet -> R.drawable.ic_tables
    kind.isPresentation -> R.drawable.ic_presentations
    kind.isBook -> R.drawable.ic_books
    else -> R.drawable.ic_documents
}

@Composable
fun SectionDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}
