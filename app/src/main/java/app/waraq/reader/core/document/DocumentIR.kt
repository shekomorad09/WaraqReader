package app.waraq.reader.core.document

import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.feature_tables.SheetData

/**
 * Canonical intermediate document model (Document IR).
 *
 * Every parser (OOXML, OLE2/CFBF, EPUB, text, HTML) converts its file into
 * these blocks; the UI renders only IR and never knows the source format.
 * This mirrors how large document engines separate binary parsing from
 * rendering, which keeps the reader light and consistent.
 */
/** One formatted run inside a paragraph (DOCX w:b / w:i / w:u, v5.1). */
data class TextSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false
)

/**
 * An embedded raster image (DOCX word/media, PPTX ppt/media, v5.1).
 * Bytes stay encoded; the UI decodes with a 1280px width cap so a huge
 * embedded photo never spikes memory on the Galaxy M30s.
 */
class IrImage(val bytes: ByteArray, val alt: String = "") {
    override fun equals(other: Any?): Boolean =
        other is IrImage && alt == other.alt && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + alt.hashCode()

    override fun toString(): String = "IrImage(${bytes.size} bytes, alt=$alt)"
}

sealed interface IrBlock {
    data class Paragraph(
        val text: String,
        val headingLevel: Int = 0,
        /** Formatted runs; empty means plain [text] (v5.1). */
        val spans: List<TextSpan> = emptyList()
    ) : IrBlock

    data class ListBlock(val items: List<String>, val ordered: Boolean = false) : IrBlock

    data class TableBlock(
        val rows: List<List<String>>,
        /** All worksheets with real names (XLSX); empty for single tables. */
        val sheets: List<SheetData> = emptyList()
    ) : IrBlock

    /** Embedded image inside a document flow (v5.1). */
    data class ImageBlock(val image: IrImage) : IrBlock

    data class SlideBlock(
        val title: String,
        val bullets: List<String>,
        val notes: String = "",
        /** Nesting level per bullet (a:pPr lvl), parallel to [bullets]. */
        val bulletLevels: List<Int> = emptyList(),
        /** Structured tables found on the slide (a:tbl), v5.1. */
        val tables: List<List<List<String>>> = emptyList(),
        /** Embedded slide images (ppt/media), v5.1. */
        val images: List<IrImage> = emptyList()
    ) : IrBlock {
        fun levelOf(index: Int): Int = bulletLevels.getOrElse(index) { 0 }
    }
}

/** Metadata carried with every parsed document. */
data class IrMetadata(
    val title: String,
    val kind: DocKind,
    /** True when the dominant content direction is right-to-left. */
    val rtl: Boolean,
    val legacyOffice: Boolean = false,
    val charsetName: String? = null,
    /** Non-fatal parser notes, shown to the reader instead of failing silently. */
    val warnings: List<String> = emptyList()
)

data class DocumentIR(
    val metadata: IrMetadata,
    val blocks: List<IrBlock> = emptyList(),
    /** Rendered HTML for the safe WebView path, when the source is HTML. */
    val html: String? = null
) {
    val slides: List<IrBlock.SlideBlock>
        get() = blocks.filterIsInstance<IrBlock.SlideBlock>()

    val table: List<List<String>>
        get() = blocks.filterIsInstance<IrBlock.TableBlock>().firstOrNull()?.rows.orEmpty()

    /** Worksheets with names when the file has them, else one unnamed sheet. */
    val sheets: List<SheetData>
        get() {
            val block = blocks.filterIsInstance<IrBlock.TableBlock>().firstOrNull()
                ?: return emptyList()
            return block.sheets.ifEmpty {
                if (block.rows.isEmpty()) emptyList()
                else listOf(SheetData("", block.rows))
            }
        }

    /** Plain text of the whole document, for selection/quote/summary. */
    fun plainText(): String = blocks.joinToString("\n\n") { block ->
        when (block) {
            is IrBlock.Paragraph -> block.text
            is IrBlock.ListBlock -> block.items.joinToString("\n") { "• $it" }
            is IrBlock.TableBlock -> block.rows.joinToString("\n") { it.joinToString(" | ") }
            is IrBlock.ImageBlock -> block.image.alt
            is IrBlock.SlideBlock -> buildString {
                if (block.title.isNotBlank()) append(block.title).append('\n')
                append(block.bullets.joinToString("\n"))
                block.tables.forEach { table ->
                    if (isNotEmpty()) append('\n')
                    append(table.joinToString("\n") { it.joinToString(" | ") })
                }
            }
        }
    }.trim()

    fun summary(maxChars: Int = 600): String {
        val source = plainText()
        return if (source.length <= maxChars) source
        else source.take(maxChars).trimEnd() + "…"
    }
}

/** First strong directional character decides RTL vs LTR for content. */
fun isRtlText(text: String): Boolean {
    for (ch in text) {
        when {
            ch in '\u0590'..'\u08FF' || ch in '\uFB1D'..'\uFDFF' || ch in '\uFE70'..'\uFEFF' ->
                return true
            ch.isLetter() -> return false
        }
    }
    return true
}
