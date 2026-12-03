package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.LinkToSaved
import com.fborowy.finanse30.domain.model.RefundConversion
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import java.time.LocalDate

/**
 * A transaction about to be created, such as by an import, with the saved transactions linked to
 * it: the expenses it pays back when [isIncome], or else the incomes covering it. [key] tells it
 * apart from the others created with it.
 */
data class NewLinkedTransaction(
    val key: String,
    val isIncome: Boolean,
    val amountMinor: Long,
    val currencyCode: String,
    val date: LocalDate,
    val links: List<LinkToSaved>,
)

/**
 * What's wrong with a new transaction's links, checked from its own side: as an income's paybacks
 * or as an expense's covers. [hasMissing] is set when a linked transaction is gone or isn't of the
 * type a link needs.
 */
data class NewLinksProblems(
    val refunds: RefundProblems = RefundProblems.NONE,
    val covers: CoverProblems = CoverProblems.NONE,
    val hasMissing: Boolean = false,
) {
    val isEmpty: Boolean get() = refunds.isEmpty && covers.isEmpty && !hasMissing
}

/**
 * Checks each of [transactions]' links as the form checks one entry's, and returns the problems by
 * key of those that have any. [saved] are the saved transactions by id. What every link in
 * [savedLinks] and every other new transaction's links take counts against what's left, so two new
 * transactions can't both use up the same saved one.
 */
fun checkNewLinks(
    transactions: List<NewLinkedTransaction>,
    saved: Map<Long, Transaction>,
    savedLinks: List<RefundLink>,
    rates: Rates,
): Map<String, NewLinksProblems> {
    // A new transaction has no id yet, so each stands in with a negative one.
    val pending = transactions.withIndex().associate { (index, transaction) ->
        transaction.key to transaction.pendingLinks(placeholderId = -(index + 1L), saved)
    }
    return transactions.mapNotNull { transaction ->
        if (transaction.links.isEmpty()) return@mapNotNull null
        val others = savedLinks + pending.filterKeys { it != transaction.key }.values.flatten()
        val linkedType = if (transaction.isIncome) TransactionType.EXPENSE else TransactionType.INCOME
        val linked = transaction.links.mapNotNull { link ->
            saved[link.transactionId]?.takeIf { it.type == linkedType }?.let { it to link.amountMinor }
        }
        val hasMissing = linked.size != transaction.links.size
        val problems = if (transaction.isIncome) {
            NewLinksProblems(
                refunds = checkRefunds(
                    transaction.amountMinor,
                    transaction.currencyCode,
                    transaction.date,
                    linked.map { (expense, amount) -> RefundDraft(expense, amount) },
                    others,
                    rates,
                ),
                hasMissing = hasMissing,
            )
        } else {
            NewLinksProblems(
                covers = checkCovers(
                    transaction.amountMinor,
                    transaction.currencyCode,
                    linked.map { (income, amount) -> CoverDraft(income, amount) },
                    others,
                    rates,
                ),
                hasMissing = hasMissing,
            )
        }
        problems.takeUnless { it.isEmpty }?.let { transaction.key to it }
    }.toMap()
}

/**
 * The links [transactions] would add, each new one standing in with a negative id, to count with
 * saved links what's left of the saved transactions they link to.
 */
fun pendingLinks(transactions: List<NewLinkedTransaction>, saved: Map<Long, Transaction>): List<RefundLink> =
    transactions.withIndex().flatMap { (index, transaction) -> transaction.pendingLinks(-(index + 1L), saved) }

/** The links this transaction would add, with [placeholderId] for its own id. */
private fun NewLinkedTransaction.pendingLinks(placeholderId: Long, saved: Map<Long, Transaction>): List<RefundLink> =
    links.mapNotNull { link ->
        val other = saved[link.transactionId] ?: return@mapNotNull null
        if (isIncome) {
            RefundLink(placeholderId, other.id, link.amountMinor, conversion(currencyCode, date, other.currencyCode))
        } else {
            RefundLink(other.id, placeholderId, link.amountMinor, conversion(other.currencyCode, other.date, currencyCode))
        }
    }

/** How a link converts, as the database gives it: only between two currencies, at the income's date. */
private fun conversion(incomeCurrencyCode: String, incomeDate: LocalDate, expenseCurrencyCode: String): RefundConversion? =
    if (incomeCurrencyCode == expenseCurrencyCode) null else RefundConversion(incomeCurrencyCode, incomeDate, expenseCurrencyCode)
