package com.fborowy.finanse30.ui.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.formatPlnAmount
import com.fborowy.finanse30.ui.components.toDisplayText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    onAddTransaction: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    onOpenSources: () -> Unit,
    onOpenCategories: () -> Unit,
    viewModel: TransactionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transactions_title)) },
                actions = {
                    TextButton(onClick = onOpenSources) {
                        Text(stringResource(R.string.sources_title))
                    }
                    TextButton(onClick = onOpenCategories) {
                        Text(stringResource(R.string.categories_title))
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
        if (!state.isLoading && state.transactions.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
            ) {
                Text(stringResource(R.string.transactions_empty))
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
                items(state.transactions, key = { it.id }) { transaction ->
                    TransactionRow(transaction, onClick = { onOpenTransaction(transaction.id) })
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(transaction: Transaction, onClick: () -> Unit) {
    val amount = formatPlnAmount(transaction.amountMinor)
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
                text = stringResource(
                    if (isIncome) R.string.amount_income else R.string.amount_expense,
                    amount,
                ),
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
