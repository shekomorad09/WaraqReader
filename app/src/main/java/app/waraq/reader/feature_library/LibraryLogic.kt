package app.waraq.reader.feature_library

import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.RecentFile

/** Library sort orders (v5.0). Pinned files always stay on top. */
enum class LibrarySort { RECENT, NAME, KIND, SIZE }

/** Pure library logic: name search, sorting, pinning — unit-tested. */
object LibraryLogic {

    /** Case-insensitive substring match on the file name. */
    fun filterByName(recents: List<RecentFile>, query: String): List<RecentFile> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return recents
        return recents.filter { it.name.lowercase().contains(needle) }
    }

    /**
     * Pinned first (gold pin), then the chosen order:
     * recent = newest opened first, name = A–Z, kind = type then name,
     * size = largest first (unknown size 0 sinks to the end).
     */
    fun sortRecents(recents: List<RecentFile>, sort: LibrarySort): List<RecentFile> {
        val comparator: Comparator<RecentFile> = when (sort) {
            LibrarySort.RECENT -> compareByDescending { it.openedAt }
            LibrarySort.NAME -> compareBy { it.name.lowercase() }
            LibrarySort.KIND -> compareBy<RecentFile> { it.kind.name }
                .thenBy { it.name.lowercase() }
            LibrarySort.SIZE -> compareByDescending { it.sizeBytes }
        }
        return recents.sortedWith(
            compareByDescending<RecentFile> { it.pinned }.then(comparator)
        )
    }

    fun togglePin(recents: List<RecentFile>, uri: String): List<RecentFile> =
        recents.map { if (it.uri == uri) it.copy(pinned = !it.pinned) else it }

    fun remove(recents: List<RecentFile>, uri: String): List<RecentFile> =
        recents.filterNot { it.uri == uri }

    /** Short coloured type badge text for a recent row (v5.1). */
    fun kindBadge(kind: DocKind): String = when (kind) {
        DocKind.PDF -> "PDF"
        DocKind.DOCX, DocKind.LEGACY_DOC -> "DOCX"
        DocKind.XLSX, DocKind.LEGACY_XLS -> "XLSX"
        DocKind.CSV -> "CSV"
        DocKind.TSV -> "TSV"
        DocKind.PPTX, DocKind.LEGACY_PPT -> "PPTX"
        DocKind.EPUB -> "EPUB"
        DocKind.TEXT -> "TXT"
        DocKind.MARKDOWN -> "MD"
        DocKind.RTF -> "RTF"
        DocKind.HTML -> "HTML"
        DocKind.UNKNOWN -> "؟"
    }

    /** Continue-reading progress 0..1 for the 2dp emerald bar (v5.1). */
    fun progressFraction(lastPage: Int, totalPages: Int): Float =
        if (totalPages <= 1) 0f
        else (lastPage.toFloat() / (totalPages - 1)).coerceIn(0f, 1f)
}
