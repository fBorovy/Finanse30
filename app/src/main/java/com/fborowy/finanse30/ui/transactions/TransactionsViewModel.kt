package com.fborowy.finanse30.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.list.TransactionListItem
import com.fborowy.finanse30.domain.list.toListItems
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.domain.money.summarize
import com.fborowy.finanse30.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** The days the list shows: a whole month, or a range the user picked. */
sealed interface ListPeriod {
    val range: DateRange

    data class Month(val month: YearMonth) : ListPeriod {
        override val range: DateRange get() = DateRange.month(month)
    }

    data class Custom(override val range: DateRange) : ListPeriod
}

data class TransactionsUiState(
    val period: ListPeriod,
    val isLoading: Boolean = true,
    val sort: TransactionSort = TransactionSort.NEWEST,
    val items: List<TransactionListItem> = emptyList(),
    val expandedGroupIds: Set<Long> = emptySet(),
    val totals: TransactionTotals = TransactionTotals(emptyList(), emptyList()),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionsViewModel @Inject constructor(
    repository: TransactionRepository,
) : ViewModel() {

    private val period = MutableStateFlow<ListPeriod>(ListPeriod.Month(YearMonth.now()))
    private val sort = MutableStateFlow(TransactionSort.NEWEST)
    private val expandedGroupIds = MutableStateFlow(emptySet<Long>())

    private val loaded = period.flatMapLatest { period ->
        repository.observeTransactions(period.range).map { period to it }
    }

    val uiState: StateFlow<TransactionsUiState> =
        combine(loaded, sort, expandedGroupIds) { (period, transactions), sort, expanded ->
            TransactionsUiState(
                period = period,
                isLoading = false,
                sort = sort,
                items = transactions.toListItems(sort),
                expandedGroupIds = expanded,
                totals = summarize(transactions),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            TransactionsUiState(period = period.value),
        )

    fun showPreviousMonth() = shiftMonth(-1)

    fun showNextMonth() = shiftMonth(1)

    fun showMonth(month: YearMonth) {
        period.value = ListPeriod.Month(month)
    }

    fun showCurrentMonth() = showMonth(YearMonth.now())

    fun showRange(range: DateRange) {
        period.value = ListPeriod.Custom(range)
    }

    fun setSort(sort: TransactionSort) {
        this.sort.value = sort
    }

    fun toggleGroup(groupId: Long) = expandedGroupIds.update {
        if (groupId in it) it - groupId else it + groupId
    }

    private fun shiftMonth(months: Long) = period.update {
        if (it is ListPeriod.Month) ListPeriod.Month(it.month.plusMonths(months)) else it
    }
}
