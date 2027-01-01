package app.waraq.reader.core.search

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** One indexed document hit: where it is and the matching snippet. */
data class SearchHit(
    val uri: String,
    val title: String,
    val page: Int,
    val snippet: String
)

/**
 * Local full-text index over extracted document text, backed by SQLite
 * FTS4 (unicode61 tokenizer, Arabic-friendly). Documents are indexed
 * when opened; search is instant and fully offline.
 */
class SearchIndex(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS doc_fts USING fts4(
                uri, title, page, body,
                tokenize=unicode61
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS doc_fts")
        onCreate(db)
    }

    /** Indexes (or re-indexes) one document's extracted text by page/chapter. */
    fun indexDocument(uri: String, title: String, pages: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE, "uri = ?", arrayOf(uri))
            pages.forEachIndexed { index, text ->
                if (text.isBlank()) return@forEachIndexed
                val values = ContentValues().apply {
                    put("uri", uri)
                    put("title", title)
                    put("page", index + 1)
                    put("body", text.take(MAX_PAGE_CHARS))
                }
                db.insert(TABLE, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Prefix search over the index. User input is sanitized into quoted
     * FTS terms so punctuation can never break the query.
     */
    fun search(
        query: String,
        limit: Int = 30,
        uriFilter: String? = null
    ): List<SearchHit> {
        val match = ftsQuery(query) ?: return emptyList()
        val hits = mutableListOf<SearchHit>()
        readableDatabase.query(
            TABLE,
            arrayOf("uri", "title", "page", "snippet(doc_fts, '«', '»', '…', 3, 18)"),
            if (uriFilter == null) "doc_fts MATCH ?" else "doc_fts MATCH ? AND uri = ?",
            if (uriFilter == null) arrayOf(match) else arrayOf(match, uriFilter),
            null,
            null,
            null,
            limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                hits += SearchHit(
                    uri = cursor.getString(0).orEmpty(),
                    title = cursor.getString(1).orEmpty(),
                    page = cursor.getInt(2),
                    snippet = cursor.getString(3).orEmpty()
                )
            }
        }
        return hits
    }

    companion object {
        private const val DATABASE_NAME = "waraq_search.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE = "doc_fts"
        private const val MAX_PAGE_CHARS = 60_000

        /** Builds a safe FTS4 MATCH expression, or null for empty input. */
        fun ftsQuery(raw: String): String? {
            val terms = raw.trim()
                .split(Regex("\\s+"))
                .map { it.filter { ch -> ch.isLetterOrDigit() } }
                .filter { it.length >= 2 }
            if (terms.isEmpty()) return null
            return terms.joinToString(" ") { "\"$it\"*" }
        }
    }
}
