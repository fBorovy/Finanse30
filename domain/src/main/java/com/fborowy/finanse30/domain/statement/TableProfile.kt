package com.fborowy.finanse30.domain.statement

/**
 * Says which columns of a bank's CSV or XLSX export hold what. Columns are found by their header
 * text, ignoring case.
 *
 * [id] is part of every import key, so it must never change once rows have been imported with it;
 * different header languages of one bank share an id.
 */
data class TableProfile(
    val id: String,
    val bankName: String,
    val date: String,
    val amount: String,
    val currency: String,
    /** The other party when money goes out, then when it comes in; the first filled column is used. */
    val payeeWhenOut: List<String>,
    val payeeWhenIn: List<String> = payeeWhenOut,
    val description: List<String> = emptyList(),
    /** A charge in its own column, as a positive number taken off the amount. */
    val fee: String? = null,
    val status: String? = null,
    /** Rows whose [status] isn't one of these are skipped, such as pending or reversed ones. */
    val completedStatuses: Set<String> = emptySet(),
    /** Rows with any of these empty are skipped; a pending payment has no booking date yet. */
    val requiredFilled: List<String> = emptyList(),
    /** Rows with any of these filled are skipped, such as a rejection date. */
    val skippedWhenFilled: List<String> = emptyList(),
    val type: String? = null,
    val suggestionsByType: Map<String, RowSuggestion> = emptyMap(),
) {
    val columns: List<String>
        get() = listOfNotNull(date, amount, currency, fee, status, type) +
            payeeWhenOut + payeeWhenIn + description + requiredFilled + skippedWhenFilled
}

private val REVOLUT_TYPES = mapOf(
    "Wymiana" to RowSuggestion.SKIP,
    "Exchange" to RowSuggestion.SKIP,
    "Zasilenie" to RowSuggestion.TRANSFER,
    "Topup" to RowSuggestion.TRANSFER,
    "Bankomat" to RowSuggestion.TRANSFER,
    "Atm" to RowSuggestion.TRANSFER,
)

/** Profiles for exports checked against real files. The first one whose columns all exist wins. */
val BUILT_IN_PROFILES = listOf(
    TableProfile(
        id = "revolut",
        bankName = "Revolut",
        date = "Data rozpoczęcia",
        amount = "Kwota",
        currency = "Waluta",
        payeeWhenOut = listOf("Opis"),
        fee = "Opłata",
        status = "State",
        completedStatuses = setOf("ZAKOŃCZONO", "COMPLETED"),
        type = "Rodzaj",
        suggestionsByType = REVOLUT_TYPES,
    ),
    TableProfile(
        id = "revolut",
        bankName = "Revolut",
        date = "Started Date",
        amount = "Amount",
        currency = "Currency",
        payeeWhenOut = listOf("Description"),
        fee = "Fee",
        status = "State",
        completedStatuses = setOf("COMPLETED"),
        type = "Type",
        suggestionsByType = REVOLUT_TYPES,
    ),
    TableProfile(
        id = "bnp",
        bankName = "BNP Paribas",
        date = "Data transakcji",
        amount = "Kwota",
        currency = "Waluta",
        payeeWhenOut = listOf("Odbiorca", "Opis"),
        payeeWhenIn = listOf("Nadawca", "Opis"),
        description = listOf("Opis"),
        status = "Status",
        completedStatuses = setOf("Zrealizowana"),
        requiredFilled = listOf("Data zaksięgowania"),
        skippedWhenFilled = listOf("Data odrzucenia"),
        type = "Typ transakcji",
        suggestionsByType = mapOf("Operacja gotówkowa" to RowSuggestion.TRANSFER),
    ),
)

/** Finds the profile whose columns are all in [header], or null. */
fun List<TableProfile>.matching(header: List<String>): TableProfile? {
    val names = header.map { it.trim().lowercase() }.toSet()
    return firstOrNull { profile -> profile.columns.all { it.lowercase() in names } }
}

/** Reads [table] with [profile]. Rows that are pending, reversed or can't be read are counted as skipped. */
fun readTable(table: Table, profile: TableProfile): StatementReadResult.Read {
    val index = table.header.withIndex().associate { (i, name) -> name.trim().lowercase() to i }
    var skipped = 0
    val rows = table.rows.mapNotNull { cells ->
        fun cell(column: String?): String =
            column?.let { index[it.lowercase()] }?.let { cells.getOrNull(it) }.orEmpty().trim()

        val row = when {
            profile.status != null && cell(profile.status) !in profile.completedStatuses -> null
            profile.requiredFilled.any { cell(it).isEmpty() } -> null
            profile.skippedWhenFilled.any { cell(it).isNotEmpty() } -> null
            else -> readRow(profile, ::cell)
        }
        if (row == null) skipped++
        row
    }
    return StatementReadResult.Read(bankName = profile.bankName, rows = rows.withUniqueKeys(), skippedCount = skipped)
}

private fun readRow(profile: TableProfile, cell: (String?) -> String): StatementRow? {
    val rawDate = cell(profile.date)
    val date = parseBankDate(rawDate) ?: return null
    val amount = parseSignedMinor(cell(profile.amount)) ?: return null
    val fee = profile.fee?.let { parseSignedMinor(cell(it).ifEmpty { "0" }) } ?: 0L
    val amountMinor = Math.subtractExact(amount, fee)
    val currency = cell(profile.currency).uppercase()
    if (currency.length != 3) return null

    val payeeColumns = if (amountMinor < 0) profile.payeeWhenOut else profile.payeeWhenIn
    val payee = payeeColumns.map(cell).firstOrNull { it.isNotEmpty() }.orEmpty().collapseSpaces()
    val description = profile.description.map(cell).filter { it.isNotEmpty() }.joinToString(" ").collapseSpaces()
    val typeSuggestion = profile.type?.let { cell(it) }?.let { type ->
        profile.suggestionsByType.entries.firstOrNull { it.key.equals(type, ignoreCase = true) }?.value
    }
    return StatementRow(
        date = date,
        amountMinor = amountMinor,
        currencyCode = currency,
        payee = payee,
        description = description,
        suggestion = typeSuggestion ?: if (amountMinor < 0) RowSuggestion.EXPENSE else RowSuggestion.INCOME,
        importKey = "${profile.id}:$rawDate:${amountMinor.toKeyAmount()}:$currency:$payee:$description",
    )
}
