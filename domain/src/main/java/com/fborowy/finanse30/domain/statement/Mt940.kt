package com.fborowy.finanse30.domain.statement

import com.fborowy.finanse30.domain.model.normalizeAccountNumber
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * MT940 is the SWIFT statement format that many Polish banks export. Each operation is a :61:
 * line (dates, amount, reference) followed by :86: details, which Polish banks split into
 * numbered subfields (the ZBP layout): ~20 to ~25 hold the title and ~32 and ~33 the other party.
 */

private val TAG = Regex("""^:(\d{2}[A-Z]?):(.*)$""")
private val ENTRY = Regex("""^(\d{6})(\d{4})?(R?[CD])[A-Z]?(\d+,\d*)[NSF][A-Z0-9]{3}([^/]*)(?://.*)?$""")
private val BALANCE = Regex("""^[CD]\d{6}([A-Z]{3})""")
private val CLOSING_BALANCE = Regex("""^([CD])(\d{6})([A-Z]{3})(\d+,\d*)""")
private val SUBFIELD_SEPARATORS = listOf('~', '^', '<')
private val CARD_DATE = Regex("""kart\p{L}*\s+(\d{2}\.\d{2}\.\d{4})""", RegexOption.IGNORE_CASE)
private val CASH_WITHDRAWAL = Regex("""bankomat|wypłata gotówki""", RegexOption.IGNORE_CASE)
private val MT940_DATE = DateTimeFormatter.ofPattern("yyMMdd")
private val TITLE_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Names of Polish banks by the first three digits of their sort code, for showing what was read. */
private val BANKS_BY_CODE = mapOf(
    "102" to "PKO BP",
    "105" to "ING",
    "109" to "Santander",
    "114" to "mBank",
    "116" to "Millennium",
    "124" to "Pekao",
    "160" to "BNP Paribas",
    "203" to "BNP Paribas",
    "249" to "Alior",
)

internal fun looksLikeMt940(bytes: ByteArray): Boolean {
    val start = String(bytes, 0, minOf(bytes.size, 512), Charsets.ISO_8859_1).trimStart()
    return start.startsWith(":20:") || start.contains("\n:61:")
}

internal fun readMt940(bytes: ByteArray): StatementReadResult {
    val lines = decodeMt940Text(bytes).lines()
    val rows = mutableListOf<StatementRow>()
    val balances = mutableListOf<StatementBalance>()
    var account = ""
    var currency: String? = null
    var entry: String? = null
    val details = StringBuilder()
    var lastTag = ""

    fun finishEntry() {
        val line = entry ?: return
        val code = currency
        if (code != null) parseEntry(line, details.toString(), code, account)?.let(rows::add)
        entry = null
        details.clear()
    }

    for (line in lines) {
        val tag = TAG.matchEntire(line)
        if (tag == null) {
            // A continuation of the previous tag; only :86: details span several lines.
            if (lastTag == "86") details.append(line)
            continue
        }
        lastTag = tag.groupValues[1]
        val content = tag.groupValues[2]
        when (lastTag) {
            "25" -> account = content.filter { it.isLetterOrDigit() }
            "60F", "60M" -> currency = BALANCE.find(content)?.groupValues?.get(1)
            "61" -> {
                finishEntry()
                entry = content
            }
            "86" -> details.append(content)
            else -> {
                finishEntry()
                // The final closing balance; an intermediate one (62M) only ends a page.
                if (lastTag == "62F") parseClosingBalance(content)?.let(balances::add)
            }
        }
    }
    finishEntry()

    if (rows.isEmpty() && account.isEmpty()) return StatementReadResult.Unreadable
    val bankName = BANKS_BY_CODE[account.drop(4).take(3)] ?: "MT940"
    return StatementReadResult.Read(
        bankName = bankName,
        rows = rows.withUniqueKeys().map { it.withoutNoise() },
        skippedCount = 0,
        balances = balances,
        accountNumber = normalizeAccountNumber(account),
    )
}

/** ":62F:C261107PLN1234,56" is a credit (positive) balance at the end of 7 November 2026. */
private fun parseClosingBalance(content: String): StatementBalance? {
    val (mark, date, currency, amountText) = CLOSING_BALANCE.find(content.trim())?.destructured ?: return null
    val magnitude = parseSignedMinor(amountText) ?: return null
    return StatementBalance(
        date = LocalDate.parse(date, MT940_DATE),
        amountMinor = if (mark == "D") -magnitude else magnitude,
        currencyCode = currency,
    )
}

private fun parseEntry(line: String, details: String, currency: String, account: String): StatementRow? {
    val match = ENTRY.matchEntire(line.trim()) ?: return null
    val (valueDate, _, mark, amountText, reference) = match.destructured
    val magnitude = parseSignedMinor(amountText) ?: return null
    // A reversed credit (RC) takes money out and a reversed debit (RD) puts it back.
    val amountMinor = if (mark == "D" || mark == "RC") -magnitude else magnitude

    val fields = subfields(details)
    val title = (20..25).mapNotNull { fields[it] }.joinToString(" ").collapseSpaces()
    val payee = (32..33).mapNotNull { fields[it] }.joinToString(" ").collapseSpaces()
    // A card payment is booked days after it's made; the title gives the day it was made.
    val date = CARD_DATE.find(title)?.groupValues?.get(1)?.let { LocalDate.parse(it, TITLE_DATE) }
        ?: LocalDate.parse(valueDate, MT940_DATE)

    val suggestion = when {
        CASH_WITHDRAWAL.containsMatchIn(title) -> RowSuggestion.TRANSFER
        amountMinor < 0 -> RowSuggestion.EXPENSE
        else -> RowSuggestion.INCOME
    }
    val keyBody = reference.trim().ifEmpty { "$valueDate:$payee:$title" }
    return StatementRow(
        date = date,
        amountMinor = amountMinor,
        currencyCode = currency,
        payee = payee,
        description = title,
        suggestion = suggestion,
        importKey = "mt940:$account:$keyBody:${amountMinor.toKeyAmount()}",
        counterpartyAccountNumber = fields[38]?.let(::normalizeAccountNumber),
    )
}

/** Splits ":86:" details into numbered subfields, joining a subfield's repeated parts. */
private fun subfields(details: String): Map<Int, String> {
    val separator = SUBFIELD_SEPARATORS.maxBy { candidate ->
        Regex(Regex.escape(candidate.toString()) + """\d{2}""").findAll(details).count()
    }
    val pattern = Regex(Regex.escape(separator.toString()) + """(\d{2})""")
    val matches = pattern.findAll(details).toList()
    val fields = mutableMapOf<Int, String>()
    matches.forEachIndexed { index, match ->
        val end = matches.getOrNull(index + 1)?.range?.first ?: details.length
        val code = match.groupValues[1].toInt()
        fields[code] = fields[code].orEmpty() + details.substring(match.range.last + 1, end)
    }
    return fields
}

/**
 * MT940 files are plain text in UTF-8, Windows-1250 or the DOS code page 852, which ING uses.
 * The two single-byte encodings put Polish letters at different bytes, so the one that matches
 * more of them wins.
 */
internal fun decodeMt940Text(bytes: ByteArray): String {
    decodeUtf8OrNull(bytes)?.let { return it }
    val cp852Hits = bytes.count { (it.toInt() and 0xFF) in CP852_POLISH.keys }
    val windowsHits = bytes.count { (it.toInt() and 0xFF) in WINDOWS_1250_POLISH }
    return if (cp852Hits > windowsHits) decodeCp852(bytes) else String(bytes, Charset.forName("windows-1250"))
}

/** Code page 852 bytes for Polish letters. Other bytes above 127 are rare in statements. */
private val CP852_POLISH = mapOf(
    0xA4 to 'Ą', 0xA5 to 'ą', 0x8F to 'Ć', 0x86 to 'ć', 0xA8 to 'Ę', 0xA9 to 'ę',
    0x9D to 'Ł', 0x88 to 'ł', 0xE3 to 'Ń', 0xE4 to 'ń', 0xE0 to 'Ó', 0xA2 to 'ó',
    0x97 to 'Ś', 0x98 to 'ś', 0x8D to 'Ź', 0xAB to 'ź', 0xBD to 'Ż', 0xBE to 'ż',
)

private val WINDOWS_1250_POLISH = setOf(
    0xA5, 0xB9, 0xC6, 0xE6, 0xCA, 0xEA, 0xA3, 0xB3, 0xD1, 0xF1, 0xD3, 0xF3, 0x8C, 0x9C, 0x8F, 0x9F, 0xAF, 0xBF,
)

private fun decodeCp852(bytes: ByteArray): String = buildString(bytes.size) {
    for (byte in bytes) {
        val value = byte.toInt() and 0xFF
        append(if (value < 0x80) value.toChar() else CP852_POLISH[value] ?: '?')
    }
}

internal fun String.collapseSpaces(): String = trim().replace(Regex("""\s+"""), " ")
