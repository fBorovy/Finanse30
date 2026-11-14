package com.fborowy.finanse30.domain.statement

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

private const val SHARED_STRINGS = "xl/sharedStrings.xml"
private val WORKSHEET = Regex("""xl/worksheets/sheet(\d+)\.xml""")

/**
 * Reads the first worksheet of an XLSX file as text cells. The first non-empty row is the header.
 *
 * Numbers, including dates, come back as Excel writes them: a date is a day count, such as
 * "46340". Profiles know which columns hold dates.
 */
internal fun readXlsx(bytes: ByteArray): Table? {
    val entries = unzip(bytes)
    val sharedStrings = entries[SHARED_STRINGS]?.let(::readSharedStrings).orEmpty()
    val sheet = entries.keys
        .mapNotNull { name -> WORKSHEET.matchEntire(name)?.let { it.groupValues[1].toInt() to name } }
        .minByOrNull { it.first }
        ?.let { entries.getValue(it.second) }
        ?: return null
    val rows = readSheetRows(sheet, sharedStrings).filter { row -> row.any { it.isNotBlank() } }
    if (rows.isEmpty()) return null
    val width = rows.maxOf { it.size }
    val padded = rows.map { it + List(width - it.size) { "" } }
    return Table(header = padded.first().map { it.trim() }, rows = padded.drop(1))
}

private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
    val entries = mutableMapOf<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        generateSequence { zip.nextEntry }.forEach { entry ->
            if (entry.name == SHARED_STRINGS || WORKSHEET.matches(entry.name)) {
                entries[entry.name] = zip.readBytes()
            }
        }
    }
    return entries
}

/** Each shared string is one `<si>`, whose text may be split into several `<t>` runs. */
private fun readSharedStrings(xml: ByteArray): List<String> {
    val strings = mutableListOf<String>()
    parse(xml, object : DefaultHandler() {
        private val current = StringBuilder()
        private var inText = false

        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            when (qName.substringAfter(':')) {
                "si" -> current.clear()
                "t" -> inText = true
            }
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            when (qName.substringAfter(':')) {
                "si" -> strings.add(current.toString())
                "t" -> inText = false
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inText) current.appendRange(ch, start, start + length)
        }
    })
    return strings
}

private fun readSheetRows(xml: ByteArray, sharedStrings: List<String>): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    parse(xml, object : DefaultHandler() {
        private var row = mutableMapOf<Int, String>()
        private var column = 0
        private var type: String? = null
        private val value = StringBuilder()
        private var inValue = false

        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            when (qName.substringAfter(':')) {
                "row" -> row = mutableMapOf()
                "c" -> {
                    column = columnIndex(attributes.getValue("r")) ?: (row.keys.maxOrNull()?.plus(1) ?: 0)
                    type = attributes.getValue("t")
                    value.clear()
                }
                "v", "t" -> inValue = true
            }
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            when (qName.substringAfter(':')) {
                "v", "t" -> inValue = false
                "c" -> row[column] = when (type) {
                    "s" -> value.toString().trim().toIntOrNull()?.let(sharedStrings::getOrNull).orEmpty()
                    else -> value.toString()
                }
                "row" -> {
                    val width = (row.keys.maxOrNull() ?: -1) + 1
                    rows.add(List(width) { row[it].orEmpty() })
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inValue) value.appendRange(ch, start, start + length)
        }
    })
    return rows
}

/** "C12" is column 2 (zero-based); "AB3" is column 27. */
private fun columnIndex(reference: String?): Int? {
    val letters = reference?.takeWhile { it.isLetter() }?.uppercase()
    if (letters.isNullOrEmpty()) return null
    return letters.fold(0) { index, letter -> index * 26 + (letter - 'A' + 1) } - 1
}

/** The file comes from outside the app, so document type declarations, which can load other files, are refused. */
private fun parse(xml: ByteArray, handler: DefaultHandler) {
    val factory = SAXParserFactory.newInstance()
    try {
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    } catch (_: Exception) {
        // Android's parser doesn't support this feature, and it doesn't load external entities.
    }
    factory.newSAXParser().parse(ByteArrayInputStream(xml), handler)
}
