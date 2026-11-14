package com.fborowy.finanse30.domain.statement

import java.time.LocalDate

/** What a statement row most likely is. The user confirms or changes it before importing. */
enum class RowSuggestion {
    EXPENSE,
    INCOME,

    /** Money moved between the user's own accounts, such as a top-up or a cash withdrawal. */
    TRANSFER,

    /** Not money in or out, such as a currency exchange inside one account. */
    SKIP,
}

/**
 * One booked operation read from a bank statement.
 *
 * [amountMinor] is in hundredths and negative for money out. [importKey] is the same every time
 * the same operation is read, even from another export, so it can tell what was imported before.
 */
data class StatementRow(
    val date: LocalDate,
    val amountMinor: Long,
    val currencyCode: String,
    val payee: String,
    val description: String,
    val suggestion: RowSuggestion,
    val importKey: String,
)

sealed interface StatementReadResult {
    /**
     * [bankName] names the format that was recognised. [skippedCount] counts pending, rejected
     * and reversed operations, which aren't returned.
     */
    data class Read(
        val bankName: String,
        val rows: List<StatementRow>,
        val skippedCount: Int,
    ) : StatementReadResult

    /** A table whose columns don't match any known bank. [table] lets the user match them. */
    data class UnknownTable(val table: Table) : StatementReadResult

    /** Not a statement this app can read. */
    data object Unreadable : StatementReadResult
}

/** Rows of text cells under a header row, from a CSV or XLSX file. */
data class Table(val header: List<String>, val rows: List<List<String>>)
