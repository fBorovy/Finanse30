package com.fborowy.finanse30.domain.statement

import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.ExistingEntryKeys
import com.fborowy.finanse30.domain.model.ImportBatch
import com.fborowy.finanse30.domain.model.ImportedTransaction
import com.fborowy.finanse30.domain.model.LinkToSaved
import com.fborowy.finanse30.domain.model.ImportedTransfer
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.TransferInput
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** How many days apart a statement row and an entry typed by hand can be and still match. */
const val MATCH_DAYS = 3

/** What to do with one statement row. A null category or account still has to be chosen. */
sealed interface ImportDecision {
    data class Expense(val categoryId: Long?) : ImportDecision
    data class Income(val categoryId: Long?) : ImportDecision

    /** Money moved between the imported account and [otherAccountId]. */
    data class Transfer(val otherAccountId: Long?) : ImportDecision

    /** Money exchanged inside the imported account, into [PreviewRow.exchangeReceived]. */
    data object Exchange : ImportDecision
    data object Skip : ImportDecision
}

/** An entry already in the app that a statement row most likely is. */
sealed interface ExistingMatch {
    val date: LocalDate

    data class OfTransaction(val transaction: Transaction) : ExistingMatch {
        override val date get() = transaction.date
    }

    /** The row is the [transfer] seen from the account it left ([isFromSide]) or reached. */
    data class OfTransfer(val transfer: Transfer, val isFromSide: Boolean) : ExistingMatch {
        override val date get() = transfer.date
    }

    /** Both sides of an exchange row are the exchange [transfer], from an account to itself. */
    data class OfExchange(val transfer: Transfer) : ExistingMatch {
        override val date get() = transfer.date
    }
}

/**
 * A statement row as the preview shows it. When [match] is set and [useMatch] is true, saving
 * attaches the row's key to that entry instead of adding it again; otherwise [decision] applies.
 * [rule] is the keyword whose rule filled in the decision. [title] is the title the user typed;
 * when it is null, a transaction is titled by [suggestedTitle]. A blank one is a problem for a
 * transaction, and leaves a transfer or exchange untitled.
 */
data class PreviewRow(
    val row: StatementRow,
    val decision: ImportDecision,
    val match: ExistingMatch? = null,
    val useMatch: Boolean = match != null,
    val rule: String? = null,
    val title: String? = null,
    /**
     * When [row] is the money going out of a currency exchange, the row with the money that came
     * in. The two are shown and saved as one, so only [ImportDecision.Exchange] imports this one; any
     * other decision leaves it out.
     */
    val exchangeReceived: StatementRow? = null,
    /**
     * A currency not on the user's list, which the suggestion had to do without: [row]'s own, so it
     * is skipped, or the other side's of its exchange, so it isn't suggested as an exchange. It
     * stays while the user changes the row, so the screen can still offer to add the currency.
     */
    val missingCurrency: String? = null,
    /** True once the user changed the row, which a currency added later then leaves as it is. */
    val isDecided: Boolean = false,
    /**
     * Saved transactions linked to the row once it is saved as a transaction: the expenses money
     * coming in pays back, or the incomes covering money going out. Other decisions ignore them.
     */
    val links: List<LinkToSaved> = emptyList(),
    /**
     * When [row] is the side on the list of an exchange split up for [missingCurrency], the other
     * side. The bank's text may name only one currency, such as "Exchanged to PLN" on both sides,
     * so this tells which currency and how much of it went the other way.
     */
    val exchangeOtherSide: StatementRow? = null,
)

data class ImportPreview(
    val rows: List<PreviewRow>,
    /** Rows imported before, which aren't shown again. */
    val alreadyImportedCount: Int,
)

/**
 * Prepares rows read from a statement of [accountId] for the user to check.
 *
 * Rows whose key is in [importedKeys] are left out. A row matching an entry typed by hand in
 * [existingTransactions] or [existingTransfers] (same account, amount and currency, at most
 * [MATCH_DAYS] apart, with no key yet) is linked to it; each entry is used once, by the row
 * closest in date. A paired exchange matches an exchange typed by hand with both of its amounts
 * instead. Other rows get a decision from [rules] or from what the statement suggests. A
 * row whose payee has one of [ownerNames] is money from or to the user's other account, so without
 * a rule it's suggested as a transfer. A row whose other party has an account number in
 * [accountsByNumber], which maps numbers to their accounts, is a transfer to or from that account; an
 * account number is exact, so this comes before rules.
 *
 * Both sides of a currency exchange (rows suggested as [RowSuggestion.EXCHANGE] with the same
 * [StatementRow.exchangeKey], one going out and one coming in another currency) become one row: the
 * one going out, with the other as [PreviewRow.exchangeReceived], suggested as an exchange. A side
 * without its pair, such as an exchange into a currency whose statement isn't imported, is skipped
 * unless a rule gives it another account or a category for its direction.
 *
 * A row in a currency not in [currencyCodes] is skipped, as it can't be saved. An exchange with such
 * a currency stays two rows, and its side in a currency on the list is suggested as an expense or
 * income, such as PLN spent on JPY for a trip. Both are marked with [PreviewRow.missingCurrency],
 * and the side on the list keeps the other as [PreviewRow.exchangeOtherSide].
 *
 * Rows come oldest first. A file listing the newest first is read backwards, so rows on the same day
 * also keep the order they happened in, and are saved in that order.
 */
fun buildImportPreview(
    accountId: Long,
    rows: List<StatementRow>,
    importedKeys: Set<String>,
    rules: List<PayeeRule>,
    categories: List<Category>,
    existingTransactions: List<Transaction>,
    existingTransfers: List<Transfer>,
    currencyCodes: Set<String>,
    ownerNames: Collection<String> = emptyList(),
    accountsByNumber: Map<String, Long> = emptyMap(),
): ImportPreview {
    val unimported = rows.oldestFirst().filterNot { it.importKey in importedKeys }
    val (exchanges, outsideList) = pairExchanges(unimported).entries
        .partition { (out, into) -> out.currencyCode in currencyCodes && into.currencyCode in currencyCodes }
        .let { (kept, split) -> kept.associate { it.toPair() } to split }
    // Each side of an exchange split up, with the currency it misses and the other side.
    val splitSides = outsideList.flatMap { (out, into) ->
        val missing = if (out.currencyCode in currencyCodes) into.currencyCode else out.currencyCode
        listOf(out to (missing to into), into to (missing to out))
    }.toMap()
    val received = exchanges.values.toSet()
    val newRows = unimported.filterNot { it in received }
    val matches = findMatches(accountId, newRows, exchanges, existingTransactions, existingTransfers)
    val categoryTypes = categories.associate { it.id to it.type }

    val previewRows = newRows.mapIndexed { index, row ->
        val exchangeReceived = exchanges[row]
        if (exchangeReceived != null) {
            return@mapIndexed PreviewRow(row, ImportDecision.Exchange, match = matches[index], exchangeReceived = exchangeReceived)
        }
        if (row.currencyCode !in currencyCodes) {
            return@mapIndexed PreviewRow(row, ImportDecision.Skip, missingCurrency = row.currencyCode)
        }
        val (missingCurrency, exchangeOtherSide) = splitSides[row] ?: (null to null)
        // A side of a split exchange is money spent or got back, like any other row.
        val decided = if (missingCurrency == null) {
            row
        } else {
            row.copy(suggestion = if (row.amountMinor < 0) RowSuggestion.EXPENSE else RowSuggestion.INCOME)
        }
        val rule = rules.matching(row.payee)
        val isOwner = ownerNames.any { containsName(row.payee, it) }
        // The statement's own account can be on a row too, such as a payment between its sub-accounts.
        val otherAccountId = row.counterpartyAccountNumber?.let(accountsByNumber::get)?.takeIf { it != accountId }
        val decision = decide(decided, rule?.target, categoryTypes, isOwner, otherAccountId)
        // A rule that can't tell what an unpaired side of an exchange is didn't fill it in.
        val usedRule = rule.takeUnless { decided.suggestion == RowSuggestion.EXCHANGE && decision == ImportDecision.Skip }
        PreviewRow(
            row = row,
            decision = decision,
            match = matches[index],
            rule = usedRule?.keyword,
            title = usedRule?.title,
            missingCurrency = missingCurrency,
            exchangeOtherSide = exchangeOtherSide,
        )
    }
    return ImportPreview(previewRows, alreadyImportedCount = rows.size - unimported.size)
}

/**
 * The rows of [fresh], a preview prepared again after [currencyCode] was added to the list, in place
 * of the rows of [current] that were suggested without it. Rows that miss another currency stay as
 * they are, and so do rows the user decided on, such as a category chosen for a row in that
 * currency. The two sides of an exchange split up for it become one exchange again even when the
 * user decided on one, as being an exchange is what the currency was missing for.
 */
fun resuggestWithCurrency(current: List<PreviewRow>, fresh: List<PreviewRow>, currencyCode: String): List<PreviewRow> {
    val currentByKey = current.flatMap { row -> row.importKeys().map { it to row } }.toMap()
    val kept = mutableSetOf<String>()
    return fresh.flatMap { row ->
        val before = row.importKeys().mapNotNull(currentByKey::get).distinct()
        val missedIt = before.all { it.missingCurrency == currencyCode }
        if (missedIt && (before.none { it.isDecided } || row.exchangeReceived != null)) {
            listOf(row)
        } else {
            before.filter { kept.add(it.row.importKey) }
        }
    }
}

/** The keys of the statement rows this preview row stands for. */
private fun PreviewRow.importKeys(): List<String> = listOfNotNull(row.importKey, exchangeReceived?.importKey)

/**
 * Each exchange row going out, with the row of the same exchange coming in another currency. Each
 * row is used once, the earliest in the file first.
 */
private fun pairExchanges(rows: List<StatementRow>): Map<StatementRow, StatementRow> {
    val incoming = rows
        .filter { it.suggestion == RowSuggestion.EXCHANGE && it.exchangeKey != null && it.amountMinor > 0 }
        .toMutableList()
    return rows
        .filter { it.suggestion == RowSuggestion.EXCHANGE && it.exchangeKey != null && it.amountMinor < 0 }
        .mapNotNull { out ->
            val into = incoming.firstOrNull { it.exchangeKey == out.exchangeKey && it.currencyCode != out.currencyCode }
                ?: return@mapNotNull null
            incoming.remove(into)
            out to into
        }
        .toMap()
}

/** These rows sorted by date, read backwards first when they run from the newest to the oldest. */
private fun List<StatementRow>.oldestFirst(): List<StatementRow> {
    val inOrder = if (size > 1 && first().date > last().date) asReversed() else this
    return inOrder.sortedBy { it.date }
}

/** The rule with the longest keyword found in [payee], ignoring case. */
private fun List<PayeeRule>.matching(payee: String): PayeeRule? {
    val upper = payee.uppercase()
    return filter { it.keyword.isNotBlank() && upper.contains(it.keyword.uppercase()) }.maxByOrNull { it.keyword.length }
}

private fun decide(
    row: StatementRow,
    target: PayeeRuleTarget?,
    categoryTypes: Map<Long, TransactionType>,
    isOwner: Boolean,
    otherAccountId: Long?,
): ImportDecision {
    val isOut = row.amountMinor < 0
    val type = if (isOut) TransactionType.EXPENSE else TransactionType.INCOME
    // A rule's category only fits rows going the same way, such as a refund from a shop.
    val categoryId = (target as? PayeeRuleTarget.Category)?.categoryId?.takeIf { categoryTypes[it] == type }
    return when {
        row.suggestion == RowSuggestion.SKIP -> ImportDecision.Skip
        // A side of an exchange without its pair can't be saved as one, but a rule can say what it is,
        // such as money spent on a currency the user doesn't keep.
        row.suggestion == RowSuggestion.EXCHANGE -> when {
            target is PayeeRuleTarget.OwnAccount -> ImportDecision.Transfer(target.accountId)
            categoryId != null -> if (isOut) ImportDecision.Expense(categoryId) else ImportDecision.Income(categoryId)
            else -> ImportDecision.Skip
        }
        otherAccountId != null -> ImportDecision.Transfer(otherAccountId)
        target is PayeeRuleTarget.OwnAccount -> ImportDecision.Transfer(target.accountId)
        row.suggestion == RowSuggestion.TRANSFER -> ImportDecision.Transfer(null)
        // A rule the user made knows better, such as a category for the owner's own business.
        isOwner && target == null -> ImportDecision.Transfer(null)
        else -> if (isOut) ImportDecision.Expense(categoryId) else ImportDecision.Income(categoryId)
    }
}

/**
 * Entries typed by hand that [rows] most likely are. A paired exchange row, a key of [exchanges],
 * matches only an exchange typed by hand, with both of its amounts; other rows match a transaction
 * or one side of a transfer.
 */
private fun findMatches(
    accountId: Long,
    rows: List<StatementRow>,
    exchanges: Map<StatementRow, StatementRow>,
    transactions: List<Transaction>,
    transfers: List<Transfer>,
): Map<Int, ExistingMatch> {
    val candidates = transactions
        .filter { it.accountId == accountId && it.importKey == null }
        .map { ExistingMatch.OfTransaction(it) } +
        transfers.filter { it.fromAccountId == accountId && it.fromImportKey == null }
            .map { ExistingMatch.OfTransfer(it, isFromSide = true) } +
        transfers.filter { it.toAccountId == accountId && it.toImportKey == null }
            .map { ExistingMatch.OfTransfer(it, isFromSide = false) }
    val exchangeCandidates = transfers
        .filter { it.fromAccountId == accountId && it.isExchange && it.fromImportKey == null && it.toImportKey == null }
        .map { ExistingMatch.OfExchange(it) }

    // Every possible pair, closest dates first, so each row and entry is used once.
    val pairs = rows.withIndex().flatMap { (index, row) ->
        val received = exchanges[row]
        val fitting = if (received != null) {
            exchangeCandidates.filter { it.fits(row, received) }
        } else {
            candidates.filter { it.fits(row) }
        }
        fitting.map { Triple(index, it, abs(ChronoUnit.DAYS.between(row.date, it.date))) }
    }.sortedWith(compareBy({ it.third }, { it.first }))

    val matches = mutableMapOf<Int, ExistingMatch>()
    val usedEntries = mutableSetOf<Any>()
    for ((index, match, _) in pairs) {
        val entries = match.entryIdentities()
        if (index in matches || entries.any { it in usedEntries }) continue
        matches[index] = match
        usedEntries.addAll(entries)
    }
    return matches
}

private fun ExistingMatch.fits(row: StatementRow): Boolean {
    if (abs(ChronoUnit.DAYS.between(row.date, date)) > MATCH_DAYS) return false
    val magnitude = abs(row.amountMinor)
    return when (this) {
        is ExistingMatch.OfTransaction -> {
            val expectedType = if (row.amountMinor < 0) TransactionType.EXPENSE else TransactionType.INCOME
            transaction.type == expectedType && transaction.amountMinor == magnitude &&
                transaction.currencyCode == row.currencyCode
        }
        is ExistingMatch.OfTransfer -> if (isFromSide) {
            row.amountMinor < 0 && transfer.sentAmountMinor == magnitude && transfer.sentCurrencyCode == row.currencyCode
        } else {
            row.amountMinor > 0 && transfer.receivedAmountMinor == magnitude &&
                transfer.receivedCurrencyCode == row.currencyCode
        }
        is ExistingMatch.OfExchange -> false
    }
}

/** Whether the exchange typed by hand sent what [out] took and received what [received] brought. */
private fun ExistingMatch.OfExchange.fits(out: StatementRow, received: StatementRow): Boolean =
    abs(ChronoUnit.DAYS.between(out.date, date)) <= MATCH_DAYS &&
        transfer.sentAmountMinor == abs(out.amountMinor) && transfer.sentCurrencyCode == out.currencyCode &&
        transfer.receivedAmountMinor == received.amountMinor && transfer.receivedCurrencyCode == received.currencyCode

/**
 * A transfer can be matched once from each side, so its side is part of its identity. An exchange
 * takes both sides.
 */
private fun ExistingMatch.entryIdentities(): List<Any> = when (this) {
    is ExistingMatch.OfTransaction -> listOf("t" to transaction.id)
    is ExistingMatch.OfTransfer -> listOf(Triple("x", transfer.id, isFromSide))
    is ExistingMatch.OfExchange -> listOf(Triple("x", transfer.id, true), Triple("x", transfer.id, false))
}

/** Why a preview can't be saved yet. */
sealed interface ImportProblem {
    val row: StatementRow

    data class MissingCategory(override val row: StatementRow) : ImportProblem
    data class MissingOtherAccount(override val row: StatementRow) : ImportProblem

    /** The user cleared a transaction's title, so they most likely meant to type another. */
    data class MissingTitle(override val row: StatementRow) : ImportProblem

    /** Transferring to the account being imported would be a transfer to itself. */
    data class SameAccount(override val row: StatementRow) : ImportProblem

    /** [currencyCode] is [row]'s, or for an exchange the one it was exchanged into. */
    data class CurrencyNotOnList(override val row: StatementRow, val currencyCode: String = row.currencyCode) : ImportProblem

    /** The saved transactions linked to the row don't add up; [checkNewLinks] says how. */
    data class InvalidLinks(override val row: StatementRow) : ImportProblem
}

sealed interface BatchResult {
    data class Ready(val batch: ImportBatch) : BatchResult
    data class Problems(val problems: List<ImportProblem>) : BatchResult
}

/**
 * Turns the checked preview into what gets saved. Rows linked to an entry give it their key;
 * other rows become transactions or transfers of [accountId], unless skipped. An exchange becomes a
 * transfer from [accountId] to itself, keyed by both of its rows. [rules] are saved too,
 * and so are [balances] as [accountId]'s balance entries, except in a currency not on the list.
 */
fun buildImportBatch(
    accountId: Long,
    rows: List<PreviewRow>,
    currencyCodes: Set<String>,
    rules: List<NewPayeeRule> = emptyList(),
    balances: List<StatementBalance> = emptyList(),
): BatchResult {
    val problems = mutableListOf<ImportProblem>()
    val transactions = mutableListOf<ImportedTransaction>()
    val transfers = mutableListOf<ImportedTransfer>()
    val transactionKeys = mutableMapOf<Long, String>()
    val transferKeys = mutableMapOf<Long, Pair<String?, String?>>()

    for (preview in rows) {
        val row = preview.row
        val match = preview.match
        if (match != null && preview.useMatch) {
            when (match) {
                is ExistingMatch.OfTransaction -> transactionKeys[match.transaction.id] = row.importKey
                is ExistingMatch.OfTransfer -> transferKeys[match.transfer.id] =
                    if (match.isFromSide) row.importKey to null else null to row.importKey
                is ExistingMatch.OfExchange -> transferKeys[match.transfer.id] =
                    row.importKey to checkNotNull(preview.exchangeReceived) { "An exchange needs both of its rows" }.importKey
            }
            continue
        }
        val decision = preview.decision
        if (decision != ImportDecision.Skip && row.currencyCode !in currencyCodes) {
            problems.add(ImportProblem.CurrencyNotOnList(row))
            continue
        }
        val magnitude = abs(row.amountMinor)
        when (decision) {
            ImportDecision.Skip -> Unit
            ImportDecision.Exchange -> {
                val received = checkNotNull(preview.exchangeReceived) { "An exchange needs the row it was exchanged into" }
                if (received.currencyCode !in currencyCodes) {
                    problems.add(ImportProblem.CurrencyNotOnList(row, received.currencyCode))
                    continue
                }
                val input = TransferInput(
                    title = preview.typedTitle(),
                    date = row.date,
                    fromAccountId = accountId,
                    sentAmountMinor = magnitude,
                    sentCurrencyCode = row.currencyCode,
                    toAccountId = accountId,
                    receivedAmountMinor = received.amountMinor,
                    receivedCurrencyCode = received.currencyCode,
                )
                transfers.add(ImportedTransfer(input, fromImportKey = row.importKey, toImportKey = received.importKey))
            }
            is ImportDecision.Expense, is ImportDecision.Income -> {
                val categoryId = (decision as? ImportDecision.Expense)?.categoryId
                    ?: (decision as? ImportDecision.Income)?.categoryId
                if (categoryId == null) {
                    problems.add(ImportProblem.MissingCategory(row))
                } else if (preview.title != null && preview.title.isBlank()) {
                    problems.add(ImportProblem.MissingTitle(row))
                } else {
                    val input = TransactionInput(
                        title = preview.typedTitle() ?: row.suggestedTitle(),
                        amountMinor = magnitude,
                        currencyCode = row.currencyCode,
                        date = row.date,
                        accountId = accountId,
                        categoryId = categoryId,
                        groupId = null,
                    )
                    transactions.add(
                        if (decision is ImportDecision.Income) {
                            ImportedTransaction(input, row.importKey, linkedExpenses = preview.links)
                        } else {
                            ImportedTransaction(input, row.importKey, linkedIncomes = preview.links)
                        },
                    )
                }
            }
            is ImportDecision.Transfer -> {
                val other = decision.otherAccountId
                when {
                    other == null -> problems.add(ImportProblem.MissingOtherAccount(row))
                    other == accountId -> problems.add(ImportProblem.SameAccount(row))
                    else -> {
                        val isOut = row.amountMinor < 0
                        val input = TransferInput(
                            title = preview.typedTitle(),
                            date = row.date,
                            fromAccountId = if (isOut) accountId else other,
                            sentAmountMinor = magnitude,
                            sentCurrencyCode = row.currencyCode,
                            toAccountId = if (isOut) other else accountId,
                            receivedAmountMinor = magnitude,
                            receivedCurrencyCode = row.currencyCode,
                        )
                        transfers.add(
                            ImportedTransfer(
                                input,
                                fromImportKey = row.importKey.takeIf { isOut },
                                toImportKey = row.importKey.takeUnless { isOut },
                            ),
                        )
                    }
                }
            }
        }
    }

    if (problems.isNotEmpty()) return BatchResult.Problems(problems)
    return BatchResult.Ready(
        ImportBatch(
            transactions = transactions,
            transfers = transfers,
            existingEntryKeys = ExistingEntryKeys(transactionKeys, transferKeys),
            rules = rules,
            // A balance in a currency the user doesn't keep would make the whole save fail.
            balances = balances
                .filter { it.currencyCode in currencyCodes }
                .map { BalanceEntryInput(accountId, it.date, it.amountMinor, it.currencyCode) },
        ),
    )
}

/** A transaction needs a title; the payee is the most recognisable one. */
/** The title an imported transaction gets unless the user types another: its payee, else its description. */
fun StatementRow.suggestedTitle(): String = payee.ifBlank { description }.ifBlank { importKey.substringBefore(':') }

private fun PreviewRow.typedTitle(): String? = title?.trim()?.takeIf { it.isNotEmpty() }

private val DIGITS = Regex("""\d""")
private val NON_LETTERS = Regex("""[^\p{L}]""")

/**
 * Proposes a rule keyword for [payee]: its first three words without numbers, in upper case, so
 * "JMP S.A. BIEDRONKA 730 RADOM" gives "JMP S.A. BIEDRONKA". The user can edit it.
 */
fun suggestKeyword(payee: String): String {
    val words = payee.uppercase().split(' ').filter { it.isNotBlank() }
    val withoutNumbers = words.filterNot { DIGITS.containsMatchIn(it) }
    if (withoutNumbers.isNotEmpty()) return withoutNumbers.take(3).joinToString(" ")
    // Payees like "Revolut**9475*" are a single word with a number in it.
    return words.firstOrNull()?.replace(NON_LETTERS, "").orEmpty()
}
