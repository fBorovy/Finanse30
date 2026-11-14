package com.fborowy.finanse30.ui.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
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
            HorizontalDivider()

            if (!state.isLoading && state.transactions.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                ) {
                    Text(stringResource(R.string.transactions_empty))
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.transactions, key = { it.id }) { transaction ->
                        TransactionRow(transaction, onClick = { onOpenTransaction(transaction.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(transaction: Transaction, onClick: () -> Unit) {
    val isIncome = transaction.type == TransactionType.INCOME

    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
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
                color = if (isIncome) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        },
    )
}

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
