package com.fborowy.finanse30.ui.backup

import android.content.Context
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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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

data class BackupUiState(
    val isWorking: Boolean = false,
    val saveResult: SaveResult? = null,
)

/** Saves all the data to a file the user picks. */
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
                SaveResult.SAVED -> Text(
                    stringResource(R.string.backup_saved),
                    style = MaterialTheme.typography.bodySmall,
                )
                SaveResult.FAILED -> Text(
                    stringResource(R.string.backup_save_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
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
