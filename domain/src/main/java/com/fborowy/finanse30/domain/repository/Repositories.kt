package com.fborowy.finanse30.domain.repository

import com.fborowy.finanse30.domain.chart.ChartPeriod
import com.fborowy.finanse30.domain.chart.ChartStep
import com.fborowy.finanse30.domain.chart.CHART_LIST_COUNTS
import com.fborowy.finanse30.domain.chart.ChartView
import com.fborowy.finanse30.domain.model.AccountNumber
import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.EntryIds
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.model.ImportBatch
import com.fborowy.finanse30.domain.model.OwnerName
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.RestoreResult
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.AccountEntries
import com.fborowy.finanse30.domain.model.transfersKeptOnOtherAccounts
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.money.RateRequest
import com.fborowy.finanse30.domain.statement.TableProfile
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    fun observeAccounts(): Flow<List<Account>>

    /** Returns false if an account with this name already exists. */
    suspend fun addAccount(name: String): Boolean

    /** The name must not be used by another account. */
    suspend fun renameAccount(id: Long, name: String)

    /** Marks the account as an investment account, or back as an ordinary one. */
    suspend fun setInvestment(id: Long, isInvestment: Boolean)

    /** How many transactions and transfers use the account. */
    suspend fun countAccountUses(id: Long): Int

    /**
     * Deletes the account after moving its transactions, transfers and payee rules to the account
     * with [replacementId]. The replacement's balance becomes both balances added together, on
     * every day. Without a replacement the account must be unused; its rules and balance entries
     * are deleted.
     */
    suspend fun deleteAccount(id: Long, replacementId: Long?)

    /** The account's transactions and transfers, for deleting it together with them. */
    suspend fun getAccountEntries(id: Long): AccountEntries

    /**
     * Deletes the account with its transactions, balance entries and payee rules, all or nothing.
     * Its transfers with other accounts stay on those as transactions, as [transfersKeptOnOtherAccounts]
     * makes them, so their balances don't change; the categories are needed only for the directions
     * that have transfers. Groups left with no transactions are deleted too.
     */
    suspend fun deleteAccountWithEntries(id: Long, expenseCategoryId: Long?, incomeCategoryId: Long?)
}

interface CategoryRepository {
    fun observeCategories(type: TransactionType): Flow<List<Category>>

    /** Returns false if a category with this name already exists for [type]. */
    suspend fun addCategory(name: String, type: TransactionType): Boolean

    /** The name must not be used by another category of the same type. */
    suspend fun renameCategory(id: Long, name: String)

    /** How many transactions use the category. */
    suspend fun countCategoryUses(id: Long): Int

    /**
     * Deletes the category after moving its transactions and payee rules to the category with
     * [replacementId], which must have the same type. Without a replacement the category must be
     * unused; its rules are deleted.
     */
    suspend fun deleteCategory(id: Long, replacementId: Long?)

    /**
     * Deletes the category with its transactions, their links to what they pay back, the groups
     * they leave empty and its payee rules. Can't be undone.
     */
    suspend fun deleteCategoryWithTransactions(id: Long)
}

interface CurrencyRepository {
    /** The user's currencies as ISO 4217 codes, with the default currency first. */
    fun observeCurrencyCodes(): Flow<List<String>>

    /** Returns false if this currency is already on the list. */
    suspend fun addCurrency(code: String): Boolean

    /** Whether any transaction, transfer or balance entry is in this currency. */
    suspend fun isCurrencyUsed(code: String): Boolean

    /** The currency must be unused. */
    suspend fun removeCurrency(code: String)

    /** Each currency with any entry, transfer or balance in it, with the date of its first. */
    fun observeFirstUseDates(): Flow<Map<String, LocalDate>>

    /** The currency amounts are converted into; złoty unless the user chose another. */
    fun observePreferredCurrencyCode(): Flow<String>

    /** [code] must be on the user's list. */
    suspend fun setPreferredCurrencyCode(code: String)
}

/** Choices the app remembers between launches. */
interface SettingsRepository {
    /** The order last chosen on the Transactions tab; oldest first until the user picks another. */
    fun observeTransactionSort(): Flow<TransactionSort>

    suspend fun setTransactionSort(sort: TransactionSort)

    /** The period and step last chosen on the Charts tab; 12 months by month until the user picks others. */
    fun observeChartView(): Flow<ChartView>

    /** Keeps [period] for the Charts tab. A custom range isn't kept, so [period] mustn't be [ChartPeriod.CUSTOM]. */
    suspend fun setChartPeriod(period: ChartPeriod)

    suspend fun setChartStep(step: ChartStep)

    /** Keeps how many of the biggest expenses the Charts tab lists; [count] must be one of [CHART_LIST_COUNTS]. */
    suspend fun setLargestCount(count: Int)

    /** Keeps how many groups the Charts tab lists; [count] must be one of [CHART_LIST_COUNTS]. */
    suspend fun setGroupsCount(count: Int)

    /** Whether opening the app asks for the phone's lock; off until the user turns it on. */
    fun observeAppLockEnabled(): Flow<Boolean>

    suspend fun setAppLockEnabled(enabled: Boolean)
}

/** NBP's (Polish central bank) exchange rates kept on the device, and fetching more of them. */
interface ExchangeRateRepository {
    fun observeRates(): Flow<List<ExchangeRate>>

    /** For each currency, the days whose rates were fetched, in one piece. */
    suspend fun getFetchedRanges(): Map<String, DateRange>

    /**
     * Fetches the rates [request] asks for and keeps them, counting its days as fetched. The days must
     * adjoin those fetched before, as [rateRequests][com.fborowy.finanse30.domain.money.rateRequests]
     * gives them. Returns false when NBP couldn't be reached or answered with an error; nothing is kept then.
     */
    suspend fun fetchRates(request: RateRequest): Boolean
}

/** The bank account numbers of the user's accounts. Each number belongs to one account. */
interface AccountNumberRepository {
    fun observeAccountNumbers(): Flow<List<AccountNumber>>

    /** [number] must be normalized. Returns false if some account already has it. */
    suspend fun addAccountNumber(accountId: Long, number: String): Boolean

    suspend fun deleteAccountNumber(number: String)
}

interface OwnerNameRepository {
    /** Sorted by name. */
    fun observeOwnerNames(): Flow<List<OwnerName>>

    /** Returns false if this name is already there. */
    suspend fun addOwnerName(name: String): Boolean

    /** The name must not be used by another entry. */
    suspend fun renameOwnerName(id: Long, name: String)

    suspend fun deleteOwnerName(id: Long)
}

interface GroupRepository {
    /** Sorted by name. */
    fun observeGroups(): Flow<List<TransactionGroup>>

    /** Returns false if a group with this name already exists. */
    suspend fun addGroup(name: String): Boolean

    /**
     * Moves the transactions with [transactionIds] and the transfers with [transferIds] into the
     * group with [groupId], or out of any group if null. A group they leave with no transactions or
     * transfers in it is deleted.
     */
    suspend fun assignToGroup(transactionIds: Collection<Long>, groupId: Long?, transferIds: Collection<Long> = emptyList())

    /** The name must not be used by another group. */
    suspend fun renameGroup(id: Long, name: String)

    /** How many transactions are in the group. */
    suspend fun countGroupUses(id: Long): Int

    /** Deletes the group after moving its transactions into the group with [replacementId], or out of any group if null. */
    suspend fun deleteGroup(id: Long, replacementId: Long?)
}

interface TransactionRepository {
    /** The transactions dated within [range], newest first. */
    fun observeTransactions(range: DateRange): Flow<List<Transaction>>

    /** Every transaction, newest first. */
    fun observeAllTransactions(): Flow<List<Transaction>>

    /** Returns null if the transaction no longer exists. */
    suspend fun getTransaction(id: Long): Transaction?

    /** Returns the new transaction's id. */
    suspend fun addTransaction(input: TransactionInput): Long

    /** If this takes the transaction out of a group that is left with no transactions, the group is deleted. */
    suspend fun updateTransaction(id: Long, input: TransactionInput)

    /** A group left with no transactions is deleted too. */
    suspend fun deleteTransaction(id: Long)
}

/** The transaction list's entries of every kind, deleted together. */
interface EntryRepository {
    /** Deletes all of them or, if that fails, none. Groups left with no transactions are deleted too. */
    suspend fun deleteEntries(ids: EntryIds)
}

/** Which incomes pay back which expenses. */
interface RefundRepository {
    /** The links whose income or expense is dated within [range], so a payback from another month is included. */
    fun observeLinks(range: DateRange): Flow<List<RefundLink>>

    suspend fun getAllLinks(): List<RefundLink>

    suspend fun getLinksOfIncome(incomeId: Long): List<RefundLink>

    /** Replaces what the income with [incomeId] pays back with [links], which all belong to it. */
    suspend fun setLinksOfIncome(incomeId: Long, links: List<RefundLink>)

    suspend fun getLinksOfExpense(expenseId: Long): List<RefundLink>

    /** Replaces what covers the expense with [expenseId] with [links], which all belong to it. */
    suspend fun setLinksOfExpense(expenseId: Long, links: List<RefundLink>)
}

interface TransferRepository {
    /** The transfers dated within [range], newest first. */
    fun observeTransfers(range: DateRange): Flow<List<Transfer>>

    /** Every transfer, newest first. */
    fun observeAllTransfers(): Flow<List<Transfer>>

    /** Returns null if the transfer no longer exists. */
    suspend fun getTransfer(id: Long): Transfer?

    suspend fun addTransfer(input: TransferInput)

    suspend fun updateTransfer(id: Long, input: TransferInput)

    suspend fun deleteTransfer(id: Long)
}

interface BalanceRepository {
    /** Every balance entry, newest first. */
    fun observeBalanceEntries(): Flow<List<BalanceEntry>>

    /** Returns null if the entry no longer exists. */
    suspend fun getBalanceEntry(id: Long): BalanceEntry?

    /**
     * Adds an entry, or updates the one with [id]. Another entry for the same account, currency
     * and day is replaced, because a day has one balance.
     */
    suspend fun saveBalanceEntry(id: Long?, input: BalanceEntryInput)

    suspend fun deleteBalanceEntry(id: Long)
}

interface ImportRepository {
    /** Which of [keys] are already stored on a transaction or on either side of a transfer. */
    suspend fun findImportedKeys(keys: Collection<String>): Set<String>

    suspend fun getPayeeRules(): List<PayeeRule>

    /** The rules imports remember, sorted by keyword. */
    fun observePayeeRules(): Flow<List<PayeeRule>>

    /**
     * Adds [rule], or updates the one with [id]. Returns false, saving nothing, when another rule
     * has the same keyword, ignoring case.
     */
    suspend fun savePayeeRule(id: Long?, rule: NewPayeeRule): Boolean

    suspend fun deletePayeeRules(ids: Collection<Long>)

    /** Saves the whole [batch] in one database transaction, so a failure stores nothing. */
    suspend fun saveImport(batch: ImportBatch)

    /** Profiles the user made by matching the columns of a bank without a built-in one. */
    suspend fun getSavedProfiles(): List<TableProfile>

    /** The saved profiles, sorted by bank name. */
    fun observeSavedProfiles(): Flow<List<TableProfile>>

    suspend fun renameProfile(id: String, bankName: String)

    /**
     * Rows imported with the profile keep their keys. A profile matched again from the same header
     * gets the same id, so those rows are still recognised.
     */
    suspend fun deleteProfile(id: String)

    /**
     * Saves [profile]. One saved before for the same header is replaced and its id kept, so rows
     * imported with it are still recognised. Returns the profile as saved.
     */
    suspend fun saveProfile(profile: TableProfile): TableProfile
}

/** All the app's data in one file, to keep somewhere safe or to move to another phone. */
interface BackupRepository {
    /** Writes a copy of all the data to [output], without closing it. */
    suspend fun save(output: OutputStream)

    /**
     * Replaces all the data with the backup in [input], after checking it: a file that isn't a
     * backup, or one from a newer version, changes nothing. The data being replaced is closed, so
     * after [RestoreResult.RESTORED] the app has to start again.
     */
    suspend fun restore(input: InputStream): RestoreResult

    /** The day of the last restore, while the data it replaced is still kept; otherwise null. */
    suspend fun lastRestoreDate(): LocalDate?

    /**
     * Brings back the data the last restore replaced, and stops keeping it. Anything added since that
     * restore is lost. As after a restore, [RestoreResult.RESTORED] means the app has to start again.
     */
    suspend fun undoRestore(): RestoreResult
}
