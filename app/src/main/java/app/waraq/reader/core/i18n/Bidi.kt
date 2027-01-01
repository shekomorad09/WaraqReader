package app.waraq.reader.core.i18n

/**
 * Bidi isolation helpers (v5.1).
 *
 * A Latin file name inside an Arabic (RTL) line used to flip:
 * "02_workbook_multisheet_stress.xlsx" rendered as
 * "workbook_multisheet_stress.xlsx_02" on the Galaxy M30s. Wrapping the
 * name in a First-Strong Isolate (U+2068 … U+2069) makes the name one
 * unbreakable directional unit: the first strong character inside
 * decides its direction, the surrounding Arabic text cannot reorder it.
 */
object Bidi {

    const val FSI = "\u2068" // FIRST STRONG ISOLATE
    const val PDI = "\u2069" // POP DIRECTIONAL ISOLATE
    const val LRI = "\u2066" // LEFT-TO-RIGHT ISOLATE

    /** Wraps [text] in a first-strong isolate; blank text stays blank. */
    fun isolate(text: String): String =
        if (text.isBlank() || text.startsWith(FSI)) text else FSI + text + PDI

    /** Removes isolate controls (for quotes/search text copied out). */
    fun stripIsolates(text: String): String =
        text.replace(FSI, "").replace(PDI, "").replace(LRI, "")

    private val latinRun = Regex(
        "[A-Za-z][A-Za-z0-9]*(?:[ .,;:!?()'\"\\-/][A-Za-z0-9]+)*[.!?]?"
    )

    /**
     * In a line that mixes Arabic with an English sentence, the final
     * '.' of the English sentence used to jump to the far edge of the
     * RTL line. Isolating each Latin run keeps its trailing punctuation
     * attached to the run. Lines without Arabic are returned unchanged.
     */
    fun isolateLatinRuns(text: String): String {
        if (text.none { it in '\u0600'..'\u06FF' }) return text
        return latinRun.replace(text) { match ->
            // Single Latin letters (a variable, a grade) need no isolate.
            if (match.value.length < 2) match.value
            else FSI + match.value + PDI
        }
    }
}
