package com.fborowy.finanse30.ui.transactions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.list.EntryKind
import com.fborowy.finanse30.domain.list.TransactionListItem
import com.fborowy.finanse30.domain.list.buildListItems
import com.fborowy.finanse30.domain.list.matching
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.domain.money.summarize
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.usecase.AddGroupUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.ObserveSourceBalancesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The days the list shows: a whole month, or a range the user picked. */
sealed interface ListPeriod {
    val range: DateRange

    data class Month(val month: YearMonth) : ListPeriod {
        override val range: DateRange get() = DateRange.month(month)
    }

    data class Custom(override val range: DateRange) : ListPeriod
}

/** Transactions picked with a long press, to be moved into or out of a group together. */
data class Selection(
    val transactionIds: Set<Long> = emptySet(),
    val isCreatingGroup: Boolean = false,
    val newGroupError: AddNameResult? = null,
) {
    val isActive: Boolean get() = transactionIds.isNotEmpty()
}

data class TransactionsUiState(
    val period: ListPeriod,
    val isLoading: Boolean = true,
    val sort: TransactionSort = TransactionSort.NEWEST,
    /** The kinds of entries shown; empty shows all of them. */
    val kinds: Set<EntryKind> = emptySet(),
    val items: List<TransactionListItem> = emptyList(),
    val expandedGroupIds: Set<Long> = emptySet(),
    val totals: TransactionTotals = TransactionTotals(emptyList(), emptyList()),
    val selection: Selection = Selection(),
    val groups: List<TransactionGroup> = emptyList(),
)

/** What the repositories returned for [period]. */
private data class Loaded(
    val period: ListPeriod,
    val transactions: List<Transaction>,
    val transfers: List<Transfer>,
    /** Balance entries dated within the period, as what they added to the calculated balance. */
    val corrections: List<BalanceCorrection>,
    val sourceNames: Map<Long, String>,
)

/** How the user arranged the list: its order and the kinds of entries it shows. */
private data class ListOptions(
    val sort: TransactionSort = TransactionSort.NEWEST,
    val kinds: Set<EntryKind> = emptySet(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionsViewModel @Inject constructor(
    transactionRepository: TransactionRepository,
    transferRepository: TransferRepository,
    sourceRepository: SourceRepository,
    observeBalances: ObserveSourceBalancesUseCase,
    private val groupRepository: GroupRepository,
    private val addGroup: AddGroupUseCase,
) : ViewModel() {

    private val period = MutableStateFlow<ListPeriod>(ListPeriod.Month(YearMonth.now()))
    private val options = MutableStateFlow(ListOptions())
    private val expandedGroupIds = MutableStateFlow(emptySet<Long>())
    private val selection = MutableStateFlow(Selection())

    var newGroupName by mutableStateOf("")
        private set

    private val loaded = period.flatMapLatest { period ->
        combine(
            transactionRepository.observeTransactions(period.range),
            transferRepository.observeTransfers(period.range),
            observeBalances(),
            sourceRepository.observeSources(),
        ) { transactions, transfers, balances, sources ->
            Loaded(
                period = period,
                transactions = transactions,
                transfers = transfers,
                corrections = balances.corrections().filter { it.entry.date in period.range },
                sourceNames = sources.associate { it.id to it.name },
            )
        }
    }

    val uiState: StateFlow<TransactionsUiState> = combine(
        loaded,
        options,
        expandedGroupIds,
        selection,
        groupRepository.observeGroups(),
    ) { loaded, options, expanded, selection, groups ->
        val (period, transactions, transfers, corrections, sourceNames) = loaded
        val (sort, kinds) = options
        TransactionsUiState(
            period = period,
            isLoading = false,
            sort = sort,
            kinds = kinds,
            items = buildListItems(transactions, transfers, sort, corrections, sourceNames, kinds),
            expandedGroupIds = expanded,
            totals = summarize(kinds.matching(transactions)),
            selection = selection,
            groups = groups,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TransactionsUiState(period = period.value),
    )

    fun showPreviousMonth() = shiftMonth(-1)

    fun showNextMonth() = shiftMonth(1)

    fun showMonth(month: YearMonth) = setPeriod(ListPeriod.Month(month))

    fun showCurrentMonth() = showMonth(YearMonth.now())

    fun showRange(range: DateRange) = setPeriod(ListPeriod.Custom(range))

    fun setSort(sort: TransactionSort) = options.update { it.copy(sort = sort) }

    /** Adds [kind] to the kinds shown, or takes it away. Selected entries could get hidden, so they're unselected. */
    fun toggleKind(kind: EntryKind) {
        options.update { it.copy(kinds = if (kind in it.kinds) it.kinds - kind else it.kinds + kind) }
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

    fun clearSelection() {
        selection.value = Selection()
    }

    /** Moves the selected transactions into [group], or out of any group if it's null. */
    fun moveSelectionToGroup(group: TransactionGroup?) {
        val ids = selection.value.transactionIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            groupRepository.assignToGroup(ids, group?.id)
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
                    groupRepository.assignToGroup(selection.value.transactionIds, created.id)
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

    private fun shiftMonth(months: Long) {
        val current = period.value
        if (current is ListPeriod.Month) setPeriod(ListPeriod.Month(current.month.plusMonths(months)))
    }
}
