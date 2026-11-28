package com.fborowy.finanse30.ui.statementimport

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.formatAmount
import com.fborowy.finanse30.domain.statement.ExistingMatch
import com.fborowy.finanse30.domain.statement.ImportDecision
import com.fborowy.finanse30.domain.statement.ImportProblem
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.NewNameDialog
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.amountsText
import com.fborowy.finanse30.ui.components.currencyLabel
import com.fborowy.finanse30.ui.components.toDisplayText
import com.fborowy.finanse30.ui.components.transferRoute
import kotlin.math.abs

@Composable
fun ImportScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    viewModel: ImportViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var hasOpenedPicker by rememberSaveable { mutableStateOf(false) }

    // Bank files have no single type (MT940 is often "application/octet-stream"), so any file can be picked.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        when {
            uri != null -> viewModel.onFileChosen(uri)
            state.stage == ImportStage.CHOOSING_FILE -> onBack()
        }
    }
    LaunchedEffect(Unit) {
        if (!hasOpenedPicker) {
            hasOpenedPicker = true
            picker.launch(arrayOf("*/*"))
        }
    }

    val importedCount = state.importedCount
    LaunchedEffect(importedCount) {
        if (importedCount != null) {
            // A statement with nothing new can still bring a newer balance.
            val message = if (importedCount == 0) {
                context.getString(R.string.import_balance_saved)
            } else {
                context.resources.getQuantityString(R.plurals.import_done, importedCount, importedCount)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onFinished()
        }
    }

    if (state.pendingAccountSwitch != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelAccountSwitch,
            title = { Text(stringResource(R.string.import_switch_account_title)) },
            text = { Text(stringResource(R.string.import_switch_account_message)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmAccountSwitch) {
                    Text(stringResource(R.string.import_switch_account_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelAccountSwitch) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    state.creating?.let { item ->
        NewNameDialog(
            title = stringResource(
                if (item is ImportNewItem.Category) R.string.categories_new else R.string.accounts_new,
            ),
            label = stringResource(R.string.name_label),
            name = viewModel.newItemName,
            error = state.newItemError,
            onNameChange = viewModel::onNewItemNameChange,
            onConfirm = viewModel::createNewItem,
            onDismiss = viewModel::cancelNewItem,
        )
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.import_title), onBack) },
        bottomBar = {
            if (state.stage == ImportStage.PREVIEW && state.hasAnythingToSave) {
                SaveBar(state, onSave = viewModel::save)
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            when (state.stage) {
                ImportStage.CHOOSING_FILE, ImportStage.READING -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                ImportStage.UNREADABLE -> Message(R.string.import_unreadable) { picker.launch(arrayOf("*/*")) }
                ImportStage.MATCHING_COLUMNS -> state.matching?.let { matching ->
                    ColumnMatchingContent(
                        matching = matching,
                        bankName = viewModel.matchingBankName,
                        currencies = state.currencies.toList(),
                        onBankNameChange = viewModel::onMatchingBankNameChange,
                        onHeaderRowChange = viewModel::onHeaderRowChange,
                        onMappingChange = viewModel::onMappingChange,
                        onConfirm = viewModel::confirmMatching,
                    )
                }
                ImportStage.CHOOSING_ACCOUNT, ImportStage.PREVIEW -> Preview(state, viewModel)
            }
        }
    }
}

/** The account the statement belongs to, with a way to add one when the bank's account isn't there yet. */
@Composable
private fun AccountField(
    accounts: List<Account>,
    selected: Account?,
    onSelect: (Account) -> Unit,
    onNewAccount: () -> Unit,
) {
    SelectionField(
        label = stringResource(R.string.field_import_account),
        options = accounts,
        selected = selected,
        optionLabel = { it.name },
        onSelect = onSelect,
        modifier = Modifier.fillMaxWidth(),
        newOptionLabel = stringResource(R.string.account_new),
        onNewOption = onNewAccount,
    )
}

@Composable
private fun Message(text: Int, onChooseOther: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(text))
        Button(onClick = onChooseOther) { Text(stringResource(R.string.import_choose_other)) }
    }
}

@Composable
private fun Preview(state: ImportUiState, viewModel: ImportViewModel) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.import_recognised, state.bankName), style = MaterialTheme.typography.titleMedium)
                if (state.skippedCount > 0) Text(stringResource(R.string.import_skipped, state.skippedCount))
                if (state.canMatchAgain) {
                    Text(stringResource(R.string.import_nothing_read), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = viewModel::matchColumnsAgain) {
                        Text(stringResource(R.string.import_match_again))
                    }
                }
                AccountField(
                    accounts = state.accounts,
                    selected = state.selectedAccount,
                    onSelect = viewModel::chooseAccount,
                    onNewAccount = viewModel::chooseNewAccount,
                )
                if (state.stage == ImportStage.PREVIEW) {
                    if (state.alreadyImportedCount > 0) {
                        Text(stringResource(R.string.import_already_imported, state.alreadyImportedCount))
                    }
                    if (state.rows.isEmpty()) {
                        Text(stringResource(R.string.import_nothing_new))
                        // The save bar stays when a balance can be saved, so say that's all it does.
                        if (state.hasAnythingToSave) Text(stringResource(R.string.import_only_balance))
                    }
                    // Balances go wrong for a while when one account's statements reach further than another's.
                    Text(
                        stringResource(R.string.import_same_period_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    state.balances.forEach { balance ->
                        val amount = amountsText(listOf(CurrencyAmount(balance.currencyCode, balance.amountMinor)))
                        Text(stringResource(R.string.import_balance, amount, balance.date.toDisplayText()))
                        if (balance.currencyCode !in state.currencies) {
                            Text(
                                stringResource(R.string.import_balance_currency_missing, balance.currencyCode),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
        if (state.stage == ImportStage.PREVIEW) {
            itemsIndexed(state.rows, key = { _, row -> row.preview.row.importKey }) { index, row ->
                ImportRowCard(index, row, state, viewModel)
            }
        }
    }
}

@Composable
private fun ImportRowCard(index: Int, rowState: ImportRowState, state: ImportUiState, viewModel: ImportViewModel) {
    val preview = rowState.preview
    val row = preview.row
    val match = preview.match
    val linked = match != null && preview.useMatch

    Card(
        colors = if (rowState.problem != null) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
        } else {
            CardDefaults.cardColors()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.payee.ifBlank { row.description }, fontWeight = FontWeight.SemiBold)
                    ExpandableDescription(
                        listOf(row.date.toDisplayText(), row.description).filter { it.isNotBlank() }.joinToString(" · "),
                    )
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
                    Text(
                        text = stringResource(
                            if (row.amountMinor < 0) R.string.amount_expense else R.string.amount_income,
                            formatAmount(abs(row.amountMinor)),
                            currencyLabel(row.currencyCode),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    // The other side of an exchange, which this row stands for as well.
                    preview.exchangeReceived?.let { received ->
                        Text(
                            text = stringResource(
                                R.string.amount_received,
                                formatAmount(received.amountMinor),
                                currencyLabel(received.currencyCode),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            if (match != null) {
                Text(
                    text = stringResource(
                        if (linked) R.string.import_existing else R.string.import_existing_ignored,
                        match.label(),
                        match.date.toDisplayText(),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { viewModel.onUseMatchChange(index, !preview.useMatch) }) {
                    Text(stringResource(if (linked) R.string.import_anyway else R.string.import_same_entry))
                }
            }

            if (!linked) DecisionControls(index, rowState, state, viewModel)

            rowState.problem?.let { problem ->
                Text(
                    text = when (problem) {
                        is ImportProblem.MissingCategory -> stringResource(R.string.error_missing_category)
                        is ImportProblem.MissingOtherAccount -> stringResource(R.string.import_error_other_account)
                        is ImportProblem.MissingTitle -> stringResource(R.string.error_missing_title)
                        is ImportProblem.SameAccount -> stringResource(R.string.import_error_same_account)
                        is ImportProblem.CurrencyNotOnList -> stringResource(R.string.import_currency_missing, problem.currencyCode)
                    },
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** The bank's description, cut to two lines. Tapping a cut one shows it whole, and tapping again cuts it. */
@Composable
private fun ExpandableDescription(text: String) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    var isCut by remember { mutableStateOf(false) }
    val canToggle = isExpanded || isCut
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        maxLines = if (isExpanded) Int.MAX_VALUE else 2,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!isExpanded) isCut = it.hasVisualOverflow },
        modifier = Modifier.clickable(
            enabled = canToggle,
            onClickLabel = stringResource(if (isExpanded) R.string.import_description_collapse else R.string.import_description_expand),
        ) { isExpanded = !isExpanded },
    )
}

@Composable
private fun DecisionControls(index: Int, rowState: ImportRowState, state: ImportUiState, viewModel: ImportViewModel) {
    val preview = rowState.preview
    val decision = preview.decision

    // Chips take the width of their labels, which equal segments can't fit on a narrow phone.
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        listOfNotNull(
            // The money's direction decides the type, so only the one that fits is offered.
            DecisionKind.TRANSACTION to if (preview.row.amountMinor < 0) R.string.type_expense else R.string.type_income,
            DecisionKind.TRANSFER to R.string.type_transfer,
            (DecisionKind.EXCHANGE to R.string.import_exchange).takeIf { preview.exchangeReceived != null },
            DecisionKind.SKIP to R.string.import_skip,
        ).forEach { (kind, label) ->
            FilterChip(
                selected = decision.kind == kind,
                onClick = { viewModel.onDecisionKindChange(index, kind) },
                label = { Text(stringResource(label), maxLines = 1) },
            )
        }
    }

    if (decision != ImportDecision.Skip) {
        val isTitleOptional = decision is ImportDecision.Transfer || decision == ImportDecision.Exchange
        OutlinedTextField(
            value = viewModel.titleOf(index),
            onValueChange = { viewModel.onTitleChange(index, it) },
            singleLine = true,
            label = { Text(stringResource(if (isTitleOptional) R.string.field_title_optional else R.string.field_title)) },
            isError = rowState.problem is ImportProblem.MissingTitle,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    val hasTarget = when (decision) {
        is ImportDecision.Expense -> {
            SelectionField(
                label = stringResource(R.string.field_category),
                options = state.expenseCategories,
                selected = state.expenseCategories.firstOrNull { it.id == decision.categoryId },
                optionLabel = { it.name },
                onSelect = { viewModel.onCategoryChange(index, it) },
                modifier = Modifier.fillMaxWidth(),
                newOptionLabel = stringResource(R.string.category_new),
                onNewOption = { viewModel.startNewItem(ImportNewItem.Category(index, TransactionType.EXPENSE)) },
            )
            decision.categoryId != null
        }
        is ImportDecision.Income -> {
            SelectionField(
                label = stringResource(R.string.field_category),
                options = state.incomeCategories,
                selected = state.incomeCategories.firstOrNull { it.id == decision.categoryId },
                optionLabel = { it.name },
                onSelect = { viewModel.onCategoryChange(index, it) },
                modifier = Modifier.fillMaxWidth(),
                newOptionLabel = stringResource(R.string.category_new),
                onNewOption = { viewModel.startNewItem(ImportNewItem.Category(index, TransactionType.INCOME)) },
            )
            decision.categoryId != null
        }
        is ImportDecision.Transfer -> {
            val others = state.accounts.filter { it.id != state.selectedAccount?.id }
            SelectionField(
                label = stringResource(R.string.field_other_account),
                options = others,
                selected = others.firstOrNull { it.id == decision.otherAccountId },
                optionLabel = { it.name },
                onSelect = { viewModel.onOtherAccountChange(index, it) },
                modifier = Modifier.fillMaxWidth(),
                newOptionLabel = stringResource(R.string.account_new),
                onNewOption = { viewModel.startNewItem(ImportNewItem.OtherAccount(index)) },
            )
            decision.otherAccountId != null
        }
        ImportDecision.Exchange, ImportDecision.Skip -> false
    }

    val rule = preview.rule
    when {
        rule != null -> Text(
            stringResource(R.string.import_rule, rule),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        hasTarget -> Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = rowState.remember, onCheckedChange = { viewModel.onRememberChange(index, it) })
            OutlinedTextField(
                value = viewModel.keywords[index].orEmpty(),
                onValueChange = { viewModel.onKeywordChange(index, it) },
                singleLine = true,
                enabled = rowState.remember,
                label = { Text(stringResource(R.string.import_remember)) },
                modifier = Modifier.weight(1f),
            )
        }
    }

    val currencies = when (decision) {
        ImportDecision.Skip -> emptyList()
        ImportDecision.Exchange -> listOfNotNull(preview.row.currencyCode, preview.exchangeReceived?.currencyCode)
        else -> listOf(preview.row.currencyCode)
    }
    currencies.filter { it !in state.currencies }.forEach { currency ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.import_currency_missing, currency),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.addCurrency(currency) }) {
                Text(stringResource(R.string.import_add_currency, currency))
            }
        }
    }

    // Why the row was suggested this way. Adding the currency suggests it again.
    val missing = preview.missingCurrency
    if (missing != null && missing !in state.currencies && missing !in currencies) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    if (missing == preview.row.currencyCode) R.string.import_skipped_currency else R.string.import_exchange_currency,
                    missing,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.addCurrency(missing) }) {
                Text(stringResource(R.string.import_add_currency, missing))
            }
        }
    }
}

@Composable
private fun ExistingMatch.label(): String = when (this) {
    is ExistingMatch.OfTransaction -> transaction.title
    is ExistingMatch.OfTransfer -> transfer.title
        ?: transferRoute(transfer)
    is ExistingMatch.OfExchange -> transfer.title
        ?: transferRoute(transfer)
}

@Composable
private fun SaveBar(state: ImportUiState, onSave: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.problemCount > 0) {
                Text(
                    pluralStringResource(R.plurals.import_problems, state.problemCount, state.problemCount),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(onClick = onSave, enabled = !state.isSaving, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.import_save))
            }
        }
    }
}
