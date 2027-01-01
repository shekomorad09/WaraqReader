package app.waraq.reader.feature_tables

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

    fun toTsv(rows: List<List<String>>): String =
        rows.joinToString("\n") { row ->
            row.joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
        }
}

/**
 * A body row with its stable identity (v4.2): [originalId] is the row's
 * index in the sheet body, preserved through search, quick filter and
 * sorting so Compose keys never confuse rows after a reorder.
 */
data class IndexedRow(val originalId: Int, val cells: List<String>)

/** One worksheet of a spreadsheet file, with its real sheet name. */
data class SheetData(val name: String, val rows: List<List<String>>)

/**
 * Pure logic behind the professional table grid: instant row search,
 * smart column sorting (numeric / date / text), numeric column
 * statistics and auto-fit column widths. All unit-tested, no UI.
 */
object TableGridLogic {

    /** Body rows (header excluded) matching [query] in any cell. */
    fun filterRows(rows: List<List<String>>, query: String): List<List<String>> =
        filterIndexedRows(indexedBody(rows), query).map { it.cells }

    /** Body rows wrapped with stable [IndexedRow.originalId] identity. */
    fun indexedBody(rows: List<List<String>>): List<IndexedRow> =
        rows.drop(1).mapIndexed { index, cells -> IndexedRow(index, cells) }

    /** Indexed body rows matching [query] in any cell; ids preserved. */
    fun filterIndexedRows(
        body: List<IndexedRow>,
        query: String
    ): List<IndexedRow> {
        val needle = query.trim()
        if (needle.isEmpty()) return body
        return body.filter { row ->
            row.cells.any { it.contains(needle, ignoreCase = true) }
        }
    }

    /**
     * Sorts body rows by [column]. Numeric when every non-blank value
     * parses as a number (Arabic-Indic digits included), chronological
     * when every value looks like an ISO date, otherwise natural text.
     * Blank cells always sink to the end, in both directions.
     */
    fun sortRows(
        body: List<List<String>>,
        column: Int,
        ascending: Boolean
    ): List<List<String>> = sortIndexedRows(
        body.mapIndexed { index, cells -> IndexedRow(index, cells) },
        column, ascending
    ).map { it.cells }

    /** [sortRows] preserving [IndexedRow.originalId] identity. */
    fun sortIndexedRows(
        indexed: List<IndexedRow>,
        column: Int,
        ascending: Boolean
    ): List<IndexedRow> {
        val body = indexed.map { it.cells }
        if (body.size <= 1 || column < 0) return indexed
        val values = body.map { it.getOrElse(column) { "" }.trim() }
        val numeric = values.filter { it.isNotEmpty() }
            .all { parseNumber(it) != null } &&
            values.any { it.isNotEmpty() }
        val dated = !numeric && values.filter { it.isNotEmpty() }
            .all { parseDateKey(it) != null } &&
            values.any { it.isNotEmpty() }
        val comparator = Comparator<List<String>> { a, b ->
            val av = a.getOrElse(column) { "" }.trim()
            val bv = b.getOrElse(column) { "" }.trim()
            when {
                av.isEmpty() && bv.isEmpty() -> 0
                av.isEmpty() -> 1
                bv.isEmpty() -> -1
                numeric -> compareValues(parseNumber(av), parseNumber(bv))
                dated -> compareValues(parseDateKey(av), parseDateKey(bv))
                else -> av.lowercase().compareTo(bv.lowercase())
            }
        }
        val sorted = indexed.sortedWith { a, b -> comparator.compare(a.cells, b.cells) }
        return if (ascending) {
            sorted
        } else {
            // Reverse the non-blank block only, blanks stay at the end.
            val nonBlank = sorted.filter {
                it.cells.getOrElse(column) { "" }.isNotBlank()
            }
            val blanks = sorted.filter {
                it.cells.getOrElse(column) { "" }.isBlank()
            }
            nonBlank.reversed() + blanks
        }
    }

    data class ColumnStats(
        val sum: Double,
        val average: Double,
        val count: Int,
        val min: Double = 0.0,
        val max: Double = 0.0
    )

    /** Sum / average / count for a numeric column, null when not numeric. */
    fun columnStats(rows: List<List<String>>, column: Int): ColumnStats? {
        if (rows.size <= 1 || column < 0) return null
        val numbers = rows.drop(1).mapNotNull {
            parseNumber(it.getOrElse(column) { "" }.trim())
        }
        if (numbers.isEmpty()) return null
        val nonBlank = rows.drop(1).count {
            it.getOrElse(column) { "" }.isNotBlank()
        }
        if (numbers.size < nonBlank) return null // mixed content: not numeric
        val sum = numbers.sum()
        return ColumnStats(sum, sum / numbers.size, numbers.size, numbers.min(), numbers.max())
    }

    /**
     * Auto-fit column widths in dp from the header and a bounded sample
     * of body rows, so a 10,000-row sheet never scans every cell to lay
     * out. Widths are clamped for a phone screen.
     */
    fun columnWidthsDp(rows: List<List<String>>, sampleRows: Int = 200): List<Int> {
        if (rows.isEmpty()) return emptyList()
        val width = rows.maxOf { it.size }
        val sample = rows.take(sampleRows + 1)
        return List(width) { column ->
            val longest = sample.maxOfOrNull {
                it.getOrElse(column) { "" }.length
            } ?: 0
            (longest * 7 + 24).coerceIn(64, 200)
        }
    }

    /** Parses Western and Arabic-Indic digits, thousands separators, %. */
    fun parseNumber(raw: String): Double? {
        if (raw.isBlank()) return null
        val normalized = buildString {
            for (ch in raw.trim()) {
                when (ch) {
                    in '٠'..'٩' -> append('0' + (ch - '٠'))
                    in '۰'..'۹' -> append('0' + (ch - '۰'))
                    '٫' -> append('.')
                    '٬', ',', ' ', '%' -> Unit
                    else -> append(ch)
                }
            }
        }
        return normalized.toDoubleOrNull()
    }

    /** Sortable key for yyyy-MM-dd / dd/MM/yyyy style dates. */
    fun parseDateKey(raw: String): Int? {
        val parts = raw.trim().split('-', '/', '.')
        if (parts.size != 3) return null
        val nums = parts.map { parseNumber(it)?.toInt() ?: return null }
        val (year, month, day) = when {
            nums[0] > 31 -> Triple(nums[0], nums[1], nums[2])
            nums[2] > 31 -> Triple(nums[2], nums[1], nums[0])
            else -> return null
        }
        if (month !in 1..12 || day !in 1..31) return null
        return year * 10000 + month * 100 + day
    }

    /** Compact number formatting for statistics (no trailing zeros). */
    fun formatNumber(value: Double): String =
        if (value == value.toLong().toDouble() && kotlin.math.abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            "%.2f".format(value).trimEnd('0').trimEnd('.')
        }

    /** Fraction (0..1) of letters that are Arabic in header + first rows. */
    fun arabicLetterRatio(rows: List<List<String>>, sampleRows: Int = 11): Double {
        var arabic = 0
        var letters = 0
        for (row in rows.take(sampleRows)) {
            for (cell in row) {
                for (ch in cell) {
                    if (ch.isLetter()) {
                        letters++
                        if (ch in '\u0600'..'\u06FF' || ch in '\uFB50'..'\uFDFF' ||
                            ch in '\uFE70'..'\uFEFF'
                        ) arabic++
                    }
                }
            }
        }
        return if (letters == 0) 0.0 else arabic.toDouble() / letters
    }

    /** True when the sheet content is majority Arabic (smart RTL). */
    fun isArabicSheet(rows: List<List<String>>): Boolean =
        arabicLetterRatio(rows) > 0.5

    /** Default pin: only when the first column is narrow enough. */
    fun defaultPinFirstColumn(firstColumnWidthDp: Int): Boolean =
        firstColumnWidthDp <= 140

    /** Pinned first column never eats more than 38% of a narrow screen. */
    fun pinnedColumnWidthDp(widthDp: Int, availableWidthDp: Int): Int {
        if (availableWidthDp <= 0) return widthDp
        val cap = (availableWidthDp * 0.38f).toInt().coerceAtLeast(64)
        return minOf(widthDp, cap)
    }

    /**
     * Columns that are fully numeric (every non-blank body cell parses
     * as a number, Arabic-Indic digits included), computed once per
     * sheet so the Sigma stats affordance only appears where it works.
     */
    fun numericColumns(rows: List<List<String>>): Set<Int> {
        if (rows.size <= 1) return emptySet()
        val width = rows.maxOf { it.size }
        return (0 until width).filter { column ->
            val values = rows.drop(1)
                .map { it.getOrElse(column) { "" }.trim() }
                .filter { it.isNotEmpty() }
            values.isNotEmpty() && values.all { parseNumber(it) != null }
        }.toSet()
    }

    private val ID_HEADER = Regex(
        "(?i)(^|[^a-z])(id|identifier|code|serial)([^a-z]|$)|المعرّف|المعرف|الكود|الرقم التسلسلي"
    )
    private val BOOLEAN_VALUES = setOf(
        "نعم", "لا", "true", "false", "yes", "no"
    )

    /**
     * Columns where a Sigma sum is actually meaningful (v5.1): numeric
     * columns minus date columns, identifier/ID columns, boolean 0/1
     * or نعم/لا columns, and percent columns. The M30s stress test
     * showed Σ offered on dates, IDs and 0/1 flags where a sum is
     * nonsense.
     */
    fun summableColumns(rows: List<List<String>>): Set<Int> {
        if (rows.size <= 1) return emptySet()
        val header = rows.first()
        return numericColumns(rows).filter { column ->
            val title = header.getOrElse(column) { "" }.trim()
            if (ID_HEADER.containsMatchIn(title)) return@filter false
            val values = rows.drop(1)
                .map { it.getOrElse(column) { "" }.trim() }
                .filter { it.isNotEmpty() }
            when {
                values.isEmpty() -> false
                // Date column (ISO dates from the XLSX formatter).
                values.all { parseDateKey(it) != null } -> false
                // Boolean 0/1 flag column.
                values.all { it == "0" || it == "1" } -> false
                // Percent column: summing percents misleads.
                values.all { it.endsWith("%") } -> false
                else -> true
            }
        }.toSet()
    }

    /** True when a sheet has no displayable rows at all (v5.1). */
    fun isEmptySheet(rows: List<List<String>>): Boolean =
        rows.isEmpty() || rows.all { row -> row.all { it.isBlank() } }

    /** True when [values] look like a boolean column (نعم/لا, TRUE/FALSE). */
    fun isBooleanColumn(values: List<String>): Boolean {
        val present = values.map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        return present.isNotEmpty() && present.all { it in BOOLEAN_VALUES }
    }

    /**
     * Quick-filter candidates: the first text column holding 2..12
     * distinct repeated values, or null. Returns column to values.
     * Only the first [sampleLimit] body rows are inspected (v4.2), so
     * opening a huge sheet never scans every row on the UI thread.
     */
    fun quickFilterColumn(
        rows: List<List<String>>,
        sampleLimit: Int = 1000
    ): Pair<Int, List<String>>? {
        if (rows.size < 3) return null
        val width = rows.maxOf { it.size }
        val sample = rows.drop(1).take(sampleLimit.coerceAtLeast(1))
        for (column in 0 until width) {
            val values = sample.map { it.getOrElse(column) { "" }.trim() }
                .filter { it.isNotEmpty() }
            if (values.isEmpty()) continue
            if (values.all { parseNumber(it) != null }) continue
            val distinct = values.distinct()
            if (distinct.size in 2..12 && values.size > distinct.size) {
                return column to distinct
            }
        }
        return null
    }

    /** Rows whose [column] equals [value] (quick filter), header excluded. */
    fun filterByValue(
        rows: List<List<String>>,
        column: Int,
        value: String
    ): List<List<String>> =
        rows.drop(1).filter { it.getOrElse(column) { "" }.trim() == value }

    /** Vertical record text: one "header: value" pair per line. */
    fun recordText(header: List<String>, row: List<String>): String {
        val width = maxOf(header.size, row.size)
        return (0 until width).joinToString("\n") { column ->
            val name = header.getOrElse(column) { "" }.ifBlank { (column + 1).toString() }
            "$name: ${row.getOrElse(column) { "" }}"
        }
    }
}
