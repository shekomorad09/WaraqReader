package app.waraq.reader.feature_tables.ocr

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Languages the table scanner can read once their packs are present. */
enum class OcrLanguage(val code: String, val packBytes: Long) {
    ARABIC("ara", 1_432_056L),
    ENGLISH("eng", 4_113_088L),
    BOTH("ara+eng", 1_432_056L + 4_113_088L);

    val requiredPacks: List<String>
        get() = when (this) {
            ARABIC -> listOf("ara")
            ENGLISH -> listOf("eng")
            BOTH -> listOf("ara", "eng")
        }
}

/** Explicit pack lifecycle — the UI never guesses. */
sealed interface OcrPackState {
    data object Missing : OcrPackState
    data class Downloading(val fraction: Float) : OcrPackState
    data object Ready : OcrPackState
    data class Failed(val reason: String) : OcrPackState
}

/**
 * Pure state machine for the optional OCR language packs. The packs are
 * downloaded once (ara_fast / eng_fast from the official tessdata_fast
 * repository) and kept in app-private storage, so the base APK stays
 * under 25 MB and scanning is fully offline afterwards.
 */
object ArabicOcrPackLogic {
    /** Official fast-model repository (Apache-2.0 traineddata). */
    fun packUrl(code: String): String =
        "https://github.com/tesseract-ocr/tessdata_fast/raw/main/$code.traineddata"

    /** A pack file counts as installed only at a sane size. */
    fun isInstalled(sizeBytes: Long, expectedBytes: Long): Boolean =
        sizeBytes > expectedBytes / 2 && sizeBytes < expectedBytes * 2

    fun stateFor(
        installedCodes: Set<String>,
        language: OcrLanguage,
        downloadingFraction: Float? = null,
        failure: String? = null
    ): OcrPackState = when {
        language.requiredPacks.all { it in installedCodes } -> OcrPackState.Ready
        downloadingFraction != null ->
            OcrPackState.Downloading(downloadingFraction.coerceIn(0f, 1f))
        failure != null -> OcrPackState.Failed(failure)
        else -> OcrPackState.Missing
    }

    /** Next state after a download attempt finishes. */
    fun afterDownload(success: Boolean, installedCodes: Set<String>, language: OcrLanguage): OcrPackState =
        if (success) {
            stateFor(installedCodes, language)
        } else {
            OcrPackState.Failed("download")
        }

    fun missingPacks(installedCodes: Set<String>, language: OcrLanguage): List<String> =
        language.requiredPacks.filterNot { it in installedCodes }
}

/** Files + one-time download for the tessdata packs. */
class ArabicOcrPackStore(context: Context) {
    private val tessDir = File(context.filesDir, "tesseract")
    private val dataDir = File(tessDir, "tessdata")

    /** Directory passed to TessBaseAPI.init (contains tessdata/). */
    fun dataPath(): String {
        dataDir.mkdirs()
        return tessDir.absolutePath
    }

    fun packFile(code: String): File = File(dataDir, "$code.traineddata")

    fun installedCodes(): Set<String> = listOf("ara", "eng").filter { code ->
        val expected = if (code == "ara") 1_432_056L else 4_113_088L
        val file = packFile(code)
        file.isFile && ArabicOcrPackLogic.isInstalled(file.length(), expected)
    }.toSet()

    fun state(language: OcrLanguage): OcrPackState =
        ArabicOcrPackLogic.stateFor(installedCodes(), language)

    /**
     * Downloads every missing pack for [language]. Blocking; call on IO.
     * Writes to a temp file first so a cut connection never leaves a
     * half pack that looks installed.
     */
    fun download(language: OcrLanguage, onProgress: (Float) -> Unit): Boolean {
        dataDir.mkdirs()
        val missing = ArabicOcrPackLogic.missingPacks(installedCodes(), language)
        if (missing.isEmpty()) return true
        val totalBytes = missing.sumOf {
            if (it == "ara") 1_432_056L else 4_113_088L
        }.coerceAtLeast(1L)
        var doneBytes = 0L
        for (code in missing) {
            val ok = downloadOne(code) { read ->
                onProgress(((doneBytes + read).toFloat() / totalBytes).coerceIn(0f, 1f))
            }
            if (!ok) return false
            doneBytes += if (code == "ara") 1_432_056L else 4_113_088L
        }
        onProgress(1f)
        return state(language) == OcrPackState.Ready
    }

    private fun downloadOne(code: String, onRead: (Long) -> Unit): Boolean {
        val temp = File(dataDir, "$code.traineddata.part")
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(ArabicOcrPackLogic.packUrl(code))
                .openConnection() as HttpURLConnection
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = true
            if (connection.responseCode !in 200..299) return false
            var read = 0L
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        read += count
                        onRead(read)
                    }
                }
            }
            val expected = if (code == "ara") 1_432_056L else 4_113_088L
            if (!ArabicOcrPackLogic.isInstalled(temp.length(), expected)) {
                temp.delete()
                return false
            }
            val target = packFile(code)
            if (target.exists()) target.delete()
            temp.renameTo(target)
        } catch (e: Exception) {
            // Explicit failure state in the UI (retry button), never silent:
            // the caller turns false into OcrPackState.Failed.
            temp.delete()
            false
        } finally {
            connection?.disconnect()
        }
    }
}
