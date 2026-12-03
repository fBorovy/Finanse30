package com.fborowy.finanse30.ui.profiles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.statement.TableProfile
import com.fborowy.finanse30.ui.components.readableWidth
import com.fborowy.finanse30.ui.components.BackTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProfileDialog {
    val profile: TableProfile

    data class Edit(override val profile: TableProfile, val isBlankError: Boolean = false) : ProfileDialog

    data class ConfirmDelete(override val profile: TableProfile) : ProfileDialog
}

data class ProfilesUiState(
    val profiles: List<TableProfile> = emptyList(),
    val dialog: ProfileDialog? = null,
)

/** The bank profiles the user saved by matching columns. Built-in ones aren't listed. */
@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val repository: ImportRepository,
) : ViewModel() {

    private val dialog = MutableStateFlow<ProfileDialog?>(null)

    var editedName by mutableStateOf("")
        private set

    val uiState: StateFlow<ProfilesUiState> = combine(
        repository.observeSavedProfiles(),
        dialog,
    ) { profiles, dialog ->
        ProfilesUiState(profiles = profiles, dialog = dialog)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun open(profile: TableProfile) {
        editedName = profile.bankName
        dialog.value = ProfileDialog.Edit(profile)
    }

    fun onNameChange(value: String) {
        editedName = value
        (dialog.value as? ProfileDialog.Edit)?.let { dialog.value = it.copy(isBlankError = false) }
    }

    fun save() {
        val edit = dialog.value as? ProfileDialog.Edit ?: return
        val name = editedName.trim()
        if (name.isEmpty()) {
            dialog.value = edit.copy(isBlankError = true)
            return
        }
        dialog.value = null
        viewModelScope.launch { repository.renameProfile(edit.profile.id, name) }
    }

    fun startDelete() {
        dialog.value = dialog.value?.let { ProfileDialog.ConfirmDelete(it.profile) }
    }

    fun confirmDelete() {
        val delete = dialog.value as? ProfileDialog.ConfirmDelete ?: return
        dialog.value = null
        viewModelScope.launch { repository.deleteProfile(delete.profile.id) }
    }

    fun dismiss() {
        dialog.value = null
    }
}

@Composable
fun ProfilesScreen(
    onBack: () -> Unit,
    viewModel: ProfilesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    when (val dialog = state.dialog) {
        null -> Unit
        is ProfileDialog.Edit -> EditProfileDialog(dialog, viewModel)
        is ProfileDialog.ConfirmDelete -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = { Text(stringResource(R.string.profile_delete_title, dialog.profile.bankName)) },
            text = { Text(stringResource(R.string.profile_delete_message)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.profiles_title), onBack) },
    ) { padding ->
        if (state.profiles.isEmpty()) {
            Text(
                text = stringResource(R.string.profiles_empty),
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().readableWidth(), contentPadding = padding) {
                items(state.profiles, key = { it.id }) { profile ->
                    ListItem(
                        headlineContent = { Text(profile.bankName) },
                        // The columns the file has, so that two profiles of one bank can be told apart.
                        supportingContent = {
                            Text(
                                text = profile.header.orEmpty().filter { it.isNotBlank() }.joinToString(" · "),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.action_edit),
                            )
                        },
                        modifier = Modifier.clickable { viewModel.open(profile) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditProfileDialog(dialog: ProfileDialog.Edit, viewModel: ProfilesViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::dismiss,
        title = { Text(stringResource(R.string.name_edit_title)) },
        text = {
            OutlinedTextField(
                value = viewModel.editedName,
                onValueChange = viewModel::onNameChange,
                singleLine = true,
                label = { Text(stringResource(R.string.profile_bank_name)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                isError = dialog.isBlankError,
                supportingText = if (dialog.isBlankError) {
                    { Text(stringResource(R.string.error_name_blank)) }
                } else {
                    null
                },
            )
        },
        confirmButton = {
            TextButton(onClick = viewModel::save) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = viewModel::startDelete) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}
