package app.waraq.reader.core.file_router

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import app.waraq.reader.R
import org.json.JSONArray
import org.json.JSONObject

enum class DocKind(@StringRes val labelRes: Int) {
    PDF(R.string.kind_pdf),
    DOCX(R.string.kind_doc),
    LEGACY_DOC(R.string.kind_doc),
    XLSX(R.string.kind_sheet),
    LEGACY_XLS(R.string.kind_sheet),
    CSV(R.string.kind_sheet),
    PPTX(R.string.kind_slides),
    LEGACY_PPT(R.string.kind_slides),
    EPUB(R.string.kind_book),
    TEXT(R.string.kind_text),
    MARKDOWN(R.string.kind_text),
    RTF(R.string.kind_doc),
    HTML(R.string.kind_web),
    UNKNOWN(R.string.kind_unknown);

    val isSheet: Boolean get() = this == XLSX || this == LEGACY_XLS || this == CSV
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
        "epub", "txt", "html", "htm", "md", "rtf"
    )

    val supportedMimeTypes: Set<String> = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/csv",
        "text/comma-separated-values",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/epub+zip",
        "text/plain",
        "text/html",
        "text/markdown",
        "application/rtf",
        "text/rtf"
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
            "text/csv", "text/comma-separated-values" -> DocKind.CSV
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
    val openedAt: Long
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
                            openedAt = obj.optLong("openedAt")
                        )
                    )
                }
            }.sortedByDescending { it.openedAt }
        }.getOrDefault(emptyList())
    }

    fun record(file: RecentFile): List<RecentFile> {
        val updated = (listOf(file) + load().filterNot { it.uri == file.uri }).take(MAX_ITEMS)
        val array = JSONArray()
        updated.forEach { item ->
            array.put(
                JSONObject()
                    .put("uri", item.uri)
                    .put("name", item.name)
                    .put("kind", item.kind.name)
                    .put("openedAt", item.openedAt)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
        return updated
    }

    private companion object {
        const val PREFS = "recent_files"
        const val KEY = "items"
        const val MAX_ITEMS = 40
    }
}

/** Keeps read access to a SAF / VIEW uri across restarts when allowed. */
fun Context.takeReadPermission(uri: Uri) {
    runCatching {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }
}
