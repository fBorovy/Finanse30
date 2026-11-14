package com.fborowy.finanse30.domain.statement

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

private val UTF_8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

/**
 * Decodes text exported by a Polish bank: UTF-8 when the bytes are valid UTF-8, otherwise
 * Windows-1250, which older exports use for Polish letters.
 */
internal fun decodeBankText(bytes: ByteArray): String =
    decodeUtf8OrNull(bytes) ?: String(bytes, Charset.forName("windows-1250"))

/** Returns null unless [bytes] are valid UTF-8. A leading byte order mark is dropped. */
internal fun decodeUtf8OrNull(bytes: ByteArray): String? {
    val content = if (bytes.startsWith(UTF_8_BOM)) bytes.copyOfRange(UTF_8_BOM.size, bytes.size) else bytes
    val utf8 = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        utf8.decode(ByteBuffer.wrap(content)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}

/**
 * Reads CSV with the separator used most in its first lines: `;`, `,` or a tab. Returns null
 * unless some row has at least two cells.
 */
internal fun readCsv(text: String): RawTable? {
    val start = text.lineSequence().filter { it.isNotBlank() }.take(20).joinToString("\n")
    if (start.isEmpty()) return null
    val separator = listOf(';', ',', '\t').maxBy { candidate -> start.count { it == candidate } }
    val records = parseCsvRecords(text, separator).filter { record -> record.any { it.isNotBlank() } }
    if (records.none { it.size >= 2 }) return null
    return RawTable(records)
}

/** Splits CSV into records, allowing quoted fields with separators, doubled quotes and line breaks. */
private fun parseCsvRecords(text: String, separator: Char): List<List<String>> {
    val records = mutableListOf<List<String>>()
    var record = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            inQuotes && c == '"' && text.getOrNull(i + 1) == '"' -> {
                field.append('"')
                i++
            }
            c == '"' -> inQuotes = !inQuotes
            inQuotes -> field.append(c)
            c == separator -> {
                record.add(field.toString())
                field.clear()
            }
            c == '\n' || c == '\r' -> {
                if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                record.add(field.toString())
                field.clear()
                records.add(record)
                record = mutableListOf()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || record.isNotEmpty()) {
        record.add(field.toString())
        records.add(record)
    }
    return records
}

private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
