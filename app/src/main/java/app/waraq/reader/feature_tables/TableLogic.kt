package app.waraq.reader.feature_tables

import kotlin.math.abs

/** Quoted-field aware CSV parsing with delimiter auto-detection. */
object CsvParser {

    fun parse(text: String): List<List<String>> {
        val clean = text.trim('\uFEFF', '\r', '\n')
        if (clean.isBlank()) return emptyList()
        val delimiter = detectDelimiter(clean)
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < clean.length) {
            val ch = clean[i]
            when {
                inQuotes && ch == '"' && i + 1 < clean.length && clean[i + 1] == '"' -> {
                    field.append('"'); i += 2
                }
                ch == '"' -> { inQuotes = !inQuotes; i++ }
                !inQuotes && ch == delimiter -> {
                    row += field.toString().trim(); field.setLength(0); i++
                }
                !inQuotes && (ch == '\n' || ch == '\r') -> {
                    row += field.toString().trim(); field.setLength(0)
                    if (row.any { it.isNotEmpty() }) rows += row
                    row = mutableListOf()
                    if (ch == '\r' && i + 1 < clean.length && clean[i + 1] == '\n') i++
                    i++
                }
                else -> { field.append(ch); i++ }
            }
        }
        row += field.toString().trim()
        if (row.any { it.isNotEmpty() }) rows += row
        return rows
    }

    private fun detectDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val candidates = listOf(',', ';', '\t', '|')
        return candidates.maxByOrNull { candidate -> firstLine.count { it == candidate } }
            ?.takeIf { candidate -> firstLine.count { it == candidate } > 0 }
            ?: ','
    }
}

/** One recognized text element with its image bounding box. */
data class OcrBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerY: Int get() = (top + bottom) / 2
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

/**
 * Rebuilds rows and columns from OCR bounding boxes: vertical grouping
 * clusters blocks whose centers share a line, horizontal ordering sorts
 * each row by column position, and column anchors align cells across rows.
 */
object TableGrouper {

    fun group(blocks: List<OcrBlock>): List<List<String>> {
        val clean = blocks.filter { it.text.isNotBlank() }
        if (clean.isEmpty()) return emptyList()

        val medianHeight = clean.map { it.height }.sorted()[clean.size / 2]
        val rowTolerance = (medianHeight * 0.6).coerceAtLeast(8.0)

        val sortedByY = clean.sortedBy { it.centerY }
        val rowClusters = mutableListOf<MutableList<OcrBlock>>()
        for (block in sortedByY) {
            val row = rowClusters.lastOrNull()
            val rowCenter = row?.map { it.centerY }?.average()
            if (row == null || rowCenter == null || abs(block.centerY - rowCenter) > rowTolerance) {
                rowClusters += mutableListOf(block)
            } else {
                row += block
            }
        }

        val columnAnchors = columnAnchors(clean)
        return rowClusters.map { row ->
            val cells = MutableList(columnAnchors.size) { "" }
            for (block in row.sortedBy { it.left }) {
                val column = columnAnchors.indices.minByOrNull { index ->
                    abs(columnAnchors[index] - block.left)
                } ?: 0
                cells[column] = listOf(cells[column], block.text.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }
            cells
        }.filter { row -> row.any { it.isNotBlank() } }
    }

    private fun columnAnchors(blocks: List<OcrBlock>): List<Int> {
        val lefts = blocks.map { it.left }.sorted()
        val medianWidth = blocks.map { (it.right - it.left).coerceAtLeast(1) }
            .sorted()[blocks.size / 2]
        val tolerance = (medianWidth * 0.5).coerceAtLeast(24.0)
        val anchors = mutableListOf<Int>()
        for (left in lefts) {
            if (anchors.none { abs(it - left) <= tolerance }) anchors += left
        }
        return anchors.sorted()
    }
}

/** Serializers for copy / share actions. */
object TableExport {

    fun toTextTable(rows: List<List<String>>): String =
        rows.joinToString("\n") { it.joinToString("\t") }

    fun toMarkdown(rows: List<List<String>>): String {
        if (rows.isEmpty()) return ""
        val width = rows.maxOf { it.size }
        fun line(cells: List<String>): String =
            "| " + List(width) { cells.getOrElse(it) { "" }.replace("|", "\\|") }
                .joinToString(" | ") + " |"
        val header = line(rows.first())
        val divider = "| " + List(width) { "---" }.joinToString(" | ") + " |"
        val body = rows.drop(1).map { line(it) }
        return (listOf(header, divider) + body).joinToString("\n")
    }

    fun toCsv(rows: List<List<String>>): String =
        rows.joinToString("\n") { row ->
            row.joinToString(",") { cell ->
                if (cell.any { it == ',' || it == '"' || it == '\n' }) {
                    "\"" + cell.replace("\"", "\"\"") + "\""
                } else {
                    cell
                }
            }
        }
}
