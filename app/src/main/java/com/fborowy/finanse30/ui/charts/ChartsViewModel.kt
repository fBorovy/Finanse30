package com.fborowy.finanse30.ui.charts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.chart.BalanceSeries
import com.fborowy.finanse30.domain.chart.CategoryTotal
import com.fborowy.finanse30.domain.chart.ChartStep
import com.fborowy.finanse30.domain.chart.InvestmentSeries
import com.fborowy.finanse30.domain.chart.StepTotals
import com.fborowy.finanse30.domain.chart.balanceSeries
import com.fborowy.finanse30.domain.chart.incomeAndExpenses
import com.fborowy.finanse30.domain.chart.investmentSeries
import com.fborowy.finanse30.domain.chart.stepsOf
import com.fborowy.finanse30.domain.chart.totalsByCategory
import com.fborowy.finanse30.domain.list.fromSource
import com.fborowy.finanse30.domain.list.inCategories
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.SourceBalances
import com.fborowy.finanse30.domain.money.movementsOf
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** How far back the charts reach, or [CUSTOM] for the days in [ChartSettings.customRange]. */
enum class ChartPeriod { SIX_MONTHS, TWELVE_MONTHS, ALL, CUSTOM }

/** What the user picked above the charts. [sourceId] null means every Konto. */
data class ChartSettings(
    val currencyCode: String = DEFAULT_CURRENCY_CODE,
    val period: ChartPeriod = ChartPeriod.TWELVE_MONTHS,
    val step: ChartStep = ChartStep.MONTH,
    val sourceId: Long? = null,
    /** Set together with [ChartPeriod.CUSTOM]. */
    val customRange: DateRange? = null,
    /** The categories the income and expense charts count; empty counts every category. */
    val categoryIds: Set<Long> = emptySet(),
)

data class ChartsUiState(
    val isLoading: Boolean = true,
    val settings: ChartSettings = ChartSettings(),
    val currencyCodes: List<String> = listOf(DEFAULT_CURRENCY_CODE),
    val sources: List<Source> = emptyList(),
    /** The categories the filter offers. */
    val expenseCategoryOptions: List<Category> = emptyList(),
    val incomeCategoryOptions: List<Category> = emptyList(),
    /** The days the charts cover, one entry per point. */
    val steps: List<DateRange> = emptyList(),
    val incomeAndExpenses: List<StepTotals> = emptyList(),
    val expenseCategories: List<CategoryTotal> = emptyList(),
    val incomeCategories: List<CategoryTotal> = emptyList(),
    val balance: BalanceSeries = BalanceSeries(emptyList()),
    /** Null when there's no investment account, or the chosen Konto isn't one, so the chart isn't shown. */
    val investments: InvestmentSeries? = null,
)

@HiltViewModel
class ChartsViewModel @Inject constructor(
    sourceRepository: SourceRepository,
    currencyRepository: CurrencyRepository,
    transactionRepository: TransactionRepository,
    transferRepository: TransferRepository,
    balanceRepository: BalanceRepository,
    refundRepository: RefundRepository,
    categoryRepository: CategoryRepository,
) : ViewModel() {

    private val settings = MutableStateFlow(ChartSettings())

    private val data = combine(
        transactionRepository.observeAllTransactions(),
        transferRepository.observeAllTransfers(),
        balanceRepository.observeBalanceEntries(),
        refundRepository.observeLinks(DateRange.EVERY_DAY),
    ) { transactions, transfers, entries, links ->
        ChartData(
            transactions = transactions,
            transfers = transfers,
            balances = SourceBalances(entries, movementsOf(transactions, transfers)),
            refunds = Refunds(links),
            firstDate = (transactions.map { it.date } + transfers.map { it.date } + entries.map { it.date }).minOrNull(),
        )
    }

    private val categories = combine(
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
    ) { expenses, incomes -> expenses to incomes }

    val uiState: StateFlow<ChartsUiState> = combine(
        sourceRepository.observeSources(),
        currencyRepository.observeCurrencyCodes(),
        data,
        settings,
        categories,
    ) { sources, currencyCodes, data, chosen, (expenseCategories, incomeCategories) ->
        // A Konto, currency or category removed elsewhere stops being picked.
        val existingCategoryIds = (expenseCategories + incomeCategories).map { it.id }.toSet()
        val current = chosen.copy(
            currencyCode = chosen.currencyCode.takeIf { it in currencyCodes } ?: DEFAULT_CURRENCY_CODE,
            sourceId = chosen.sourceId?.takeIf { id -> sources.any { it.id == id } },
            categoryIds = chosen.categoryIds intersect existingCategoryIds,
        )
        val today = LocalDate.now()
        val steps = stepsOf(rangeOf(current, data.firstDate, today), current.step)
        val transactions = data.transactions.fromSource(current.sourceId).inCategories(current.categoryIds)
        val chosenSource = sources.firstOrNull { it.id == current.sourceId }
        val period = DateRange(steps.first().from, steps.last().to)
        ChartsUiState(
            isLoading = false,
            settings = current,
            currencyCodes = currencyCodes,
            sources = sources,
            expenseCategoryOptions = expenseCategories,
            incomeCategoryOptions = incomeCategories,
            steps = steps,
            incomeAndExpenses = incomeAndExpenses(transactions, data.refunds, current.currencyCode, steps),
            expenseCategories = totalsByCategory(transactions, TransactionType.EXPENSE, data.refunds, current.currencyCode, period),
            incomeCategories = totalsByCategory(transactions, TransactionType.INCOME, data.refunds, current.currencyCode, period),
            balance = balanceSeries(
                data.balances,
                chosenSource?.let { listOf(it.id) } ?: sources.map { it.id },
                current.currencyCode,
                steps,
            ),
            investments = if (chosenSource?.isInvestment ?: sources.any { it.isInvestment }) {
                investmentSeries(sources, data.transfers, data.balances, current.currencyCode, steps, chosenSource?.id)
            } else {
                null
            },
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChartsUiState())

    fun chooseCurrency(code: String) = settings.update { it.copy(currencyCode = code) }

    fun choosePeriod(period: ChartPeriod) = settings.update { it.copy(period = period) }

    fun chooseRange(range: DateRange) = settings.update { it.copy(period = ChartPeriod.CUSTOM, customRange = range) }

    fun chooseStep(step: ChartStep) = settings.update { it.copy(step = step) }

    fun chooseSource(sourceId: Long?) = settings.update { it.copy(sourceId = sourceId) }

    fun chooseCategories(categoryIds: Set<Long>) = settings.update { it.copy(categoryIds = categoryIds) }

    private class ChartData(
        val transactions: List<Transaction>,
        val transfers: List<Transfer>,
        val balances: SourceBalances,
        val refunds: Refunds,
        val firstDate: LocalDate?,
    )

    private companion object {
        /** The picked range, or from the first day of the earliest month shown to [today]. */
        fun rangeOf(settings: ChartSettings, firstDate: LocalDate?, today: LocalDate): DateRange {
            val thisMonth = YearMonth.from(today)
            val firstMonth = when (settings.period) {
                ChartPeriod.SIX_MONTHS -> thisMonth.minusMonths(5)
                ChartPeriod.TWELVE_MONTHS -> thisMonth.minusMonths(11)
                ChartPeriod.ALL -> firstDate?.let { minOf(YearMonth.from(it), thisMonth) } ?: thisMonth
                ChartPeriod.CUSTOM -> return checkNotNull(settings.customRange)
            }
            return DateRange(firstMonth.atDay(1), today)
        }
    }
}
