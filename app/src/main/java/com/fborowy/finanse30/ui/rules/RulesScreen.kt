package com.fborowy.finanse30.ui.rules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.usecase.SaveRuleResult
import com.fborowy.finanse30.ui.components.readableWidth
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.NewNameDialog
import com.fborowy.finanse30.ui.components.SegmentedSelector
import com.fborowy.finanse30.ui.components.SelectionField

@Composable
fun RulesScreen(
    onBack: () -> Unit,
    isFromImport: Boolean,
    viewModel: RulesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    state.editor?.let { editor ->
        RuleDialog(editor, state, viewModel)
        if (editor.isCreatingTarget) {
            NewNameDialog(
                title = stringResource(
                    if (editor.kind == RuleKind.TRANSFER) R.string.accounts_new else R.string.categories_new,
                ),
                label = stringResource(R.string.name_label),
                name = viewModel.newTargetName,
                error = editor.newTargetError,
                onNameChange = viewModel::onNewTargetNameChange,
                onConfirm = viewModel::createNewTarget,
                onDismiss = viewModel::cancelNewTarget,
            )
        }
    }
    state.deletion?.let { DeleteRulesDialog(it, viewModel) }
    BackHandler(enabled = state.isSelecting, onBack = viewModel::clearSelection)

    Scaffold(
        topBar = {
            if (state.isSelecting) {
                RulesSelectionTopBar(
                    count = state.selected.size,
                    onClose = viewModel::clearSelection,
                    onDelete = viewModel::startDeleteSelected,
                )
            } else {
                BackTopBar(stringResource(R.string.rules_title), onBack)
            }
        },
        floatingActionButton = {
            if (!state.isSelecting) {
                FloatingActionButton(onClick = viewModel::startNew) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.rule_new_title))
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).readableWidth()) {
            if (isFromImport) {
                Text(
                    text = stringResource(R.string.rules_from_import_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            RulesList(state, viewModel)
        }
    }
}

@Composable
private fun RulesList(state: RulesUiState, viewModel: RulesViewModel) {
    if (state.isLoaded && state.rules.isEmpty()) {
        Text(
            text = stringResource(R.string.rules_empty),
            modifier = Modifier.padding(16.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // Room for the + button under the last rule.
        contentPadding = PaddingValues(bottom = 88.dp),
    ) {
        items(state.rules, key = { it.rule.id }) { item ->
            val id = item.rule.id
            val isSelected = id in state.selected
            ListItem(
                headlineContent = { Text(item.rule.keyword) },
                supportingContent = { RuleDetails(item) },
                leadingContent = if (state.isSelecting) {
                    { Checkbox(checked = isSelected, onCheckedChange = null) }
                } else {
                    null
                },
                trailingContent = {
                    if (!state.isSelecting) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.action_edit),
                        )
                    }
                },
                colors = if (isSelected) {
                    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                } else {
                    ListItemDefaults.colors()
                },
                // Taps edit the rule, or select it while rules are being selected; a long press always selects.
                modifier = Modifier.combinedClickable(
                    onLongClickLabel = stringResource(R.string.action_select),
                    onClick = { if (state.isSelecting) viewModel.toggleSelection(id) else viewModel.open(item) },
                    onLongClick = { viewModel.toggleSelection(id) },
                ),
            )
        }
    }
}

/** What the rule fills in, and the title it gives when it has one. */
@Composable
private fun RuleDetails(item: RuleItem) {
    val type = when (item.type) {
        TransactionType.EXPENSE -> R.string.type_expense
        TransactionType.INCOME -> R.string.type_income
        null -> R.string.type_transfer
    }
    Column {
        Text(stringResource(R.string.rule_target, stringResource(type), item.targetName))
        item.rule.title?.let { Text(stringResource(R.string.rule_title_value, it)) }
    }
}

private val KIND_OPTIONS = listOf(
    RuleKind.EXPENSE to R.string.type_expense,
    RuleKind.INCOME to R.string.type_income,
    RuleKind.TRANSFER to R.string.type_transfer,
)

@Composable
private fun RuleDialog(editor: RuleEditor, state: RulesUiState, viewModel: RulesViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::dismiss,
        title = { Text(stringResource(if (editor.id == null) R.string.rule_new_title else R.string.rule_edit_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = viewModel.keyword,
                    onValueChange = viewModel::onKeywordChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.rule_keyword)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    isError = editor.keywordError != null,
                    supportingText = {
                        Text(
                            stringResource(
                                when (editor.keywordError) {
                                    SaveRuleResult.BLANK_KEYWORD -> R.string.rule_keyword_blank
                                    SaveRuleResult.KEYWORD_TAKEN -> R.string.rule_keyword_taken
                                    SaveRuleResult.SAVED, null -> R.string.rule_keyword_hint
                                },
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                SegmentedSelector(
                    options = KIND_OPTIONS,
                    selected = editor.kind,
                    onSelect = viewModel::setKind,
                )
                if (editor.kind == RuleKind.TRANSFER) {
                    SelectionField(
                        label = stringResource(R.string.field_account),
                        options = state.accounts,
                        selected = state.accounts.find { it.id == editor.accountId },
                        optionLabel = { it.name },
                        onSelect = { viewModel.selectAccount(it.id) },
                        newOptionLabel = stringResource(R.string.account_new),
                        onNewOption = viewModel::startNewTarget,
                        isError = editor.isTargetMissing,
                        supportingText = stringResource(R.string.error_missing_account).takeIf { editor.isTargetMissing },
                    )
                } else {
                    val categories = state.categoriesOf(editor.kind)
                    SelectionField(
                        label = stringResource(R.string.field_category),
                        options = categories,
                        selected = categories.find { it.id == editor.categoryId },
                        optionLabel = { it.name },
                        onSelect = { viewModel.selectCategory(it.id) },
                        newOptionLabel = stringResource(R.string.category_new),
                        onNewOption = viewModel::startNewTarget,
                        isError = editor.isTargetMissing,
                        supportingText = stringResource(R.string.error_missing_category).takeIf { editor.isTargetMissing },
                    )
                }
                OutlinedTextField(
                    value = viewModel.title,
                    onValueChange = viewModel::onTitleChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.field_title_optional)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::save) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (editor.id != null) {
                    TextButton(onClick = viewModel::startDeleteEdited) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/** Replaces the normal top bar while rules are selected. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RulesSelectionTopBar(count: Int, onClose: () -> Unit, onDelete: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_cancel_selection))
            }
        },
        title = { Text(stringResource(R.string.selection_count, count)) },
        actions = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        },
    )
}

@Composable
private fun DeleteRulesDialog(deletion: RuleDeletion, viewModel: RulesViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::cancelDelete,
        title = {
            Text(
                if (deletion.keyword != null) {
                    stringResource(R.string.rule_delete_title, deletion.keyword)
                } else {
                    pluralStringResource(R.plurals.rules_delete_title, deletion.ids.size, deletion.ids.size)
                },
            )
        },
        text = { Text(stringResource(R.string.rule_delete_message)) },
        confirmButton = {
            TextButton(onClick = viewModel::confirmDelete) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = {
            TextButton(onClick = viewModel::cancelDelete) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
