package com.fborowy.finanse30.domain.statement

/**
 * Says which columns of a bank's CSV or XLSX export hold what. Columns are found by their header
 * text, ignoring case and a leading "#", which some banks put before every header.
 *
 * [id] is part of every import key, so it must never change once rows have been imported with it;
 * different header languages of one bank share an id.
 */
data class TableProfile(
    val id: String,
    val bankName: String,
    val date: String,
    /** A signed amount. Banks without one use [amountIn] and [amountOut] instead. */
    val amount: String? = null,
    /** Money coming in, and money going out whatever its sign; an empty cell counts as zero. */
    val amountIn: String? = null,
    val amountOut: String? = null,
    /** The currency's column, or [fixedCurrency] for every row when the bank has none. */
    val currency: String? = null,
    val fixedCurrency: String? = null,
    /** The other party when money goes out, then when it comes in; the first filled column is used. */
    val payeeWhenOut: List<String> = emptyList(),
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
    /**
     * The whole header of the file a profile was made from. When set, the profile is used only for
     * files with exactly this header, so a profile made by the user isn't applied to another bank.
     */
    val header: List<String>? = null,
    /** Where the account's balance after each row is, if the bank gives it. */
    val balance: BalanceColumns? = null,
    /** The owner's side of each payment, for a bank that writes it, as BNP does. */
    val owner: OwnerColumns? = null,
    /** Set for a bank whose card payments are described as [cardPaymentShop] reads them, using [owner]'s names. */
    val readsCardPayments: Boolean = false,
) {
    init {
        require(amount != null || amountIn != null || amountOut != null) { "Profile $id has no amount column" }
        require(currency != null || fixedCurrency != null) { "Profile $id has no currency" }
    }

    val columns: List<String>
        get() = listOfNotNull(date, amount, amountIn, amountOut, currency, fee, status, type) +
            payeeWhenOut + payeeWhenIn + description + requiredFilled + skippedWhenFilled +
            listOfNotNull(owner?.ownerWhenOut, owner?.ownerWhenIn)
}

/**
 * The account owner's side of a payment: the sender's column when money goes out, and the
 * recipient's when it comes in. It gives the owner's name, which tells a card payment's holder
 * apart from the shop, and the statement's own account number.
 */
data class OwnerColumns(val ownerWhenOut: String, val ownerWhenIn: String)

/**
 * The column with the balance after each row, and the column with when the row changed it, such
 * as a booking or completion date. A bank books a payment after it's made, so only the balance
 * after the last booked row matches the rows read, and only that one is used. These columns are
 * optional: a file without them is still read, without a balance.
 */
data class BalanceColumns(
    val balance: String,
    val date: String,
    /** How to find the last booked row: by the file's order, or by sorting [date] as text. */
    val lastRow: LastRow,
) {
    enum class LastRow {
        /** The file lists rows newest first, so the first one is the last booked. */
        FIRST_IN_FILE,

        /** [date] holds a full time such as "2026-09-16 15:36:09", which sorts as text. */
        LATEST_DATE,
    }
}

/** How header cells are compared: "#Data operacji " and "data operacji" are the same column. */
internal fun normalizeColumn(name: String): String = name.trim().removePrefix("#").trim().lowercase()

private val REVOLUT_TYPES = mapOf(
    "Wymiana" to RowSuggestion.EXCHANGE,
    "Exchange" to RowSuggestion.EXCHANGE,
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
        balance = BalanceColumns("Saldo", "Data zrealizowania", BalanceColumns.LastRow.LATEST_DATE),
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
        balance = BalanceColumns("Balance", "Completed Date", BalanceColumns.LastRow.LATEST_DATE),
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
        balance = BalanceColumns("Saldo po transakcji", "Data zaksięgowania", BalanceColumns.LastRow.FIRST_IN_FILE),
        owner = OwnerColumns(ownerWhenOut = "Nadawca", ownerWhenIn = "Odbiorca"),
        readsCardPayments = true,
    ),
)

/** Finds the first profile that fits [header]: all its columns are there, and its whole header if it has one. */
fun List<TableProfile>.matching(header: List<String>): TableProfile? {
    val names = header.map(::normalizeColumn)
    val nameSet = names.toSet()
    return firstOrNull { profile ->
        profile.columns.all { normalizeColumn(it) in nameSet } &&
            (profile.header == null || profile.header.map(::normalizeColumn) == names)
    }
}

/** Reads [table] with [profile]. Rows that are pending, reversed or can't be read are counted as skipped. */
fun readTable(table: Table, profile: TableProfile): StatementReadResult.Read {
    val index = table.header.withIndex().associate { (i, name) -> normalizeColumn(name) to i }
    fun cellsOf(cells: List<String>): (String?) -> String = { column ->
        column?.let { index[normalizeColumn(it)] }?.let { cells.getOrNull(it) }.orEmpty().trim()
    }
    val ownerSide = profile.owner?.let { columns -> ownerSide(table, columns, profile, ::cellsOf) } ?: OwnerSide()
    val owners = ownerSide.names
    var skipped = 0
    val booked = mutableListOf<BookedBalance>()
    val rows = table.rows.mapNotNull { cells ->
        val cell = cellsOf(cells)
        val row = when {
            profile.status != null && cell(profile.status) !in profile.completedStatuses -> null
            profile.requiredFilled.any { cell(it).isEmpty() } -> null
            profile.skippedWhenFilled.any { cell(it).isNotEmpty() } -> null
            else -> readRow(profile, cell, owners)
        }
        if (row == null) {
            skipped++
        } else {
            profile.balance?.let { booked += BookedBalance(row.currencyCode, cell(it.balance), cell(it.date)) }
        }
        row
    }
    return StatementReadResult.Read(
        bankName = profile.bankName,
        rows = rows.withUniqueKeys().map { it.withoutNoise() },
        skippedCount = skipped,
        profileId = profile.id,
        balances = profile.balance?.let { lastBalances(booked, it) }.orEmpty(),
        ownerNames = owners,
        accountNumber = ownerSide.accountNumber,
    )
}

/** What the owner's side of the rows says: the owner's names and the statement's account number. */
private data class OwnerSide(val names: Set<String> = emptySet(), val accountNumber: String? = null)

/** Reads the owner's side of every row, as [OwnerColumns] finds it. The most common number is the account's. */
private fun ownerSide(
    table: Table,
    columns: OwnerColumns,
    profile: TableProfile,
    cellsOf: (List<String>) -> (String?) -> String,
): OwnerSide {
    val cells = table.rows.mapNotNull { row ->
        val cell = cellsOf(row)
        val (amount, _) = readAmount(profile, cell) ?: return@mapNotNull null
        cell(if (amount < 0) columns.ownerWhenOut else columns.ownerWhenIn)
    }
    return OwnerSide(
        names = cells.map(::partyName).filterTo(mutableSetOf()) { it.isNotEmpty() },
        accountNumber = cells.mapNotNull(::partyAccount).groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
    )
}

/** A read row's balance after it and when it was booked, as written in the file. */
private class BookedBalance(val currencyCode: String, val balance: String, val date: String)

/**
 * The balance after the last booked row in each currency, dated with the latest booking day: by
 * then every row read was booked, and the rows not read yet weren't.
 */
private fun lastBalances(booked: List<BookedBalance>, columns: BalanceColumns): List<StatementBalance> =
    booked.groupBy { it.currencyCode }.mapNotNull { (currency, inCurrency) ->
        val last = when (columns.lastRow) {
            BalanceColumns.LastRow.FIRST_IN_FILE -> inCurrency.first()
            // On a tie the later row in the file wins, as files list rows booked together in order.
            BalanceColumns.LastRow.LATEST_DATE ->
                inCurrency.withIndex().maxWith(compareBy({ it.value.date }, { it.index })).value
        }
        val amount = parseSignedMinor(splitCurrency(last.balance).first) ?: return@mapNotNull null
        val date = inCurrency.mapNotNull { parseBankDate(it.date) }.maxOrNull() ?: return@mapNotNull null
        StatementBalance(date, amount, currency)
    }

private fun readRow(profile: TableProfile, cell: (String?) -> String, owners: Set<String>): StatementRow? {
    val rawDate = cell(profile.date)
    val date = parseBankDate(rawDate) ?: return null
    val (amount, currencyInAmount) = readAmount(profile, cell) ?: return null
    val fee = profile.fee?.let { parseSignedMinor(cell(it).ifEmpty { "0" }) } ?: 0L
    val amountMinor = Math.subtractExact(amount, fee)
    // A code written next to the amount, as in "-45,20 PLN", is more precise than a fixed currency.
    val currency = (profile.currency?.let(cell) ?: currencyInAmount ?: profile.fixedCurrency).orEmpty().uppercase()
    if (currency.length != 3) return null

    val payeeColumns = if (amountMinor < 0) profile.payeeWhenOut else profile.payeeWhenIn
    // The key keeps the cell as the bank wrote it, so rows imported before reading names this way are still found.
    val keyPayee = payeeColumns.map(cell).firstOrNull { it.isNotEmpty() }.orEmpty().collapseSpaces()
    val party = payeeColumns.map { partyName(cell(it)) }.firstOrNull { it.isNotEmpty() }.orEmpty()
    val payee = if (profile.readsCardPayments) cardPaymentShop(party, owners) ?: party else party
    val counterpartyAccountNumber = payeeColumns.map(cell).firstOrNull { it.isNotEmpty() }?.let(::partyAccount)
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
        importKey = "${profile.id}:$rawDate:${amountMinor.toKeyAmount()}:$currency:$keyPayee:$description",
        counterpartyAccountNumber = counterpartyAccountNumber,
        // Both sides of an exchange start at the same moment, which a full time such as Revolut's tells apart.
        exchangeKey = "${profile.id}:$rawDate".takeIf { typeSuggestion == RowSuggestion.EXCHANGE },
    )
}

/**
 * A signed amount, or money in minus money out when the bank splits them, with any currency code
 * written next to it. Money out may be written with or without a minus. Returns null when nothing
 * in the row is an amount.
 */
private fun readAmount(profile: TableProfile, cell: (String?) -> String): Pair<Long, String?>? {
    profile.amount?.let { column ->
        val (text, code) = splitCurrency(cell(column))
        return parseSignedMinor(text)?.let { it to code }
    }
    val sides = listOf(profile.amountIn, profile.amountOut).map { splitCurrency(cell(it)) }
    if (sides.all { (text, _) -> text.isBlank() }) return null
    val (incoming, outgoing) = sides.map { (text, _) -> if (text.isBlank()) 0L else parseSignedMinor(text) ?: return null }
    return Math.subtractExact(Math.abs(incoming), Math.abs(outgoing)) to sides.firstNotNullOfOrNull { it.second }
}
