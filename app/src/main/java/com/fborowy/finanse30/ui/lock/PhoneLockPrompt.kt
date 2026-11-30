package com.fborowy.finanse30.ui.lock

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.fborowy.finanse30.R

/** Fingerprint or face, with the phone's PIN, pattern or password as the fallback. */
private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/** Asks for the phone's lock with Android's own prompt. */
class PhoneLockPrompt internal constructor(
    private val activity: FragmentActivity,
    private val title: String,
) {
    /** Whether the phone has a screen lock the prompt can ask for. */
    val isAvailable: Boolean
        get() = BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    /** Calls [onSuccess] once the user proves it's them; cancelling or failing does nothing. */
    fun show(onSuccess: () -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }
}

@Composable
fun rememberPhoneLockPrompt(): PhoneLockPrompt {
    val activity = LocalContext.current.findFragmentActivity()
    val title = stringResource(R.string.lock_prompt_title)
    return remember(activity, title) { PhoneLockPrompt(activity, title) }
}

internal tailrec fun Context.findFragmentActivity(): FragmentActivity = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> error("The phone's lock prompt needs a FragmentActivity")
}
