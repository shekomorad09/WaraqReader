package app.waraq.reader.feature_reader

import java.nio.charset.Charset

/** Minimal RTF text extraction: control words out, \'xx and \uN decoded. */
object RtfParser {
    fun extractText(bytes: ByteArray): String {
        val source = String(bytes, Charsets.ISO_8859_1)
        val out = StringBuilder()
        val windows1256 = runCatching { Charset.forName("windows-1256") }.getOrNull()
        var i = 0
        var skipGroupDepth = -1
        var depth = 0
        while (i < source.length) {
            val ch = source[i]
            when {
                ch == '{' -> { depth++; i++ }
                ch == '}' -> {
                    if (skipGroupDepth == depth) skipGroupDepth = -1
                    depth--; i++
                }
                ch == '\\' && i + 1 < source.length -> {
                    val next = source[i + 1]
                    when {
                        next == '\'' && i + 3 < source.length -> {
                            val hex = source.substring(i + 2, i + 4).toIntOrNull(16)
                            if (hex != null && skipGroupDepth < 0) {
                                val byte = hex.toByte()
                                out.append(
                                    if (windows1256 != null) String(byteArrayOf(byte), windows1256)
                                    else byte.toInt().toChar()
                                )
                            }
                            i += 4
                        }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < source.length && source[j].isLetter()) j++
                            val word = source.substring(i + 1, j)
                            var k = j
                            if (k < source.length && (source[k] == '-' || source[k].isDigit())) {
                                k++
                                while (k < source.length && source[k].isDigit()) k++
                            }
                            val arg = source.substring(j, k).toIntOrNull()
                            if (word in setOf("fonttbl", "colortbl", "stylesheet", "info", "pict")) {
                                skipGroupDepth = depth
                            }
                            if (skipGroupDepth < 0) {
                                when (word) {
                                    "par", "line" -> out.append('\n')
                                    "tab" -> out.append('\t')
                                    "u" -> arg?.let {
                                        out.append((if (it < 0) it + 65536 else it).toChar())
                                    }
                                }
                            }
                            i = when {
                                // \uN is followed by one fallback character (usually '?')
                                word == "u" && k < source.length &&
                                    source[k] !in "\\{}" -> k + 1
                                k < source.length && source[k] == ' ' -> k + 1
                                else -> k
                            }
                        }
                        else -> {
                            if (skipGroupDepth < 0 && next in "\\{}") out.append(next)
                            i += 2
                        }
                    }
                }
                ch == '\r' || ch == '\n' -> i++
                else -> {
                    if (skipGroupDepth < 0) out.append(ch)
                    i++
                }
            }
        }
        return out.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }
}

/** Tag-stripping for HTML quote/share text; display uses a safe WebView. */
object HtmlText {
    fun extract(html: String): String {
        val withoutScripts = html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|h1|h2|h3|h4|li|tr|blockquote)>"), "\n\n")
        val stripped = withoutScripts.replace(Regex("<[^>]+>"), " ")
        return decodeEntities(stripped)
            .replace(Regex("[ \\t]+"), " ")
            .lines().map { it.trim() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun decodeEntities(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace(Regex("&#(\\d+);")) { match ->
            match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
        }
        .replace("&amp;", "&")
}

/**
 * Best-effort readable-text extraction from legacy OLE2 Office files
 * (.doc/.xls/.ppt): scans for UTF-16LE and Windows-1256 text runs and
 * keeps the plausible ones, so old Arabic documents still show their words.
 */
object LegacyOfficeExtractor {

    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    fun isOle2(bytes: ByteArray): Boolean =
        bytes.size >= OLE2_MAGIC.size &&
            OLE2_MAGIC.indices.all { bytes[it] == OLE2_MAGIC[it] }

    fun extractReadableText(bytes: ByteArray): String {
        val runs = LinkedHashSet<String>()
        runs += utf16Runs(bytes)
        runs += singleByteRuns(bytes)
        return runs
            .map { it.trim() }
            .filter { it.length >= 4 && letterRatio(it) > 0.55 }
            .joinToString("\n")
            .trim()
    }

    private fun utf16Runs(bytes: ByteArray): List<String> {
        val runs = mutableListOf<String>()
        var i = 0
        while (i + 1 < bytes.size) {
            val start = i
            val builder = StringBuilder()
            while (i + 1 < bytes.size) {
                val code = (bytes[i].toInt() and 0xFF) or ((bytes[i + 1].toInt() and 0xFF) shl 8)
                val ch = code.toChar()
                if (isReadable(ch)) {
                    builder.append(ch)
                    i += 2
                } else break
            }
            if (builder.length >= 4) {
                runs += builder.toString()
            } else {
                i = start + 1
            }
        }
        return runs
    }

    private fun singleByteRuns(bytes: ByteArray): List<String> {
        val charset = runCatching { Charset.forName("windows-1256") }.getOrNull()
            ?: return emptyList()
        val runs = mutableListOf<String>()
        var start = -1
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            val plausible = b in 0x20..0x7E || b >= 0xC0 || b == 0x0A || b == 0x0D || b == 0x09
            if (plausible) {
                if (start < 0) start = i
            } else {
                if (start >= 0 && i - start >= 6) {
                    runs += String(bytes, start, i - start, charset)
                }
                start = -1
            }
        }
        if (start >= 0 && bytes.size - start >= 6) {
            runs += String(bytes, start, bytes.size - start, charset)
        }
        return runs
    }

    private fun isReadable(ch: Char): Boolean =
        ch == '\n' || ch == '\r' || ch == '\t' ||
            (ch in ' '..'~') ||
            ch in '\u0600'..'\u06FF' ||
            ch in '\uFB50'..'\uFDFF' ||
            ch in '\uFE70'..'\uFEFF'

    private fun letterRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        val letters = text.count { it.isLetter() || it.isWhitespace() }
        return letters.toDouble() / text.length
    }
}
