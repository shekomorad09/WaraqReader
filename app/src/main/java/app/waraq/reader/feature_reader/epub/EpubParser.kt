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
                        if (id != null && href != null) manifest[id] = href
                    }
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

        val chapters = hrefs.mapNotNull { href ->
            val path = resolve(baseDir, href)
            val chapterBytes = entries[path] ?: entries.entries
                .firstOrNull { it.key.endsWith(href.substringAfterLast('/')) }?.value
                ?: return@mapNotNull null
            val text = runCatching { OfficeXmlParsers.textFromXhtml(chapterBytes) }
                .getOrDefault("")
            if (text.isBlank()) null else Chapter(title = chapterTitle(text), text = text)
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

    private fun chapterTitle(text: String): String =
        text.lineSequence().firstOrNull { it.isNotBlank() }?.take(80).orEmpty()
}
