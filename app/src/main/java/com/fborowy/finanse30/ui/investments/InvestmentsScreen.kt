package com.fborowy.finanse30.ui.investments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.InvestmentAccount
import com.fborowy.finanse30.ui.components.amountsText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestmentsScreen(viewModel: InvestmentsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.isChoosingAccounts) {
        AccountPicker(
            sources = state.sources,
            onToggle = viewModel::setInvestment,
            onDismiss = viewModel::stopChoosingAccounts,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.investments_title)) },
                actions = {
                    if (state.summary.accounts.isNotEmpty()) {
                        TextButton(onClick = viewModel::startChoosingAccounts) {
                            Text(stringResource(R.string.investments_choose_accounts))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val accounts = state.summary.accounts
        if (!state.isLoading && accounts.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.investments_empty), textAlign = TextAlign.Center)
                    Button(onClick = viewModel::startChoosingAccounts) {
                        Text(stringResource(R.string.investments_choose_accounts))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (accounts.isNotEmpty()) {
                    item(key = "total") { TotalCard(state.summary.totalNet) }
                }
                items(accounts, key = { it.source.id }) { AccountCard(it) }
            }
        }
    }
}

@Composable
private fun TotalCard(totalNet: List<CurrencyAmount>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.investments_total), style = MaterialTheme.typography.titleMedium)
            Text(amountsText(totalNet), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.investments_total_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AccountCard(account: InvestmentAccount) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(account.source.name, style = MaterialTheme.typography.titleMedium)
            AmountLine(stringResource(R.string.investments_paid_in), account.paidIn)
            AmountLine(stringResource(R.string.investments_withdrawn), account.withdrawn)
            AmountLine(stringResource(R.string.investments_net), account.net, isEmphasised = true)
        }
    }
}

@Composable
private fun AmountLine(label: String, amounts: List<CurrencyAmount>, isEmphasised: Boolean = false) {
    val style = if (isEmphasised) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.alignByBaseline())
        Text(
            text = amountsText(amounts),
            style = style,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f).padding(start = 16.dp).alignByBaseline(),
        )
    }
}

@Composable
private fun AccountPicker(
    sources: List<Source>,
    onToggle: (sourceId: Long, isInvestment: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.investments_picker_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                sources.forEach { source ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = source.isInvestment,
                                role = Role.Checkbox,
                                onValueChange = { onToggle(source.id, it) },
                            )
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(checked = source.isInvestment, onCheckedChange = null)
                        Text(source.name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                Text(
                    stringResource(R.string.investments_picker_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        },
    )
}
