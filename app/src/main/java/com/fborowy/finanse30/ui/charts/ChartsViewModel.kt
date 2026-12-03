package com.fborowy.finanse30.ui.charts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.chart.BalanceSeries
import com.fborowy.finanse30.domain.chart.CategoryChange
import com.fborowy.finanse30.domain.chart.CategoryTotal
import com.fborowy.finanse30.domain.chart.DEFAULT_CHART_LIST_COUNT
import com.fborowy.finanse30.domain.chart.ChartPeriod
import com.fborowy.finanse30.domain.chart.ChartStep
import com.fborowy.finanse30.domain.chart.GroupTotal
import com.fborowy.finanse30.domain.chart.InvestmentSeries
import com.fborowy.finanse30.domain.chart.LargeExpense
import com.fborowy.finanse30.domain.chart.SpendingPace
import com.fborowy.finanse30.domain.chart.StepTotals
import com.fborowy.finanse30.domain.chart.balanceSeries
import com.fborowy.finanse30.domain.chart.categoryChanges
import com.fborowy.finanse30.domain.chart.groupTotals
import com.fborowy.finanse30.domain.chart.previousRange
import com.fborowy.finanse30.domain.chart.incomeAndExpenses
import com.fborowy.finanse30.domain.chart.investmentSeries
import com.fborowy.finanse30.domain.chart.largestExpenses
import com.fborowy.finanse30.domain.chart.spendingPace
import com.fborowy.finanse30.domain.chart.stepsOf
import com.fborowy.finanse30.domain.chart.totalsByCategory
import com.fborowy.finanse30.domain.list.fromAccount
import com.fborowy.finanse30.domain.list.inCategories
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.AccountBalances
import com.fborowy.finanse30.domain.money.movementsOf
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.SettingsRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch


/** What the user picked above the charts. [accountId] null means every account. */
data class ChartSettings(
    /** The one currency shown as it is, or null for every currency converted into the preferred one. */
    val currencyCode: String? = null,
    val period: ChartPeriod = ChartPeriod.TWELVE_MONTHS,
    val step: ChartStep = ChartStep.MONTH,
    val accountId: Long? = null,
    /** Set together with [ChartPeriod.CUSTOM]. */
    val customRange: DateRange? = null,
    /** The categories the income and expense charts count; empty counts every category. */
    val categoryIds: Set<Long> = emptySet(),
    /** The category shown over time, or null for the one with the most spent. */
    val trendCategoryId: Long? = null,
    /** How many of the biggest expenses and of the groups are listed. */
    val largestCount: Int = DEFAULT_CHART_LIST_COUNT,
    val groupsCount: Int = DEFAULT_CHART_LIST_COUNT,
)

data class ChartsUiState(
    val isLoading: Boolean = true,
    val settings: ChartSettings = ChartSettings(),
    val currencyCodes: List<String> = listOf(DEFAULT_CURRENCY_CODE),
    /** The currency the charts are in: the chosen one, or the preferred one. */
    val chartCurrencyCode: String = DEFAULT_CURRENCY_CODE,
    val preferredCurrencyCode: String = DEFAULT_CURRENCY_CODE,
    val accounts: List<Account> = emptyList(),
    /** The categories the filter offers. */
    val expenseCategoryOptions: List<Category> = emptyList(),
    val incomeCategoryOptions: List<Category> = emptyList(),
    /** The days the charts cover, one entry per point. */
    val steps: List<DateRange> = emptyList(),
    val incomeAndExpenses: List<StepTotals> = emptyList(),
    val expenseCategories: List<CategoryTotal> = emptyList(),
    val incomeCategories: List<CategoryTotal> = emptyList(),
    val balance: BalanceSeries = BalanceSeries(emptyList()),
    /** Null when there's no investment account, or the chosen account isn't one, so the chart isn't shown. */
    val investments: InvestmentSeries? = null,
    /** The day the charts were made for, whose month the spending pace shows. */
    val today: LocalDate = LocalDate.now(),
    /** This month's spending day by day, next to an average month from the period shown. */
    val pace: SpendingPace = SpendingPace(emptyList(), emptyList(), 0),
    /** The category shown over time, or null when there are no categories. */
    val trendCategory: Category? = null,
    /** What [trendCategory] counted in each step: spent for an expense category, received for an income one. */
    val trendMinor: List<Long> = emptyList(),
    /** The period shown, and the one of the same length before it, which [expenseChanges] compares with. */
    val period: DateRange? = null,
    val previousPeriod: DateRange? = null,
    /** Each expense category next to the period before; null for the whole history, which has none. */
    val expenseChanges: List<CategoryChange>? = null,
    /** The expenses in the period that count most, largest first. */
    val largestExpenses: List<LargeExpense> = emptyList(),
    /** The groups with a transaction in the period, each counted whole; the category filter doesn't apply. */
    val groups: List<GroupTotal> = emptyList(),
)

@HiltViewModel
class ChartsViewModel @Inject constructor(
    accountRepository: AccountRepository,
    currencyRepository: CurrencyRepository,
    transactionRepository: TransactionRepository,
    transferRepository: TransferRepository,
    balanceRepository: BalanceRepository,
    refundRepository: RefundRepository,
    categoryRepository: CategoryRepository,
    exchangeRateRepository: ExchangeRateRepository,
    private val chartRequests: ChartRequests,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val settings = MutableStateFlow(ChartSettings())

    // The period and step come from the ones kept, except a custom range, which is picked for one look.
    private val chosen = combine(settings, settingsRepository.observeChartView()) { chosen, kept ->
        chosen.copy(
            period = if (chosen.period == ChartPeriod.CUSTOM) ChartPeriod.CUSTOM else kept.period,
            step = kept.step,
            largestCount = kept.largestCount,
            groupsCount = kept.groupsCount,
        )
    }

    private val balanceRequested = MutableStateFlow(false)

    /** True after another screen asked for an account's balance, until the screen has scrolled to its chart. */
    val scrollsToBalance: StateFlow<Boolean> = balanceRequested.asStateFlow()

    init {
        viewModelScope.launch {
            chartRequests.pendingBalanceAccountId.filterNotNull().collect { accountId ->
                chooseAccount(accountId)
                balanceRequested.value = true
                chartRequests.taken()
            }
        }
    }

    private val data = combine(
        transactionRepository.observeAllTransactions(),
        transferRepository.observeAllTransfers(),
        balanceRepository.observeBalanceEntries(),
        refundRepository.observeLinks(DateRange.EVERY_DAY),
        exchangeRateRepository.observeRates(),
    ) { transactions, transfers, entries, links, rates ->
        ChartData(
            transactions = transactions,
            transfers = transfers,
            balances = AccountBalances(entries, movementsOf(transactions, transfers)),
            // Paybacks in another currency than their expense need the rates even with one currency chosen.
            refunds = Refunds(links, Rates(rates)),
            firstDate = (transactions.map { it.date } + transfers.map { it.date } + entries.map { it.date }).minOrNull(),
        )
    }

    private val categories = combine(
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
    ) { expenses, incomes -> expenses to incomes }

    /** The rates and the preferred currency, with the currencies on the list. */
    private val currencies = combine(
        exchangeRateRepository.observeRates(),
        currencyRepository.observePreferredCurrencyCode(),
        currencyRepository.observeCurrencyCodes(),
    ) { rates, preferred, codes -> Currencies(Rates(rates), preferred, codes) }

    private data class Currencies(val rates: Rates, val preferred: String, val codes: List<String>)

    val uiState: StateFlow<ChartsUiState> = combine(
        accountRepository.observeAccounts(),
        currencies,
        data,
        chosen,
        categories,
    ) { accounts, (allRates, preferred, currencyCodes), data, chosen, (expenseCategories, incomeCategories) ->
        // An account, currency or category removed elsewhere stops being picked.
        val existingCategoryIds = (expenseCategories + incomeCategories).map { it.id }.toSet()
        val current = chosen.copy(
            currencyCode = chosen.currencyCode?.takeIf { it in currencyCodes },
            accountId = chosen.accountId?.takeIf { id -> accounts.any { it.id == id } },
            categoryIds = chosen.categoryIds intersect existingCategoryIds,
            trendCategoryId = chosen.trendCategoryId?.takeIf { it in existingCategoryIds },
        )
        val today = LocalDate.now()
        // Every currency converted into the preferred one, unless one currency is chosen.
        val code = current.currencyCode ?: preferred
        val rates = allRates.takeIf { current.currencyCode == null }
        val steps = stepsOf(rangeOf(current, data.firstDate, today), current.step)
        val transactions = data.transactions.fromAccount(current.accountId).inCategories(current.categoryIds)
        val chosenAccount = accounts.firstOrNull { it.id == current.accountId }
        val period = DateRange(steps.first().from, steps.last().to)
        val expenseTotals = totalsByCategory(transactions, TransactionType.EXPENSE, data.refunds, code, period, rates)
        // The chosen category, or else the one with the most spent, or else the first one.
        val trendCategory = (expenseCategories + incomeCategories).firstOrNull { it.id == current.trendCategoryId }
            ?: expenseTotals.firstOrNull()?.let { top -> expenseCategories.firstOrNull { it.id == top.categoryId } }
            ?: expenseCategories.firstOrNull()
        ChartsUiState(
            isLoading = false,
            settings = current,
            currencyCodes = currencyCodes,
            chartCurrencyCode = code,
            preferredCurrencyCode = preferred,
            accounts = accounts,
            expenseCategoryOptions = expenseCategories,
            incomeCategoryOptions = incomeCategories,
            steps = steps,
            incomeAndExpenses = incomeAndExpenses(transactions, data.refunds, code, steps, rates),
            expenseCategories = expenseTotals,
            incomeCategories = totalsByCategory(transactions, TransactionType.INCOME, data.refunds, code, period, rates),
            balance = balanceSeries(
                data.balances,
                chosenAccount?.let { listOf(it.id) } ?: accounts.map { it.id },
                code,
                steps,
                rates,
            ),
            investments = if (chosenAccount?.isInvestment ?: accounts.any { it.isInvestment }) {
                investmentSeries(accounts, data.transfers, data.balances, code, steps, chosenAccount?.id, rates)
            } else {
                null
            },
            today = today,
            period = period,
            previousPeriod = previousRange(period).takeIf { current.period != ChartPeriod.ALL },
            expenseChanges = if (current.period == ChartPeriod.ALL) {
                null
            } else {
                categoryChanges(transactions, TransactionType.EXPENSE, data.refunds, code, period, rates)
            },
            largestExpenses = largestExpenses(transactions, data.refunds, code, period, rates, count = current.largestCount),
            groups = groupTotals(transactions, data.refunds, code, period, rates).take(current.groupsCount),
            trendCategory = trendCategory,
            // Its own category, so the category filter doesn't apply.
            trendMinor = trendCategory?.let { category ->
                val inCategory = data.transactions.fromAccount(current.accountId).filter { it.categoryId == category.id }
                incomeAndExpenses(inCategory, data.refunds, code, steps, rates)
                    .map { if (category.type == TransactionType.EXPENSE) it.expenseMinor else it.incomeMinor }
            }.orEmpty(),
            // Months are compared from the start of the period, or of the data when it starts later.
            pace = spendingPace(
                transactions,
                data.refunds,
                code,
                today,
                YearMonth.from(maxOf(period.from, data.firstDate ?: period.from)),
                rates,
            ),
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChartsUiState())

    /** Null shows every currency converted into the preferred one. */
    fun chooseCurrency(code: String?) = settings.update { it.copy(currencyCode = code) }

    /** Keeps [period] for next time too; a custom range is picked with [chooseRange]. */
    fun choosePeriod(period: ChartPeriod) {
        settings.update { it.copy(period = period) }
        if (period != ChartPeriod.CUSTOM) viewModelScope.launch { settingsRepository.setChartPeriod(period) }
    }

    fun chooseRange(range: DateRange) = settings.update { it.copy(period = ChartPeriod.CUSTOM, customRange = range) }

    /** Keeps [step] for next time too. */
    fun chooseStep(step: ChartStep) {
        viewModelScope.launch { settingsRepository.setChartStep(step) }
    }

    fun chooseLargestCount(count: Int) {
        viewModelScope.launch { settingsRepository.setLargestCount(count) }
    }

    fun chooseGroupsCount(count: Int) {
        viewModelScope.launch { settingsRepository.setGroupsCount(count) }
    }

    fun chooseAccount(accountId: Long?) = settings.update { it.copy(accountId = accountId) }

    fun chooseCategories(categoryIds: Set<Long>) = settings.update { it.copy(categoryIds = categoryIds) }

    fun chooseTrendCategory(categoryId: Long) = settings.update { it.copy(trendCategoryId = categoryId) }

    fun balanceShown() {
        balanceRequested.value = false
    }

    private class ChartData(
        val transactions: List<Transaction>,
        val transfers: List<Transfer>,
        val balances: AccountBalances,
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
