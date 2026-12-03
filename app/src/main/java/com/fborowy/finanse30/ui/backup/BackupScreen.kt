package com.fborowy.finanse30.ui.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.R
import com.fborowy.finanse30.domain.model.RestoreResult
import com.fborowy.finanse30.domain.repository.BackupRepository
import com.fborowy.finanse30.ui.components.BackTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SaveResult { SAVED, FAILED }

enum class RestoreError { NOT_A_BACKUP, FROM_NEWER_VERSION, UNREADABLE }

data class BackupUiState(
    val isWorking: Boolean = false,
    val saveResult: SaveResult? = null,
    /** A backup the user picked, waiting for them to confirm it replaces all the data. */
    val pendingRestore: Uri? = null,
    val restoreError: RestoreError? = null,
)

/** Saves all the data to a file the user picks, or replaces it with one saved before. */
@HiltViewModel
class BackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: BackupRepository,
) : ViewModel() {

    private val state = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = state.asStateFlow()

    /** The name the file picker suggests, with the day it's saved, so copies sort by date. */
    fun suggestedFileName(): String = "finanse30-${LocalDate.now()}.db"

    fun save(uri: Uri) {
        state.value = BackupUiState(isWorking = true)
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    // "wt" truncates, so saving over an older copy leaves none of its end behind.
                    val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("No file at $uri")
                    output.use { repository.save(it) }
                }
                SaveResult.SAVED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Saving a backup failed", e)
                SaveResult.FAILED
            }
            state.value = BackupUiState(saveResult = result)
        }
    }

    fun chooseBackup(uri: Uri) {
        state.value = BackupUiState(pendingRestore = uri)
    }

    fun cancelRestore() {
        state.value = BackupUiState()
    }

    fun confirmRestore() {
        val uri = state.value.pendingRestore ?: return
        state.value = BackupUiState(isWorking = true)
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: error("No file at $uri")
                    input.use { repository.restore(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Reading a backup failed", e)
                null
            }
            when (result) {
                RestoreResult.RESTORED -> restartApp()
                RestoreResult.NOT_A_BACKUP -> state.value = BackupUiState(restoreError = RestoreError.NOT_A_BACKUP)
                RestoreResult.FROM_NEWER_VERSION -> state.value = BackupUiState(restoreError = RestoreError.FROM_NEWER_VERSION)
                null -> state.value = BackupUiState(restoreError = RestoreError.UNREADABLE)
            }
        }
    }

    /** The data the app had open is closed by now, so the app starts again on the restored data. */
    private fun restartApp() {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        context.startActivity(Intent.makeRestartActivityTask(launch?.component))
        Runtime.getRuntime().exit(0)
    }

    private companion object {
        const val TAG = "BackupViewModel"
    }
}

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) viewModel.save(uri)
    }
    // A backup's type depends on where it's kept, so any file can be picked; restoring checks it.
    val restoreFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.chooseBackup(uri)
    }

    if (state.pendingRestore != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelRestore,
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = { Text(stringResource(R.string.backup_restore_confirm_message)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmRestore) { Text(stringResource(R.string.backup_restore_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelRestore) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.backup_title), onBack) },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(stringResource(R.string.backup_explanation), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { saveTo.launch(viewModel.suggestedFileName()) }, enabled = !state.isWorking) {
                Text(stringResource(R.string.backup_save))
            }
            when (state.saveResult) {
                SaveResult.SAVED -> Text(stringResource(R.string.backup_saved), style = MaterialTheme.typography.bodySmall)
                SaveResult.FAILED -> ErrorText(stringResource(R.string.backup_save_failed))
                null -> Unit
            }
            OutlinedButton(onClick = { restoreFrom.launch(arrayOf("*/*")) }, enabled = !state.isWorking) {
                Text(stringResource(R.string.backup_restore))
            }
            when (state.restoreError) {
                RestoreError.NOT_A_BACKUP -> ErrorText(stringResource(R.string.backup_not_a_backup))
                RestoreError.FROM_NEWER_VERSION -> ErrorText(stringResource(R.string.backup_from_newer_version))
                RestoreError.UNREADABLE -> ErrorText(stringResource(R.string.backup_restore_failed))
                null -> Unit
            }
            Text(
                stringResource(R.string.backup_private_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
