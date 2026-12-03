package com.fborowy.finanse30.domain.model

/** A bank account number the user's account has, as [normalizeAccountNumber] writes it. */
data class AccountNumber(val number: String, val accountId: Long)

private val POLISH = Regex("""\d{26}""")
private val POLISH_IBAN = Regex("""PL(\d{26})""")
private val IBAN = Regex("""[A-Z]{2}\d{2}[A-Z0-9]{10,30}""")
private val SEPARATORS = Regex("""[\s-]""")

/**
 * [text] as one way of writing an account number, so the same account always compares equal: no
 * spaces or dashes, upper case, and a Polish one without "PL", as Polish banks write it either way.
 * Returns null when it isn't an account number.
 */
fun normalizeAccountNumber(text: String): String? {
    val compact = text.replace(SEPARATORS, "").uppercase()
    POLISH_IBAN.matchEntire(compact)?.let { return it.groupValues[1] }
    return compact.takeIf { POLISH.matches(it) || IBAN.matches(it) }
}

/** "12 3456 7890 …" for a Polish number, and groups of four for an IBAN, as banks show them. */
fun formatAccountNumber(number: String): String =
    if (POLISH.matches(number)) {
        number.take(2) + number.drop(2).chunked(4).joinToString(" ", prefix = " ")
    } else {
        number.chunked(4).joinToString(" ")
    }
