package app.waraq.reader.feature_reader

import app.waraq.reader.core.file_router.DocKind

/** Everything a reader screen needs, produced by the lightweight parsers. */
data class ReaderContent(
    val title: String,
    val kind: DocKind,
    val text: String = "",
    val chapters: List<Chapter> = emptyList(),
    val table: List<List<String>> = emptyList(),
    val html: String? = null,
    val charsetName: String? = null,
    val legacyOffice: Boolean = false
) {
    /** Short summary used by Quote / Share when nothing is selected. */
    fun summary(maxChars: Int = 600): String {
        val source = when {
            chapters.isNotEmpty() -> chapters.first().text
            table.isNotEmpty() -> table.take(8).joinToString("\n") { it.joinToString(" | ") }
            else -> text
        }.trim()
        return if (source.length <= maxChars) source else source.take(maxChars).trimEnd() + "…"
    }
}

data class Chapter(val title: String, val text: String)
