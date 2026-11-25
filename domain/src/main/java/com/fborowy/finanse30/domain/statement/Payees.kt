package com.fborowy.finanse30.domain.statement

private val ACCOUNT_NUMBER = Regex("""[A-Z]{0,2}\d{10,34}""")

/**
 * The name in a cell about the other party of a payment. Some banks put the account number on the
 * first line and the address after the name, as in "12345678901234567890123456\nJAN KOWALSKI\n
 * UL. DŁUGA 1\n00-001 WARSZAWA"; only the first line that isn't an account number is kept. Empty
 * when the cell holds nothing but an account number.
 */
internal fun partyName(cell: String): String =
    cell.lines()
        .map { it.collapseSpaces() }
        .firstOrNull { it.isNotEmpty() && !it.isAccountNumber() }
        .orEmpty()

private fun String.isAccountNumber(): Boolean = ACCOUNT_NUMBER.matches(replace(" ", "").uppercase())
