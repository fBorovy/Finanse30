package com.fborowy.finanse30.domain.statement

/**
 * Reads a bank statement file: MT940, XLSX or CSV, recognised from its content rather than its
 * name. A table is read with the first of [profiles] that fits the header row found in it.
 */
fun readStatement(bytes: ByteArray, profiles: List<TableProfile> = BUILT_IN_PROFILES): StatementReadResult {
    if (looksLikeMt940(bytes)) return readMt940(bytes)

    val account = try {
        if (isZip(bytes)) readXlsx(bytes) else readCsv(decodeBankText(bytes))
    } catch (_: Exception) {
        // A damaged or unexpected file; the parsers report problems by throwing.
        null
    } ?: return StatementReadResult.Unreadable

    val headerIndex = detectHeaderIndex(account)
    val table = account.withHeaderAt(headerIndex)
    val profile = profiles.matching(table.header) ?: return StatementReadResult.UnknownTable(account, headerIndex)
    return readTable(table, profile).copy(account = account)
}

private fun isZip(bytes: ByteArray) = bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

/**
 * Identical operations on one day, such as two coffees, would get the same key. Numbering them in
 * file order ("#2") keeps each one, and the same file read again gives the same numbers.
 */
internal fun List<StatementRow>.withUniqueKeys(): List<StatementRow> {
    val seen = mutableMapOf<String, Int>()
    return map { row ->
        val count = seen.merge(row.importKey, 1, Int::plus)!!
        if (count == 1) row else row.copy(importKey = "${row.importKey}#$count")
    }
}
