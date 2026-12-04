package com.fborowy.finanse30.domain.model

import java.time.LocalDate

enum class TransactionType { EXPENSE, INCOME }

/**
 * Where money is kept, such as cash or a bank account. An investment account ([isInvestment]),
 * such as a broker account, is shown in the investments tab.
 */
data class Account(val id: Long, val name: String, val isInvestment: Boolean)

data class Category(val id: Long, val name: String, val type: TransactionType)

/** Transactions shown together as one row, such as everything from a trip. */
data class TransactionGroup(val id: Long, val name: String)

/** Entries picked together on the transaction list: transactions, transfers and balance entries. */
data class EntryIds(
    val transactionIds: Set<Long> = emptySet(),
    val transferIds: Set<Long> = emptySet(),
    val balanceEntryIds: Set<Long> = emptySet(),
) {
    val count: Int get() = transactionIds.size + transferIds.size + balanceEntryIds.size
}

/**
 * A name the user's accounts are held in, such as "Piotr Zawada". A statement row whose other party
 * has this name is money moved between the user's own accounts.
 */
data class OwnerName(val id: Long, val name: String)

/**
 * An expense or income as shown to the user. [amountMinor] is in hundredths of [currencyCode].
 * [groupId] and [groupName] are null when the transaction isn't in a group.
 */
data class Transaction(
    val id: Long,
    val title: String,
    val type: TransactionType,
    val amountMinor: Long,
    val currencyCode: String,
    val date: LocalDate,
    val accountId: Long,
    val accountName: String,
    val categoryId: Long,
    val categoryName: String,
    val groupId: Long?,
    val groupName: String?,
    /** Set when the transaction came from, or was matched to, a bank statement row. */
    val importKey: String? = null,
)

/**
 * The values needed to create or update a transaction. The type is defined by the category.
 * [groupId] has no default, so that an update can't drop a transaction from its group by omission.
 */
data class TransactionInput(
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val date: LocalDate,
    val accountId: Long,
    val categoryId: Long,
    val groupId: Long?,
)

/**
 * Money moved between two of the user's own accounts, such as a bank account and a broker, or
 * exchanged inside one ([isExchange]). It is neither an expense nor an income. The amount received
 * differs from the amount sent only when the currencies differ. [title] is null when the user
 * didn't give one. [groupId] and [groupName] are null when the transfer isn't in a group.
 */
data class Transfer(
    val id: Long,
    val title: String?,
    val date: LocalDate,
    val fromAccountId: Long,
    val fromAccountName: String,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    val toAccountId: Long,
    val toAccountName: String,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
    /** Set when the transfer came from, or was matched to, each account's statement row. */
    val fromImportKey: String? = null,
    val toImportKey: String? = null,
    val groupId: Long? = null,
    val groupName: String? = null,
) {
    /** Money exchanged between two currencies inside one account, such as PLN to EUR on Revolut. */
    val isExchange: Boolean get() = fromAccountId == toAccountId
}

/**
 * An account's balance in one currency at the end of [date], as the user entered it. Entries made
 * on that day are already included. [amountMinor] is negative for a debt, such as a credit card.
 */
data class BalanceEntry(
    val id: Long,
    val accountId: Long,
    val date: LocalDate,
    val amountMinor: Long,
    val currencyCode: String,
)

/**
 * [amountMinor] of the income with [incomeId], in the income's currency, pays back the expense with
 * [expenseId], such as a friend's share of a subscription. [conversion] is set when the expense is
 * in another currency.
 */
data class RefundLink(
    val incomeId: Long,
    val expenseId: Long,
    val amountMinor: Long,
    val conversion: RefundConversion? = null,
)

/**
 * How a payback converts into the currency of an expense in another currency: at the NBP rates for
 * the income's [incomeDate], as amounts on that day are converted.
 */
data class RefundConversion(
    val incomeCurrencyCode: String,
    val incomeDate: LocalDate,
    val expenseCurrencyCode: String,
)

/** The values needed to create or update a balance entry. */
data class BalanceEntryInput(
    val accountId: Long,
    val date: LocalDate,
    val amountMinor: Long,
    val currencyCode: String,
)

/** The values needed to create or update a transfer. [groupId] is null for one that isn't in a group. */
data class TransferInput(
    val title: String?,
    val date: LocalDate,
    val fromAccountId: Long,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    val toAccountId: Long,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
    val groupId: Long? = null,
)
