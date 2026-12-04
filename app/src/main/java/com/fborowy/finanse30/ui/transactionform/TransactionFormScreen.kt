package com.fborowy.finanse30.ui.transactionform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.money.CoverProblem
import com.fborowy.finanse30.domain.money.RefundProblem
import com.fborowy.finanse30.domain.usecase.TransactionProblem
import com.fborowy.finanse30.domain.usecase.TransferProblem
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.DateField
import com.fborowy.finanse30.ui.components.EntryPicker
import com.fborowy.finanse30.ui.components.LocalIsWide
import com.fborowy.finanse30.ui.components.NewNameDialog
import com.fborowy.finanse30.ui.components.SegmentedSelector
import com.fborowy.finanse30.ui.components.SelectionField
import com.fborowy.finanse30.ui.components.currencyLabel
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.ui.components.readableWidth
import com.fborowy.finanse30.ui.components.toDisplayText
import kotlinx.coroutines.launch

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

    if (state.isChoosingRefund) {
        EntryPicker(
            title = stringResource(R.string.refund_choose_title),
            noneText = stringResource(R.string.refund_none_to_choose),
            candidates = state.refundCandidates,
            entryOf = RefundTarget::expense,
            supporting = { refundLeftText(it) },
            search = viewModel.refundSearch,
            onSearchChange = viewModel::onRefundSearchChange,
            onChoose = viewModel::addRefund,
            onDismiss = viewModel::cancelChoosingRefund,
        )
    }

    if (state.isChoosingCover) {
        EntryPicker(
            title = stringResource(R.string.cover_choose_title),
            noneText = stringResource(R.string.cover_none_to_choose),
            candidates = state.coverCandidates,
            entryOf = CoverSource::income,
            supporting = { coverLeftText(it) },
            search = viewModel.coverSearch,
            onSearchChange = viewModel::onCoverSearchChange,
            onChoose = viewModel::addCover,
            onDismiss = viewModel::cancelChoosingCover,
        )
    }

    state.creating?.let { item ->
        NewNameDialog(
            title = stringResource(
                when (item) {
                    NewItem.GROUP -> R.string.groups_new
                    NewItem.CATEGORY -> R.string.categories_new
                    NewItem.ACCOUNT, NewItem.TO_ACCOUNT -> R.string.accounts_new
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
        // Each error is shown under the field it is about, which is marked too. Those about the
        // paybacks as a whole go above the save button.
        val found = if (isTransfer) {
            state.transferErrors.sorted().map { transferErrorField(it) to transferErrorMessage(it) }
        } else {
            state.errors.sorted().map { errorField(it) to errorMessage(it) }
        }.map { (field, message) -> field to stringResource(message) }
        val errors = found.mapNotNull { (field, text) -> field?.let { it to text } }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.joinToString("\n") }
        val generalErrors = found.filter { it.first == null }.map { it.second }

        // After a save finds problems, the first field marked comes into view, in each column of a
        // wide form. Fixing one doesn't move the form, as that would pull it away from where the
        // user is typing.
        val isWide = LocalIsWide.current
        val entryScroll = rememberScrollState()
        val placeScroll = if (isWide) rememberScrollState() else entryScroll
        val fieldTops = remember { mutableMapOf<ErrorField, Pair<ScrollState, Int>>() }
        val anchorIn = { scroll: ScrollState ->
            { field: ErrorField ->
                Modifier.onGloballyPositioned { fieldTops[field] = scroll to it.positionInParent().y.toInt() }
            }
        }
        var shownErrors by remember { mutableStateOf(emptySet<ErrorField>()) }
        LaunchedEffect(errors.keys) {
            if (!shownErrors.containsAll(errors.keys)) {
                errors.keys.mapNotNull { fieldTops[it] }
                    .groupBy({ it.first }, { it.second })
                    .forEach { (scroll, tops) -> launch { scroll.animateScrollTo(tops.min()) } }
            }
            shownErrors = errors.keys
        }

        if (isWide) {
            // The entry on the left and where it belongs on the right, each scrolling on its own,
            // with the save button always in view under them.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .fillMaxWidth()
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = WideFormMaxWidth),
            ) {
                Row(modifier = Modifier.weight(1f)) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.weight(1f).verticalScroll(entryScroll).padding(16.dp),
                    ) {
                        EntryFields(state, viewModel, errors, anchorIn(entryScroll), isTransfer, isWide = true)
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.weight(1f).verticalScroll(placeScroll).padding(16.dp),
                    ) {
                        PlaceFields(state, viewModel, errors, anchorIn(placeScroll), isTransfer)
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    GeneralErrors(generalErrors)
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Spacer(Modifier.weight(1f))
                        SaveButton(state, viewModel, Modifier.weight(1f))
                    }
                }
            }
            return@Scaffold
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(entryScroll)
                .readableWidth()
                .padding(16.dp),
        ) {
            EntryFields(state, viewModel, errors, anchorIn(entryScroll), isTransfer, isWide = false)
            PlaceFields(state, viewModel, errors, anchorIn(entryScroll), isTransfer)
            GeneralErrors(generalErrors)
            SaveButton(state, viewModel, Modifier.fillMaxWidth())
        }
    }
}

/** The widest a two-column form gets, so each column stays about a phone's width. */
private val WideFormMaxWidth = 960.dp

/** The entry itself: its type, title, amount, currency and date. */
@Composable
private fun EntryFields(
    state: TransactionFormUiState,
    viewModel: TransactionFormViewModel,
    errors: Map<ErrorField, String>,
    anchor: (ErrorField) -> Modifier,
    isTransfer: Boolean,
    isWide: Boolean,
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
        isError = errors[ErrorField.TITLE] != null,
        supportingText = supportingText(errors[ErrorField.TITLE]),
        modifier = Modifier.fillMaxWidth().then(anchor(ErrorField.TITLE)),
    )

    val amountField = @Composable { modifier: Modifier ->
        OutlinedTextField(
            value = viewModel.amount,
            onValueChange = viewModel::onAmountChange,
            singleLine = true,
            label = { Text(stringResource(R.string.field_amount)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = errors[ErrorField.AMOUNT] != null,
            supportingText = supportingText(errors[ErrorField.AMOUNT]),
            modifier = modifier.then(anchor(ErrorField.AMOUNT)),
        )
    }
    val currencyField = @Composable { modifier: Modifier ->
        SelectionField(
            label = stringResource(R.string.field_currency),
            options = state.currencies,
            selected = state.selectedCurrency,
            optionLabel = { it },
            onSelect = viewModel::onCurrencyChange,
            modifier = modifier.then(anchor(ErrorField.CURRENCY)),
            isError = errors[ErrorField.CURRENCY] != null,
            supportingText = errors[ErrorField.CURRENCY],
        )
    }
    if (isWide) {
        // Side by side in a wide form's narrower column, to keep the entry in view above the keyboard.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            amountField(Modifier.weight(1f))
            currencyField(Modifier.weight(1f))
        }
    } else {
        amountField(Modifier.fillMaxWidth())
        currencyField(Modifier.fillMaxWidth())
    }

    DateField(
        label = stringResource(R.string.field_date),
        date = state.date,
        onDateChange = viewModel::onDateChange,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Where the entry belongs: its account or accounts, category, group and links to other entries. */
@Composable
private fun PlaceFields(
    state: TransactionFormUiState,
    viewModel: TransactionFormViewModel,
    errors: Map<ErrorField, String>,
    anchor: (ErrorField) -> Modifier,
    isTransfer: Boolean,
) {
    SelectionField(
        label = stringResource(if (isTransfer) R.string.field_from else R.string.field_account),
        options = state.accounts,
        selected = state.selectedAccount,
        optionLabel = { it.name },
        onSelect = viewModel::onAccountChange,
        modifier = Modifier.fillMaxWidth().then(anchor(ErrorField.ACCOUNT)),
        newOptionLabel = stringResource(R.string.account_new),
        onNewOption = { viewModel.startNewItem(NewItem.ACCOUNT) },
        isError = errors[ErrorField.ACCOUNT] != null,
        supportingText = errors[ErrorField.ACCOUNT],
    )

    if (isTransfer) {
        TransferFields(state, viewModel, errors, anchor)
    } else {
        SelectionField(
            label = stringResource(R.string.field_category),
            options = state.categories,
            selected = state.selectedCategory,
            optionLabel = { it.name },
            onSelect = viewModel::onCategoryChange,
            modifier = Modifier.fillMaxWidth().then(anchor(ErrorField.CATEGORY)),
            newOptionLabel = stringResource(R.string.category_new),
            onNewOption = { viewModel.startNewItem(NewItem.CATEGORY) },
            isError = errors[ErrorField.CATEGORY] != null,
            supportingText = errors[ErrorField.CATEGORY],
        )
    }

    GroupField(
        groups = state.groups,
        selected = state.selectedGroup,
        onSelect = viewModel::onGroupChange,
        onNewGroup = { viewModel.startNewItem(NewItem.GROUP) },
        modifier = Modifier.fillMaxWidth(),
    )

    if (!isTransfer) {
        when (state.kind) {
            FormKind.INCOME -> RefundSection(state, viewModel)
            FormKind.EXPENSE -> CoverSection(state, viewModel)
            FormKind.TRANSFER -> Unit
        }
    }

}

/** Problems with the paybacks as a whole, which no one field is to blame for. */
@Composable
private fun GeneralErrors(messages: List<String>) {
    messages.forEach { message ->
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SaveButton(state: TransactionFormUiState, viewModel: TransactionFormViewModel, modifier: Modifier) {
    Button(onClick = viewModel::save, enabled = !state.isLoading, modifier = modifier) {
        Text(stringResource(R.string.action_save))
    }
}

/** Where a transfer goes and, when its currency differs, how much arrives. */
@Composable
private fun TransferFields(
    state: TransactionFormUiState,
    viewModel: TransactionFormViewModel,
    errors: Map<ErrorField, String>,
    anchor: (ErrorField) -> Modifier,
) {
    SelectionField(
        label = stringResource(R.string.field_to),
        options = state.accounts,
        selected = state.selectedToAccount,
        optionLabel = { it.name },
        onSelect = viewModel::onToAccountChange,
        modifier = Modifier.fillMaxWidth().then(anchor(ErrorField.TO_ACCOUNT)),
        newOptionLabel = stringResource(R.string.account_new),
        onNewOption = { viewModel.startNewItem(NewItem.TO_ACCOUNT) },
        isError = errors[ErrorField.TO_ACCOUNT] != null,
        supportingText = errors[ErrorField.TO_ACCOUNT],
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
            isError = errors[ErrorField.RECEIVED_AMOUNT] != null,
            supportingText = supportingText(errors[ErrorField.RECEIVED_AMOUNT]),
            modifier = Modifier.fillMaxWidth().then(anchor(ErrorField.RECEIVED_AMOUNT)),
        )
    }
}

/**
 * The expenses this income pays back, each with its amount. What it pays back lowers those
 * expenses and doesn't count as income.
 */
@Composable
private fun RefundSection(state: TransactionFormUiState, viewModel: TransactionFormViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.refund_section_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.refund_section_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.refunds.forEach { target ->
            val expense = target.expense
            val problem = state.refundProblems.byExpenseId[expense.id]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(expense.title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        refundLeftText(target),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val amountText = viewModel.refundAmounts[expense.id].orEmpty()
                    // The amount is in the income's currency, so for an expense in another one it's shown converted too.
                    val covered = state.coveredInExpenseCurrency(target, amountText)
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { viewModel.onRefundAmountChange(expense.id, it) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.refund_amount)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = problem != null,
                        supportingText = when {
                            problem != null -> { { Text(refundProblemText(problem, target, state.selectedCurrency)) } }
                            covered != null -> {
                                {
                                    Text(
                                        stringResource(
                                            R.string.refund_covers_converted,
                                            displayAmount(covered),
                                            currencyLabel(expense.currencyCode),
                                        ),
                                    )
                                }
                            }
                            else -> null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(onClick = { viewModel.removeRefund(expense.id) }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.refund_remove, expense.title))
                }
            }
        }
        if (state.refundProblems.moreThanIncome) {
            Text(
                stringResource(R.string.error_refunds_more_than_income),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        OutlinedButton(onClick = viewModel::startChoosingRefund) {
            Text(stringResource(R.string.refund_add))
        }
    }
}

@Composable
private fun refundProblemText(problem: RefundProblem, target: RefundTarget, incomeCurrencyCode: String?): String = when (problem) {
    RefundProblem.INVALID_AMOUNT -> stringResource(R.string.error_invalid_amount)
    RefundProblem.NO_RATE -> stringResource(
        R.string.error_refund_no_rate,
        incomeCurrencyCode.orEmpty(),
        target.expense.currencyCode,
    )
    RefundProblem.MORE_THAN_LEFT -> stringResource(
        R.string.error_refund_more_than_left,
        displayAmount(target.leftMinor),
        currencyLabel(target.expense.currencyCode),
    )
}

@Composable
private fun refundLeftText(target: RefundTarget): String = stringResource(
    R.string.refund_left,
    displayAmount(target.leftMinor),
    displayAmount(target.expense.amountMinor),
    currencyLabel(target.expense.currencyCode),
    target.expense.date.toDisplayText(),
)

@Composable
private fun coverLeftText(source: CoverSource): String = stringResource(
    R.string.cover_left,
    displayAmount(source.leftMinor),
    displayAmount(source.income.amountMinor),
    currencyLabel(source.income.currencyCode),
    source.income.date.toDisplayText(),
)

/**
 * The incomes covering this expense, each with its amount in the income's currency. What they
 * cover lowers this expense and doesn't count as income.
 */
@Composable
private fun CoverSection(state: TransactionFormUiState, viewModel: TransactionFormViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.cover_section_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.cover_section_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.covers.forEach { source ->
            val income = source.income
            val problem = state.coverProblems.byIncomeId[income.id]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(income.title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        coverLeftText(source),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val amountText = viewModel.coverAmounts[income.id].orEmpty()
                    // The amount is in the income's currency, so for one in another currency it's shown converted too.
                    val covered = state.coveredInExpenseCurrency(source, amountText)
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { viewModel.onCoverAmountChange(income.id, it) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.refund_amount)) },
                        suffix = { Text(currencyLabel(income.currencyCode)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = problem != null,
                        supportingText = when {
                            problem != null -> { { Text(coverProblemText(problem, source, state.selectedCurrency)) } }
                            covered != null -> {
                                {
                                    Text(
                                        stringResource(
                                            R.string.refund_covers_converted,
                                            displayAmount(covered),
                                            currencyLabel(state.selectedCurrency.orEmpty()),
                                        ),
                                    )
                                }
                            }
                            else -> null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(onClick = { viewModel.removeCover(income.id) }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.refund_remove, income.title))
                }
            }
        }
        if (state.coverProblems.moreThanExpense) {
            Text(
                stringResource(R.string.error_covers_more_than_expense),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        OutlinedButton(onClick = viewModel::startChoosingCover) {
            Text(stringResource(R.string.cover_add))
        }
    }
}

@Composable
private fun coverProblemText(problem: CoverProblem, source: CoverSource, expenseCurrencyCode: String?): String = when (problem) {
    CoverProblem.INVALID_AMOUNT -> stringResource(R.string.error_invalid_amount)
    CoverProblem.NO_RATE -> stringResource(
        R.string.error_refund_no_rate,
        source.income.currencyCode,
        expenseCurrencyCode.orEmpty(),
    )
    CoverProblem.MORE_THAN_LEFT -> stringResource(
        R.string.error_cover_more_than_left,
        displayAmount(source.leftMinor),
        currencyLabel(source.income.currencyCode),
    )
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

/** The field of the form an error is shown under. */
private enum class ErrorField { TITLE, AMOUNT, CURRENCY, ACCOUNT, CATEGORY, TO_ACCOUNT, RECEIVED_AMOUNT }

/** Where [problem] is shown, or null for one about the paybacks, shown above the save button. */
private fun errorField(problem: TransactionProblem): ErrorField? = when (problem) {
    TransactionProblem.MISSING_TITLE -> ErrorField.TITLE
    TransactionProblem.INVALID_AMOUNT, TransactionProblem.AMOUNT_BELOW_PAID_BACK -> ErrorField.AMOUNT
    TransactionProblem.MISSING_CURRENCY -> ErrorField.CURRENCY
    TransactionProblem.MISSING_ACCOUNT -> ErrorField.ACCOUNT
    TransactionProblem.MISSING_CATEGORY -> ErrorField.CATEGORY
    TransactionProblem.INVALID_REFUNDS, TransactionProblem.INVALID_COVERS, TransactionProblem.PAID_BACK_EXPENSE_CHANGED -> null
}

private fun transferErrorField(problem: TransferProblem): ErrorField = when (problem) {
    TransferProblem.INVALID_AMOUNT -> ErrorField.AMOUNT
    TransferProblem.MISSING_CURRENCY -> ErrorField.CURRENCY
    TransferProblem.MISSING_FROM_ACCOUNT -> ErrorField.ACCOUNT
    // The account it goes to is what usually changes, or else the currency next to it.
    TransferProblem.MISSING_TO_ACCOUNT, TransferProblem.SAME_ACCOUNT -> ErrorField.TO_ACCOUNT
    TransferProblem.INVALID_RECEIVED_AMOUNT -> ErrorField.RECEIVED_AMOUNT
}

/** The error's message as a text field's supporting text. */
private fun supportingText(message: String?): (@Composable () -> Unit)? = message?.let { { Text(it) } }

private fun errorMessage(problem: TransactionProblem): Int = when (problem) {
    TransactionProblem.MISSING_TITLE -> R.string.error_missing_title
    TransactionProblem.INVALID_AMOUNT -> R.string.error_invalid_amount
    TransactionProblem.MISSING_CURRENCY -> R.string.error_missing_currency
    TransactionProblem.MISSING_ACCOUNT -> R.string.error_missing_account
    TransactionProblem.MISSING_CATEGORY -> R.string.error_missing_category
    TransactionProblem.INVALID_REFUNDS, TransactionProblem.INVALID_COVERS -> R.string.error_refunds_invalid
    TransactionProblem.AMOUNT_BELOW_PAID_BACK -> R.string.error_amount_below_paid_back
    TransactionProblem.PAID_BACK_EXPENSE_CHANGED -> R.string.error_paid_back_expense_changed
}

private fun transferErrorMessage(problem: TransferProblem): Int = when (problem) {
    TransferProblem.INVALID_AMOUNT -> R.string.error_invalid_amount
    TransferProblem.MISSING_CURRENCY -> R.string.error_missing_currency
    TransferProblem.MISSING_FROM_ACCOUNT -> R.string.error_missing_from_account
    TransferProblem.MISSING_TO_ACCOUNT -> R.string.error_missing_to_account
    TransferProblem.SAME_ACCOUNT -> R.string.error_same_account
    TransferProblem.INVALID_RECEIVED_AMOUNT -> R.string.error_invalid_received_amount
}
