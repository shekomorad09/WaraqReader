package app.waraq.reader.feature_reader

import app.waraq.reader.core.document.DocumentIR
import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.file_router.DocKind

/**
 * Everything a reader screen needs. Content arrives as [DocumentIR] blocks;
 * the convenience views below keep older call sites simple.
 */
data class ReaderContent(
    val title: String,
    val kind: DocKind,
    val ir: DocumentIR? = null,
    val chapters: List<Chapter> = emptyList(),
    val html: String? = null,
    val charsetName: String? = null,
    val legacyOffice: Boolean = false,
    val warnings: List<String> = emptyList()
) {
    val blocks: List<IrBlock> get() = ir?.blocks.orEmpty()
    val slides: List<IrBlock.SlideBlock> get() = ir?.slides.orEmpty()
    val table: List<List<String>> get() = ir?.table.orEmpty()
    val sheets: List<app.waraq.reader.feature_tables.SheetData>
        get() = ir?.sheets.orEmpty()

    val text: String
        get() = when {
            ir != null && ir.blocks.isNotEmpty() -> ir.plainText()
            chapters.isNotEmpty() -> chapters.joinToString("\n\n") { it.text }
            else -> ""
        }

    /** Short summary used by Quote preview when nothing is selected. */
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
