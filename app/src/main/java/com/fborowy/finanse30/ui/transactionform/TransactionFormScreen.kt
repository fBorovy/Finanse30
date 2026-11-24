package com.fborowy.finanse30.ui.transactionform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.usecase.SaveTransactionResult
import com.fborowy.finanse30.domain.usecase.SaveTransferResult
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.DateField
import com.fborowy.finanse30.ui.components.NewNameDialog
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.SegmentedSelector

@Composable
fun TransactionFormScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    viewModel: TransactionFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isConfirmingDelete by rememberSaveable { mutableStateOf(false) }
    val isTransfer = state.kind == FormKind.TRANSFER

    LaunchedEffect(state.isFinished) {
        if (state.isFinished) onFinished()
    }

    if (isConfirmingDelete) {
        DeleteConfirmationDialog(
            isTransfer = isTransfer,
            onConfirm = {
                isConfirmingDelete = false
                viewModel.delete()
            },
            onDismiss = { isConfirmingDelete = false },
        )
    }

    state.creating?.let { item ->
        NewNameDialog(
            title = stringResource(
                when (item) {
                    NewItem.GROUP -> R.string.groups_new
                    NewItem.CATEGORY -> R.string.categories_new
                    NewItem.SOURCE, NewItem.TO_SOURCE -> R.string.sources_new
                },
            ),
            label = stringResource(if (item == NewItem.GROUP) R.string.group_name else R.string.name_label),
            name = viewModel.newItemName,
            error = state.newItemError,
            onNameChange = viewModel::onNewItemNameChange,
            onConfirm = viewModel::createNewItem,
            onDismiss = viewModel::cancelNewItem,
        )
    }

    Scaffold(
        topBar = {
            BackTopBar(
                title = stringResource(
                    when {
                        !state.isEditing -> R.string.add_transaction_title
                        isTransfer -> R.string.edit_transfer_title
                        else -> R.string.edit_transaction_title
                    },
                ),
                onBack = onBack,
                actions = {
                    if (state.isEditing) {
                        IconButton(onClick = { isConfirmingDelete = true }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            SegmentedSelector(
                options = listOf(
                    FormKind.EXPENSE to R.string.type_expense,
                    FormKind.INCOME to R.string.type_income,
                    FormKind.TRANSFER to R.string.type_transfer,
                ),
                selected = state.kind,
                onSelect = viewModel::onKindChange,
                isEnabled = { !state.isKindLocked || it == state.kind },
            )

            OutlinedTextField(
                value = viewModel.title,
                onValueChange = viewModel::onTitleChange,
                singleLine = true,
                label = {
                    Text(stringResource(if (isTransfer) R.string.field_title_optional else R.string.field_title))
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                isError = state.error == SaveTransactionResult.MISSING_TITLE,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = viewModel.amount,
                onValueChange = viewModel::onAmountChange,
                singleLine = true,
                label = { Text(stringResource(R.string.field_amount)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.error == SaveTransactionResult.INVALID_AMOUNT ||
                    state.transferError == SaveTransferResult.INVALID_AMOUNT,
                modifier = Modifier.fillMaxWidth(),
            )

            SelectionField(
                label = stringResource(R.string.field_currency),
                options = state.currencies,
                selected = state.selectedCurrency,
                optionLabel = { it },
                onSelect = viewModel::onCurrencyChange,
                modifier = Modifier.fillMaxWidth(),
            )

            DateField(
                label = stringResource(R.string.field_date),
                date = state.date,
                onDateChange = viewModel::onDateChange,
                modifier = Modifier.fillMaxWidth(),
            )

            SelectionField(
                label = stringResource(if (isTransfer) R.string.field_from else R.string.field_source),
                options = state.sources,
                selected = state.selectedSource,
                optionLabel = { it.name },
                onSelect = viewModel::onSourceChange,
                modifier = Modifier.fillMaxWidth(),
                newOptionLabel = stringResource(R.string.source_new),
                onNewOption = { viewModel.startNewItem(NewItem.SOURCE) },
            )

            if (isTransfer) {
                TransferFields(state, viewModel)
            } else {
                SelectionField(
                    label = stringResource(R.string.field_category),
                    options = state.categories,
                    selected = state.selectedCategory,
                    optionLabel = { it.name },
                    onSelect = viewModel::onCategoryChange,
                    modifier = Modifier.fillMaxWidth(),
                    newOptionLabel = stringResource(R.string.category_new),
                    onNewOption = { viewModel.startNewItem(NewItem.CATEGORY) },
                )

                GroupField(
                    groups = state.groups,
                    selected = state.selectedGroup,
                    onSelect = viewModel::onGroupChange,
                    onNewGroup = { viewModel.startNewItem(NewItem.GROUP) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val message = if (isTransfer) transferErrorMessage(state.transferError) else errorMessage(state.error)
            message?.let {
                Text(
                    text = stringResource(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Button(
                onClick = viewModel::save,
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

/** Where a transfer goes and, when its currency differs, how much arrives. */
@Composable
private fun TransferFields(state: TransactionFormUiState, viewModel: TransactionFormViewModel) {
    SelectionField(
        label = stringResource(R.string.field_to),
        options = state.sources,
        selected = state.selectedToSource,
        optionLabel = { it.name },
        onSelect = viewModel::onToSourceChange,
        modifier = Modifier.fillMaxWidth(),
        newOptionLabel = stringResource(R.string.source_new),
        onNewOption = { viewModel.startNewItem(NewItem.TO_SOURCE) },
    )

    SelectionField(
        label = stringResource(R.string.field_received_currency),
        options = state.currencies,
        selected = state.selectedReceivedCurrency,
        optionLabel = { it },
        onSelect = viewModel::onReceivedCurrencyChange,
        modifier = Modifier.fillMaxWidth(),
    )

    if (state.showsReceivedAmount) {
        OutlinedTextField(
            value = viewModel.receivedAmount,
            onValueChange = viewModel::onReceivedAmountChange,
            singleLine = true,
            label = { Text(stringResource(R.string.field_received_amount)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = state.transferError == SaveTransferResult.INVALID_RECEIVED_AMOUNT,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** What the group field offers: no group, an existing group, or making a new one. */
private sealed interface GroupChoice {
    data object None : GroupChoice
    data class Existing(val group: TransactionGroup) : GroupChoice
    data object New : GroupChoice
}

@Composable
private fun GroupField(
    groups: List<TransactionGroup>,
    selected: TransactionGroup?,
    onSelect: (TransactionGroup?) -> Unit,
    onNewGroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val noGroup = stringResource(R.string.group_none)
    val newGroup = stringResource(R.string.group_new)
    SelectionField(
        label = stringResource(R.string.field_group),
        options = listOf(GroupChoice.None) + groups.map(GroupChoice::Existing) + GroupChoice.New,
        selected = selected?.let(GroupChoice::Existing) ?: GroupChoice.None,
        optionLabel = {
            when (it) {
                GroupChoice.None -> noGroup
                is GroupChoice.Existing -> it.group.name
                GroupChoice.New -> newGroup
            }
        },
        onSelect = {
            when (it) {
                GroupChoice.None -> onSelect(null)
                is GroupChoice.Existing -> onSelect(it.group)
                GroupChoice.New -> onNewGroup()
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun DeleteConfirmationDialog(isTransfer: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (isTransfer) R.string.delete_transfer_title else R.string.delete_transaction_title))
        },
        text = { Text(stringResource(R.string.delete_transaction_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

private fun errorMessage(error: SaveTransactionResult?): Int? = when (error) {
    SaveTransactionResult.MISSING_TITLE -> R.string.error_missing_title
    SaveTransactionResult.INVALID_AMOUNT -> R.string.error_invalid_amount
    SaveTransactionResult.MISSING_CURRENCY -> R.string.error_missing_currency
    SaveTransactionResult.MISSING_SOURCE -> R.string.error_missing_source
    SaveTransactionResult.MISSING_CATEGORY -> R.string.error_missing_category
    SaveTransactionResult.INVALID_REFUNDS -> R.string.error_refunds_invalid
    SaveTransactionResult.AMOUNT_BELOW_PAID_BACK -> R.string.error_amount_below_paid_back
    SaveTransactionResult.PAID_BACK_EXPENSE_CHANGED -> R.string.error_paid_back_expense_changed
    SaveTransactionResult.SAVED, null -> null
}

private fun transferErrorMessage(error: SaveTransferResult?): Int? = when (error) {
    SaveTransferResult.INVALID_AMOUNT -> R.string.error_invalid_amount
    SaveTransferResult.MISSING_CURRENCY -> R.string.error_missing_currency
    SaveTransferResult.MISSING_FROM_SOURCE -> R.string.error_missing_from_source
    SaveTransferResult.MISSING_TO_SOURCE -> R.string.error_missing_to_source
    SaveTransferResult.SAME_SOURCE -> R.string.error_same_source
    SaveTransferResult.INVALID_RECEIVED_AMOUNT -> R.string.error_invalid_received_amount
    SaveTransferResult.SAVED, null -> null
}
