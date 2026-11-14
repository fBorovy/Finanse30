package com.fborowy.finanse30.ui.transactionform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.formatAmount
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.usecase.AddGroupUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.SaveTransactionResult
import com.fborowy.finanse30.domain.usecase.SaveTransactionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The navigation argument holding the transaction to edit. Absent when adding a new one. */
const val TRANSACTION_ID_ARG = "transactionId"

data class TransactionFormUiState(
    val isEditing: Boolean = false,
    val isLoading: Boolean = false,
    val type: TransactionType = TransactionType.EXPENSE,
    val date: LocalDate = LocalDate.now(),
    val currencies: List<String> = emptyList(),
    val selectedCurrency: String? = null,
    val sources: List<Source> = emptyList(),
    val selectedSource: Source? = null,
    val categories: List<Category> = emptyList(),
    val selectedCategory: Category? = null,
    val groups: List<TransactionGroup> = emptyList(),
    val selectedGroup: TransactionGroup? = null,
    val isCreatingGroup: Boolean = false,
    val newGroupError: AddNameResult? = null,
    val error: SaveTransactionResult? = null,
    val isFinished: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    sourceRepository: SourceRepository,
    categoryRepository: CategoryRepository,
    currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    groupRepository: GroupRepository,
    private val saveTransaction: SaveTransactionUseCase,
    private val addGroup: AddGroupUseCase,
) : ViewModel() {

    private data class Form(
        val isLoading: Boolean,
        val type: TransactionType = TransactionType.EXPENSE,
        val date: LocalDate = LocalDate.now(),
        val currencyCode: String? = null,
        val sourceId: Long? = null,
        val categoryId: Long? = null,
        // Kept so that editing a transaction doesn't take it out of its group.
        val groupId: Long? = null,
        val isCreatingGroup: Boolean = false,
        val newGroupError: AddNameResult? = null,
        val error: SaveTransactionResult? = null,
        val isBusy: Boolean = false,
        val isFinished: Boolean = false,
    )

    private val transactionId: Long? = savedStateHandle[TRANSACTION_ID_ARG]

    private val form = MutableStateFlow(Form(isLoading = transactionId != null))

    var title by mutableStateOf("")
        private set

    var amount by mutableStateOf("")
        private set

    var newGroupName by mutableStateOf("")
        private set

    private val groups = groupRepository.observeGroups()

    private val categories = form
        .map { it.type }
        .distinctUntilChanged()
        .flatMapLatest { categoryRepository.observeCategories(it) }

    val uiState: StateFlow<TransactionFormUiState> = combine(
        form,
        sourceRepository.observeSources(),
        categories,
        currencyRepository.observeCurrencyCodes(),
        groups,
    ) { form, sources, categories, currencies, groups ->
        // The two type flows can briefly disagree after a switch, so keep only matching rows.
        val matchingCategories = categories.filter { it.type == form.type }
        TransactionFormUiState(
            isEditing = transactionId != null,
            isLoading = form.isLoading,
            type = form.type,
            date = form.date,
            currencies = currencies,
            // The list starts with the default currency, so a new transaction preselects it.
            selectedCurrency = currencies.firstOrNull { it == form.currencyCode } ?: currencies.firstOrNull(),
            sources = sources,
            // Preselected so that a user with one source doesn't have to choose it.
            selectedSource = sources.firstOrNull { it.id == form.sourceId } ?: sources.firstOrNull(),
            categories = matchingCategories,
            selectedCategory = matchingCategories.firstOrNull { it.id == form.categoryId },
            groups = groups,
            selectedGroup = groups.firstOrNull { it.id == form.groupId },
            isCreatingGroup = form.isCreatingGroup,
            newGroupError = form.newGroupError,
            error = form.error,
            isFinished = form.isFinished,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TransactionFormUiState(isEditing = transactionId != null, isLoading = transactionId != null),
    )

    init {
        if (transactionId != null) {
            viewModelScope.launch { load(transactionId) }
        }
    }

    private suspend fun load(id: Long) {
        val transaction = transactionRepository.getTransaction(id)
        if (transaction == null) {
            form.update { it.copy(isLoading = false, isFinished = true) }
            return
        }
        title = transaction.title
        amount = formatAmount(transaction.amountMinor)
        form.update {
            it.copy(
                isLoading = false,
                type = transaction.type,
                date = transaction.date,
                currencyCode = transaction.currencyCode,
                sourceId = transaction.sourceId,
                categoryId = transaction.categoryId,
                groupId = transaction.groupId,
            )
        }
    }

    fun onTitleChange(value: String) {
        title = value
        form.update { it.copy(error = null) }
    }

    fun onAmountChange(value: String) {
        amount = value
        form.update { it.copy(error = null) }
    }

    /** Clears the category because the lists are separate for each type. */
    fun onTypeChange(type: TransactionType) {
        form.update {
            if (it.type == type) it else it.copy(type = type, categoryId = null, error = null)
        }
    }

    fun onDateChange(date: LocalDate) {
        form.update { it.copy(date = date, error = null) }
    }

    fun onCurrencyChange(currencyCode: String) {
        form.update { it.copy(currencyCode = currencyCode, error = null) }
    }

    fun onSourceChange(source: Source) {
        form.update { it.copy(sourceId = source.id, error = null) }
    }

    fun onCategoryChange(category: Category) {
        form.update { it.copy(categoryId = category.id, error = null) }
    }

    /** [group] is null for no group. */
    fun onGroupChange(group: TransactionGroup?) {
        form.update { it.copy(groupId = group?.id) }
    }

    fun startNewGroup() {
        newGroupName = ""
        form.update { it.copy(isCreatingGroup = true, newGroupError = null) }
    }

    fun onNewGroupNameChange(value: String) {
        newGroupName = value
        form.update { it.copy(newGroupError = null) }
    }

    fun cancelNewGroup() {
        form.update { it.copy(isCreatingGroup = false, newGroupError = null) }
    }

    /** Adds the group and selects it for this transaction. */
    fun createGroup() {
        viewModelScope.launch {
            val name = newGroupName.trim()
            when (val result = addGroup(name)) {
                AddNameResult.ADDED -> {
                    val created = groups.first().first { it.name.equals(name, ignoreCase = true) }
                    form.update { it.copy(groupId = created.id, isCreatingGroup = false, newGroupError = null) }
                }
                else -> form.update { it.copy(newGroupError = result) }
            }
        }
    }

    fun save() {
        if (!startWork()) return

        val state = uiState.value
        viewModelScope.launch {
            val result = saveTransaction(
                id = transactionId,
                title = title,
                amountText = amount,
                currencyCode = state.selectedCurrency,
                source = state.selectedSource,
                category = state.selectedCategory,
                date = form.value.date,
                groupId = form.value.groupId,
            )
            form.update {
                it.copy(
                    isBusy = false,
                    isFinished = result == SaveTransactionResult.SAVED,
                    error = result.takeUnless { r -> r == SaveTransactionResult.SAVED },
                )
            }
        }
    }

    fun delete() {
        val id = transactionId ?: return
        if (!startWork()) return

        viewModelScope.launch {
            transactionRepository.deleteTransaction(id)
            form.update { it.copy(isBusy = false, isFinished = true) }
        }
    }

    /** Returns false if the form can't accept work now, which stops a double tap saving twice. */
    private fun startWork(): Boolean {
        val current = form.value
        if (current.isLoading || current.isBusy || current.isFinished) return false
        form.update { it.copy(isBusy = true, error = null) }
        return true
    }
}
