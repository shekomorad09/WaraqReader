package app.waraq.reader.core.encoding

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Detects the encoding of text-like files so Arabic never renders as boxes
 * or mojibake: BOM first (UTF-8 / UTF-16LE / UTF-16BE), then strict UTF-8
 * validation, then legacy Arabic fallbacks Windows-1256, then ISO-8859-6.
 */
object EncodingDetector {

    data class Decoded(val text: String, val charsetName: String)

    fun decode(bytes: ByteArray): Decoded {
        if (bytes.isEmpty()) return Decoded("", StandardCharsets.UTF_8.name())

        // 1. Byte order marks.
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return Decoded(
                String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8),
                StandardCharsets.UTF_8.name()
            )
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return Decoded(
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE),
                StandardCharsets.UTF_16LE.name()
            )
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return Decoded(
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE),
                StandardCharsets.UTF_16BE.name()
            )
        }

        // 2. BOM-less UTF-16 heuristic: NUL bytes concentrated on one side,
        //    typical of Arabic/ASCII text saved as UTF-16 without a BOM.
        detectBomlessUtf16(bytes)?.let { charset ->
            return Decoded(String(bytes, charset), charset.name())
        }

        // 3. Strict UTF-8 validation.
        decodeStrictUtf8(bytes)?.let { return Decoded(it, StandardCharsets.UTF_8.name()) }

        // 4. Legacy Arabic encodings.
        val windows1256 = runCatching { Charset.forName("windows-1256") }.getOrNull()
        if (windows1256 != null) {
            val text = String(bytes, windows1256)
            if (looksLikeArabic(text)) return Decoded(text, windows1256.name())
        }
        val iso88596 = runCatching { Charset.forName("ISO-8859-6") }.getOrNull()
        if (iso88596 != null) {
            return Decoded(String(bytes, iso88596), iso88596.name())
        }
        return Decoded(String(bytes, StandardCharsets.UTF_8), StandardCharsets.UTF_8.name())
    }

    fun decodeStrictUtf8(bytes: ByteArray): String? = try {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        // Not valid UTF-8: caller falls through to Windows-1256 / ISO-8859-6.
        null
    }

    private fun detectBomlessUtf16(bytes: ByteArray): Charset? {
        if (bytes.size < 8) return null
        val sample = minOf(bytes.size, 512)
        var evenNuls = 0
        var oddNuls = 0
        var pairs = 0
        var i = 0
        while (i + 1 < sample) {
            if (bytes[i] == 0.toByte()) evenNuls++
            if (bytes[i + 1] == 0.toByte()) oddNuls++
            pairs++
            i += 2
        }
        if (pairs == 0) return null
        // Arabic code points are U+0600..U+06FF: in UTF-16LE the high byte
        // (odd position) is 0x06, in UTF-16BE the low byte may be anything
        // but the even byte is 0x06. ASCII gives a NUL on the high side.
        val oddHighArabic = countHighBytes(bytes, sample, odd = true)
        val evenHighArabic = countHighBytes(bytes, sample, odd = false)
        return when {
            oddNuls > pairs / 4 && evenNuls == 0 -> StandardCharsets.UTF_16LE
            evenNuls > pairs / 4 && oddNuls == 0 -> StandardCharsets.UTF_16BE
            oddHighArabic > pairs / 3 && evenHighArabic == 0 -> StandardCharsets.UTF_16LE
            evenHighArabic > pairs / 3 && oddHighArabic == 0 -> StandardCharsets.UTF_16BE
            else -> null
        }
    }

    private fun countHighBytes(bytes: ByteArray, sample: Int, odd: Boolean): Int {
        var count = 0
        var i = if (odd) 1 else 0
        while (i < sample) {
            if (bytes[i] == 0x06.toByte()) count++
            i += 2
        }
        return count
    }

    private fun looksLikeArabic(text: String): Boolean =
        text.any { it in '\u0600'..'\u06FF' }
}
