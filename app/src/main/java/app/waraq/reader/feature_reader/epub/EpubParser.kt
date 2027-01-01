package app.waraq.reader.feature_reader.epub

import app.waraq.reader.feature_reader.Chapter
import app.waraq.reader.feature_reader.office_xml.OfficeXmlParsers
import org.xmlpull.v1.XmlPullParser

/**
 * EPUB reading with the same lightweight zip + XmlPullParser stack:
 * container.xml locates the OPF, the OPF spine defines chapter order.
 */
object EpubParser {

    data class Book(val title: String?, val chapters: List<Chapter>)

    fun parse(bytes: ByteArray): Book {
        val entries = OfficeXmlParsers.unzip(bytes)
        val container = entries["META-INF/container.xml"]
        val opfPath = container?.let { rootFilePath(it) }
            ?: entries.keys.firstOrNull { it.endsWith(".opf") }
            ?: return Book(null, emptyList())
        val opf = entries[opfPath] ?: return Book(null, emptyList())
        val baseDir = opfPath.substringBeforeLast('/', "")

        var title: String? = null
        val manifest = mutableMapOf<String, String>()
        val spine = mutableListOf<String>()
        var navHref: String? = null
        var ncxHref: String? = null
        var spineTocId: String? = null
        val parser = OfficeXmlParsers.newParser(opf)
        var captureTitle = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "title" -> captureTitle = true
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        if (id != null && href != null) {
                            manifest[id] = href
                            val properties =
                                parser.getAttributeValue(null, "properties").orEmpty()
                            if (properties.split(' ').contains("nav")) navHref = href
                            if (parser.getAttributeValue(null, "media-type") ==
                                "application/x-dtbncx+xml"
                            ) {
                                ncxHref = href
                            }
                        }
                    }
                    "spine" -> spineTocId = parser.getAttributeValue(null, "toc")
                    "itemref" -> parser.getAttributeValue(null, "idref")?.let { spine += it }
                }
                XmlPullParser.TEXT -> if (captureTitle && title.isNullOrBlank()) {
                    title = parser.text?.trim()
                }
                XmlPullParser.END_TAG -> if (parser.name == "title") captureTitle = false
            }
            event = parser.next()
        }

        val hrefs = if (spine.isNotEmpty()) {
            spine.mapNotNull { manifest[it] }
        } else {
            manifest.values.filter { it.endsWith(".xhtml") || it.endsWith(".html") || it.endsWith(".htm") }
        }

        // Real chapter titles from the EPUB table of contents (v5.0):
        // EPUB 3 nav.xhtml first, then EPUB 2 toc.ncx, keyed by the
        // resolved href without any #fragment.
        val tocTitles = mutableMapOf<String, String>()
        navHref?.let { href ->
            entries[resolve(baseDir, href)]?.let { navBytes ->
                runCatching { navTitles(navBytes, baseDir) }
                    .getOrDefault(emptyMap())
                    .let { tocTitles.putAll(it) }
            }
        }
        if (tocTitles.isEmpty()) {
            val ncx = ncxHref ?: spineTocId?.let { manifest[it] }
            ncx?.let { href ->
                entries[resolve(baseDir, href)]?.let { ncxBytes ->
                    runCatching { ncxTitles(ncxBytes, baseDir) }
                        .getOrDefault(emptyMap())
                        .let { tocTitles.putAll(it) }
                }
            }
        }

        val chapters = hrefs.mapNotNull { href ->
            val path = resolve(baseDir, href)
            val chapterBytes = entries[path] ?: entries.entries
                .firstOrNull { it.key.endsWith(href.substringAfterLast('/')) }?.value
                ?: return@mapNotNull null
            val text = runCatching { OfficeXmlParsers.textFromXhtml(chapterBytes) }
                .getOrDefault("")
            if (text.isBlank()) {
                null
            } else {
                Chapter(
                    title = tocTitles[resolve(baseDir, href)] ?: chapterTitle(text),
                    text = text
                )
            }
        }
        return Book(title?.takeIf { it.isNotBlank() }, chapters)
    }

    private fun rootFilePath(containerXml: ByteArray): String? {
        val parser = OfficeXmlParsers.newParser(containerXml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "rootfile") {
                return parser.getAttributeValue(null, "full-path")
            }
            event = parser.next()
        }
        return null
    }

    private fun resolve(baseDir: String, href: String): String {
        val clean = href.substringBefore('#')
        val joined = if (baseDir.isEmpty()) clean else "$baseDir/$clean"
        val parts = mutableListOf<String>()
        for (part in joined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts += part
            }
        }
        return parts.joinToString("/")
    }

    /** EPUB 3 nav.xhtml: <a href="...">Title</a> inside the toc nav. */
    private fun navTitles(navBytes: ByteArray, baseDir: String): Map<String, String> {
        val titles = mutableMapOf<String, String>()
        val parser = OfficeXmlParsers.newParser(navBytes)
        var currentHref: String? = null
        val text = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name == "a") {
                    currentHref = parser.getAttributeValue(null, "href")
                    text.setLength(0)
                }
                XmlPullParser.TEXT -> if (currentHref != null) {
                    text.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> if (parser.name == "a") {
                    val href = currentHref
                    val label = text.toString().trim()
                    if (href != null && label.isNotBlank()) {
                        titles.putIfAbsent(resolve(baseDir, href), label)
                    }
                    currentHref = null
                }
            }
            event = parser.next()
        }
        return titles
    }

    /** EPUB 2 toc.ncx: navPoint/navLabel/text + content src. */
    private fun ncxTitles(ncxBytes: ByteArray, baseDir: String): Map<String, String> {
        val titles = mutableMapOf<String, String>()
        val parser = OfficeXmlParsers.newParser(ncxBytes)
        var inLabel = false
        var label = ""
        val text = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "navLabel" -> { inLabel = true; text.setLength(0) }
                    "content" -> {
                        val src = parser.getAttributeValue(null, "src")
                        if (src != null && label.isNotBlank()) {
                            titles.putIfAbsent(resolve(baseDir, src), label)
                        }
                        label = ""
                    }
                }
                XmlPullParser.TEXT -> if (inLabel) text.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> if (parser.name == "navLabel") {
                    inLabel = false
                    label = text.toString().trim()
                }
            }
            event = parser.next()
        }
        return titles
    }

    private fun chapterTitle(text: String): String =
        text.lineSequence().firstOrNull { it.isNotBlank() }?.take(80).orEmpty()
}
