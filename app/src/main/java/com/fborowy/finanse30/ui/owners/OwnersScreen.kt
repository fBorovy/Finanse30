package com.fborowy.finanse30.ui.owners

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
import com.fborowy.finanse30.domain.repository.OwnerNameRepository
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddOwnerNameUseCase
import com.fborowy.finanse30.domain.usecase.RenameOwnerNameUseCase
import com.fborowy.finanse30.ui.components.BackTopBar
import com.fborowy.finanse30.ui.components.NameDialog
import com.fborowy.finanse30.ui.components.NameDialogs
import com.fborowy.finanse30.ui.components.NameEditor
import com.fborowy.finanse30.ui.components.NameListContent
import com.fborowy.finanse30.ui.components.NamedItem
import com.fborowy.finanse30.ui.components.NamedItemOperations
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class OwnersUiState(
    val items: List<NamedItem> = emptyList(),
    val error: AddNameResult? = null,
    val dialog: NameDialog? = null,
)

/** The names the user's accounts are held in, which imports recognise as the other account. */
@HiltViewModel
class OwnersViewModel @Inject constructor(
    private val repository: OwnerNameRepository,
    private val addOwnerName: AddOwnerNameUseCase,
    private val renameOwnerName: RenameOwnerNameUseCase,
) : ViewModel() {

    private val error = MutableStateFlow<AddNameResult?>(null)

    var newName by mutableStateOf("")
        private set

    val editor = NameEditor(
        scope = viewModelScope,
        items = { uiState.value.items },
        operations = object : NamedItemOperations {
            override suspend fun rename(id: Long, name: String) = renameOwnerName(id, name)

            // Nothing refers to a name, so it's deleted outright, and merging just drops the duplicate.
            override suspend fun countUses(id: Long) = 0
            override suspend fun delete(id: Long, replacementId: Long?) = repository.deleteOwnerName(id)
        },
    )

    val uiState: StateFlow<OwnersUiState> = combine(
        repository.observeOwnerNames(),
        error,
        editor.dialog,
    ) { names, error, dialog ->
        OwnersUiState(items = names.map { NamedItem(it.id, it.name) }, error = error, dialog = dialog)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OwnersUiState())

    fun onNewNameChange(value: String) {
        newName = value
        error.value = null
    }

    fun add() {
        viewModelScope.launch {
            val result = addOwnerName(newName)
            if (result == AddNameResult.ADDED) newName = ""
            error.value = result.takeUnless { it == AddNameResult.ADDED }
        }
    }
}

@Composable
fun OwnersScreen(
    onBack: () -> Unit,
    viewModel: OwnersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    NameDialogs(state.dialog, viewModel.editor)

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.owners_title), onBack) },
    ) { padding ->
        NameListContent(
            items = state.items,
            newName = viewModel.newName,
            newNameLabel = stringResource(R.string.owners_new),
            error = state.error,
            hint = stringResource(R.string.owners_hint),
            onNewNameChange = viewModel::onNewNameChange,
            onAdd = viewModel::add,
            onItemClick = viewModel.editor::open,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(16.dp),
        )
    }
}
