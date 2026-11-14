package com.fborowy.finanse30.ui.transactions

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.list.TransactionListItem
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.domain.money.formatAmount
import com.fborowy.finanse30.ui.components.toDisplayText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    onAddTransaction: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onOpenSources: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenCurrencies: () -> Unit,
    onOpenGroups: () -> Unit,
    viewModel: TransactionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }

    fun openFromMenu(open: () -> Unit) {
        isMenuOpen = false
        open()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transactions_title)) },
                actions = {
                    SortMenu(selected = state.sort, onSortChosen = viewModel::setSort)
                    Box {
                        IconButton(onClick = { isMenuOpen = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.action_more_options),
                            )
                        }
                        DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.sources_title)) },
                                onClick = { openFromMenu(onOpenSources) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.categories_title)) },
                                onClick = { openFromMenu(onOpenCategories) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.currencies_title)) },
                                onClick = { openFromMenu(onOpenCurrencies) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.groups_title)) },
                                onClick = { openFromMenu(onOpenGroups) },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddTransaction) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.add_transaction_title),
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PeriodBar(
                period = state.period,
                onPreviousMonth = viewModel::showPreviousMonth,
                onNextMonth = viewModel::showNextMonth,
                onCurrentMonth = viewModel::showCurrentMonth,
                onMonthChosen = viewModel::showMonth,
                onRangeChosen = viewModel::showRange,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Totals(state.totals, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            HorizontalDivider()

            if (!state.isLoading && state.items.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                ) {
                    Text(stringResource(R.string.transactions_empty))
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    state.items.forEach { row ->
                        when (row) {
                            is TransactionListItem.Single -> item(key = "t${row.transaction.id}") {
                                TransactionRow(row.transaction, onClick = { onOpenTransaction(row.transaction.id) })
                            }
                            is TransactionListItem.Group -> {
                                val isExpanded = row.group.id in state.expandedGroupIds
                                item(key = "g${row.group.id}") {
                                    GroupRow(row, isExpanded, onClick = { viewModel.toggleGroup(row.group.id) })
                                }
                                if (isExpanded) {
                                    items(row.transactions, key = { "t${it.id}" }) { transaction ->
                                        TransactionRow(
                                            transaction,
                                            onClick = { onOpenTransaction(transaction.id) },
                                            isInGroup = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SortMenu(selected: TransactionSort, onSortChosen: (TransactionSort) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_sort),
                contentDescription = stringResource(R.string.action_sort),
            )
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            TransactionSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(stringResource(sort.labelRes())) },
                    trailingIcon = {
                        if (sort == selected) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    onClick = {
                        isOpen = false
                        onSortChosen(sort)
                    },
                )
            }
        }
    }
}

@StringRes
private fun TransactionSort.labelRes(): Int = when (this) {
    TransactionSort.NEWEST -> R.string.sort_newest
    TransactionSort.OLDEST -> R.string.sort_oldest
    TransactionSort.HIGHEST -> R.string.sort_highest
    TransactionSort.LOWEST -> R.string.sort_lowest
}

@Composable
private fun Totals(totals: TransactionTotals, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TotalLine(
            label = stringResource(R.string.totals_expenses),
            amounts = totals.expenses,
            type = TransactionType.EXPENSE,
            color = MaterialTheme.colorScheme.onSurface,
        )
        TotalLine(
            label = stringResource(R.string.totals_incomes),
            amounts = totals.incomes,
            type = TransactionType.INCOME,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun TotalLine(label: String, amounts: List<CurrencyAmount>, type: TransactionType, color: Color) {
    val text = if (amounts.isEmpty()) {
        stringResource(R.string.amount_plain, formatAmount(0), currencyLabel(DEFAULT_CURRENCY_CODE))
    } else {
        amounts
            .map { signedAmount(type, it.amountMinor, it.currencyCode) }
            .joinToString(stringResource(R.string.amounts_separator))
    }
    Row {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alignByBaseline())
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f).padding(start = 16.dp).alignByBaseline(),
        )
    }
}

@Composable
private fun GroupRow(group: TransactionListItem.Group, isExpanded: Boolean, onClick: () -> Unit) {
    val count = group.transactions.size
    val dates = if (group.from == group.to) {
        group.from.toDisplayText()
    } else {
        stringResource(R.string.period_range, group.from.toDisplayText(), group.to.toDisplayText())
    }

    ListItem(
        modifier = Modifier.clickable(
            onClickLabel = stringResource(if (isExpanded) R.string.group_collapse else R.string.group_expand),
            onClick = onClick,
        ),
        leadingContent = {
            Icon(
                imageVector = if (isExpanded) {
                    Icons.Default.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
                contentDescription = null,
            )
        },
        headlineContent = { Text(group.group.name, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.group_details,
                    pluralStringResource(R.plurals.transaction_count, count, count),
                    dates,
                ),
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                listOf(
                    TransactionType.EXPENSE to group.totals.expenses,
                    TransactionType.INCOME to group.totals.incomes,
                ).filter { (_, amounts) -> amounts.isNotEmpty() }.forEach { (type, amounts) ->
                    Text(
                        text = amounts
                            .map { signedAmount(type, it.amountMinor, it.currencyCode) }
                            .joinToString(stringResource(R.string.amounts_separator)),
                        style = MaterialTheme.typography.titleMedium,
                        color = amountColor(type),
                    )
                }
            }
        },
    )
}

/** A transaction in the list. One shown inside an expanded group is indented on a tinted background. */
@Composable
private fun TransactionRow(transaction: Transaction, onClick: () -> Unit, isInGroup: Boolean = false) {
    ListItem(
        modifier = Modifier
            .then(
                if (isInGroup) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(start = if (isInGroup) 24.dp else 0.dp),
        colors = if (isInGroup) {
            ListItemDefaults.colors(containerColor = Color.Transparent)
        } else {
            ListItemDefaults.colors()
        },
        headlineContent = { Text(transaction.title) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.transaction_details,
                    transaction.categoryName,
                    transaction.sourceName,
                    transaction.date.toDisplayText(),
                ),
            )
        },
        trailingContent = {
            Text(
                text = signedAmount(transaction.type, transaction.amountMinor, transaction.currencyCode),
                style = MaterialTheme.typography.titleMedium,
                color = amountColor(transaction.type),
            )
        },
    )
}

@Composable
private fun amountColor(type: TransactionType): Color =
    if (type == TransactionType.INCOME) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

@Composable
private fun signedAmount(type: TransactionType, amountMinor: Long, currencyCode: String): String =
    stringResource(
        if (type == TransactionType.INCOME) R.string.amount_income else R.string.amount_expense,
        formatAmount(amountMinor),
        currencyLabel(currencyCode),
    )

@Composable
private fun currencyLabel(currencyCode: String): String =
    if (currencyCode == DEFAULT_CURRENCY_CODE) stringResource(R.string.currency_pln_symbol) else currencyCode
