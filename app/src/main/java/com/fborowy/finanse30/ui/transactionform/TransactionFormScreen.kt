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
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.SaveTransactionResult
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.DateField
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.TransactionTypeSelector

@Composable
fun TransactionFormScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    viewModel: TransactionFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isConfirmingDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.isFinished) {
        if (state.isFinished) onFinished()
    }

    if (isConfirmingDelete) {
        DeleteConfirmationDialog(
            onConfirm = {
                isConfirmingDelete = false
                viewModel.delete()
            },
            onDismiss = { isConfirmingDelete = false },
        )
    }

    if (state.isCreatingGroup) {
        NewGroupDialog(
            name = viewModel.newGroupName,
            error = state.newGroupError,
            onNameChange = viewModel::onNewGroupNameChange,
            onConfirm = viewModel::createGroup,
            onDismiss = viewModel::cancelNewGroup,
        )
    }

    Scaffold(
        topBar = {
            BackTopBar(
                title = stringResource(
                    if (state.isEditing) R.string.edit_transaction_title else R.string.add_transaction_title,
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
            TransactionTypeSelector(selected = state.type, onSelect = viewModel::onTypeChange)

            OutlinedTextField(
                value = viewModel.title,
                onValueChange = viewModel::onTitleChange,
                singleLine = true,
                label = { Text(stringResource(R.string.field_title)) },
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
                isError = state.error == SaveTransactionResult.INVALID_AMOUNT,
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
                label = stringResource(R.string.field_source),
                options = state.sources,
                selected = state.selectedSource,
                optionLabel = { it.name },
                onSelect = viewModel::onSourceChange,
                modifier = Modifier.fillMaxWidth(),
            )

            SelectionField(
                label = stringResource(R.string.field_category),
                options = state.categories,
                selected = state.selectedCategory,
                optionLabel = { it.name },
                onSelect = viewModel::onCategoryChange,
                modifier = Modifier.fillMaxWidth(),
            )

            GroupField(
                groups = state.groups,
                selected = state.selectedGroup,
                onSelect = viewModel::onGroupChange,
                onNewGroup = viewModel::startNewGroup,
                modifier = Modifier.fillMaxWidth(),
            )

            errorMessage(state.error)?.let { message ->
                Text(
                    text = stringResource(message),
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
private fun NewGroupDialog(
    name: String,
    error: AddNameResult?,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val errorText = when (error) {
        AddNameResult.BLANK_NAME -> stringResource(R.string.error_name_blank)
        AddNameResult.ALREADY_EXISTS -> stringResource(R.string.error_name_exists)
        AddNameResult.ADDED, null -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.groups_new)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                singleLine = true,
                label = { Text(stringResource(R.string.group_name)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                isError = errorText != null,
                supportingText = errorText?.let { { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun DeleteConfirmationDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_transaction_title)) },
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
    SaveTransactionResult.SAVED, null -> null
}
