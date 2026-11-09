package com.fborowy.finanse30.domain.money

private val AMOUNT_PATTERN = Regex("""^(\d+)(?:\.(\d{1,2}))?$""")
private const val NON_BREAKING_SPACE = ' '
private const val MINOR_UNITS_PER_WHOLE = 100L

/**
 * Parses user input such as "12", "12,5" or "1 234.50" into hundredths.
 * Returns null unless the text is a positive amount with at most two decimal places.
 */
fun parseAmount(text: String): Long? {
    val normalized = text
        .filterNot { it == ' ' || it == NON_BREAKING_SPACE }
        .replace(',', '.')
    val match = AMOUNT_PATTERN.matchEntire(normalized) ?: return null
    val whole = match.groupValues[1].toLongOrNull() ?: return null
    val hundredths = match.groupValues[2].padEnd(2, '0').toLong()

    val total = try {
        Math.addExact(Math.multiplyExact(whole, MINOR_UNITS_PER_WHOLE), hundredths)
    } catch (_: ArithmeticException) {
        return null
    }
    return total.takeIf { it > 0 }
}

/** Formats non-negative hundredths in Polish style, without the currency: 123450 becomes "1 234,50". */
fun formatAmount(amountMinor: Long): String {
    require(amountMinor >= 0) { "Amount must not be negative: $amountMinor" }
    val whole = (amountMinor / MINOR_UNITS_PER_WHOLE)
        .toString()
        .reversed()
        .chunked(3)
        .joinToString(NON_BREAKING_SPACE.toString())
        .reversed()
    val hundredths = (amountMinor % MINOR_UNITS_PER_WHOLE).toString().padStart(2, '0')
    return "$whole,$hundredths"
}
