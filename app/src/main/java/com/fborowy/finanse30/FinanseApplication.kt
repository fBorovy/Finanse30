package com.fborowy.finanse30

import android.app.Application
import android.util.Log
import com.fborowy.finanse30.domain.usecase.KeepRatesUpToDateUseCase
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class FinanseApplication : Application() {

    @Inject
    lateinit var keepRatesUpToDate: KeepRatesUpToDateUseCase

    override fun onCreate() {
        super.onCreate()
        // Rates come in the background for as long as the app runs. Missing ones only mean amounts
        // aren't converted yet, so a failure here is logged rather than closing the app.
        val onFailure = CoroutineExceptionHandler { _, error -> Log.w(TAG, "Keeping exchange rates up to date failed", error) }
        CoroutineScope(SupervisorJob() + Dispatchers.Default + onFailure).launch { keepRatesUpToDate() }
    }

    private companion object {
        const val TAG = "FinanseApplication"
    }
}
