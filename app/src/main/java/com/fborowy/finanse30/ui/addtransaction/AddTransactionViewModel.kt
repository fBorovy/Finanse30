package com.fborowy.finanse30.ui.addtransaction

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.usecase.AddTransactionResult
import com.fborowy.finanse30.domain.usecase.AddTransactionUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddTransactionUiState(
    val type: TransactionType = TransactionType.EXPENSE,
    val sources: List<Source> = emptyList(),
    val selectedSource: Source? = null,
    val categories: List<Category> = emptyList(),
    val selectedCategory: Category? = null,
    val error: AddTransactionResult? = null,
    val isSaved: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AddTransactionViewModel @Inject constructor(
    sourceRepository: SourceRepository,
    categoryRepository: CategoryRepository,
    private val addTransaction: AddTransactionUseCase,
) : ViewModel() {

    private data class Form(
        val type: TransactionType = TransactionType.EXPENSE,
        val sourceId: Long? = null,
        val categoryId: Long? = null,
        val error: AddTransactionResult? = null,
        val isSaving: Boolean = false,
        val isSaved: Boolean = false,
    )

    private val form = MutableStateFlow(Form())

    var amount by mutableStateOf("")
        private set

    private val categories = form
        .map { it.type }
        .distinctUntilChanged()
        .flatMapLatest { categoryRepository.observeCategories(it) }

    val uiState: StateFlow<AddTransactionUiState> = combine(
        form,
        sourceRepository.observeSources(),
        categories,
    ) { form, sources, categories ->
        AddTransactionUiState(
            type = form.type,
            sources = sources,
            // Preselected so that a user with one source doesn't have to choose it.
            selectedSource = sources.firstOrNull { it.id == form.sourceId } ?: sources.firstOrNull(),
            categories = categories,
            selectedCategory = categories.firstOrNull { it.id == form.categoryId },
            error = form.error,
            isSaved = form.isSaved,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddTransactionUiState())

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

    fun onSourceChange(source: Source) {
        form.update { it.copy(sourceId = source.id, error = null) }
    }

    fun onCategoryChange(category: Category) {
        form.update { it.copy(categoryId = category.id, error = null) }
    }

    fun save() {
        if (form.value.isSaving || form.value.isSaved) return
        form.update { it.copy(isSaving = true, error = null) }

        val state = uiState.value
        viewModelScope.launch {
            val result = addTransaction(
                amountText = amount,
                source = state.selectedSource,
                category = state.selectedCategory,
                date = LocalDate.now(),
            )
            form.update {
                it.copy(
                    isSaving = false,
                    isSaved = result == AddTransactionResult.ADDED,
                    error = result.takeUnless { r -> r == AddTransactionResult.ADDED },
                )
            }
        }
    }
}
