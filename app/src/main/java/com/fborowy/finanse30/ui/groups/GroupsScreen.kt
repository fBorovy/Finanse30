package com.fborowy.finanse30.ui.groups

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
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddGroupUseCase
import com.fborowy.finanse30.domain.usecase.RenameGroupUseCase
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

data class GroupsUiState(
    val items: List<NamedItem> = emptyList(),
    val error: AddNameResult? = null,
    val dialog: NameDialog? = null,
)

@HiltViewModel
class GroupsViewModel @Inject constructor(
    private val repository: GroupRepository,
    private val addGroup: AddGroupUseCase,
    private val renameGroup: RenameGroupUseCase,
) : ViewModel() {

    private val error = MutableStateFlow<AddNameResult?>(null)

    var newName by mutableStateOf("")
        private set

    val editor = NameEditor(
        scope = viewModelScope,
        items = { uiState.value.items },
        operations = object : NamedItemOperations {
            override suspend fun rename(id: Long, name: String) = renameGroup(id, name)
            override suspend fun countUses(id: Long) = repository.countGroupUses(id)
            override suspend fun delete(id: Long, replacementId: Long?) = repository.deleteGroup(id, replacementId)
            override val canDeleteWithoutReplacement = true
        },
    )

    val uiState: StateFlow<GroupsUiState> = combine(
        repository.observeGroups(),
        error,
        editor.dialog,
    ) { groups, error, dialog ->
        GroupsUiState(items = groups.map { NamedItem(it.id, it.name) }, error = error, dialog = dialog)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupsUiState())

    fun onNewNameChange(value: String) {
        newName = value
        error.value = null
    }

    fun add() {
        viewModelScope.launch {
            val result = addGroup(newName)
            if (result == AddNameResult.ADDED) newName = ""
            error.value = result.takeUnless { it == AddNameResult.ADDED }
        }
    }
}

@Composable
fun GroupsScreen(
    onBack: () -> Unit,
    viewModel: GroupsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    NameDialogs(state.dialog, viewModel.editor)

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.groups_title), onBack) },
    ) { padding ->
        NameListContent(
            items = state.items,
            newName = viewModel.newName,
            newNameLabel = stringResource(R.string.groups_new),
            error = state.error,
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
