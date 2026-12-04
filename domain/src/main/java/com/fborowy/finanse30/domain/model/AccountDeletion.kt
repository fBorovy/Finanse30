package com.fborowy.finanse30.domain.model

/** An account's entries, as deleting it together with them would treat them. */
data class AccountEntries(
    val transactionCount: Int,
    /** Transfers into the account from another one, which stay on that one as expenses. */
    val transfersInCount: Int,
    /** Transfers out of the account to another one, which stay on that one as incomes. */
    val transfersOutCount: Int,
) {
    val transferCount: Int get() = transfersInCount + transfersOutCount
    val needsExpenseCategory: Boolean get() = transfersInCount > 0
    val needsIncomeCategory: Boolean get() = transfersOutCount > 0
}

/** A transfer to or from a deleted account, kept on the other account as a transaction. */
data class KeptTransfer(val input: TransactionInput, val importKey: String?)

/**
 * [transfers] between the account with [accountId] and others, as the others' transactions, so that
 * deleting the account leaves their balances as they were. Money sent to it is an expense in
 * [expenseCategoryId], and money received from it an income in [incomeCategoryId]. Each keeps the
 * transfer's date, amount, import key and group, and its title or else [accountName]. A transfer
 * from the account to itself goes with it.
 */
fun transfersKeptOnOtherAccounts(
    accountId: Long,
    accountName: String,
    transfers: List<Transfer>,
    expenseCategoryId: Long?,
    incomeCategoryId: Long?,
): List<KeptTransfer> = transfers.mapNotNull { transfer ->
    val title = transfer.title?.takeIf { it.isNotBlank() } ?: accountName
    // A transfer from the account to itself, left by a merge, never reached another account.
    if (transfer.fromAccountId == transfer.toAccountId) return@mapNotNull null
    when (accountId) {
        transfer.toAccountId -> KeptTransfer(
            TransactionInput(
                title = title,
                amountMinor = transfer.sentAmountMinor,
                currencyCode = transfer.sentCurrencyCode,
                date = transfer.date,
                accountId = transfer.fromAccountId,
                categoryId = requireNotNull(expenseCategoryId) { "Money sent to the account needs an expense category" },
                groupId = transfer.groupId,
            ),
            transfer.fromImportKey,
        )
        transfer.fromAccountId -> KeptTransfer(
            TransactionInput(
                title = title,
                amountMinor = transfer.receivedAmountMinor,
                currencyCode = transfer.receivedCurrencyCode,
                date = transfer.date,
                accountId = transfer.toAccountId,
                categoryId = requireNotNull(incomeCategoryId) { "Money received from the account needs an income category" },
                groupId = transfer.groupId,
            ),
            transfer.toImportKey,
        )
        else -> null
    }
}
