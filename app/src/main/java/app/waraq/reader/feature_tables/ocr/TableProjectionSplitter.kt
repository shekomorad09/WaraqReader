package app.waraq.reader.feature_tables.ocr

/** A cell rectangle in image pixels. */
data class CellRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

/**
 * Table structure detection by projection profile, in pure Kotlin.
 *
 * Input is a binarized ink grid (true = ink). Row bands come from the
 * horizontal projection (ink per row), column bands from the vertical
 * projection inside the table area. Long thin ink runs (ruled lines)
 * are treated as separators, so both ruled and unruled tables split
 * into cells that are then OCR-read one by one — Arabic cells never
 * reach a Latin-only engine as one garbled block.
 */
object TableProjectionSplitter {

    data class Split(val rows: List<List<CellRect>>) {
        val rowCount: Int get() = rows.size
        val columnCount: Int get() = rows.maxOfOrNull { it.size } ?: 0
    }

    /**
     * @param ink binarized grid, ink[row][col]
     * @param minGapRows blank rows that separate two text rows
     * @param minGapCols blank columns that separate two columns
     */
    fun split(
        ink: Array<BooleanArray>,
        minGapRows: Int = 4,
        minGapCols: Int = 8
    ): Split {
        val height = ink.size
        val width = ink.firstOrNull()?.size ?: 0
        if (height == 0 || width == 0) return Split(emptyList())

        val cleaned = removeRuledLines(ink, width, height)
        val rowBands = bands(
            projection = IntArray(height) { r -> cleaned[r].count { it } },
            minGap = minGapRows
        )
        if (rowBands.isEmpty()) return Split(emptyList())

        // Column bands from the whole table area so columns align.
        val top = rowBands.first().first
        val bottom = rowBands.last().second
        val colProjection = IntArray(width) { c ->
            var count = 0
            for (r in top..bottom) if (cleaned[r][c]) count++
            count
        }
        val colBands = bands(colProjection, minGapCols)
        if (colBands.isEmpty()) return Split(emptyList())

        // RTL tables read right-to-left: order columns by descending left
        // edge when the caller asks for Arabic reading order. The grid
        // itself stays geometric here; ordering is applied by the caller.
        val rows = rowBands.map { (rowTop, rowBottom) ->
            colBands.map { (colLeft, colRight) ->
                CellRect(
                    left = colLeft,
                    top = rowTop,
                    right = (colRight + 1).coerceAtMost(width),
                    bottom = (rowBottom + 1).coerceAtMost(height)
                )
            }
        }
        return Split(rows)
    }

    /** Reverses each row for right-to-left (Arabic) reading order. */
    fun rtlOrder(split: Split): Split =
        Split(split.rows.map { it.reversed() })

    /**
     * Finds ink bands separated by at least [minGap] empty lines.
     * Returns inclusive (start, end) pairs.
     */
    internal fun bands(projection: IntArray, minGap: Int): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var start = -1
        var lastInk = -1
        var gap = 0
        for (i in projection.indices) {
            if (projection[i] > 0) {
                if (start < 0) start = i
                lastInk = i
                gap = 0
            } else if (start >= 0) {
                gap++
                if (gap >= minGap) {
                    result += start to lastInk
                    start = -1
                    gap = 0
                }
            }
        }
        if (start >= 0) result += start to lastInk
        return result
    }

    /**
     * Erases ruled table lines: rows/columns that are almost solid ink
     * across the table width/height are borders, not text.
     */
    private fun removeRuledLines(
        ink: Array<BooleanArray>,
        width: Int,
        height: Int
    ): Array<BooleanArray> {
        val cleaned = Array(height) { r -> ink[r].copyOf() }
        for (r in 0 until height) {
            val count = cleaned[r].count { it }
            if (count > width * 0.85) cleaned[r].fill(false)
        }
        for (c in 0 until width) {
            var count = 0
            for (r in 0 until height) if (cleaned[r][c]) count++
            if (count > height * 0.85) {
                for (r in 0 until height) cleaned[r][c] = false
            }
        }
        return cleaned
    }

    /** Binarizes a luminance grid with an adaptive (mean-based) threshold. */
    fun binarize(luminance: Array<IntArray>): Array<BooleanArray> {
        var sum = 0L
        var count = 0L
        for (row in luminance) for (value in row) {
            sum += value
            count++
        }
        if (count == 0L) return emptyArray()
        val mean = (sum / count).toInt()
        val threshold = (mean * 0.82).toInt().coerceIn(60, 235)
        return Array(luminance.size) { r ->
            BooleanArray(luminance[r].size) { c -> luminance[r][c] < threshold }
        }
    }
}
