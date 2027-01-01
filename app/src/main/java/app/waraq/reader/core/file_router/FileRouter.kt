package app.waraq.reader.core.file_router

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import app.waraq.reader.R
import app.waraq.reader.core.resume.takePersistableReadPermission
import org.json.JSONArray
import org.json.JSONObject

enum class DocKind(@StringRes val labelRes: Int) {
    PDF(R.string.kind_pdf),
    DOCX(R.string.kind_doc),
    LEGACY_DOC(R.string.kind_doc),
    XLSX(R.string.kind_sheet),
    LEGACY_XLS(R.string.kind_sheet),
    CSV(R.string.kind_sheet),
    TSV(R.string.kind_tsv),
    PPTX(R.string.kind_slides),
    LEGACY_PPT(R.string.kind_slides),
    EPUB(R.string.kind_book),
    TEXT(R.string.kind_text),
    MARKDOWN(R.string.kind_text),
    RTF(R.string.kind_doc),
    HTML(R.string.kind_web),
    UNKNOWN(R.string.kind_unknown);

    val isSheet: Boolean get() = this == XLSX || this == LEGACY_XLS || this == CSV || this == TSV
    val isPresentation: Boolean get() = this == PPTX || this == LEGACY_PPT
    val isDocument: Boolean get() = this == PDF || this == DOCX || this == LEGACY_DOC || this == TEXT || this == MARKDOWN || this == RTF || this == HTML
    val isBook: Boolean get() = this == EPUB
    val isLegacyOffice: Boolean get() = this == LEGACY_DOC || this == LEGACY_XLS || this == LEGACY_PPT
}

/**
 * Routes an incoming file (from a file manager VIEW intent or from SAF) to
 * the right reader by extension first, then by MIME type, so files reported
 * as application/octet-stream still open correctly.
 */
object FileRouter {

    val supportedExtensions: Set<String> = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "csv", "ppt", "pptx",
        "epub", "txt", "html", "htm", "md", "rtf", "tsv"
    )

    val supportedMimeTypes: Set<String> = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/csv",
        "text/comma-separated-values",
        "application/csv",
        "text/x-csv",
        "application/x-csv",
        "text/tsv",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/epub+zip",
        "text/plain",
        "text/html",
        "text/markdown",
        "application/rtf",
        "text/rtf",
        "text/tab-separated-values"
    )

    /**
     * MIME types handed to the SAF document picker (v5.1). Android 9 /
     * Samsung Files reports CSV files under several legacy types
     * (text/comma-separated-values, application/csv, text/x-csv,
     * application/x-csv, text/tsv) and greys the file out when the
     * reported type is missing here — the M30s stress test proved it.
     * application/octet-stream stays as the safe fallback; the real
     * type is always decided by MagicBytesDetector after picking.
     */
    val pickerMimeTypes: Array<String> = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/csv",
        "text/comma-separated-values",
        "application/csv",
        "text/x-csv",
        "application/x-csv",
        "text/tsv",
        "text/tab-separated-values",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/epub+zip",
        "text/plain",
        "text/html",
        "text/markdown",
        "application/rtf",
        "text/rtf",
        "application/octet-stream"
    )

    fun extensionOf(name: String?): String =
        name?.substringAfterLast('.', "")?.lowercase()?.trim().orEmpty()

    fun kindFor(name: String?, mimeType: String?): DocKind {
        when (extensionOf(name)) {
            "pdf" -> return DocKind.PDF
            "docx" -> return DocKind.DOCX
            "doc" -> return DocKind.LEGACY_DOC
            "xlsx" -> return DocKind.XLSX
            "xls" -> return DocKind.LEGACY_XLS
            "csv" -> return DocKind.CSV
            "tsv" -> return DocKind.TSV
            "pptx" -> return DocKind.PPTX
            "ppt" -> return DocKind.LEGACY_PPT
            "epub" -> return DocKind.EPUB
            "txt" -> return DocKind.TEXT
            "md" -> return DocKind.MARKDOWN
            "rtf" -> return DocKind.RTF
            "html", "htm" -> return DocKind.HTML
        }
        return when (mimeType?.lowercase()?.substringBefore(';')?.trim()) {
            "application/pdf" -> DocKind.PDF
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> DocKind.DOCX
            "application/msword" -> DocKind.LEGACY_DOC
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> DocKind.XLSX
            "application/vnd.ms-excel" -> DocKind.LEGACY_XLS
            "text/csv", "text/comma-separated-values", "application/csv",
            "text/x-csv", "application/x-csv" -> DocKind.CSV
            "text/tsv", "text/tab-separated-values" -> DocKind.TSV
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> DocKind.PPTX
            "application/vnd.ms-powerpoint" -> DocKind.LEGACY_PPT
            "application/epub+zip" -> DocKind.EPUB
            "text/plain" -> DocKind.TEXT
            "text/markdown" -> DocKind.MARKDOWN
            "application/rtf", "text/rtf" -> DocKind.RTF
            "text/html" -> DocKind.HTML
            else -> DocKind.UNKNOWN
        }
    }

    fun isSupported(name: String?, mimeType: String?): Boolean =
        kindFor(name, mimeType) != DocKind.UNKNOWN

    fun displayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (index >= 0) cursor.getString(index)?.let { return it }
                        }
                    }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: uri.toString()
    }

    fun mimeTypeOf(context: Context, uri: Uri): String? =
        runCatching { context.contentResolver.getType(uri) }.getOrNull()
}

data class RecentFile(
    val uri: String,
    val name: String,
    val kind: DocKind,
    val openedAt: Long,
    /** Last page read (0-based) and total pages, for continue-reading. */
    val lastPage: Int = 0,
    val totalPages: Int = 0,
    /** Local mirror copy file name in recent_cache, when the URI grant
     *  could not be persisted (v3 resume fallback). */
    val cacheName: String? = null,
    /** Deep resume: zoom scale and vertical pan offset on the last page. */
    val lastScale: Float = 1f,
    val lastOffsetY: Float = 0f,
    /** File size in bytes when known (0 = unknown), for size sorting. */
    val sizeBytes: Long = 0L,
    /** Pinned to the top of the library (v5.0). */
    val pinned: Boolean = false
)

/** Local-only recent files list, persisted in SharedPreferences as JSON. */
class RecentFilesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<RecentFile> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        RecentFile(
                            uri = obj.getString("uri"),
                            name = obj.getString("name"),
                            kind = runCatching { DocKind.valueOf(obj.getString("kind")) }
                                .getOrDefault(DocKind.UNKNOWN),
                            openedAt = obj.optLong("openedAt"),
                            lastPage = obj.optInt("lastPage"),
                            totalPages = obj.optInt("totalPages"),
                            cacheName = obj.optString("cacheName").takeIf { it.isNotBlank() },
                            lastScale = obj.optDouble("lastScale", 1.0).toFloat(),
                            lastOffsetY = obj.optDouble("lastOffsetY", 0.0).toFloat(),
                            sizeBytes = obj.optLong("sizeBytes"),
                            pinned = obj.optBoolean("pinned")
                        )
                    )
                }
            }.sortedByDescending { it.openedAt }
        }.getOrDefault(emptyList())
    }

    fun record(file: RecentFile): List<RecentFile> {
        val previous = load().firstOrNull { it.uri == file.uri }
        val merged = if (previous != null) {
            file.copy(
                lastPage = if (file.lastPage == 0) previous.lastPage else file.lastPage,
                totalPages = if (file.totalPages == 0) previous.totalPages else file.totalPages,
                cacheName = file.cacheName ?: previous.cacheName,
                lastScale = if (file.lastScale == 1f) previous.lastScale else file.lastScale,
                lastOffsetY = if (file.lastOffsetY == 0f) previous.lastOffsetY else file.lastOffsetY,
                sizeBytes = if (file.sizeBytes == 0L) previous.sizeBytes else file.sizeBytes,
                pinned = previous.pinned
            )
        } else {
            file
        }
        val updated = (listOf(merged) + load().filterNot { it.uri == file.uri }).take(MAX_ITEMS)
        save(updated)
        return updated
    }

    /** Persists the last read page so continue-reading can resume. */
    fun updateProgress(uri: String, lastPage: Int, totalPages: Int): List<RecentFile> {
        val current = load()
        val target = current.firstOrNull { it.uri == uri } ?: return current
        return record(
            target.copy(
                lastPage = lastPage,
                totalPages = totalPages,
                openedAt = System.currentTimeMillis()
            )
        )
    }

    /** Deep resume: page + zoom scale + vertical offset for one file. */
    fun updateDeepProgress(
        uri: String,
        lastPage: Int,
        totalPages: Int,
        scale: Float,
        offsetY: Float
    ): List<RecentFile> {
        val current = load()
        val target = current.firstOrNull { it.uri == uri } ?: return current
        return record(
            target.copy(
                lastPage = lastPage,
                totalPages = totalPages,
                lastScale = scale,
                lastOffsetY = offsetY,
                openedAt = System.currentTimeMillis()
            )
        )
    }

    /** Re-links a recent entry to a newly picked URI for the same file. */
    fun relink(oldUri: String, newUri: String, cacheName: String?): List<RecentFile> {
        val current = load()
        val target = current.firstOrNull { it.uri == oldUri } ?: return current
        val withoutOld = current.filterNot { it.uri == oldUri || it.uri == newUri }
        val relinked = target.copy(
            uri = newUri,
            cacheName = cacheName ?: target.cacheName,
            openedAt = System.currentTimeMillis()
        )
        val updated = (listOf(relinked) + withoutOld).take(MAX_ITEMS)
        save(updated)
        return updated
    }

    /** Pins/unpins one recent; pinned entries sort first in the library. */
    fun togglePin(uri: String): List<RecentFile> {
        val updated = load().map {
            if (it.uri == uri) it.copy(pinned = !it.pinned) else it
        }
        save(updated)
        return updated
    }

    /**
     * Removes one recent record. Returns the updated list and the removed
     * entry (so the caller can delete its mirror copy); the user's
     * original file is never touched.
     */
    fun remove(uri: String): Pair<List<RecentFile>, RecentFile?> {
        val current = load()
        val removed = current.firstOrNull { it.uri == uri }
        val updated = current.filterNot { it.uri == uri }
        save(updated)
        return updated to removed
    }

    private fun save(items: List<RecentFile>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("uri", item.uri)
                    .put("name", item.name)
                    .put("kind", item.kind.name)
                    .put("openedAt", item.openedAt)
                    .put("lastPage", item.lastPage)
                    .put("totalPages", item.totalPages)
                    .put("cacheName", item.cacheName ?: "")
                    .put("lastScale", item.lastScale.toDouble())
                    .put("lastOffsetY", item.lastOffsetY.toDouble())
                    .put("sizeBytes", item.sizeBytes)
                    .put("pinned", item.pinned)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "recent_files"
        const val KEY = "items"
        const val MAX_ITEMS = 40
    }
}

/** Keeps read access to a SAF / VIEW uri across restarts when allowed. */
fun Context.takeReadPermission(uri: Uri): Boolean =
    takePersistableReadPermission(uri)
