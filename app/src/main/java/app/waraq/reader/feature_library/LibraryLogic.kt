package app.waraq.reader.feature_library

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
}
