package com.fborowy.finanse30.domain.statement

import java.time.LocalDate

/** What a statement row most likely is. The user confirms or changes it before importing. */
enum class RowSuggestion {
    EXPENSE,
    INCOME,

    /** Money moved between the user's own accounts, such as a top-up or a cash withdrawal. */
    TRANSFER,

    /** One side of a currency exchange inside the account; [StatementRow.exchangeKey] finds the other. */
    EXCHANGE,

    /** Not money in or out. */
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
    /** The counterparty's account number, normalized, when the statement gives it. It may be one of the user's own accounts. */
    val counterpartyAccountNumber: String? = null,
    /**
     * The same on both sides of one currency exchange, such as the time it started, so they can be
     * paired. Null for a row that isn't an exchange.
     */
    val exchangeKey: String? = null,
)

/** How much was in the account in [currencyCode] at the end of [date], as the statement says. */
data class StatementBalance(val date: LocalDate, val amountMinor: Long, val currencyCode: String)

sealed interface StatementReadResult {
    /**
     * [bankName] names the format that was recognised. [skippedCount] counts pending, rejected
     * and reversed operations, which aren't returned.
     */
    data class Read(
        val bankName: String,
        val rows: List<StatementRow>,
        val skippedCount: Int,
        /** The file's table, for matching its columns again; null for MT940. */
        val account: RawTable? = null,
        /** The profile that read a table; null for MT940. */
        val profileId: String? = null,
        /** Balances the statement states, consistent with [rows]; empty when it states none. */
        val balances: List<StatementBalance> = emptyList(),
        /** The names the statement's account is held in, for banks that write them; empty otherwise. */
        val ownerNames: Set<String> = emptySet(),
        /** The statement's own account number, normalized, when it gives one. */
        val accountNumber: String? = null,
    ) : StatementReadResult

    /**
     * A table whose columns don't match any known bank, so the user matches them. [headerIndex]
     * is the row that looks like the header.
     */
    data class UnknownTable(val account: RawTable, val headerIndex: Int) : StatementReadResult {
        val table: Table get() = account.withHeaderAt(headerIndex)
    }

    /** Not a statement this app can read. */
    data object Unreadable : StatementReadResult
}

/**
 * Every row of a CSV or XLSX file as text cells. Some banks put lines about the account above the
 * header row, so which row is the header is decided separately.
 */
data class RawTable(val rows: List<List<String>>) {
    /** The table under the row at [index], without empty rows. */
    fun withHeaderAt(index: Int): Table = Table(
        header = rows[index].map { it.trim() },
        rows = rows.drop(index + 1).filter { row -> row.any { it.isNotBlank() } },
    )
}

/** Rows of text cells under a header row. */
data class Table(val header: List<String>, val rows: List<List<String>>)
