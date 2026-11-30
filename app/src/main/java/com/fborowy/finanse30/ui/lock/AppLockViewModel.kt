package com.fborowy.finanse30.ui.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.lock.AppLockState
import com.fborowy.finanse30.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

sealed interface AppLockUiState {
    /** The setting isn't read yet, so nothing is shown in case the lock is on. */
    data object Loading : AppLockUiState

    data object Unlocked : AppLockUiState

    data object Locked : AppLockUiState
}

/** Whether the app is behind its lock, for the whole activity. */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val lock = AppLockState()
    private val isLocked = MutableStateFlow(lock.isLocked)

    /** Whether the lock is on, which also keeps the app's screen out of the recent-apps switcher. */
    val isEnabled: StateFlow<Boolean> = settingsRepository.observeAppLockEnabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val uiState: StateFlow<AppLockUiState> = combine(
        // With the lock off the app counts as unlocked, so turning the lock on doesn't lock it at once.
        settingsRepository.observeAppLockEnabled().onEach { enabled -> if (!enabled) unlock() },
        isLocked,
    ) { enabled, locked ->
        if (enabled && locked) AppLockUiState.Locked else AppLockUiState.Unlocked
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppLockUiState.Loading)

    // The prompt opens by itself once each time the app locks. Cancelling it leaves the lock screen
    // with its button; opening it again on every resume would bring it straight back.
    private var promptsByItself = true

    fun unlock() {
        lock.unlock()
        isLocked.value = lock.isLocked
    }

    /** [nowMillis] is the time since the phone started, which only moves forward. */
    fun leave(nowMillis: Long) = lock.leave(nowMillis)

    fun returnTo(nowMillis: Long) {
        val wasLocked = lock.isLocked
        lock.returnTo(nowMillis)
        if (lock.isLocked && !wasLocked) promptsByItself = true
        isLocked.value = lock.isLocked
    }

    /** Whether the prompt should open by itself now; true only once per lock. */
    fun takePromptByItself(): Boolean = promptsByItself.also { promptsByItself = false }
}
