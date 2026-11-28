package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.money.rateRequests
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Keeps the NBP rates every entry needs on the device. It fetches what's missing at once, and again
 * whenever a currency's first entry or the preferred currency changes, such as after importing older
 * history or a first entry in a new currency. Rates that failed to come are tried again then, or the
 * next time the app starts.
 */
class KeepRatesUpToDateUseCase @Inject constructor(
    private val currencies: CurrencyRepository,
    private val rates: ExchangeRateRepository,
) {
    /** Runs until cancelled. */
    suspend operator fun invoke() {
        combine(currencies.observeFirstUseDates(), currencies.observePreferredCurrencyCode(), ::Pair)
            .distinctUntilChanged()
            .collectLatest { (firstUseDates, preferred) -> fetchMissing(firstUseDates, preferred, LocalDate.now()) }
    }

    /**
     * Fetches the rates missing on [today]. A currency whose request fails gets no more requests this
     * time, so its fetched days stay in one piece; the other currencies go on. Returns whether all came.
     */
    suspend fun fetchMissing(firstUseDates: Map<String, LocalDate>, preferredCurrencyCode: String, today: LocalDate): Boolean {
        val failed = mutableSetOf<String>()
        rateRequests(firstUseDates, preferredCurrencyCode, rates.getFetchedRanges(), today).forEach { request ->
            if (request.currencyCode !in failed && !rates.fetchRates(request)) failed.add(request.currencyCode)
        }
        return failed.isEmpty()
    }
}
