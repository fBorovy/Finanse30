package com.fborowy.finanse30.ui.transactions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.list.EntryKind
import com.fborowy.finanse30.domain.list.TransactionListItem
import com.fborowy.finanse30.domain.list.buildListItems
import com.fborowy.finanse30.domain.list.fromAccount
import com.fborowy.finanse30.domain.list.inCategories
import com.fborowy.finanse30.domain.list.inCurrency
import com.fborowy.finanse30.domain.list.matching
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.EntryIds
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.Conversion
import com.fborowy.finanse30.domain.money.ConvertedTotals
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.summarize
import com.fborowy.finanse30.domain.money.summarizeIn
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.EntryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.SettingsRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.usecase.AddGroupUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.ObserveAccountBalancesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The days the list shows: a whole month or year, a range the user picked, or everything. */
sealed interface ListPeriod {
    val range: DateRange

    data class Month(val month: YearMonth) : ListPeriod {
        override val range: DateRange get() = DateRange.month(month)
    }

    data class Year(val year: Int) : ListPeriod {
        override val range: DateRange get() = DateRange.year(year)
    }

    data class Custom(override val range: DateRange) : ListPeriod

    data object All : ListPeriod {
        override val range: DateRange get() = DateRange.EVERY_DAY
    }
}

/** A month or a year [steps] of its own length later, or earlier for a negative [steps]; null for other periods. */
fun ListPeriod.shifted(steps: Int): ListPeriod? = when (this) {
    is ListPeriod.Month -> ListPeriod.Month(month.plusMonths(steps.toLong()))
    is ListPeriod.Year -> ListPeriod.Year(year + steps)
    is ListPeriod.Custom, ListPeriod.All -> null
}

/** How many of its own lengths [other] is after this month or year; null unless both are months or both years. */
fun ListPeriod.stepsTo(other: ListPeriod): Int? = when {
    this is ListPeriod.Month && other is ListPeriod.Month -> ChronoUnit.MONTHS.between(month, other.month).toInt()
    this is ListPeriod.Year && other is ListPeriod.Year -> other.year - year
    else -> null
}

/**
 * Entries picked with a long press, to be deleted together. Transactions and transfers can also be
 * moved into or out of a group together, when no balance entry is picked.
 */
data class Selection(
    val transactionIds: Set<Long> = emptySet(),
    val transferIds: Set<Long> = emptySet(),
    val balanceEntryIds: Set<Long> = emptySet(),
    val isCreatingGroup: Boolean = false,
    val isConfirmingDelete: Boolean = false,
    val newGroupError: AddNameResult? = null,
) {
    val entries: EntryIds get() = EntryIds(transactionIds, transferIds, balanceEntryIds)
    val isActive: Boolean get() = entries.count > 0
    val hasOnlyTransactions: Boolean get() = transferIds.isEmpty() && balanceEntryIds.isEmpty()
    val canGroup: Boolean get() = balanceEntryIds.isEmpty()
}

data class TransactionsUiState(
    val period: ListPeriod,
    val isLoading: Boolean = true,
    val sort: TransactionSort = TransactionSort.OLDEST,
    /** The kinds of entries shown; empty shows all of them. */
    val kinds: Set<EntryKind> = emptySet(),
    /** The account whose entries are shown, or null for every account. */
    val accountId: Long? = null,
    val accounts: List<Account> = emptyList(),
    /** The categories whose transactions are shown; empty shows every category. */
    val categoryIds: Set<Long> = emptySet(),
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
    /** The currency whose entries are shown, or null for every currency. */
    val currencyCode: String? = null,
    /** The currencies on the user's list. */
    val currencyCodes: List<String> = emptyList(),
    val items: List<TransactionListItem> = emptyList(),
    val expandedGroupIds: Set<Long> = emptySet(),
    val totals: TransactionTotals = TransactionTotals(emptyList(), emptyList()),
    /** The totals in [preferredCurrencyCode], or null when the list shows one currency, which is then shown as it is. */
    val convertedTotals: ConvertedTotals? = null,
    /** How rows show amounts in the preferred currency, or null when the list shows one currency as it is. */
    val conversion: Conversion? = null,
    val selection: Selection = Selection(),
    val groups: List<TransactionGroup> = emptyList(),
    /** What was paid back of each expense, and what each income paid back. */
    val refunds: Refunds = Refunds.NONE,
) {
    /** Whether no filter narrows the list: no kind, account, category or currency is picked. */
    val isUnfiltered: Boolean
        get() = kinds.isEmpty() && accountId == null && categoryIds.isEmpty() && currencyCode == null
}

/** What the repositories returned for [period]. */
private data class Loaded(
    val period: ListPeriod,
    val transactions: List<Transaction>,
    val transfers: List<Transfer>,
    /** Balance entries dated within the period, as what they added to the calculated balance. */
    val corrections: List<BalanceCorrection>,
    val accounts: List<Account>,
    /** Links touching the period, including paybacks from other months. */
    val refundLinks: List<RefundLink>,
)

/**
 * How the user arranged the list: its order, and the kinds of entries, the account, the categories and the currency it shows.
 * Only the order is saved between launches; it comes from the settings, whatever [sort] says here.
 */
private data class ListOptions(
    val sort: TransactionSort = TransactionSort.OLDEST,
    val kinds: Set<EntryKind> = emptySet(),
    val accountId: Long? = null,
    val categoryIds: Set<Long> = emptySet(),
    val currencyCode: String? = null,
)

/** Lists that don't depend on the period. */
private data class Lookups(
    val groups: List<TransactionGroup>,
    val expenseCategories: List<Category>,
    val incomeCategories: List<Category>,
    val currencyCodes: List<String>,
    val rates: Rates,
    val preferredCurrencyCode: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
    private val accountRepository: AccountRepository,
    private val observeBalances: ObserveAccountBalancesUseCase,
    private val refundRepository: RefundRepository,
    categoryRepository: CategoryRepository,
    currencyRepository: CurrencyRepository,
    exchangeRateRepository: ExchangeRateRepository,
    private val entryRepository: EntryRepository,
    private val groupRepository: GroupRepository,
    private val addGroup: AddGroupUseCase,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val period = MutableStateFlow<ListPeriod>(ListPeriod.Month(YearMonth.now()))
    private val options = MutableStateFlow(ListOptions())

    // The order is the one saved, so the list waits for it instead of showing another order first.
    private val chosenOptions = combine(options, settingsRepository.observeTransactionSort()) { options, sort ->
        options.copy(sort = sort)
    }
    private val expandedGroupIds = MutableStateFlow(emptySet<Long>())
    private val selection = MutableStateFlow(Selection())

    var newGroupName by mutableStateOf("")
        private set

    private fun loadedFor(period: ListPeriod) =
        combine(
            transactionRepository.observeTransactions(period.range),
            transferRepository.observeTransfers(period.range),
            observeBalances(),
            accountRepository.observeAccounts(),
            refundRepository.observeLinks(period.range),
        ) { transactions, transfers, balances, accounts, links ->
            Loaded(
                period = period,
                transactions = transactions,
                transfers = transfers,
                corrections = balances.corrections().filter { it.entry.date in period.range },
                accounts = accounts,
                refundLinks = links,
            )
        }

    private val lookups = combine(
        groupRepository.observeGroups(),
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
        currencyRepository.observeCurrencyCodes(),
        combine(exchangeRateRepository.observeRates().map(::Rates), currencyRepository.observePreferredCurrencyCode(), ::Pair),
    ) { groups, expense, income, codes, (rates, preferred) ->
        Lookups(groups, expense, income, codes, rates, preferred)
    }

    init {
        // A deleted or merged account's or category's id could later be given to a new one, so the filter drops it.
        // A currency removed from the list is dropped too.
        viewModelScope.launch {
            accountRepository.observeAccounts().collect { accounts ->
                options.update { current ->
                    val id = current.accountId
                    if (id != null && accounts.none { it.id == id }) current.copy(accountId = null) else current
                }
            }
        }
        viewModelScope.launch {
            lookups.collect { lookups ->
                val existing = (lookups.expenseCategories + lookups.incomeCategories).map { it.id }.toSet()
                options.update { it.copy(categoryIds = it.categoryIds intersect existing) }
                options.update { current ->
                    val code = current.currencyCode
                    if (code != null && code !in lookups.currencyCodes) current.copy(currencyCode = null) else current
                }
            }
        }
    }

    /** Each period's list, kept while shown, so a page beside the current one can show its own. */
    private val pages = mutableMapOf<ListPeriod, StateFlow<TransactionsUiState>>()

    /**
     * The list of [period] with the options chosen for the current one. Swiping shows the period
     * before or after the current one this way while the finger moves.
     */
    fun pageState(period: ListPeriod): StateFlow<TransactionsUiState> = pages.getOrPut(period) {
        stateFor(period).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState(period = period))
    }

    /** The current period's list. */
    val uiState: StateFlow<TransactionsUiState> = period
        .flatMapLatest { pageState(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState(period = period.value))

    private fun stateFor(period: ListPeriod) = combine(
        loadedFor(period),
        chosenOptions,
        expandedGroupIds,
        selection,
        lookups,
    ) { loaded, options, expanded, selection, lookups ->
        val (period, transactions, transfers, corrections, accounts, refundLinks) = loaded
        val refunds = Refunds(refundLinks, lookups.rates)
        val (sort, kinds, accountId, categoryIds, currencyCode) = options
        val accountNames = accounts.associate { it.id to it.name }
        // The transactions the filters leave, which the totals count.
        val counted = kinds.matching(transactions.fromAccount(accountId).inCategories(categoryIds).inCurrency(currencyCode))
        TransactionsUiState(
            period = period,
            isLoading = false,
            sort = sort,
            kinds = kinds,
            accountId = accountId,
            accounts = accounts,
            categoryIds = categoryIds,
            expenseCategories = lookups.expenseCategories,
            incomeCategories = lookups.incomeCategories,
            currencyCode = currencyCode,
            currencyCodes = lookups.currencyCodes,
            items = buildListItems(transactions, transfers, sort, corrections, accountNames, kinds, accountId, refunds, categoryIds, currencyCode),
            expandedGroupIds = expanded,
            totals = summarize(counted, refunds),
            // Filtered to one currency, the list shows that currency as it is.
            convertedTotals = if (currencyCode == null) {
                summarizeIn(counted, refunds, lookups.rates, lookups.preferredCurrencyCode)
            } else {
                null
            },
            conversion = if (currencyCode == null) Conversion(lookups.rates, lookups.preferredCurrencyCode) else null,
            refunds = refunds,
            selection = selection,
            groups = lookups.groups,
        )
    }

    fun showMonth(month: YearMonth) = setPeriod(ListPeriod.Month(month))

    fun showCurrentMonth() = showMonth(YearMonth.now())

    fun showRange(range: DateRange) = setPeriod(ListPeriod.Custom(range))

    fun showYear(year: Int) = setPeriod(ListPeriod.Year(year))

    fun showAll() = setPeriod(ListPeriod.All)

    fun setSort(sort: TransactionSort) {
        viewModelScope.launch { settingsRepository.setTransactionSort(sort) }
    }

    /** Whether opening the app asks for the phone's lock. */
    val isAppLockEnabled: StateFlow<Boolean> = settingsRepository.observeAppLockEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The screen asks for the phone's lock before turning the lock on, so the phone surely has one. */
    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAppLockEnabled(enabled) }
    }

    /** Adds [kind] to the kinds shown, or takes it away. Selected entries could get hidden, so they're unselected. */
    fun toggleKind(kind: EntryKind) {
        options.update { it.copy(kinds = if (kind in it.kinds) it.kinds - kind else it.kinds + kind) }
        clearSelection()
    }

    /** Shows only the entries of the account with [accountId], or of every account if it's null. Selected entries are unselected, as with kinds. */
    fun chooseAccount(accountId: Long?) {
        options.update { it.copy(accountId = accountId) }
        clearSelection()
    }

    /** Shows only the transactions in [categoryIds], or every entry if it's empty. Selected entries are unselected, as with kinds. */
    fun chooseCategories(categoryIds: Set<Long>) {
        options.update { it.copy(categoryIds = categoryIds) }
        clearSelection()
    }

    /** Shows only the entries in [currencyCode], or in every currency if it's null. Selected entries are unselected, as with kinds. */
    fun chooseCurrency(currencyCode: String?) {
        options.update { it.copy(currencyCode = currencyCode) }
        clearSelection()
    }

    fun toggleGroup(groupId: Long) = expandedGroupIds.update {
        if (groupId in it) it - groupId else it + groupId
    }

    /**
     * Selects the transactions with [ids], or unselects them if they're all selected already.
     * A group row passes all of its transactions.
     */
    fun toggleSelection(ids: Collection<Long>) = selection.update {
        val current = it.transactionIds
        it.copy(transactionIds = if (current.containsAll(ids)) current - ids.toSet() else current + ids)
    }

    /** Selects a group's transactions and transfers, or unselects them when all are selected. */
    fun toggleGroupSelection(transactionIds: Collection<Long>, transferIds: Collection<Long>) = selection.update {
        val all = it.transactionIds.containsAll(transactionIds) && it.transferIds.containsAll(transferIds)
        it.copy(
            transactionIds = if (all) it.transactionIds - transactionIds.toSet() else it.transactionIds + transactionIds,
            transferIds = if (all) it.transferIds - transferIds.toSet() else it.transferIds + transferIds,
        )
    }

    fun toggleTransferSelection(id: Long) = selection.update {
        it.copy(transferIds = if (id in it.transferIds) it.transferIds - id else it.transferIds + id)
    }

    /** Selects a balance entry, shown on the list as a correction, or unselects it. */
    fun toggleBalanceEntrySelection(id: Long) = selection.update {
        it.copy(balanceEntryIds = if (id in it.balanceEntryIds) it.balanceEntryIds - id else it.balanceEntryIds + id)
    }

    fun clearSelection() {
        selection.value = Selection()
    }

    /** Moves the selected transactions into [group], or out of any group if it's null. */
    fun moveSelectionToGroup(group: TransactionGroup?) {
        val (ids, transferIds) = selection.value.let { it.transactionIds to it.transferIds }
        if (ids.isEmpty() && transferIds.isEmpty()) return
        viewModelScope.launch {
            groupRepository.assignToGroup(ids, group?.id, transferIds)
            clearSelection()
        }
    }

    fun startDelete() = selection.update { it.copy(isConfirmingDelete = true) }

    fun cancelDelete() = selection.update { it.copy(isConfirmingDelete = false) }

    fun deleteSelection() {
        val entries = selection.value.entries
        if (entries.count == 0) return
        viewModelScope.launch {
            entryRepository.deleteEntries(entries)
            clearSelection()
        }
    }

    fun startNewGroup() {
        newGroupName = ""
        selection.update { it.copy(isCreatingGroup = true, newGroupError = null) }
    }

    fun onNewGroupNameChange(value: String) {
        newGroupName = value
        selection.update { it.copy(newGroupError = null) }
    }

    fun cancelNewGroup() = selection.update { it.copy(isCreatingGroup = false, newGroupError = null) }

    /** Adds a group and moves the selected transactions into it. */
    fun createGroupForSelection() {
        viewModelScope.launch {
            val name = newGroupName.trim()
            when (val result = addGroup(name)) {
                AddNameResult.ADDED -> {
                    val created = groupRepository.observeGroups().first()
                        .first { it.name.equals(name, ignoreCase = true) }
                    groupRepository.assignToGroup(selection.value.transactionIds, created.id, selection.value.transferIds)
                    clearSelection()
                }
                else -> selection.update { it.copy(newGroupError = result) }
            }
        }
    }

    // A selection belongs to the rows on screen, so it's dropped when the period changes.
    private fun setPeriod(newPeriod: ListPeriod) {
        period.value = newPeriod
        clearSelection()
    }

    /** Shows [newPeriod], such as the one a swipe settled on. */
    fun showPeriod(newPeriod: ListPeriod) {
        if (newPeriod != period.value) setPeriod(newPeriod)
    }
}
