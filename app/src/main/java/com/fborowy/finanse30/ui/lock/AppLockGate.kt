package com.fborowy.finanse30.ui.lock

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fborowy.finanse30.R

/**
 * Shows [content] only when the app lock is off or unlocked. The app stays composed under the lock
 * screen, so screens keep what was typed and where they were scrolled.
 */
@Composable
fun AppLockGate(
    viewModel: AppLockViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prompt = rememberPhoneLockPrompt()
    val activity = LocalContext.current.findFragmentActivity()

    // Back would otherwise leave screens the user can't see, so it puts the app away instead.
    BackHandler(enabled = state == AppLockUiState.Locked) { activity.moveTaskToBack(true) }

    // With the lock on, the recent-apps switcher shows a blank card instead of balances.
    // Screenshots inside the app still work.
    val isEnabled by viewModel.isEnabled.collectAsStateWithLifecycle()
    LaunchedEffect(isEnabled) { activity.setRecentsScreenshotEnabled(!isEnabled) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()

    LifecycleStartEffect(viewModel) {
        viewModel.returnTo(SystemClock.elapsedRealtime())
        onStopOrDispose { viewModel.leave(SystemClock.elapsedRealtime()) }
    }

    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(state, isResumed) {
        if (state == AppLockUiState.Locked && isResumed && viewModel.takePromptByItself()) unlockWith(prompt, viewModel)
    }

    Box(Modifier.fillMaxSize()) {
        // Hidden from TalkBack while locked, so it can't read out what the lock screen covers.
        if (state != AppLockUiState.Loading) {
            Box(if (state == AppLockUiState.Locked) Modifier.clearAndSetSemantics {} else Modifier) { content() }
        }
        when (state) {
            AppLockUiState.Unlocked -> Unit
            AppLockUiState.Loading -> Surface(Modifier.fillMaxSize()) {}
            AppLockUiState.Locked -> LockScreen(onUnlock = { unlockWith(prompt, viewModel) })
        }
    }
}

/** Without a screen lock on the phone there is nothing to ask for, so the app opens rather than trap the data. */
private fun unlockWith(prompt: PhoneLockPrompt, viewModel: AppLockViewModel) {
    if (prompt.isAvailable) prompt.show(onSuccess = viewModel::unlock) else viewModel.unlock()
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.lock_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text(stringResource(R.string.lock_unlock)) }
        }
    }
}
