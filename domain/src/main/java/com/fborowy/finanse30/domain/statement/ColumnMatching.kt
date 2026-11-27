package com.fborowy.finanse30.domain.statement

import java.security.MessageDigest

/** How many rows at the top of a file are searched for the header. */
private const val HEADER_SEARCH_ROWS = 30

/** How many rows a guess or a check looks at. */
private const val SAMPLE_ROWS = 20

/**
 * Which column of an unknown bank's file holds what, as the user is choosing it. Columns are
 * header texts. The amount is either [amount], or [amountIn] and [amountOut]; the currency is
 * either [currency] or [fixedCurrency].
 */
data class ColumnMapping(
    val date: String? = null,
    val amount: String? = null,
    val amountIn: String? = null,
    val amountOut: String? = null,
    val currency: String? = null,
    val fixedCurrency: String? = null,
    val payee: String? = null,
    val description: String? = null,
) {
    val isComplete: Boolean
        get() = date != null && (amount != null || amountIn != null || amountOut != null) &&
            (currency != null || fixedCurrency != null)

    /** A profile for files with exactly [header], or null until the mapping [isComplete]. */
    fun toProfile(id: String, bankName: String, header: List<String>): TableProfile? {
        if (!isComplete) return null
        return TableProfile(
            id = id,
            bankName = bankName,
            date = date!!,
            amount = amount,
            amountIn = amountIn.takeIf { amount == null },
            amountOut = amountOut.takeIf { amount == null },
            currency = currency,
            fixedCurrency = fixedCurrency.takeIf { currency == null },
            payeeWhenOut = listOfNotNull(payee),
            description = listOfNotNull(description),
            header = header,
        )
    }
}

/**
 * Finds the header row: among the first rows, the one with the most filled cells, most of them
 * text rather than amounts or dates. Lines about the account above it have fewer cells, and data
 * rows have numbers. Ties go to the earliest row.
 */
fun detectHeaderIndex(account: RawTable): Int =
    account.rows.take(HEADER_SEARCH_ROWS).withIndex()
        .filter { (_, row) ->
            val filled = row.filter { it.isNotBlank() }
            filled.size >= 2 && filled.count { it.looksLikeValue() } * 2 < filled.size
        }
        .maxByOrNull { (index, row) -> row.count { it.isNotBlank() } * 1_000 - index }
        ?.index
        ?: 0

private fun String.looksLikeValue() = parseSignedMinor(this) != null || parseBankDate(this) != null

private val DATE_NAMES = listOf("data operacji", "data transakcji", "data waluty", "data księgowania", "data", "date")
private val AMOUNT_NAMES = listOf("kwota operacji", "kwota transakcji", "kwota", "amount", "wartość")
private val AMOUNT_IN_NAMES = listOf("uznania", "wpływy", "wpływ", "przychody", "credit", "ma")
private val AMOUNT_OUT_NAMES = listOf("obciążenia", "wydatki", "wypływy", "debit", "winien")
private val CURRENCY_NAMES = listOf("waluta", "currency")
private val PAYEE_NAMES = listOf("kontrahent", "odbiorca", "nadawca", "nazwa odbiorcy", "payee", "counterparty", "merchant")
private val DESCRIPTION_NAMES = listOf("tytuł", "tytul", "opis operacji", "opis", "description", "szczegóły")

/**
 * Guesses the mapping for [table] from common Polish and English column names. A date or amount
 * column not found by name is found by its values. The user checks and corrects the guess.
 */
fun guessMapping(table: Table): ColumnMapping {
    val used = mutableSetOf<String>()
    fun byName(names: List<String>): String? {
        // An exact name beats one that only contains it, so "Kwota" wins over "Kwota zlecenia".
        val found = names.firstNotNullOfOrNull { name ->
            table.header.firstOrNull { normalizeColumn(it) == name && it !in used }
        } ?: names.firstNotNullOfOrNull { name ->
            table.header.firstOrNull { normalizeColumn(it).contains(name) && it !in used }
        }
        return found?.also { used.add(it) }
    }
    fun byValues(test: (String) -> Boolean): String? {
        val sample = table.rows.take(SAMPLE_ROWS)
        return table.header.withIndex().firstOrNull { (column, name) ->
            name !in used && sample.isNotEmpty() && sample.all { row -> row.getOrNull(column).orEmpty().let(test) }
        }?.value?.also { used.add(it) }
    }

    val date = byName(DATE_NAMES) ?: byValues { parseBankDate(it) != null }
    val amount = byName(AMOUNT_NAMES)
    val amountIn = if (amount == null) byName(AMOUNT_IN_NAMES) else null
    val amountOut = if (amount == null) byName(AMOUNT_OUT_NAMES) else null
    val signedAmount = amount ?: if (amountIn == null && amountOut == null) {
        byValues { parseSignedMinor(splitCurrency(it).first) != null }
    } else {
        null
    }
    val currency = byName(CURRENCY_NAMES)
    return ColumnMapping(
        date = date,
        amount = signedAmount,
        amountIn = amountIn,
        amountOut = amountOut,
        currency = currency,
        // Banks that write "-45,20 PLN" need no currency column; the code in the amount is used.
        fixedCurrency = if (currency == null) codeInAmounts(table, listOfNotNull(signedAmount, amountIn, amountOut)) else null,
        payee = byName(PAYEE_NAMES),
        description = byName(DESCRIPTION_NAMES),
    )
}

private fun codeInAmounts(table: Table, columns: List<String>): String? {
    val indexes = columns.map { table.header.indexOf(it) }
    return table.rows.take(SAMPLE_ROWS).firstNotNullOfOrNull { row ->
        indexes.firstNotNullOfOrNull { row.getOrNull(it)?.let { cell -> splitCurrency(cell).second } }
    }
}

/** What [mapping] makes of a file: its first rows, and how many rows it can't read. */
data class MappingCheck(val firstRows: List<StatementRow>, val readCount: Int, val unreadableCount: Int)

/** Reads [table] with [mapping] to show the user what it gives, or null until the mapping is complete. */
fun checkMapping(table: Table, mapping: ColumnMapping): MappingCheck? {
    val profile = mapping.toProfile(id = "check", bankName = "", header = table.header) ?: return null
    val result = readTable(table, profile)
    return MappingCheck(
        firstRows = result.rows.take(5),
        readCount = result.rows.size,
        unreadableCount = result.skippedCount,
    )
}

/** Ids of profiles the user made start with this, so they can be told from built-in ones. */
const val CUSTOM_PROFILE_PREFIX = "custom-"

/**
 * The id of a profile the user makes for files with [header]. It depends only on the header, so
 * matching the same bank again, even after its profile was deleted, gives the same id, and rows
 * imported before keep being recognised.
 */
fun customProfileId(header: List<String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(header.joinToString("\u001F").toByteArray(Charsets.UTF_8))
    return CUSTOM_PROFILE_PREFIX + digest.take(16).joinToString("") { "%02x".format(it) }
}
