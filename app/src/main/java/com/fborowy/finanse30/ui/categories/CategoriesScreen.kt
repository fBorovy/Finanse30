package com.fborowy.finanse30.ui.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.usecase.AddCategoryUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.RenameCategoryUseCase
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.NameDialog
import com.fborowy.finanse30.ui.components.NameDialogs
import com.fborowy.finanse30.ui.components.NameEditor
import com.fborowy.finanse30.ui.components.NameListContent
import com.fborowy.finanse30.ui.components.NamedItem
import com.fborowy.finanse30.ui.components.NamedItemOperations
import com.fborowy.finanse30.ui.components.TransactionTypeSelector
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoriesUiState(
    val type: TransactionType = TransactionType.EXPENSE,
    val items: List<NamedItem> = emptyList(),
    val error: AddNameResult? = null,
    val dialog: NameDialog? = null,
    /** Asks before deleting a category with its transactions, which can't be undone. */
    val deleteWithTransactions: DeleteWithTransactionsDialog? = null,
)

/** The category about to be deleted with its [transactionCount] transactions. */
data class DeleteWithTransactionsDialog(val item: NamedItem, val transactionCount: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val repository: CategoryRepository,
    private val addCategory: AddCategoryUseCase,
    private val renameCategory: RenameCategoryUseCase,
) : ViewModel() {

    private val type = MutableStateFlow(TransactionType.EXPENSE)
    private val error = MutableStateFlow<AddNameResult?>(null)
    private val deleteDialog = MutableStateFlow<DeleteWithTransactionsDialog?>(null)

    var newName by mutableStateOf("")
        private set

    // The dialog covers the type selector, so the type can't change while an item is edited, and
    // the listed items are all of that type: entries only move to a category of the same type.
    val editor = NameEditor(
        scope = viewModelScope,
        items = { uiState.value.items },
        operations = object : NamedItemOperations {
            override suspend fun rename(id: Long, name: String) = renameCategory(id, name, type.value)
            override suspend fun countUses(id: Long) = repository.countCategoryUses(id)
            override suspend fun delete(id: Long, replacementId: Long?) = repository.deleteCategory(id, replacementId)

            override val canDeleteWithEntries = true
            override val deleteOrMoveQuestion = R.plurals.category_delete_or_move
            override val deleteWithEntriesLabel = R.string.category_delete_with_transactions

            override fun deleteWithEntries(item: NamedItem) {
                viewModelScope.launch {
                    deleteDialog.value = DeleteWithTransactionsDialog(item, repository.countCategoryUses(item.id))
                }
            }
        },
    )

    val uiState: StateFlow<CategoriesUiState> = combine(
        type,
        type.flatMapLatest { repository.observeCategories(it) },
        error,
        editor.dialog,
        deleteDialog,
    ) { type, categories, error, dialog, deleteWithTransactions ->
        // The two type flows can briefly disagree after a switch, so keep only matching rows.
        CategoriesUiState(
            type = type,
            items = categories.filter { it.type == type }.map { NamedItem(it.id, it.name) },
            error = error,
            dialog = dialog,
            deleteWithTransactions = deleteWithTransactions,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun confirmDeleteWithTransactions() {
        val dialog = deleteDialog.value ?: return
        deleteDialog.value = null
        viewModelScope.launch { repository.deleteCategoryWithTransactions(dialog.item.id) }
    }

    fun dismissDeleteWithTransactions() {
        deleteDialog.value = null
    }

    fun onTypeChange(value: TransactionType) {
        type.value = value
        error.value = null
    }

    fun onNewNameChange(value: String) {
        newName = value
        error.value = null
    }

    fun add() {
        val selectedType = type.value
        viewModelScope.launch {
            val result = addCategory(newName, selectedType)
            if (result == AddNameResult.ADDED) newName = ""
            error.value = result.takeUnless { it == AddNameResult.ADDED }
        }
    }
}

@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    NameDialogs(state.dialog, viewModel.editor)
    state.deleteWithTransactions?.let {
        DeleteWithTransactionsDialog(it, viewModel::confirmDeleteWithTransactions, viewModel::dismissDeleteWithTransactions)
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.categories_title), onBack) },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(16.dp),
        ) {
            TransactionTypeSelector(selected = state.type, onSelect = viewModel::onTypeChange)
            NameListContent(
                items = state.items,
                newName = viewModel.newName,
                newNameLabel = stringResource(R.string.categories_new),
                error = state.error,
                onNewNameChange = viewModel::onNewNameChange,
                onAdd = viewModel::add,
                onItemClick = viewModel.editor::open,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Asks before deleting a category with its transactions, saying what goes. */
@Composable
private fun DeleteWithTransactionsDialog(dialog: DeleteWithTransactionsDialog, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_with_entries_title, dialog.item.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pluralStringResource(R.plurals.delete_with_entries_transactions, dialog.transactionCount, dialog.transactionCount))
                Text(stringResource(R.string.category_delete_with_transactions_rest))
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
