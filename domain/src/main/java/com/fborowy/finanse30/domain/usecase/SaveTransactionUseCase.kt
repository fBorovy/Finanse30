package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.RefundDraft
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.checkRefunds
import com.fborowy.finanse30.domain.money.parseAmount
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first

enum class SaveTransactionResult {
    SAVED,
    MISSING_TITLE,
    INVALID_AMOUNT,
    MISSING_CURRENCY,
    MISSING_ACCOUNT,
    MISSING_CATEGORY,

    /** An income's paybacks don't add up; [checkRefunds] says which. */
    INVALID_REFUNDS,

    /** An expense's new amount is less than incomes already paid back of it. */
    AMOUNT_BELOW_PAID_BACK,

    /** An expense that incomes pay back can't change its currency or become an income. */
    PAID_BACK_EXPENSE_CHANGED,
}

/** An expense an income pays back, with the amount typed for it. */
data class RefundInput(val expenseId: Long, val amountText: String)

class SaveTransactionUseCase @Inject constructor(
    private val repository: TransactionRepository,
    private val refundRepository: RefundRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
) {
    /**
     * Updates the transaction with [id], or creates a new one if [id] is null.
     * [groupId] is null for a transaction that isn't in a group.
     *
     * An income's paybacks are replaced with [refunds]. A transaction saved as an expense keeps
     * what pays it back, and loses the paybacks it had as an income.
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
    ): SaveTransactionResult {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return SaveTransactionResult.MISSING_TITLE
        val amountMinor = parseAmount(amountText) ?: return SaveTransactionResult.INVALID_AMOUNT
        if (currencyCode == null) return SaveTransactionResult.MISSING_CURRENCY
        if (account == null) return SaveTransactionResult.MISSING_ACCOUNT
        if (category == null) return SaveTransactionResult.MISSING_CATEGORY

        val allLinks = refundRepository.getAllLinks()
        val rates = Rates(exchangeRateRepository.observeRates().first())
        val isIncome = category.type == TransactionType.INCOME
        if (id != null) {
            val previous = repository.getTransaction(id)
            val paidBack = Refunds(allLinks, rates).paidBackOf(id)
            // A payback still waiting for its rate counts too, as the expense's currency would change its meaning.
            val isPaidBack = allLinks.any { it.expenseId == id }
            if (previous != null && previous.type == TransactionType.EXPENSE && isPaidBack) {
                if (isIncome || currencyCode != previous.currencyCode) return SaveTransactionResult.PAID_BACK_EXPENSE_CHANGED
                if (amountMinor < paidBack) return SaveTransactionResult.AMOUNT_BELOW_PAID_BACK
            }
        }

        val links = if (isIncome) {
            val drafts = refunds.mapNotNull { refund ->
                // An expense deleted meanwhile has nothing left to pay back.
                repository.getTransaction(refund.expenseId)
                    ?.takeIf { it.type == TransactionType.EXPENSE }
                    ?.let { RefundDraft(it, parseAmount(refund.amountText)) }
            }
            val problems = checkRefunds(amountMinor, currencyCode, date, drafts, allLinks.filter { it.incomeId != id }, rates)
            if (!problems.isEmpty) return SaveTransactionResult.INVALID_REFUNDS
            drafts.map { it.expense.id to it.amountMinor!! }
        } else {
            emptyList()
        }

        val input = TransactionInput(
            title = trimmedTitle,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            date = date,
            accountId = account.id,
            categoryId = category.id,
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
                links.map { (expenseId, amount) -> RefundLink(savedId, expenseId, amount) },
            )
        }
        return SaveTransactionResult.SAVED
    }
}
