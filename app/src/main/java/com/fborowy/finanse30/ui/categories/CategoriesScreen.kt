package com.fborowy.finanse30.ui.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.NameListContent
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
    val names: List<String> = emptyList(),
    val error: AddNameResult? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CategoriesViewModel @Inject constructor(
    repository: CategoryRepository,
    private val addCategory: AddCategoryUseCase,
) : ViewModel() {

    private val type = MutableStateFlow(TransactionType.EXPENSE)
    private val error = MutableStateFlow<AddNameResult?>(null)

    var newName by mutableStateOf("")
        private set

    val uiState: StateFlow<CategoriesUiState> = combine(
        type,
        type.flatMapLatest { repository.observeCategories(it) },
        error,
    ) { type, categories, error ->
        // The two type flows can briefly disagree after a switch, so keep only matching rows.
        CategoriesUiState(
            type = type,
            names = categories.filter { it.type == type }.map { it.name },
            error = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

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
                names = state.names,
                newName = viewModel.newName,
                newNameLabel = stringResource(R.string.categories_new),
                error = state.error,
                onNewNameChange = viewModel::onNewNameChange,
                onAdd = viewModel::add,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
