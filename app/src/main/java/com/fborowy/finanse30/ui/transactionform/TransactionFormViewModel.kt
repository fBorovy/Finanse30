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
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.usecase.AddCategoryUseCase
import com.fborowy.finanse30.domain.usecase.AddGroupUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddSourceUseCase
import com.fborowy.finanse30.domain.usecase.SaveTransactionResult
import com.fborowy.finanse30.domain.usecase.SaveTransactionUseCase
import com.fborowy.finanse30.domain.usecase.SaveTransferResult
import com.fborowy.finanse30.domain.usecase.SaveTransferUseCase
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The navigation argument holding the transaction to edit. Absent when adding a new one. */
const val TRANSACTION_ID_ARG = "transactionId"

/** The navigation argument holding the transfer to edit. */
const val TRANSFER_ID_ARG = "transferId"

/** What the form creates or edits. */
enum class FormKind(val transactionType: TransactionType?) {
    EXPENSE(TransactionType.EXPENSE),
    INCOME(TransactionType.INCOME),
    TRANSFER(null),
}

/** A dropdown on the form whose last item adds a new entry to its list. */
enum class NewItem { GROUP, CATEGORY, SOURCE, TO_SOURCE }

data class TransactionFormUiState(
    val isEditing: Boolean = false,
    val isLoading: Boolean = false,
    val kind: FormKind = FormKind.EXPENSE,
    val date: LocalDate = LocalDate.now(),
    val currencies: List<String> = emptyList(),
    val selectedCurrency: String? = null,
    val sources: List<Source> = emptyList(),
    /** The transaction's source, or where a transfer comes from. */
    val selectedSource: Source? = null,
    val selectedToSource: Source? = null,
    val selectedReceivedCurrency: String? = null,
    val categories: List<Category> = emptyList(),
    val selectedCategory: Category? = null,
    val groups: List<TransactionGroup> = emptyList(),
    val selectedGroup: TransactionGroup? = null,
    /** The dropdown whose "new" item was picked, while its name is asked for. */
    val creating: NewItem? = null,
    val newItemError: AddNameResult? = null,
    val error: SaveTransactionResult? = null,
    val transferError: SaveTransferResult? = null,
    val isFinished: Boolean = false,
) {
    /** An entry can't change between a transaction and a transfer once it exists. */
    val isKindLocked: Boolean get() = isEditing

    val showsReceivedAmount: Boolean get() = selectedReceivedCurrency != selectedCurrency
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sourceRepository: SourceRepository,
    private val categoryRepository: CategoryRepository,
    currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
    groupRepository: GroupRepository,
    private val saveTransaction: SaveTransactionUseCase,
    private val saveTransfer: SaveTransferUseCase,
    private val addGroup: AddGroupUseCase,
    private val addCategory: AddCategoryUseCase,
    private val addSource: AddSourceUseCase,
) : ViewModel() {

    private data class Form(
        val isLoading: Boolean,
        val kind: FormKind = FormKind.EXPENSE,
        val date: LocalDate = LocalDate.now(),
        val currencyCode: String? = null,
        val sourceId: Long? = null,
        val categoryId: Long? = null,
        // Kept so that editing a transaction doesn't take it out of its group.
        val groupId: Long? = null,
        val toSourceId: Long? = null,
        // Null means the same as the currency sent.
        val receivedCurrencyCode: String? = null,
        val creating: NewItem? = null,
        val newItemError: AddNameResult? = null,
        val error: SaveTransactionResult? = null,
        val transferError: SaveTransferResult? = null,
        val isBusy: Boolean = false,
        val isFinished: Boolean = false,
    )

    private val transactionId: Long? = savedStateHandle[TRANSACTION_ID_ARG]
    private val transferId: Long? = savedStateHandle[TRANSFER_ID_ARG]
    private val isEditing = transactionId != null || transferId != null

    private val form = MutableStateFlow(Form(isLoading = isEditing))

    var title by mutableStateOf("")
        private set

    var amount by mutableStateOf("")
        private set

    var receivedAmount by mutableStateOf("")
        private set

    var newItemName by mutableStateOf("")
        private set

    private val groups = groupRepository.observeGroups()

    private val categories = form
        .map { it.kind.transactionType }
        .distinctUntilChanged()
        .flatMapLatest { type -> type?.let(categoryRepository::observeCategories) ?: flowOf(emptyList()) }

    val uiState: StateFlow<TransactionFormUiState> = combine(
        form,
        sourceRepository.observeSources(),
        categories,
        currencyRepository.observeCurrencyCodes(),
        groups,
    ) { form, sources, categories, currencies, groups ->
        // The two type flows can briefly disagree after a switch, so keep only matching rows.
        val matchingCategories = categories.filter { it.type == form.kind.transactionType }
        // The list starts with the default currency, so a new entry preselects it.
        val selectedCurrency = currencies.firstOrNull { it == form.currencyCode } ?: currencies.firstOrNull()
        TransactionFormUiState(
            isEditing = isEditing,
            isLoading = form.isLoading,
            kind = form.kind,
            date = form.date,
            currencies = currencies,
            selectedCurrency = selectedCurrency,
            sources = sources,
            // Preselected so that a user with one source doesn't have to choose it.
            selectedSource = sources.firstOrNull { it.id == form.sourceId } ?: sources.firstOrNull(),
            selectedToSource = sources.firstOrNull { it.id == form.toSourceId },
            selectedReceivedCurrency = currencies.firstOrNull { it == form.receivedCurrencyCode }
                ?: selectedCurrency,
            categories = matchingCategories,
            selectedCategory = matchingCategories.firstOrNull { it.id == form.categoryId },
            groups = groups,
            selectedGroup = groups.firstOrNull { it.id == form.groupId },
            creating = form.creating,
            newItemError = form.newItemError,
            error = form.error,
            transferError = form.transferError,
            isFinished = form.isFinished,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TransactionFormUiState(isEditing = isEditing, isLoading = isEditing),
    )

    init {
        when {
            transactionId != null -> viewModelScope.launch { loadTransaction(transactionId) }
            transferId != null -> viewModelScope.launch { loadTransfer(transferId) }
        }
    }

    private suspend fun loadTransaction(id: Long) {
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
                kind = if (transaction.type == TransactionType.INCOME) FormKind.INCOME else FormKind.EXPENSE,
                date = transaction.date,
                currencyCode = transaction.currencyCode,
                sourceId = transaction.sourceId,
                categoryId = transaction.categoryId,
                groupId = transaction.groupId,
            )
        }
    }

    private suspend fun loadTransfer(id: Long) {
        val transfer = transferRepository.getTransfer(id)
        if (transfer == null) {
            form.update { it.copy(isLoading = false, isFinished = true) }
            return
        }
        title = transfer.title.orEmpty()
        amount = formatAmount(transfer.sentAmountMinor)
        receivedAmount = formatAmount(transfer.receivedAmountMinor)
        form.update {
            it.copy(
                isLoading = false,
                kind = FormKind.TRANSFER,
                date = transfer.date,
                currencyCode = transfer.sentCurrencyCode,
                sourceId = transfer.fromSourceId,
                toSourceId = transfer.toSourceId,
                receivedCurrencyCode = transfer.receivedCurrencyCode,
            )
        }
    }

    fun onTitleChange(value: String) {
        title = value
        clearErrors()
    }

    fun onAmountChange(value: String) {
        amount = value
        clearErrors()
    }

    fun onReceivedAmountChange(value: String) {
        receivedAmount = value
        clearErrors()
    }

    /** Clears the category because the lists are separate for each type. */
    fun onKindChange(kind: FormKind) {
        if (isEditing) return
        form.update {
            if (it.kind == kind) it else it.copy(kind = kind, categoryId = null, error = null, transferError = null)
        }
    }

    fun onDateChange(date: LocalDate) {
        form.update { it.copy(date = date, error = null, transferError = null) }
    }

    fun onCurrencyChange(currencyCode: String) {
        form.update { it.copy(currencyCode = currencyCode, error = null, transferError = null) }
    }

    fun onReceivedCurrencyChange(currencyCode: String) {
        form.update { it.copy(receivedCurrencyCode = currencyCode, transferError = null) }
    }

    fun onSourceChange(source: Source) {
        form.update { it.copy(sourceId = source.id, error = null, transferError = null) }
    }

    fun onToSourceChange(source: Source) {
        form.update { it.copy(toSourceId = source.id, transferError = null) }
    }

    fun onCategoryChange(category: Category) {
        form.update { it.copy(categoryId = category.id, error = null) }
    }

    /** [group] is null for no group. */
    fun onGroupChange(group: TransactionGroup?) {
        form.update { it.copy(groupId = group?.id) }
    }

    /** Asks for the name of a new item for [item]'s dropdown. */
    fun startNewItem(item: NewItem) {
        newItemName = ""
        form.update { it.copy(creating = item, newItemError = null) }
    }

    fun onNewItemNameChange(value: String) {
        newItemName = value
        form.update { it.copy(newItemError = null) }
    }

    fun cancelNewItem() {
        form.update { it.copy(creating = null, newItemError = null) }
    }

    /** Adds the item and picks it in the dropdown it was asked for from. */
    fun createNewItem() {
        val item = form.value.creating ?: return
        val type = form.value.kind.transactionType
        viewModelScope.launch {
            val name = newItemName.trim()
            val result = when (item) {
                NewItem.GROUP -> addGroup(name)
                NewItem.CATEGORY -> addCategory(name, type ?: return@launch)
                NewItem.SOURCE, NewItem.TO_SOURCE -> addSource(name)
            }
            if (result != AddNameResult.ADDED) {
                form.update { it.copy(newItemError = result) }
                return@launch
            }
            val id = when (item) {
                NewItem.GROUP -> groups.first().first { it.name.equals(name, ignoreCase = true) }.id
                NewItem.CATEGORY -> categoryRepository.observeCategories(type ?: return@launch).first()
                    .first { it.name.equals(name, ignoreCase = true) }.id
                NewItem.SOURCE, NewItem.TO_SOURCE -> sourceRepository.observeSources().first()
                    .first { it.name.equals(name, ignoreCase = true) }.id
            }
            form.update {
                val picked = when (item) {
                    NewItem.GROUP -> it.copy(groupId = id)
                    NewItem.CATEGORY -> it.copy(categoryId = id, error = null)
                    NewItem.SOURCE -> it.copy(sourceId = id, error = null, transferError = null)
                    NewItem.TO_SOURCE -> it.copy(toSourceId = id, transferError = null)
                }
                picked.copy(creating = null, newItemError = null)
            }
        }
    }

    fun save() {
        if (!startWork()) return

        val state = uiState.value
        viewModelScope.launch {
            if (state.kind == FormKind.TRANSFER) {
                val result = saveTransfer(
                    id = transferId,
                    title = title,
                    amountText = amount,
                    currencyCode = state.selectedCurrency,
                    receivedCurrencyCode = state.selectedReceivedCurrency,
                    receivedAmountText = receivedAmount,
                    from = state.selectedSource,
                    to = state.selectedToSource,
                    date = form.value.date,
                )
                finishWork(saved = result == SaveTransferResult.SAVED) {
                    it.copy(transferError = result.takeUnless { r -> r == SaveTransferResult.SAVED })
                }
            } else {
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
                finishWork(saved = result == SaveTransactionResult.SAVED) {
                    it.copy(error = result.takeUnless { r -> r == SaveTransactionResult.SAVED })
                }
            }
        }
    }

    fun delete() {
        if (!isEditing || !startWork()) return

        viewModelScope.launch {
            transactionId?.let { transactionRepository.deleteTransaction(it) }
            transferId?.let { transferRepository.deleteTransfer(it) }
            finishWork(saved = true) { it }
        }
    }

    private fun clearErrors() = form.update { it.copy(error = null, transferError = null) }

    /** Returns false if the form can't accept work now, which stops a double tap saving twice. */
    private fun startWork(): Boolean {
        val current = form.value
        if (current.isLoading || current.isBusy || current.isFinished) return false
        form.update { it.copy(isBusy = true, error = null, transferError = null) }
        return true
    }

    private fun finishWork(saved: Boolean, withError: (Form) -> Form) = form.update {
        withError(it.copy(isBusy = false, isFinished = saved))
    }
}
