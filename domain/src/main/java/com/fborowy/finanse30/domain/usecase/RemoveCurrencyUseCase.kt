package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

enum class RemoveCurrencyResult { REMOVED, DEFAULT_CURRENCY, PREFERRED_CURRENCY, IN_USE }

/** Removes a currency from the user's list. The default one, the preferred one and any in use stay. */
class RemoveCurrencyUseCase @Inject constructor(
    private val repository: CurrencyRepository,
) {
    suspend operator fun invoke(code: String): RemoveCurrencyResult = when {
        code == DEFAULT_CURRENCY_CODE -> RemoveCurrencyResult.DEFAULT_CURRENCY
        code == repository.observePreferredCurrencyCode().first() -> RemoveCurrencyResult.PREFERRED_CURRENCY
        repository.isCurrencyUsed(code) -> RemoveCurrencyResult.IN_USE
        else -> {
            repository.removeCurrency(code)
            RemoveCurrencyResult.REMOVED
        }
    }
}
