package com.fborowy.finanse30.ui.charts

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.chart.CategoryChange
import com.fborowy.finanse30.domain.chart.CategoryTotal
import com.fborowy.finanse30.domain.chart.CHART_LIST_COUNTS
import com.fborowy.finanse30.domain.chart.ChartPeriod
import com.fborowy.finanse30.domain.chart.ChartStep
import com.fborowy.finanse30.domain.chart.GroupTotal
import com.fborowy.finanse30.domain.chart.InvestmentSeries
import com.fborowy.finanse30.domain.chart.LargeExpense
import com.fborowy.finanse30.domain.chart.SpendingPace
import com.fborowy.finanse30.domain.chart.savedMinor
import com.fborowy.finanse30.domain.chart.savingsRate
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.ui.components.amountStyle
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.ui.components.CategoryFilterChip
import com.fborowy.finanse30.ui.components.CurrencyFilterChip
import com.fborowy.finanse30.ui.components.FilterPaneWidth
import com.fborowy.finanse30.ui.components.HideOnScrollLayout
import com.fborowy.finanse30.ui.components.LocalIsWide
import com.fborowy.finanse30.ui.components.RangePickerDialog
import com.fborowy.finanse30.ui.components.SegmentedSelector
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.AccountFilterChip
import com.fborowy.finanse30.ui.components.currencyLabel
import com.fborowy.finanse30.ui.components.differenceText
import com.fborowy.finanse30.ui.components.toDisplayText
import com.fborowy.finanse30.ui.components.toShortDayText
import com.fborowy.finanse30.ui.theme.moneyColors
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.continuous
import com.patrykandpatrick.vico.compose.cartesian.layer.dashed
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberFadingEdges
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.common.insets
import com.patrykandpatrick.vico.compose.common.shape.rounded
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.Scroll
import com.patrykandpatrick.vico.core.cartesian.Zoom
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.CartesianLayer
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.core.common.component.LineComponent
import com.patrykandpatrick.vico.core.common.data.ExtraStore
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import java.time.YearMonth
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/** Two charts of at least a phone's width side by side, with the gaps around them. */
private val TwoColumnChartsMinWidth = 800.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartsScreen(onOpenTransaction: (Long) -> Unit, viewModel: ChartsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // In a wide window the title bar heads the filters pane, so the charts take the full height.
    val isWide = LocalIsWide.current
    val topBar: @Composable () -> Unit = { TopAppBar(title = { Text(stringResource(R.string.charts_title)) }) }
    Scaffold(topBar = { if (!isWide) topBar() }) { padding ->
        if (state.isLoading) return@Scaffold
        val labels = stepLabels(state.steps, state.settings.step)
        val currency = currencyLabel(state.chartCurrencyCode)
        val listState = rememberLazyListState()
        val charts = shownCharts(state)
        val gridState = rememberLazyStaggeredGridState()
        val scrollsToBalance by viewModel.scrollsToBalance.collectAsStateWithLifecycle()
        ProvideVicoTheme(rememberM3VicoTheme()) {
            HideOnScrollLayout(
                listState = listState,
                // Consumed so the title bar in the pane doesn't add the status bar a second time.
                modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                sidePaneWidth = FilterPaneWidth,
                sidePaneTop = topBar,
                header = { Controls(state, viewModel, isWide, Modifier.padding(start = 16.dp, end = 16.dp, top = if (isWide) 0.dp else 16.dp)) },
            ) {
                val chartItem: @Composable (ChartKind) -> Unit = { chart ->
                    when (chart) {
                        ChartKind.INCOME_AND_EXPENSES ->
                            ChartCard(stringResource(R.string.charts_income_and_expenses), incomeAndExpensesSummary(state)) {
                                IncomeAndExpensesChart(state, labels, currency)
                            }
                        ChartKind.SAVINGS ->
                            ChartCard(stringResource(R.string.charts_savings), savingsSummary(state)) {
                                SavingsChart(state, labels, currency)
                            }
                        ChartKind.PACE ->
                            ChartCard(stringResource(R.string.charts_pace), paceSummary(state.pace, currency)) {
                                PaceChart(state, currency)
                            }
                        ChartKind.EXPENSE_CATEGORIES ->
                            ChartCard(stringResource(R.string.charts_categories), categoriesSummary(state.expenseCategories)) {
                                CategoryBars(state.expenseCategories, stringResource(R.string.charts_categories_empty), currency, MaterialTheme.moneyColors.moneyOut)
                            }
                        ChartKind.INCOME_CATEGORIES ->
                            ChartCard(stringResource(R.string.charts_income_categories), categoriesSummary(state.incomeCategories)) {
                                CategoryBars(state.incomeCategories, stringResource(R.string.charts_income_categories_empty), currency, MaterialTheme.moneyColors.moneyIn)
                            }
                        ChartKind.TREND -> state.trendCategory?.let { category ->
                            ChartCard(stringResource(R.string.charts_trend), trendSummary(category, state.trendMinor, currency)) {
                                TrendChart(state, category, labels, currency, viewModel::chooseTrendCategory)
                            }
                        }
                        ChartKind.CHANGES -> state.expenseChanges?.let { changes ->
                            ChartCard(stringResource(R.string.charts_changes), changesSummary(changes, state.chartCurrencyCode)) {
                                CategoryChanges(changes, state.previousPeriod, state.chartCurrencyCode, currency)
                            }
                        }
                        ChartKind.LARGEST ->
                            ChartCard(stringResource(R.string.charts_largest), largestSummary(state)) {
                                ListCountSelector(state.settings.largestCount, viewModel::chooseLargestCount)
                                LargestExpenses(state.largestExpenses, state.chartCurrencyCode, onOpenTransaction)
                            }
                        ChartKind.GROUPS ->
                            ChartCard(stringResource(R.string.charts_groups), groupsSummary(state.groups, currency)) {
                                ListCountSelector(state.settings.groupsCount, viewModel::chooseGroupsCount)
                                GroupTotals(state, currency)
                            }
                        ChartKind.BALANCE ->
                            ChartCard(stringResource(R.string.charts_balance), balanceSummary(state, currency)) {
                                BalanceChart(state, labels, currency)
                            }
                        ChartKind.INVESTMENTS -> state.investments?.let { investments ->
                            ChartCard(stringResource(R.string.charts_investments), investmentsSummary(investments, state.chartCurrencyCode)) {
                                InvestmentsChart(state, labels, currency)
                            }
                        }
                    }
                }
                // Charts keep at least a phone's width each, so only a wide charts pane, as on a
                // tablet turned sideways, fits two side by side. Open and closed cards differ in
                // height, so each column packs on its own instead of lining up in rows.
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val inTwoColumns = maxWidth >= TwoColumnChartsMinWidth
                    LaunchedEffect(scrollsToBalance, inTwoColumns) {
                        if (scrollsToBalance) {
                            val index = charts.indexOf(ChartKind.BALANCE)
                            if (inTwoColumns) gridState.animateScrollToItem(index) else listState.animateScrollToItem(index)
                            viewModel.balanceShown()
                        }
                    }
                    if (inTwoColumns) {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(2),
                            state = gridState,
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalItemSpacing = 16.dp,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(charts, key = { it.name }) { chart -> chartItem(chart) }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(charts, key = { it.name }) { chart -> chartItem(chart) }
                        }
                    }
                }
            }
        }
    }
}

/** The charts on the screen, in the order they're listed. */
private enum class ChartKind {
    INCOME_AND_EXPENSES,
    SAVINGS,
    PACE,
    EXPENSE_CATEGORIES,
    INCOME_CATEGORIES,
    TREND,
    CHANGES,
    LARGEST,
    GROUPS,
    BALANCE,
    INVESTMENTS,
}

/**
 * The charts [state] has something for, in order. The list shows these and nothing else, so a
 * chart's place in it is where the list scrolls to for it.
 */
private fun shownCharts(state: ChartsUiState): List<ChartKind> = ChartKind.entries.filter { chart ->
    when (chart) {
        ChartKind.TREND -> state.trendCategory != null
        ChartKind.CHANGES -> state.expenseChanges != null
        ChartKind.INVESTMENTS -> state.investments != null
        else -> true
    }
}

@Composable
private fun Controls(state: ChartsUiState, viewModel: ChartsViewModel, isWide: Boolean, modifier: Modifier = Modifier) {
    @Composable
    fun currencyChip(modifier: Modifier = Modifier) {
        if (state.currencyCodes.size > 1) {
            // Every currency converted comes first, as it is what the charts start with.
            CurrencyFilterChip(
                codes = state.currencyCodes,
                selected = state.settings.currencyCode,
                onChoose = viewModel::chooseCurrency,
                allLabel = stringResource(R.string.charts_all_currencies, state.preferredCurrencyCode),
                modifier = modifier,
            )
        }
    }

    @Composable
    fun accountChip(modifier: Modifier = Modifier) =
        AccountFilterChip(state.accounts, state.settings.accountId, viewModel::chooseAccount, modifier)

    @Composable
    fun categoryChip(modifier: Modifier = Modifier) = CategoryFilterChip(
        expenseCategories = state.expenseCategoryOptions,
        incomeCategories = state.incomeCategoryOptions,
        selectedIds = state.settings.categoryIds,
        onChoose = viewModel::chooseCategories,
        modifier = modifier,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        if (isWide) {
            // One filter to a row across the pane, above the range and the step.
            Column {
                currencyChip(Modifier.fillMaxWidth())
                accountChip(Modifier.fillMaxWidth())
                categoryChip(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                currencyChip()
                accountChip()
                categoryChip()
            }
        }
        var isPickingRange by rememberSaveable { mutableStateOf(false) }
        SegmentedSelector(
            options = listOf(
                ChartPeriod.SIX_MONTHS to R.string.charts_period_six_months,
                ChartPeriod.TWELVE_MONTHS to R.string.charts_period_twelve_months,
                ChartPeriod.ALL to R.string.charts_period_all,
                ChartPeriod.CUSTOM to R.string.charts_period_custom,
            ),
            selected = state.settings.period,
            scrolls = true,
            // The range is picked first; tapping "Zakres" again lets it be changed.
            onSelect = { if (it == ChartPeriod.CUSTOM) isPickingRange = true else viewModel.choosePeriod(it) },
        )
        val customRange = state.settings.customRange
        if (state.settings.period == ChartPeriod.CUSTOM && customRange != null) {
            Text(
                stringResource(R.string.period_range, customRange.from.toDisplayText(), customRange.to.toDisplayText()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        if (isPickingRange && state.steps.isNotEmpty()) {
            RangePickerDialog(
                initial = DateRange(state.steps.first().from, state.steps.last().to),
                onDismiss = { isPickingRange = false },
                onRangeChosen = {
                    isPickingRange = false
                    viewModel.chooseRange(it)
                },
            )
        }
        SegmentedSelector(
            options = listOf(
                ChartStep.DAY to R.string.charts_step_day,
                ChartStep.WEEK to R.string.charts_step_week,
                ChartStep.MONTH to R.string.charts_step_month,
            ),
            selected = state.settings.step,
            onSelect = viewModel::chooseStep,
            scrolls = true,
        )
    }
}

/**
 * A card that shows only its [title] and [summary] until tapped, so the screen opens as a short
 * list of headers. It stays open while the app runs, and every launch starts with all closed.
 */
@Composable
private fun ChartCard(title: String, summary: String?, content: @Composable () -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(if (isOpen) R.string.charts_collapse else R.string.charts_expand),
                    onClick = { isOpen = !isOpen },
                )
                .padding(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (summary != null) {
                    Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                if (isOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
            )
        }
        AnimatedVisibility(visible = isOpen) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}

/** "+PLN 19,600.00 · −PLN 1,655.00" for the whole period, or null when there is neither. */
@Composable
private fun incomeAndExpensesSummary(state: ChartsUiState): String? {
    val income = state.incomeAndExpenses.sumOf { it.incomeMinor }
    val expenses = state.incomeAndExpenses.sumOf { it.expenseMinor }
    if (income == 0L && expenses == 0L) return null
    val code = state.chartCurrencyCode
    return differenceText(income, code) + stringResource(R.string.amounts_separator) + differenceText(-expenses, code)
}

/** What was saved over the period with its share of the income, such as "+PLN 730.00 · 18% of incomes". */
@Composable
private fun savingsSummary(state: ChartsUiState): String? {
    if (state.incomeAndExpenses.all { it.incomeMinor == 0L && it.expenseMinor == 0L }) return null
    val saved = state.incomeAndExpenses.fold(0L) { sum, it -> Math.addExact(sum, it.savedMinor) }
    val text = differenceText(saved, state.chartCurrencyCode)
    val rate = savingsRate(state.incomeAndExpenses) ?: return text
    return stringResource(R.string.charts_savings_summary, text, rate)
}

/** Spent so far this month, and what an average month had spent by today, such as "PLN 812.00 so far · usually PLN 1,040.00 by now". */
@Composable
private fun paceSummary(pace: SpendingPace, currency: String): String? {
    val spent = pace.thisMonthMinor.lastOrNull() ?: return null
    val resources = LocalContext.current.resources
    val usual = pace.usualMinor.getOrNull(pace.thisMonthMinor.lastIndex)
        ?: return stringResource(R.string.charts_pace_summary_alone, resources.amountText(spent, currency))
    return stringResource(R.string.charts_pace_summary, resources.amountText(spent, currency), resources.amountText(usual, currency))
}

/** The category with its average per step, such as "Groceries · PLN 820.00 on average". */
@Composable
private fun trendSummary(category: Category, amountsMinor: List<Long>, currency: String): String {
    if (amountsMinor.isEmpty()) return category.name
    val total = amountsMinor.fold(0L) { sum, it -> Math.addExact(sum, it) }
    val average = Math.floorDiv(Math.addExact(total, amountsMinor.size / 2L), amountsMinor.size.toLong())
    return stringResource(R.string.charts_trend_summary, category.name, LocalContext.current.resources.amountText(average, currency))
}

/** How much more or less was spent than in the period before, such as "Expenses +PLN 240.00 on the period before". */
@Composable
private fun changesSummary(changes: List<CategoryChange>, currencyCode: String): String {
    if (changes.isEmpty()) return stringResource(R.string.charts_changes_none)
    val total = changes.fold(0L) { sum, it -> Math.addExact(sum, it.changeMinor) }
    return stringResource(R.string.charts_changes_summary, differenceText(total, currencyCode))
}

/** The share of all expenses the biggest ones make up, such as "45% of all expenses". */
@Composable
private fun largestSummary(state: ChartsUiState): String? {
    val total = state.expenseCategories.fold(0L) { sum, it -> Math.addExact(sum, it.amountMinor) }
    if (total <= 0 || state.largestExpenses.isEmpty()) return null
    val largest = state.largestExpenses.fold(0L) { sum, it -> Math.addExact(sum, it.amountMinor) }
    val share = Math.floorDiv(Math.addExact(Math.multiplyExact(largest, 100L), total / 2), total)
    return stringResource(R.string.charts_largest_summary, share)
}

/** The group that cost most, such as "Mountain trip · PLN 2,340.00". */
@Composable
private fun groupsSummary(groups: List<GroupTotal>, currency: String): String? {
    val top = groups.firstOrNull() ?: return null
    return stringResource(R.string.charts_groups_summary, top.name, LocalContext.current.resources.amountText(top.spentMinor, currency))
}

/** The largest category with its share, such as "Groceries 76%". */
@Composable
private fun categoriesSummary(categories: List<CategoryTotal>): String? {
    val top = categories.firstOrNull() ?: return null
    val share = (top.amountMinor * 100.0 / categories.sumOf { it.amountMinor }).roundToInt()
    return stringResource(R.string.charts_category_summary, top.name, share)
}

/** The balance at the end of the period. */
@Composable
private fun balanceSummary(state: ChartsUiState, currency: String): String? {
    val balance = state.balance.amountsMinor.lastOrNull() ?: return null
    return LocalContext.current.resources.amountText(balance, currency)
}

/** The gain at the end of the period: value less net money put in. */
@Composable
private fun investmentsSummary(investments: InvestmentSeries, currencyCode: String): String? {
    val value = investments.valuesMinor.lastOrNull() ?: return null
    val gain = Math.subtractExact(value, investments.contributionsMinor.last())
    return stringResource(R.string.charts_investments_gain_summary, differenceText(gain, currencyCode))
}

/** A short label under each point, and a longer one for the marker. */
private class StepLabels(val short: List<String>, val full: List<String>)

@Composable
private fun stepLabels(steps: List<DateRange>, step: ChartStep): StepLabels {
    val monthNames = stringArrayResource(R.array.months)
    val shortMonthNames = stringArrayResource(R.array.months_short)
    val rangeFormat = stringResource(R.string.period_range)
    val monthFormat = stringResource(R.string.period_month)
    // Keyed on the steps only: the arrays are new objects on each call, and new labels reset the chart.
    return remember(steps, step) {
        StepLabels(
            short = steps.map {
                when (step) {
                    ChartStep.DAY, ChartStep.WEEK -> it.from.toShortDayText()
                    ChartStep.MONTH -> "${shortMonthNames[it.from.monthValue - 1]} ${it.from.year % 100}"
                }
            },
            full = steps.map {
                when (step) {
                    ChartStep.DAY -> it.from.toDisplayText()
                    ChartStep.WEEK -> rangeFormat.format(it.from.toDisplayText(), it.to.toDisplayText())
                    ChartStep.MONTH -> monthFormat.format(monthNames[it.from.monthValue - 1], it.from.year)
                }
            },
        )
    }
}

/** "PLN 1,200.00", or with a minus sign when negative. */
private fun Resources.amountText(amountMinor: Long, currency: String): String =
    getString(
        if (amountMinor < 0) R.string.amount_negative else R.string.amount_plain,
        displayAmount(amountMinor.absoluteValue),
        currency,
    )

/** One series of a chart: its name, color and value at each step. */
private class Series(val name: String, val color: Color, val amountsMinor: List<Long>)

@Composable
private fun IncomeAndExpensesChart(state: ChartsUiState, labels: StepLabels, currency: String) {
    val series = listOf(
        Series(stringResource(R.string.totals_incomes), MaterialTheme.moneyColors.moneyIn, state.incomeAndExpenses.map { it.incomeMinor }),
        Series(stringResource(R.string.totals_expenses), MaterialTheme.moneyColors.moneyOut, state.incomeAndExpenses.map { it.expenseMinor }),
    )
    if (series.all { s -> s.amountsMinor.all { it == 0L } }) {
        EmptyText(stringResource(R.string.charts_income_and_expenses_empty))
        return
    }
    val layer = rememberColumnCartesianLayer(
        columnProvider = ColumnCartesianLayer.ColumnProvider.series(
            series.map { rememberLineComponent(fill(it.color), thickness = 8.dp, shape = CorneredShape.rounded(topLeft = 2.dp, topRight = 2.dp)) },
        ),
    )
    StepChart(layer, isColumns = true, series, labels, currency)
}

/** Income less expenses per step: a green column up for money saved, a red one down for more spent. */
@Composable
private fun SavingsChart(state: ChartsUiState, labels: StepLabels, currency: String) {
    if (state.incomeAndExpenses.all { it.incomeMinor == 0L && it.expenseMinor == 0L }) {
        EmptyText(stringResource(R.string.charts_income_and_expenses_empty))
        return
    }
    val series = listOf(
        Series(stringResource(R.string.charts_savings_saved), MaterialTheme.moneyColors.moneyIn, state.incomeAndExpenses.map { it.savedMinor }),
    )
    val saved = rememberLineComponent(
        fill(MaterialTheme.moneyColors.moneyIn),
        thickness = 8.dp,
        shape = CorneredShape.rounded(topLeft = 2.dp, topRight = 2.dp),
    )
    val overspent = rememberLineComponent(
        fill(MaterialTheme.moneyColors.moneyOut),
        thickness = 8.dp,
        shape = CorneredShape.rounded(bottomLeft = 2.dp, bottomRight = 2.dp),
    )
    val layer = rememberColumnCartesianLayer(columnProvider = remember(saved, overspent) { SignColumns(saved, overspent) })
    StepChart(layer, isColumns = true, series, labels, currency)
}

/**
 * This month's spending added up day by day, as a red line to today, next to a dashed line for an
 * average earlier month. It always covers this month by days, whatever the period and step.
 */
@Composable
private fun PaceChart(state: ChartsUiState, currency: String) {
    val pace = state.pace
    if (pace.thisMonthMinor.all { it == 0L } && pace.usualMinor.all { it == 0L }) {
        EmptyText(stringResource(R.string.charts_pace_empty))
        return
    }
    val month = YearMonth.from(state.today)
    val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val labels = remember(month) { StepLabels(short = days.map { it.dayOfMonth.toString() }, full = days.map { it.toDisplayText() }) }
    val series = buildList {
        add(Series(stringResource(R.string.charts_pace_this_month), MaterialTheme.moneyColors.moneyOut, pace.thisMonthMinor))
        if (pace.usualMinor.isNotEmpty()) {
            add(Series(stringResource(R.string.charts_pace_usual), MaterialTheme.colorScheme.onSurfaceVariant, pace.usualMinor))
        }
    }
    val layer = rememberLineCartesianLayer(
        lineProvider = LineCartesianLayer.LineProvider.series(
            series.mapIndexed { index, s ->
                LineCartesianLayer.rememberLine(
                    LineCartesianLayer.LineFill.single(fill(s.color)),
                    stroke = if (index == 0) LineCartesianLayer.LineStroke.continuous() else LineCartesianLayer.LineStroke.dashed(),
                )
            },
        ),
    )
    StepChart(layer, isColumns = false, series, labels, currency)
    if (pace.monthsCompared > 0) {
        NoteText(pluralStringResource(R.plurals.charts_pace_months_compared, pace.monthsCompared, pace.monthsCompared))
    }
}

/**
 * One category's total per step, picked in the card: red columns for an expense category, green
 * for an income one. It has its own category, so the category filter doesn't apply to it.
 */
@Composable
private fun TrendChart(
    state: ChartsUiState,
    category: Category,
    labels: StepLabels,
    currency: String,
    onChoose: (Long) -> Unit,
) {
    SelectionField(
        label = stringResource(R.string.field_category),
        options = state.expenseCategoryOptions + state.incomeCategoryOptions,
        selected = category,
        optionLabel = { it.name },
        onSelect = { onChoose(it.id) },
    )
    if (state.trendMinor.all { it == 0L }) {
        EmptyText(stringResource(R.string.charts_trend_empty))
    } else {
        val color = if (category.type == TransactionType.EXPENSE) MaterialTheme.moneyColors.moneyOut else MaterialTheme.moneyColors.moneyIn
        val series = listOf(Series(category.name, color, state.trendMinor))
        val layer = rememberColumnCartesianLayer(
            columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                rememberLineComponent(fill(color), thickness = 8.dp, shape = CorneredShape.rounded(topLeft = 2.dp, topRight = 2.dp)),
            ),
        )
        StepChart(layer, isColumns = true, series, labels, currency)
    }
    if (state.settings.categoryIds.isNotEmpty()) NoteText(stringResource(R.string.charts_trend_ignores_categories))
}

/**
 * The expense categories that changed most since [previousPeriod]: each with its change, red for
 * more spent and green for less, and both totals under its name.
 */
@Composable
private fun CategoryChanges(changes: List<CategoryChange>, previousPeriod: DateRange?, currencyCode: String, currency: String) {
    if (previousPeriod != null) {
        NoteText(
            stringResource(
                R.string.charts_changes_compared_with,
                stringResource(R.string.period_range, previousPeriod.from.toDisplayText(), previousPeriod.to.toDisplayText()),
            ),
        )
    }
    if (changes.isEmpty()) {
        EmptyText(stringResource(R.string.charts_changes_empty))
        return
    }
    val resources = LocalContext.current.resources
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        changes.take(MAX_ROWS).forEach { change ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(change.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(
                            R.string.charts_changes_now_before,
                            resources.amountText(change.nowMinor, currency),
                            resources.amountText(change.beforeMinor, currency),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    differenceText(change.changeMinor, currencyCode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (change.changeMinor > 0) MaterialTheme.moneyColors.moneyOut else MaterialTheme.moneyColors.moneyIn,
                )
            }
        }
    }
}

/**
 * The biggest expenses as rows that open the expense when tapped: its title, category and date,
 * and its amount in the chart's currency, with the amount as entered under it when that differs.
 */
@Composable
private fun LargestExpenses(expenses: List<LargeExpense>, currencyCode: String, onOpen: (Long) -> Unit) {
    if (expenses.isEmpty()) {
        EmptyText(stringResource(R.string.charts_categories_empty))
        return
    }
    val resources = LocalContext.current.resources
    Column {
        expenses.forEach { (transaction, amountMinor) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(transaction.id) }
                    .padding(vertical = 8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(transaction.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.charts_largest_details, transaction.categoryName, transaction.date.toDisplayText()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(resources.amountText(amountMinor, currencyLabel(currencyCode)), style = MaterialTheme.typography.bodyMedium)
                    if (transaction.currencyCode != currencyCode) {
                        Text(
                            resources.amountText(transaction.amountMinor, currencyLabel(transaction.currencyCode)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The groups with a transaction in the period, each with what it came to in all, as a bar as long
 * as its share of the costliest, like the categories. A group counts whole, beyond the period too.
 */
@Composable
private fun GroupTotals(state: ChartsUiState, currency: String) {
    val groups = state.groups
    if (groups.isEmpty()) {
        EmptyText(stringResource(R.string.charts_groups_empty))
        return
    }
    val largest = groups.maxOf { it.spentMinor }.coerceAtLeast(1)
    val resources = LocalContext.current.resources
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            pluralStringResource(R.plurals.transaction_count, group.transactionCount, group.transactionCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(resources.amountText(group.spentMinor, currency), style = MaterialTheme.typography.bodyMedium)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(group.spentMinor.coerceAtLeast(0).toFloat() / largest)
                            .fillMaxHeight()
                            .background(MaterialTheme.moneyColors.moneyOut, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
    NoteText(stringResource(R.string.charts_groups_note))
}

/** How many rows a list on the charts shows at most. */
private const val MAX_ROWS = 10

/** Columns drawn with [positive] for values from zero up and [negative] for those below zero. */
private class SignColumns(private val positive: LineComponent, private val negative: LineComponent) : ColumnCartesianLayer.ColumnProvider {
    override fun getColumn(entry: ColumnCartesianLayerModel.Entry, seriesIndex: Int, extraStore: ExtraStore): LineComponent =
        if (entry.y < 0) negative else positive

    override fun getWidestSeriesColumn(seriesIndex: Int, extraStore: ExtraStore): LineComponent = positive
}

@Composable
private fun BalanceChart(state: ChartsUiState, labels: StepLabels, currency: String) {
    val balance = state.balance
    if (balance.amountsMinor.isEmpty()) {
        EmptyText(stringResource(R.string.charts_balance_empty))
    } else {
        val series = listOf(Series(stringResource(R.string.charts_balance), MaterialTheme.colorScheme.primary, balance.amountsMinor))
        val layer = rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(
                LineCartesianLayer.rememberLine(LineCartesianLayer.LineFill.single(fill(series[0].color))),
            ),
        )
        StepChart(layer, isColumns = false, series, labels, currency)
    }
    IgnoresCategoriesNote(state)
}

/** A balance is all of an account's money, so the category filter doesn't apply to it. */
@Composable
private fun IgnoresCategoriesNote(state: ChartsUiState) {
    if (state.settings.categoryIds.isNotEmpty()) NoteText(stringResource(R.string.charts_ignores_categories))
}

@Composable
private fun InvestmentsChart(state: ChartsUiState, labels: StepLabels, currency: String) {
    val investments = checkNotNull(state.investments)
    if (investments.valuesMinor.isEmpty()) {
        EmptyText(stringResource(R.string.charts_investments_empty))
    } else {
        val series = listOf(
            Series(stringResource(R.string.charts_investments_value), MaterialTheme.colorScheme.primary, investments.valuesMinor),
            Series(stringResource(R.string.charts_investments_net), MaterialTheme.colorScheme.tertiary, investments.contributionsMinor),
        )
        val layer = rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(
                LineCartesianLayer.rememberLine(LineCartesianLayer.LineFill.single(fill(series[0].color))),
                LineCartesianLayer.rememberLine(
                    LineCartesianLayer.LineFill.single(fill(series[1].color)),
                    stroke = LineCartesianLayer.LineStroke.dashed(),
                ),
            ),
        )
        StepChart(layer, isColumns = false, series, labels, currency)
    }
    if (investments.accountsWithoutValue > 0) {
        NoteText(pluralStringResource(R.plurals.investments_without_value, investments.accountsWithoutValue, investments.accountsWithoutValue))
    }
    IgnoresCategoriesNote(state)
}

/**
 * A chart with one point per step, scrolled to the newest. Pressing it shows the step and each
 * series' exact amount. Amounts are drawn in whole units; the marker uses the exact minor units.
 */
@Composable
private fun StepChart(
    layer: CartesianLayer<*>,
    isColumns: Boolean,
    series: List<Series>,
    labels: StepLabels,
    currency: String,
) {
    // A new period or step gets a new model, so the chart's first model is the new one and it
    // opens zoomed and scrolled to the newest point.
    val modelProducer = remember(labels) { CartesianChartModelProducer() }
    val values = series.map { s -> s.amountsMinor.map { it / 100.0 } }
    LaunchedEffect(modelProducer, values, isColumns) {
        modelProducer.runTransaction {
            if (isColumns) {
                columnSeries { values.forEach { series(it) } }
            } else {
                lineSeries { values.forEach { series(it) } }
            }
        }
    }

    val resources = LocalContext.current.resources
    val markerFormatter = remember(series, labels, currency) {
        DefaultCartesianMarker.ValueFormatter { _, targets ->
            val index = targets.first().x.roundToInt()
            buildString {
                append(labels.full.getOrElse(index) { "" })
                series.forEach { s ->
                    val amount = s.amountsMinor.getOrNull(index) ?: return@forEach
                    append('\n')
                    append(resources.getString(R.string.charts_marker_line, s.name, resources.amountText(amount, currency)))
                }
            }
        }
    }
    val marker = rememberDefaultCartesianMarker(
        label = rememberTextComponent(
            color = MaterialTheme.colorScheme.inverseOnSurface,
            lineCount = series.size + 1,
            padding = insets(8.dp, 4.dp),
            background = rememberShapeComponent(fill(MaterialTheme.colorScheme.inverseSurface), CorneredShape.rounded(all = 4.dp)),
        ),
        valueFormatter = markerFormatter,
        labelPosition = DefaultCartesianMarker.LabelPosition.AroundPoint,
        guideline = rememberLineComponent(fill(MaterialTheme.colorScheme.outlineVariant), thickness = 1.dp),
    )
    val bottomFormatter = remember(labels) {
        CartesianValueFormatter { _, x, _ -> labels.short.getOrElse(x.roundToInt()) { " " } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // A new period or step starts zoomed and scrolled to the newest point again.
        key(labels) {
            CartesianChartHost(
                chart = rememberCartesianChart(
                    layer,
                    startAxis = VerticalAxis.rememberStart(valueFormatter = remember { wholeUnitsFormatter() }),
                    bottomAxis = HorizontalAxis.rememberBottom(valueFormatter = bottomFormatter),
                    marker = marker,
                    // Shows on a side only when there is more to scroll to there.
                    fadingEdges = rememberFadingEdges(),
                ),
                modelProducer = modelProducer,
                scrollState = rememberVicoScrollState(initialScroll = Scroll.Absolute.End),
                // Fits every point when they can be told apart at half size; otherwise scrolls.
                zoomState = rememberVicoZoomState(initialZoom = remember { Zoom.max(Zoom.fixed(0.5f), Zoom.Content) }),
                modifier = Modifier.fillMaxWidth().height(220.dp),
            )
        }
        if (series.size > 1) Legend(series)
    }
}

/** Axis labels in whole units with thousands grouped as the phone's language writes them, such as "12 000" or "12,000". */
private fun wholeUnitsFormatter(): CartesianValueFormatter {
    val format = DecimalFormat("#,##0;−#,##0", DecimalFormatSymbols().apply { groupingSeparator = amountStyle().groupSeparator })
    return CartesianValueFormatter { _, value, _ -> format.format(value) }
}

@Composable
private fun Legend(series: List<Series>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        series.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).background(s.color, CircleShape))
                Text(s.name, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Each category's amount as a bar in [color] as long as its share of the largest one. */
@Composable
private fun CategoryBars(categories: List<CategoryTotal>, emptyText: String, currency: String, color: Color) {
    if (categories.isEmpty()) {
        EmptyText(emptyText)
        return
    }
    val total = categories.sumOf { it.amountMinor }
    val largest = categories.maxOf { it.amountMinor }
    val resources = LocalContext.current.resources
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        categories.forEach { category ->
            val percent = (category.amountMinor * 100.0 / total).roundToInt()
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        category.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.charts_category_share, resources.amountText(category.amountMinor, currency), percent),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(category.amountMinor.toFloat() / largest)
                            .fillMaxHeight()
                            .background(color, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NoteText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** How many rows a list on the charts shows, picked from [CHART_LIST_COUNTS]. */
@Composable
private fun ListCountSelector(selected: Int, onSelect: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.charts_list_count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SegmentedSelector(
            options = CHART_LIST_COUNTS.map { it to LIST_COUNT_LABELS.getValue(it) },
            selected = selected,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
        )
    }
}

private val LIST_COUNT_LABELS = mapOf(
    5 to R.string.charts_list_count_5,
    10 to R.string.charts_list_count_10,
    20 to R.string.charts_list_count_20,
    50 to R.string.charts_list_count_50,
)
