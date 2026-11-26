package com.fborowy.finanse30.domain.model

/** A source's entries, as deleting it together with them would treat them. */
data class SourceEntries(
    val transactionCount: Int,
    /** Transfers into the source from another one, which stay on that one as expenses. */
    val transfersInCount: Int,
    /** Transfers out of the source to another one, which stay on that one as incomes. */
    val transfersOutCount: Int,
) {
    val transferCount: Int get() = transfersInCount + transfersOutCount
    val needsExpenseCategory: Boolean get() = transfersInCount > 0
    val needsIncomeCategory: Boolean get() = transfersOutCount > 0
}

/** A transfer to or from a deleted source, kept on the other source as a transaction. */
data class KeptTransfer(val input: TransactionInput, val importKey: String?)

/**
 * [transfers] between the source with [sourceId] and others, as the others' transactions, so that
 * deleting the source leaves their balances as they were. Money sent to it is an expense in
 * [expenseCategoryId], and money received from it an income in [incomeCategoryId]. Each keeps the
 * transfer's date, amount and import key, and its title or else [sourceName]. A transfer from the
 * source to itself goes with it.
 */
fun transfersKeptOnOtherSources(
    sourceId: Long,
    sourceName: String,
    transfers: List<Transfer>,
    expenseCategoryId: Long?,
    incomeCategoryId: Long?,
): List<KeptTransfer> = transfers.mapNotNull { transfer ->
    val title = transfer.title?.takeIf { it.isNotBlank() } ?: sourceName
    // A transfer from the source to itself, left by a merge, never reached another source.
    if (transfer.fromSourceId == transfer.toSourceId) return@mapNotNull null
    when (sourceId) {
        transfer.toSourceId -> KeptTransfer(
            TransactionInput(
                title = title,
                amountMinor = transfer.sentAmountMinor,
                currencyCode = transfer.sentCurrencyCode,
                date = transfer.date,
                sourceId = transfer.fromSourceId,
                categoryId = requireNotNull(expenseCategoryId) { "Money sent to the source needs an expense category" },
                groupId = null,
            ),
            transfer.fromImportKey,
        )
        transfer.fromSourceId -> KeptTransfer(
            TransactionInput(
                title = title,
                amountMinor = transfer.receivedAmountMinor,
                currencyCode = transfer.receivedCurrencyCode,
                date = transfer.date,
                sourceId = transfer.toSourceId,
                categoryId = requireNotNull(incomeCategoryId) { "Money received from the source needs an income category" },
                groupId = null,
            ),
            transfer.toImportKey,
        )
        else -> null
    }
}
