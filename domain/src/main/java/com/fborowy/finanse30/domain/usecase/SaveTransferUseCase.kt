package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.money.parseAmount
import com.fborowy.finanse30.domain.repository.TransferRepository
import java.time.LocalDate
import javax.inject.Inject

/** What stops a transfer from being saved. Saving reports every one at once. */
enum class TransferProblem {
    INVALID_AMOUNT,
    MISSING_CURRENCY,
    MISSING_FROM_ACCOUNT,
    MISSING_TO_ACCOUNT,
    SAME_ACCOUNT,
    INVALID_RECEIVED_AMOUNT,
}

class SaveTransferUseCase @Inject constructor(
    private val repository: TransferRepository,
) {
    /**
     * Updates the transfer with [id], or creates a new one if [id] is null.
     *
     * [from] and [to] may be the same account only when the currencies differ, which is a currency
     * exchange. A blank [title] is stored as no title. When [receivedCurrencyCode] is null or the same as
     * [currencyCode], the amount received is the amount sent and [receivedAmountText] is ignored.
     * [groupId] is null for a transfer that isn't in a group.
     *
     * Returns every problem found; nothing is saved unless there are none. A check that needs a
     * missing value is skipped, as that value is reported already.
     */
    suspend operator fun invoke(
        id: Long?,
        title: String,
        amountText: String,
        currencyCode: String?,
        receivedCurrencyCode: String?,
        receivedAmountText: String,
        from: Account?,
        to: Account?,
        date: LocalDate,
        groupId: Long?,
    ): Set<TransferProblem> {
        val problems = mutableSetOf<TransferProblem>()
        val sentAmountMinor = parseAmount(amountText)
        if (sentAmountMinor == null) problems += TransferProblem.INVALID_AMOUNT
        if (currencyCode == null) problems += TransferProblem.MISSING_CURRENCY
        if (from == null) problems += TransferProblem.MISSING_FROM_ACCOUNT
        if (to == null) problems += TransferProblem.MISSING_TO_ACCOUNT
        val receivedCurrency = receivedCurrencyCode ?: currencyCode
        val isExchange = currencyCode != null && receivedCurrency != currencyCode
        // Within one account, only a currency exchange moves money.
        if (from != null && to != null && from.id == to.id && currencyCode != null && !isExchange) {
            problems += TransferProblem.SAME_ACCOUNT
        }
        val receivedAmountMinor = if (isExchange) parseAmount(receivedAmountText) else sentAmountMinor
        if (isExchange && receivedAmountMinor == null) problems += TransferProblem.INVALID_RECEIVED_AMOUNT
        if (problems.isNotEmpty()) return problems

        // With no problems, every value checked above is there.
        val input = TransferInput(
            title = title.trim().ifEmpty { null },
            date = date,
            fromAccountId = from!!.id,
            sentAmountMinor = sentAmountMinor!!,
            sentCurrencyCode = currencyCode!!,
            toAccountId = to!!.id,
            receivedAmountMinor = receivedAmountMinor!!,
            receivedCurrencyCode = receivedCurrency!!,
            groupId = groupId,
        )
        if (id == null) {
            repository.addTransfer(input)
        } else {
            repository.updateTransfer(id, input)
        }
        return emptySet()
    }
}
