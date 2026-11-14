package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.money.parseAmount
import com.fborowy.finanse30.domain.repository.TransferRepository
import java.time.LocalDate
import javax.inject.Inject

enum class SaveTransferResult {
    SAVED,
    INVALID_AMOUNT,
    MISSING_CURRENCY,
    MISSING_FROM_SOURCE,
    MISSING_TO_SOURCE,
    SAME_SOURCE,
    INVALID_RECEIVED_AMOUNT,
}

class SaveTransferUseCase @Inject constructor(
    private val repository: TransferRepository,
) {
    /**
     * Updates the transfer with [id], or creates a new one if [id] is null.
     *
     * A blank [title] is stored as no title. When [receivedCurrencyCode] is null or the same as
     * [currencyCode], the amount received is the amount sent and [receivedAmountText] is ignored.
     */
    suspend operator fun invoke(
        id: Long?,
        title: String,
        amountText: String,
        currencyCode: String?,
        receivedCurrencyCode: String?,
        receivedAmountText: String,
        from: Source?,
        to: Source?,
        date: LocalDate,
    ): SaveTransferResult {
        val sentAmountMinor = parseAmount(amountText) ?: return SaveTransferResult.INVALID_AMOUNT
        if (currencyCode == null) return SaveTransferResult.MISSING_CURRENCY
        if (from == null) return SaveTransferResult.MISSING_FROM_SOURCE
        if (to == null) return SaveTransferResult.MISSING_TO_SOURCE
        if (from.id == to.id) return SaveTransferResult.SAME_SOURCE

        val receivedCurrency = receivedCurrencyCode ?: currencyCode
        val receivedAmountMinor = if (receivedCurrency == currencyCode) {
            sentAmountMinor
        } else {
            parseAmount(receivedAmountText) ?: return SaveTransferResult.INVALID_RECEIVED_AMOUNT
        }

        val input = TransferInput(
            title = title.trim().ifEmpty { null },
            date = date,
            fromSourceId = from.id,
            sentAmountMinor = sentAmountMinor,
            sentCurrencyCode = currencyCode,
            toSourceId = to.id,
            receivedAmountMinor = receivedAmountMinor,
            receivedCurrencyCode = receivedCurrency,
        )
        if (id == null) {
            repository.addTransfer(input)
        } else {
            repository.updateTransfer(id, input)
        }
        return SaveTransferResult.SAVED
    }
}
