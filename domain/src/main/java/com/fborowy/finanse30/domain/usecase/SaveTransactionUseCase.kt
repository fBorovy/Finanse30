package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.CoverDraft
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.RefundDraft
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.checkCovers
import com.fborowy.finanse30.domain.money.checkRefunds
import com.fborowy.finanse30.domain.money.parseAmount
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** What stops a transaction from being saved. Saving reports every one at once. */
enum class TransactionProblem {
    MISSING_TITLE,
    INVALID_AMOUNT,
    MISSING_CURRENCY,
    MISSING_ACCOUNT,
    MISSING_CATEGORY,

    /** An income's paybacks don't add up; [checkRefunds] says which. */
    INVALID_REFUNDS,

    /** The incomes covering an expense don't add up; [checkCovers] says which. */
    INVALID_COVERS,

    /** An expense's new amount is less than incomes already paid back of it. */
    AMOUNT_BELOW_PAID_BACK,

    /** An expense that incomes pay back can't change its currency or become an income. */
    PAID_BACK_EXPENSE_CHANGED,
}

/** An expense an income pays back, with the amount typed for it. */
data class RefundInput(val expenseId: Long, val amountText: String)

/** An income covering an expense, with the amount typed for it in the income's currency. */
data class CoverInput(val incomeId: Long, val amountText: String)

class SaveTransactionUseCase @Inject constructor(
    private val repository: TransactionRepository,
    private val refundRepository: RefundRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
) {
    /**
     * Updates the transaction with [id], or creates a new one if [id] is null.
     * [groupId] is null for a transaction that isn't in a group.
     *
     * An income's paybacks are replaced with [refunds]. A transaction saved as an expense loses
     * the paybacks it had as an income, and what covers it is replaced with [covers], the same
     * links seen from the expense; with null [covers] it keeps them. An expense becoming an income
     * keeps nothing that covered it, so it can only become one with [covers] empty.
     *
     * Returns every problem found, so the form can mark each field at once; nothing is saved
     * unless there are none. A check that needs a missing value is skipped, as that value is
     * reported already.
     */
    suspend operator fun invoke(
        id: Long?,
        title: String,
        amountText: String,
        currencyCode: String?,
        account: Account?,
        category: Category?,
        date: LocalDate,
        groupId: Long?,
        refunds: List<RefundInput> = emptyList(),
        covers: List<CoverInput>? = null,
    ): Set<TransactionProblem> {
        val problems = mutableSetOf<TransactionProblem>()
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) problems += TransactionProblem.MISSING_TITLE
        val amountMinor = parseAmount(amountText)
        if (amountMinor == null) problems += TransactionProblem.INVALID_AMOUNT
        if (currencyCode == null) problems += TransactionProblem.MISSING_CURRENCY
        if (account == null) problems += TransactionProblem.MISSING_ACCOUNT
        if (category == null) problems += TransactionProblem.MISSING_CATEGORY

        val allLinks = refundRepository.getAllLinks()
        val rates = Rates(exchangeRateRepository.observeRates().first())
        val isIncome = category?.type == TransactionType.INCOME
        val coverDrafts = covers.orEmpty().mapNotNull { cover ->
            // An income deleted meanwhile covers nothing.
            repository.getTransaction(cover.incomeId)
                ?.takeIf { it.type == TransactionType.INCOME }
                ?.let { CoverDraft(it, parseAmount(cover.amountText)) }
        }
        if (id != null) {
            val previous = repository.getTransaction(id)
            // A payback still waiting for its rate counts too, as the expense's currency would change its meaning.
            val isPaidBack = if (covers != null) coverDrafts.isNotEmpty() else allLinks.any { it.expenseId == id }
            if (previous != null && previous.type == TransactionType.EXPENSE && isPaidBack) {
                if (isIncome || (currencyCode != null && currencyCode != previous.currencyCode)) {
                    problems += TransactionProblem.PAID_BACK_EXPENSE_CHANGED
                }
                // With covers given, the check below compares them with the new amount instead.
                val paidBack = Refunds(allLinks, rates).paidBackOf(id)
                if (covers == null && amountMinor != null && amountMinor < paidBack) {
                    problems += TransactionProblem.AMOUNT_BELOW_PAID_BACK
                }
            }
        }
        val isExpense = category?.type == TransactionType.EXPENSE
        if (isExpense && covers != null &&
            !checkCovers(amountMinor, currencyCode, coverDrafts, allLinks.filter { it.expenseId != id }, rates).isEmpty
        ) {
            problems += TransactionProblem.INVALID_COVERS
        }

        val drafts = if (isIncome) {
            refunds.mapNotNull { refund ->
                // An expense deleted meanwhile has nothing left to pay back.
                repository.getTransaction(refund.expenseId)
                    ?.takeIf { it.type == TransactionType.EXPENSE }
                    ?.let { RefundDraft(it, parseAmount(refund.amountText)) }
            }
        } else {
            emptyList()
        }
        if (isIncome && !checkRefunds(amountMinor, currencyCode, date, drafts, allLinks.filter { it.incomeId != id }, rates).isEmpty) {
            problems += TransactionProblem.INVALID_REFUNDS
        }
        if (problems.isNotEmpty()) return problems
        // With no problems, every value checked above is there.

        val input = TransactionInput(
            title = trimmedTitle,
            amountMinor = amountMinor!!,
            currencyCode = currencyCode!!,
            date = date,
            accountId = account!!.id,
            categoryId = category!!.id,
            groupId = groupId,
        )
        val savedId = if (id == null) {
            repository.addTransaction(input)
        } else {
            repository.updateTransaction(id, input)
            id
        }
        // A new expense has no paybacks to clear.
        if (isIncome || id != null) {
            refundRepository.setLinksOfIncome(
                savedId,
                drafts.map { RefundLink(savedId, it.expense.id, it.amountMinor!!) },
            )
        }
        if (covers != null && (isExpense || id != null)) {
            refundRepository.setLinksOfExpense(
                savedId,
                if (isExpense) coverDrafts.map { RefundLink(it.income.id, savedId, it.amountMinor!!) } else emptyList(),
            )
        }
        return emptySet()
    }
}
