package com.fborowy.finanse30.ui.components

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.usecase.RenameResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** An account, category or group as shown on its list screen. */
data class NamedItem(val id: Long, val name: String)

/** What the list screens of accounts, categories and groups do when renaming and deleting. */
interface NamedItemOperations {
    suspend fun rename(id: Long, name: String): RenameResult
    suspend fun countUses(id: Long): Int
    suspend fun delete(id: Long, replacementId: Long?)

    /** Whether entries can be left without a replacement, as transactions can leave a group. */
    val canDeleteWithoutReplacement: Boolean get() = false

    /** Whether the item can be deleted together with its entries, as an account can. */
    val canDeleteWithEntries: Boolean get() = false

    /** Called when the user chooses to delete [item] with its entries, which the caller confirms first. */
    fun deleteWithEntries(item: NamedItem) = Unit

    /** With [canDeleteWithEntries], the question above the choices, given how many entries there are. */
    @get:PluralsRes
    val deleteOrMoveQuestion: Int get() = R.plurals.delete_or_move_entries

    /** With [canDeleteWithEntries], the choice that deletes the entries with the item. */
    @get:StringRes
    val deleteWithEntriesLabel: Int get() = R.string.delete_with_entries
}

/** The dialog open on a list screen, for the item tapped. */
sealed interface NameDialog {
    val item: NamedItem

    data class Edit(override val item: NamedItem, val isBlankError: Boolean = false) : NameDialog

    data class ConfirmMerge(override val item: NamedItem, val into: NamedItem) : NameDialog

    /**
     * [useCount] entries use the item. With none, deleting just needs confirming. Otherwise they
     * move to one of [options], or nowhere if [selectedId] is null, which only groups allow, or are
     * deleted with the item when [deletesEntries], which only accounts allow.
     */
    data class ConfirmDelete(
        override val item: NamedItem,
        val useCount: Int,
        val options: List<NamedItem> = emptyList(),
        val canChooseNone: Boolean = false,
        val selectedId: Long? = null,
        val canDeleteEntries: Boolean = false,
        val deletesEntries: Boolean = false,
        @PluralsRes val deleteOrMoveQuestion: Int = R.plurals.delete_or_move_entries,
        @StringRes val deleteWithEntriesLabel: Int = R.string.delete_with_entries,
    ) : NameDialog {
        val canConfirm: Boolean get() = useCount == 0 || selectedId != null || canChooseNone || deletesEntries
    }
}

/**
 * Renaming, merging and deleting on a list screen. Owned by its ViewModel; [items] gives the
 * items currently listed, which deleted entries can move to.
 */
class NameEditor(
    private val scope: CoroutineScope,
    private val items: () -> List<NamedItem>,
    private val operations: NamedItemOperations,
) {
    private val _dialog = MutableStateFlow<NameDialog?>(null)
    val dialog: StateFlow<NameDialog?> = _dialog.asStateFlow()

    var editedName by mutableStateOf("")
        private set

    fun open(item: NamedItem) {
        editedName = item.name
        _dialog.value = NameDialog.Edit(item)
    }

    fun onNameChange(value: String) {
        editedName = value
        (_dialog.value as? NameDialog.Edit)?.let { _dialog.value = it.copy(isBlankError = false) }
    }

    fun save() {
        val edit = _dialog.value as? NameDialog.Edit ?: return
        scope.launch {
            _dialog.value = when (val result = operations.rename(edit.item.id, editedName)) {
                RenameResult.Renamed -> null
                RenameResult.BlankName -> edit.copy(isBlankError = true)
                is RenameResult.NameTaken ->
                    NameDialog.ConfirmMerge(edit.item, NamedItem(result.existingId, result.existingName))
            }
        }
    }

    fun confirmMerge() {
        val merge = _dialog.value as? NameDialog.ConfirmMerge ?: return
        _dialog.value = null
        scope.launch { operations.delete(merge.item.id, replacementId = merge.into.id) }
    }

    fun startDelete() {
        val item = _dialog.value?.item ?: return
        scope.launch {
            val uses = operations.countUses(item.id)
            val options = items().filter { it.id != item.id }
            // With only places to move entries to, the first is chosen so that one tap is enough.
            // Deleting entries can't be undone, so with that choice nothing is chosen for the user.
            val preselects = !operations.canDeleteWithoutReplacement && !operations.canDeleteWithEntries
            _dialog.value = NameDialog.ConfirmDelete(
                item = item,
                useCount = uses,
                options = options,
                canChooseNone = operations.canDeleteWithoutReplacement,
                selectedId = if (preselects) options.firstOrNull()?.id else null,
                canDeleteEntries = operations.canDeleteWithEntries,
                deleteOrMoveQuestion = operations.deleteOrMoveQuestion,
                deleteWithEntriesLabel = operations.deleteWithEntriesLabel,
            )
        }
    }

    fun selectReplacement(id: Long?) {
        val delete = _dialog.value as? NameDialog.ConfirmDelete ?: return
        _dialog.value = delete.copy(selectedId = id, deletesEntries = false)
    }

    fun selectDeletingEntries() {
        val delete = _dialog.value as? NameDialog.ConfirmDelete ?: return
        _dialog.value = delete.copy(selectedId = null, deletesEntries = true)
    }

    fun confirmDelete() {
        val delete = _dialog.value as? NameDialog.ConfirmDelete ?: return
        if (!delete.canConfirm) return
        _dialog.value = null
        if (delete.deletesEntries && delete.useCount > 0) {
            operations.deleteWithEntries(delete.item)
            return
        }
        val replacementId = delete.selectedId.takeIf { delete.useCount > 0 }
        scope.launch { operations.delete(delete.item.id, replacementId) }
    }

    fun dismiss() {
        _dialog.value = null
    }
}

/** Shows [dialog], if any, with [editor]'s actions. */
@Composable
fun NameDialogs(dialog: NameDialog?, editor: NameEditor) {
    when (dialog) {
        null -> Unit
        is NameDialog.Edit -> EditNameDialog(dialog, editor)
        is NameDialog.ConfirmMerge -> AlertDialog(
            onDismissRequest = editor::dismiss,
            title = { Text(stringResource(R.string.merge_title)) },
            text = { Text(stringResource(R.string.merge_message, dialog.item.name, dialog.into.name)) },
            confirmButton = {
                TextButton(onClick = editor::confirmMerge) { Text(stringResource(R.string.action_merge)) }
            },
            dismissButton = {
                TextButton(onClick = editor::dismiss) { Text(stringResource(R.string.action_cancel)) }
            },
        )
        is NameDialog.ConfirmDelete -> ConfirmDeleteDialog(dialog, editor)
    }
}

@Composable
private fun EditNameDialog(dialog: NameDialog.Edit, editor: NameEditor) {
    AlertDialog(
        onDismissRequest = editor::dismiss,
        title = { Text(stringResource(R.string.name_edit_title)) },
        text = {
            OutlinedTextField(
                value = editor.editedName,
                onValueChange = editor::onNameChange,
                singleLine = true,
                label = { Text(stringResource(R.string.name_label)) },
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
            TextButton(onClick = editor::save) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = editor::startDelete) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = editor::dismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

@Composable
private fun ConfirmDeleteDialog(dialog: NameDialog.ConfirmDelete, editor: NameEditor) {
    AlertDialog(
        onDismissRequest = editor::dismiss,
        title = { Text(stringResource(R.string.delete_named_title, dialog.item.name)) },
        text = {
            when {
                dialog.useCount == 0 -> Text(stringResource(R.string.delete_unused_message))
                dialog.options.isEmpty() && !dialog.canChooseNone && !dialog.canDeleteEntries ->
                    Text(stringResource(R.string.delete_no_replacement))
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val question = if (dialog.canDeleteEntries) dialog.deleteOrMoveQuestion else R.plurals.delete_move_entries
                    Text(pluralStringResource(question, dialog.useCount, dialog.useCount))
                    val choices: List<Pair<Long?, String>> =
                        (if (dialog.canChooseNone) listOf(null to stringResource(R.string.group_move_out)) else emptyList()) +
                            dialog.options.map { it.id to it.name }
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        if (dialog.canDeleteEntries) {
                            item(key = "delete-entries") {
                                ReplacementRow(
                                    name = stringResource(dialog.deleteWithEntriesLabel),
                                    selected = dialog.deletesEntries,
                                    onSelect = editor::selectDeletingEntries,
                                )
                            }
                        }
                        items(choices, key = { it.first ?: -1L }) { (id, name) ->
                            ReplacementRow(
                                name = name,
                                selected = !dialog.deletesEntries && dialog.selectedId == id,
                                onSelect = { editor.selectReplacement(id) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = editor::confirmDelete, enabled = dialog.canConfirm) {
                Text(stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = editor::dismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun ReplacementRow(name: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(name, modifier = Modifier.padding(start = 12.dp))
    }
}
