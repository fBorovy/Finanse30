package com.fborowy.finanse30.domain.statement

import com.fborowy.finanse30.domain.model.normalizeAccountNumber
import java.text.Normalizer
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * An account number anywhere in a text: 20 or more digits, spaced or not, with an optional country
 * code. ING cuts some short to fit its fields. Nothing else in a statement is that long: BLIK and
 * phone numbers have at most 11 digits.
 */
private val ACCOUNT_NUMBER_IN_TEXT = Regex("""(?<![\p{L}\d])(?:[A-Z]{2} ?)?\d(?: ?\d){19,33}(?!\d)""")

/** A card number with its middle hidden, as in "424242------1234" or "4246xx1234". */
private val MASKED_CARD = Regex("""(?<!\d)\d{4,6}[-xX*]{2,}\d{4}(?!\d)""")

private val TEXT_DATES = listOf("yyyy-MM-dd", "dd.MM.yyyy", "dd-MM-yyyy", "dd/MM/yyyy").map(DateTimeFormatter::ofPattern)

/**
 * The row without what says nothing about who was paid: account numbers, masked card numbers, and
 * its own amount, currency and date written into the text. Every format's rows go through this, so
 * a bank read by matching its columns gets it too. Keys aren't changed, so earlier imports are
 * still recognised.
 */
internal fun StatementRow.withoutNoise(): StatementRow =
    copy(payee = payee.withoutNoiseOf(this), description = description.withoutNoiseOf(this))

private fun String.withoutNoiseOf(row: StatementRow): String {
    val amount = "%d[.,]%02d".format(abs(row.amountMinor) / 100, abs(row.amountMinor) % 100)
    val currency = Regex.escape(row.currencyCode)
    // An amount counts only with its currency next to it, so a number in a title stays.
    val amountWithCurrency = Regex("""(?<![\d.,])-?$amount\s*$currency\b|\b$currency\s*-?$amount(?![\d.,])""")
    val dates = TEXT_DATES.map { Regex.escape(row.date.format(it)) }
    val ownDate = Regex("""(?<!\d)(?:${dates.joinToString("|")})(?!\d)""")
    return replace(ACCOUNT_NUMBER_IN_TEXT, " ")
        .replace(MASKED_CARD, " ")
        .replace(amountWithCurrency, " ")
        .replace(ownDate, " ")
        .collapseSpaces()
}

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

/** The account number on a line of its own in a party cell, normalized, or null without one. */
internal fun partyAccount(cell: String): String? = cell.lines().firstNotNullOfOrNull { normalizeAccountNumber(it) }

private fun String.isAccountNumber(): Boolean = ACCOUNT_NUMBER.matches(replace(" ", "").uppercase())

/** "424242------1234 PIOTR ZAWADA RADOM JMP S.A. BIEDRONKA 730 POL 23,45 PLN 2026-09-14". */
private val CARD_PAYMENT = Regex(
    """\d{4,6}[-*X]+\d{4}\s+(.+?)\s+[A-Z]{3}\s+-?\d+(?:[.,]\d{1,2})?\s+[A-Z]{3}\s+\d{4}-\d{2}-\d{2}""",
)

/** How many words of a card holder's name are assumed when it isn't one of the owners' names. */
private const val HOLDER_WORDS = 2

/**
 * The shop in a card payment's description as BNP writes it: the card number, the holder's name,
 * the shop's city and name, then its country, the amount, currency and date. Only the shop's name
 * is kept, such as "JMP S.A. BIEDRONKA 730". The holder is matched to one of [owners]' names in any
 * word order, ignoring case and Polish letters, or taken as two words. A city of two words leaves
 * its second word in front of the shop's name. Returns null for any other text.
 */
fun cardPaymentShop(text: String, owners: Collection<String> = emptyList()): String? {
    val middle = CARD_PAYMENT.matchEntire(text.collapseSpaces())?.groupValues?.get(1) ?: return null
    val words = middle.split(' ')
    val holderWords = owners
        .map { owner -> owner.split(' ').filter { it.isNotEmpty() }.map(::comparable) }
        .filter { name -> name.isNotEmpty() && words.take(name.size).map(::comparable).sorted() == name.sorted() }
        .maxOfOrNull { it.size }
        ?: HOLDER_WORDS
    // The city comes before the shop, so it goes unless it's all there is.
    val shopWords = words.drop(holderWords).let { if (it.size > 1) it.drop(1) else it }
    return shopWords.joinToString(" ").ifEmpty { null }
}

/** A Polish account number, with or without "PL" and spaces in groups of four, then a space. */
private val LEADING_ACCOUNT_NUMBER = Regex("""^(?:PL)?\d{2}(?: ?\d{4}){6}\s+""")

/**
 * What a title given by an earlier import, which joined a party cell's lines, becomes as imports
 * name payees now: a card payment's shop, or the name after an account number. An address after a
 * name stays, because nothing marks where the name ends once the lines are joined. Returns null
 * when [title] isn't one of these.
 */
fun cleanedImportTitle(title: String): String? =
    cardPaymentShop(title)
        ?: LEADING_ACCOUNT_NUMBER.find(title)?.let { title.substring(it.range.last + 1).trim().ifEmpty { null } }

private val NOT_LETTERS = Regex("""[^\p{L}]+""")

private fun nameWords(text: String): List<String> = text.split(NOT_LETTERS).filter { it.isNotEmpty() }.map(::comparable)

/**
 * Whether every word of [name] is in [text], in any order, ignoring case and Polish letters, so
 * "To Piotr Zawada" and "ZAWADA PIOTR" both contain "Piotr Zawada".
 */
fun containsName(text: String, name: String): Boolean {
    val wanted = nameWords(name)
    return wanted.isNotEmpty() && nameWords(text).toSet().containsAll(wanted)
}

/**
 * How many words [a] and [b] have in common, each counted once, ignoring case and Polish letters,
 * so "Refund for a ticket to Kraków" and "TICKET KRAKOW" share 2. Words under 3 letters, such as "a" or
 * "to", don't count, as nearly any two titles share them.
 */
fun sharedWordCount(a: String, b: String): Int {
    fun words(text: String) = nameWords(text).filter { it.length >= 3 }.toSet()
    return (words(a) intersect words(b)).size
}

/** Whether [a] and [b] are the same name, as "ZAWADA PIOTR" and "Piotr Zawada" are. */
fun isSameName(a: String, b: String): Boolean = nameWords(a).sorted() == nameWords(b).sorted()

/** The names in [found] that aren't already [known], each once, compared as [isSameName] does. */
fun newOwnerNames(found: Collection<String>, known: Collection<String>): List<String> =
    found.filter { it.isNotBlank() }.fold(mutableListOf()) { kept, name ->
        if ((known + kept).none { isSameName(it, name) }) kept.add(name.trim())
        kept
    }

private val MARKS = Regex("""\p{Mn}+""")

/** "Wiśniewska" and "WISNIEWSKA" compare as the same word, as cards are printed without Polish letters. */
private fun comparable(word: String): String =
    Normalizer.normalize(word.uppercase().replace('Ł', 'L'), Normalizer.Form.NFD).replace(MARKS, "")
