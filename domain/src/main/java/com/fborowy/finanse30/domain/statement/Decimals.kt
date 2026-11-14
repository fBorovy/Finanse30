package com.fborowy.finanse30.domain.statement

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val EXCEL_EPOCH = LocalDate.of(1899, 12, 30)
private val DATE_FORMATS = listOf("yyyy-MM-dd", "dd.MM.yyyy", "dd-MM-yyyy", "dd/MM/yyyy", "yyyy.MM.dd")
    .map(DateTimeFormatter::ofPattern)

/**
 * Reads an amount written by a bank, such as "-1 234,56", "1.234,5", "1234.56" or "+3", into
 * hundredths. The last "," or "." followed by at most two digits is the decimal separator; other
 * separators group thousands. Returns null if it isn't an amount with at most two decimals.
 */
internal fun parseSignedMinor(text: String): Long? {
    val compact = text.filterNot { it.isWhitespace() || it == ' ' }.removePrefix("+")
    val lastSeparator = compact.indexOfLast { it == ',' || it == '.' }
    val decimals = if (lastSeparator >= 0) compact.length - lastSeparator - 1 else -1
    val normalized = when (decimals) {
        -1 -> compact
        in 0..2 -> compact.substring(0, lastSeparator).filter { it != ',' && it != '.' } +
            "." + compact.substring(lastSeparator + 1)
        // Thousands are grouped in threes; any other length isn't an amount.
        3 -> compact.filter { it != ',' && it != '.' }
        else -> return null
    }
    val value = normalized.toBigDecimalOrNull() ?: return null
    return try {
        value.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}

/**
 * Reads a date written by a bank: an Excel day number such as "46340", or a date in one of the
 * usual formats, optionally followed by a time. Polish banks write the day before the month.
 */
internal fun parseBankDate(text: String): LocalDate? {
    val trimmed = text.trim()
    // Excel day numbers between these cover 1927 to 2173; a bigger number is something else.
    trimmed.toDoubleOrNull()?.takeIf { it in 10_000.0..100_000.0 }?.let { days ->
        return EXCEL_EPOCH.plusDays(days.toLong())
    }
    val datePart = trimmed.substringBefore(' ').substringBefore('T')
    return DATE_FORMATS.firstNotNullOfOrNull { format ->
        try {
            LocalDate.parse(datePart, format)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

/** Formats hundredths for an import key, so keys don't depend on how the bank wrote the number. */
internal fun Long.toKeyAmount(): String = BigDecimal.valueOf(this, 2).toPlainString()

private val TRAILING_CURRENCY = Regex("""^(.*?)\s*([A-Z]{3})$""")

/**
 * Splits "-45,20 PLN", as some banks write amounts, into the amount and the currency code. Text
 * without a code comes back whole, with a null code.
 */
internal fun splitCurrency(text: String): Pair<String, String?> {
    val match = TRAILING_CURRENCY.matchEntire(text.trim()) ?: return text to null
    return match.groupValues[1] to match.groupValues[2]
}
