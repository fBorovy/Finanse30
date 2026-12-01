package com.fborowy.finanse30.domain.money

private val AMOUNT_PATTERN = Regex("""^(\d+)(?:\.(\d{1,2}))?$""")
private const val NON_BREAKING_SPACE = ' '
private const val MINOR_UNITS_PER_WHOLE = 100L

/**
 * Parses user input such as "12", "12,5" or "1 234.50" into hundredths.
 * Returns null unless the text is a positive amount with at most two decimal places.
 */
fun parseAmount(text: String): Long? = parseMagnitude(text)?.takeIf { it > 0 }

/**
 * Parses a balance such as "1 234,50", "0" or "-150" into hundredths. Unlike [parseAmount] it
 * accepts zero and a leading minus sign ("-" or "−"), because an account can be empty or in debt.
 */
fun parseSignedAmount(text: String): Long? {
    val trimmed = text.trim()
    val isNegative = trimmed.startsWith('-') || trimmed.startsWith('−')
    val magnitude = parseMagnitude(if (isNegative) trimmed.drop(1) else trimmed) ?: return null
    return if (isNegative) -magnitude else magnitude
}

/**
 * Reads the decimal mark the same way in every language. A single "," or "." is the decimal mark,
 * so "12,50" and "12.50" are equal and "12,345" is a typo. With both, the last is the decimal
 * mark and the other groups thousands, so "1,234.50" and "1.234,50" are both 1234.50.
 */
private fun parseMagnitude(text: String): Long? {
    val compact = text.filterNot { it == ' ' || it == NON_BREAKING_SPACE }
    val decimalAt = compact.lastIndexOf(',').coerceAtLeast(compact.lastIndexOf('.'))
    val usesBoth = ',' in compact && '.' in compact
    val normalized = if (usesBoth) {
        val groupSeparator = if (compact[decimalAt] == ',') '.' else ','
        val whole = compact.substring(0, decimalAt)
        if (!whole.isGroupedBy(groupSeparator)) return null
        whole.replace(groupSeparator.toString(), "") + "." + compact.substring(decimalAt + 1)
    } else {
        compact.replace(',', '.')
    }
    val match = AMOUNT_PATTERN.matchEntire(normalized) ?: return null
    val whole = match.groupValues[1].toLongOrNull() ?: return null
    val hundredths = match.groupValues[2].padEnd(2, '0').toLong()

    val total = try {
        Math.addExact(Math.multiplyExact(whole, MINOR_UNITS_PER_WHOLE), hundredths)
    } catch (_: ArithmeticException) {
        return null
    }
    return total
}

/** Whether this is digits in groups of three after the first, such as "1,234,567". */
private fun String.isGroupedBy(separator: Char): Boolean {
    val groups = split(separator)
    return groups.size > 1 &&
        groups.first().length in 1..3 &&
        groups.drop(1).all { it.length == 3 } &&
        groups.all { group -> group.all(Char::isDigit) }
}

/** How amounts are written: 123450 is "1 234,50" in Polish and "1,234.50" in English. */
enum class AmountStyle(val groupSeparator: Char, val decimalMark: Char) {
    POLISH(NON_BREAKING_SPACE, ','),
    ENGLISH(',', '.'),
}

/** Formats non-negative hundredths in [style], without the currency. */
fun formatAmount(amountMinor: Long, style: AmountStyle): String {
    require(amountMinor >= 0) { "Amount must not be negative: $amountMinor" }
    val whole = (amountMinor / MINOR_UNITS_PER_WHOLE)
        .toString()
        .reversed()
        .chunked(3)
        .joinToString(style.groupSeparator.toString())
        .reversed()
    val hundredths = (amountMinor % MINOR_UNITS_PER_WHOLE).toString().padStart(2, '0')
    return "$whole${style.decimalMark}$hundredths"
}
