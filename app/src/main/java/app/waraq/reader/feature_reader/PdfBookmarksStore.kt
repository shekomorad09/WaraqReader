package app.waraq.reader.feature_reader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One PDF bookmark: page (0-based), optional label, creation time. */
data class PdfBookmark(
    val uri: String,
    val pageIndex: Int,
    val label: String = "",
    val createdAt: Long = 0L
)

/** Pure bookmark logic, unit-tested without Android. */
object PdfBookmarksLogic {

    /** Bookmarks of one file only, ascending by page. */
    fun forUri(all: List<PdfBookmark>, uri: String): List<PdfBookmark> =
        all.filter { it.uri == uri }.sortedBy { it.pageIndex }

    fun isBookmarked(all: List<PdfBookmark>, uri: String, pageIndex: Int): Boolean =
        all.any { it.uri == uri && it.pageIndex == pageIndex }

    /** Adds the page when absent, removes it when present. */
    fun toggle(
        all: List<PdfBookmark>,
        uri: String,
        pageIndex: Int,
        now: Long = System.currentTimeMillis()
    ): List<PdfBookmark> =
        if (isBookmarked(all, uri, pageIndex)) {
            all.filterNot { it.uri == uri && it.pageIndex == pageIndex }
        } else {
            all + PdfBookmark(uri = uri, pageIndex = pageIndex, createdAt = now)
        }

    fun remove(all: List<PdfBookmark>, uri: String, pageIndex: Int): List<PdfBookmark> =
        all.filterNot { it.uri == uri && it.pageIndex == pageIndex }
}

/**
 * Local-only PDF bookmarks in SharedPreferences as JSON, keyed by the
 * document uri so two files never share bookmarks. No permission needed.
 */
class PdfBookmarksStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadAll(): List<PdfBookmark> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        PdfBookmark(
                            uri = obj.getString("uri"),
                            pageIndex = obj.optInt("pageIndex"),
                            label = obj.optString("label"),
                            createdAt = obj.optLong("createdAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun forUri(uri: String): List<PdfBookmark> =
        PdfBookmarksLogic.forUri(loadAll(), uri)

    /** Toggles and persists; returns this file's bookmarks afterwards. */
    fun toggle(uri: String, pageIndex: Int): List<PdfBookmark> {
        val updated = PdfBookmarksLogic.toggle(loadAll(), uri, pageIndex)
        save(updated)
        return PdfBookmarksLogic.forUri(updated, uri)
    }

    fun remove(uri: String, pageIndex: Int): List<PdfBookmark> {
        val updated = PdfBookmarksLogic.remove(loadAll(), uri, pageIndex)
        save(updated)
        return PdfBookmarksLogic.forUri(updated, uri)
    }

    private fun save(items: List<PdfBookmark>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("uri", item.uri)
                    .put("pageIndex", item.pageIndex)
                    .put("label", item.label)
                    .put("createdAt", item.createdAt)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "pdf_bookmarks"
        const val KEY = "items"
    }
}
