package app.waraq.reader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.core.resume.RecentCacheStore
import app.waraq.reader.core.search.SearchIndex
import app.waraq.reader.core.theme.WaraqTheme
import app.waraq.reader.feature_library.LibraryLogic
import app.waraq.reader.feature_library.LibrarySort
import app.waraq.reader.feature_reader.PdfBookmark
import app.waraq.reader.feature_reader.PdfBookmarksLogic
import app.waraq.reader.feature_reader.epub.EpubParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** v5.0: bookmarks, library logic, cache, search scope, EPUB TOC, TalkBack. */
class PdfBookmarksLogicTest {

    @Test
    fun toggleAddsRemovesAndSortsAscending() {
        var all = emptyList<PdfBookmark>()
        all = PdfBookmarksLogic.toggle(all, "uri-a", 9, now = 3)
        all = PdfBookmarksLogic.toggle(all, "uri-a", 2, now = 1)
        all = PdfBookmarksLogic.toggle(all, "uri-a", 5, now = 2)
        assertEquals(
            listOf(2, 5, 9),
            PdfBookmarksLogic.forUri(all, "uri-a").map { it.pageIndex }
        )
        assertTrue(PdfBookmarksLogic.isBookmarked(all, "uri-a", 5))
        all = PdfBookmarksLogic.toggle(all, "uri-a", 5)
        assertEquals(
            listOf(2, 9),
            PdfBookmarksLogic.forUri(all, "uri-a").map { it.pageIndex }
        )
        all = PdfBookmarksLogic.remove(all, "uri-a", 2)
        assertEquals(
            listOf(9),
            PdfBookmarksLogic.forUri(all, "uri-a").map { it.pageIndex }
        )
    }

    @Test
    fun bookmarksAreIsolatedBetweenFiles() {
        var all = emptyList<PdfBookmark>()
        all = PdfBookmarksLogic.toggle(all, "uri-a", 4)
        all = PdfBookmarksLogic.toggle(all, "uri-b", 4)
        all = PdfBookmarksLogic.toggle(all, "uri-b", 7)
        assertEquals(1, PdfBookmarksLogic.forUri(all, "uri-a").size)
        assertEquals(2, PdfBookmarksLogic.forUri(all, "uri-b").size)
        all = PdfBookmarksLogic.remove(all, "uri-a", 4)
        assertEquals(0, PdfBookmarksLogic.forUri(all, "uri-a").size)
        assertEquals(2, PdfBookmarksLogic.forUri(all, "uri-b").size)
    }
}

class LibraryLogicTest {

    private fun recent(
        name: String,
        kind: DocKind = DocKind.PDF,
        openedAt: Long = 0,
        size: Long = 0,
        pinned: Boolean = false
    ) = RecentFile(
        uri = "uri-$name",
        name = name,
        kind = kind,
        openedAt = openedAt,
        sizeBytes = size,
        pinned = pinned
    )

    @Test
    fun filterByNameIsCaseInsensitiveSubstring() {
        val items = listOf(recent("Report.PDF"), recent("notes.txt"), recent("my report 2"))
        assertEquals(
            listOf("Report.PDF", "my report 2"),
            LibraryLogic.filterByName(items, "REPORT").map { it.name }
        )
        assertEquals(3, LibraryLogic.filterByName(items, "  ").size)
        assertEquals(0, LibraryLogic.filterByName(items, "zzz").size)
    }

    @Test
    fun pinnedAlwaysFirstThenChosenSort() {
        val items = listOf(
            recent("b.pdf", openedAt = 30, size = 100),
            recent("a.pdf", openedAt = 10, size = 900),
            recent("z.pdf", openedAt = 20, size = 500, pinned = true)
        )
        assertEquals(
            listOf("z.pdf", "b.pdf", "a.pdf"),
            LibraryLogic.sortRecents(items, LibrarySort.RECENT).map { it.name }
        )
        assertEquals(
            listOf("z.pdf", "a.pdf", "b.pdf"),
            LibraryLogic.sortRecents(items, LibrarySort.NAME).map { it.name }
        )
        assertEquals(
            listOf("z.pdf", "a.pdf", "b.pdf"),
            LibraryLogic.sortRecents(items, LibrarySort.SIZE).map { it.name }
        )
    }

    @Test
    fun sortByKindThenName() {
        val items = listOf(
            recent("b.xlsx", DocKind.XLSX),
            recent("a.pdf", DocKind.PDF),
            recent("c.pdf", DocKind.PDF)
        )
        val sorted = LibraryLogic.sortRecents(items, LibrarySort.KIND)
        assertEquals(sorted.map { it.kind.name }, sorted.map { it.kind.name }.sorted())
    }

    @Test
    fun togglePinAndRemove() {
        val items = listOf(recent("a.pdf"), recent("b.pdf"))
        val pinned = LibraryLogic.togglePin(items, "uri-a.pdf")
        assertTrue(pinned.first { it.name == "a.pdf" }.pinned)
        assertFalse(LibraryLogic.togglePin(pinned, "uri-a.pdf")
            .first { it.name == "a.pdf" }.pinned)
        assertEquals(
            listOf("b.pdf"),
            LibraryLogic.remove(items, "uri-a.pdf").map { it.name }
        )
    }
}

class RecentCacheClearTest {

    @Test
    fun totalSizeCountAndClearAllOnTempDir() {
        val dir = Files.createTempDirectory("waraq-cache-test").toFile()
        try {
            val store = RecentCacheStore(dir, testOnly = true)
            assertEquals(0L, store.totalSizeBytes())
            assertEquals(0, store.fileCount())
            store.store(ByteArray(1000) { 1 }, "pdf")
            store.store(ByteArray(2500) { 2 }, "epub")
            assertEquals(3500L, store.totalSizeBytes())
            assertEquals(2, store.fileCount())
            val freed = store.clearAll()
            assertEquals(3500L, freed)
            assertEquals(0L, store.totalSizeBytes())
            assertEquals(0, store.fileCount())
            assertEquals(0L, store.clearAll())
        } finally {
            dir.deleteRecursively()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchIndexUriFilterTest {

    @Test
    fun uriFilterNeverReturnsOtherFiles() {
        val context = RuntimeEnvironment.getApplication()
        val index = SearchIndex(context)
        index.indexDocument("uri-a", "كتاب أ", listOf("الورق والحبر في المكتبة"))
        index.indexDocument("uri-b", "كتاب ب", listOf("الورق والحبر في السوق"))
        val all = index.search("الورق")
        assertEquals(setOf("uri-a", "uri-b"), all.map { it.uri }.toSet())
        val onlyA = index.search("الورق", uriFilter = "uri-a")
        assertEquals(listOf("uri-a"), onlyA.map { it.uri })
        val onlyB = index.search("الورق", uriFilter = "uri-b")
        assertEquals(listOf("uri-b"), onlyB.map { it.uri })
        assertTrue(index.search("الورق", uriFilter = "uri-c").isEmpty())
    }
}

class EpubTocTest {

    private fun zipOf(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val container = """
        <?xml version="1.0"?>
        <container><rootfiles>
          <rootfile full-path="OEBPS/content.opf"/>
        </rootfiles></container>
    """.trimIndent()

    @Test
    fun epub3NavTitlesAreRealChapterTitles() {
        val bytes = zipOf(
            mapOf(
                "META-INF/container.xml" to container,
                "OEBPS/content.opf" to """
                    <package><metadata><dc:title xmlns:dc="x">كتاب الورق</dc:title></metadata>
                    <manifest>
                      <item id="nav" href="nav.xhtml" properties="nav"/>
                      <item id="c1" href="ch1.xhtml"/>
                      <item id="c2" href="ch2.xhtml"/>
                    </manifest>
                    <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/nav.xhtml" to """
                    <html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>
                      <li><a href="ch1.xhtml#start">الفصل الأول: البداية</a></li>
                      <li><a href="ch2.xhtml">الفصل الثاني: الحبر</a></li>
                    </ol></nav></body></html>
                """.trimIndent(),
                "OEBPS/ch1.xhtml" to "<html><body><p>نص الفصل الأول هنا</p></body></html>",
                "OEBPS/ch2.xhtml" to "<html><body><p>نص الفصل الثاني هنا</p></body></html>"
            )
        )
        val book = EpubParser.parse(bytes)
        assertEquals(
            listOf("الفصل الأول: البداية", "الفصل الثاني: الحبر"),
            book.chapters.map { it.title }
        )
    }

    @Test
    fun epub2NcxTitlesAreRealChapterTitles() {
        val bytes = zipOf(
            mapOf(
                "META-INF/container.xml" to container,
                "OEBPS/content.opf" to """
                    <package><metadata><dc:title xmlns:dc="x">كتاب قديم</dc:title></metadata>
                    <manifest>
                      <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                      <item id="c1" href="ch1.xhtml"/>
                    </manifest>
                    <spine toc="ncx"><itemref idref="c1"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/toc.ncx" to """
                    <ncx><navMap>
                      <navPoint><navLabel><text>الباب الأول: الورق</text></navLabel>
                      <content src="ch1.xhtml#top"/></navPoint>
                    </navMap></ncx>
                """.trimIndent(),
                "OEBPS/ch1.xhtml" to "<html><body><p>محتوى الباب الأول</p></body></html>"
            )
        )
        val book = EpubParser.parse(bytes)
        assertEquals(listOf("الباب الأول: الورق"), book.chapters.map { it.title })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rEG", sdk = [34])
class CollabBadgeSemanticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun collaborationBadgeHasMergedContentDescription() {
        composeRule.setContent {
            WaraqTheme(darkTheme = false) {
                SettingsScreen(
                    language = "ar",
                    appearance = "system",
                    onLanguageChange = {},
                    onAppearanceChange = {},
                    onBack = {}
                )
            }
        }
        composeRule
            .onNodeWithContentDescription("بُني بالتعاون بين Google وMuse 2026")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
