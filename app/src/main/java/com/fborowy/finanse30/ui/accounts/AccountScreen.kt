package com.fborowy.finanse30.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.formatAccountNumber
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.DateField
import com.fborowy.finanse30.ui.components.NameDialogs
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.amountsText
import com.fborowy.finanse30.ui.components.differenceText
import com.fborowy.finanse30.ui.components.toDisplayText
import java.time.LocalDate

/** One source's balance today and the balance entries it was worked out from. */
@Composable
fun AccountScreen(
    onBack: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val source = state.source

    // Deleting or merging the source from its own screen leaves nothing to show.
    val isGone = !state.isLoading && source == null
    LaunchedEffect(isGone) {
        if (isGone) onBack()
    }

    NameDialogs(state.nameDialog, viewModel.editor)
    state.deleteDialog?.let { dialog ->
        DeleteWithEntriesDialog(
            dialog = dialog,
            expenseCategories = state.expenseCategories,
            incomeCategories = state.incomeCategories,
            onExpenseCategoryChange = viewModel::chooseDeleteExpenseCategory,
            onIncomeCategoryChange = viewModel::chooseDeleteIncomeCategory,
            onConfirm = viewModel::confirmDeleteWithEntries,
            onDismiss = viewModel::dismissDeleteWithEntries,
        )
    }
    state.numberDialog?.let { dialog ->
        NumberDialog(
            dialog = dialog,
            number = viewModel.newNumber,
            onNumberChange = viewModel::onNewNumberChange,
            onAdd = viewModel::addNumber,
            onDismiss = viewModel::dismissNumber,
        )
    }
    state.entryDialog?.let { dialog ->
        EntryDialog(
            dialog = dialog,
            amount = viewModel.entryAmount,
            currencies = state.currencies,
            onAmountChange = viewModel::onEntryAmountChange,
            onDateChange = viewModel::onEntryDateChange,
            onCurrencyChange = viewModel::onEntryCurrencyChange,
            onSave = viewModel::saveEntry,
            onDelete = viewModel::deleteEntry,
            onDismiss = viewModel::dismissEntry,
        )
    }

    Scaffold(
        topBar = {
            BackTopBar(
                title = source?.name.orEmpty(),
                onBack = onBack,
                actions = {
                    IconButton(onClick = viewModel::editName) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = viewModel::startNewEntry) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.balance_add))
            }
        },
    ) { padding ->
        if (source == null) return@Scaffold
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "balance") { BalanceCard(state.balances, state.unconfirmedTransferCount, onStartAtZero = viewModel::startAtZero) }
            item(key = "investment") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = source.isInvestment,
                            role = Role.Switch,
                            onValueChange = viewModel::setInvestment,
                        )
                        .padding(vertical = 8.dp),
                ) {
                    Text(stringResource(R.string.account_is_investment), modifier = Modifier.weight(1f))
                    Switch(checked = source.isInvestment, onCheckedChange = null)
                }
            }
            item(key = "numbers-title") {
                Text(
                    stringResource(R.string.account_numbers_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (state.accountNumbers.isEmpty()) {
                item(key = "numbers-empty") {
                    Text(
                        stringResource(R.string.account_numbers_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.accountNumbers, key = { "number-$it" }) { number ->
                val shown = formatAccountNumber(number)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(shown, modifier = Modifier.weight(1f))
                    IconButton(onClick = { viewModel.deleteNumber(number) }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.account_number_delete, shown))
                    }
                }
            }
            item(key = "numbers-add") {
                TextButton(onClick = viewModel::startNewNumber) {
                    Text(stringResource(R.string.account_number_add))
                }
            }
            item(key = "history") {
                Text(
                    stringResource(R.string.balance_history),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (state.entries.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.balance_history_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.entries, key = { it.entry.id }) { correction ->
                EntryRow(correction, onClick = { viewModel.editEntry(correction.entry) })
            }
        }
    }
}

@Composable
private fun BalanceCard(balances: List<CurrencyAmount>, unconfirmedTransferCount: Int, onStartAtZero: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(R.string.balance_today), style = MaterialTheme.typography.titleMedium)
                if (balances.isEmpty()) {
                    Text(stringResource(R.string.balance_missing), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.balance_missing_hint), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(amountsText(balances), style = MaterialTheme.typography.headlineSmall)
                    if (unconfirmedTransferCount > 0) {
                        Text(
                            pluralStringResource(R.plurals.balance_unconfirmed_transfers, unconfirmedTransferCount, unconfirmedTransferCount),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (balances.isEmpty()) {
                Button(onClick = onStartAtZero) { Text(stringResource(R.string.balance_start_at_zero)) }
            }
        }
    }
}

@Composable
private fun EntryRow(correction: BalanceCorrection, onClick: () -> Unit) {
    val entry = correction.entry
    val difference = differenceText(correction.differenceMinor, entry.currencyCode)
    ListItem(
        headlineContent = { Text(amountsText(listOf(CurrencyAmount(entry.currencyCode, entry.amountMinor)))) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.balance_entry_details,
                    entry.date.toDisplayText(),
                    stringResource(
                        if (correction.isFirst) R.string.balance_opening else R.string.balance_correction,
                        difference,
                    ),
                ),
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun EntryDialog(
    dialog: EntryDialog,
    amount: String,
    currencies: List<String>,
    onAmountChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (dialog.entryId == null) R.string.balance_add else R.string.balance_edit))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.balance_entry_hint), style = MaterialTheme.typography.bodyMedium)
                DateField(
                    label = stringResource(R.string.field_date),
                    date = dialog.date,
                    onDateChange = onDateChange,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = onAmountChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.field_balance)) },
                    isError = dialog.isAmountError,
                    supportingText = if (dialog.isAmountError) {
                        { Text(stringResource(R.string.error_invalid_balance)) }
                    } else {
                        null
                    },
                    // A text keyboard, because number pads often have no minus sign.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectionField(
                    label = stringResource(R.string.field_currency),
                    options = currencies,
                    selected = dialog.currencyCode,
                    optionLabel = { it },
                    onSelect = onCurrencyChange,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (dialog.entryId != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/**
 * Asks before deleting a source with its entries, saying what goes, and asks for the categories
 * its transfers with other sources get there.
 */
@Composable
private fun DeleteWithEntriesDialog(
    dialog: DeleteWithEntriesDialog,
    expenseCategories: List<Category>,
    incomeCategories: List<Category>,
    onExpenseCategoryChange: (Category) -> Unit,
    onIncomeCategoryChange: (Category) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val entries = dialog.entries
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_with_entries_title, dialog.sourceName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entries.transactionCount > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.delete_with_entries_transactions,
                            entries.transactionCount,
                            entries.transactionCount,
                        ),
                    )
                }
                Text(stringResource(R.string.delete_with_entries_rest))
                if (entries.transferCount > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.delete_with_entries_transfers,
                            entries.transferCount,
                            entries.transferCount,
                        ),
                    )
                }
                if (entries.needsExpenseCategory) {
                    SelectionField(
                        label = stringResource(R.string.delete_expense_category),
                        options = expenseCategories,
                        selected = dialog.expenseCategory,
                        optionLabel = { it.name },
                        onSelect = onExpenseCategoryChange,
                    )
                }
                if (entries.needsIncomeCategory) {
                    SelectionField(
                        label = stringResource(R.string.delete_income_category),
                        options = incomeCategories,
                        selected = dialog.incomeCategory,
                        optionLabel = { it.name },
                        onSelect = onIncomeCategoryChange,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = dialog.canConfirm) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Asks for an account number to add, saying why one wasn't. */
@Composable
private fun NumberDialog(
    dialog: NumberDialog,
    number: String,
    onNumberChange: (String) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val error = when (val reason = dialog.error) {
        null -> null
        NumberError.NotANumber -> stringResource(R.string.error_account_number)
        is NumberError.Taken -> stringResource(R.string.error_account_number_taken, reason.sourceName)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_number_add)) },
        text = {
            OutlinedTextField(
                value = number,
                onValueChange = onNumberChange,
                singleLine = true,
                label = { Text(stringResource(R.string.account_number_label)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(onClick = onAdd) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
