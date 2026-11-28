package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.money.RateRequest
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepRatesUpToDateUseCaseTest {

    /** Counts what was fetched; requests of [failing] fail. */
    private class FakeRates(
        val fetched: MutableMap<String, DateRange> = mutableMapOf(),
        private val failing: (RateRequest) -> Boolean = { false },
    ) : ExchangeRateRepository {
        val asked = mutableListOf<RateRequest>()
        override fun observeRates(): Flow<List<ExchangeRate>> = emptyFlow()
        override suspend fun getFetchedRanges(): Map<String, DateRange> = fetched.toMap()
        override suspend fun fetchRates(request: RateRequest): Boolean {
            asked.add(request)
            if (failing(request)) return false
            val before = fetched[request.currencyCode]
            fetched[request.currencyCode] = DateRange(
                minOf(request.range.from, before?.from ?: request.range.from),
                maxOf(request.range.to, before?.to ?: request.range.to),
            )
            return true
        }
    }

    private object NoCurrencies : CurrencyRepository {
        override fun observeCurrencyCodes(): Flow<List<String>> = emptyFlow()
        override suspend fun addCurrency(code: String) = false
        override suspend fun isCurrencyUsed(code: String) = false
        override suspend fun removeCurrency(code: String) = Unit
        override fun observeFirstUseDates(): Flow<Map<String, LocalDate>> = emptyFlow()
        override fun observePreferredCurrencyCode(): Flow<String> = emptyFlow()
        override suspend fun setPreferredCurrencyCode(code: String) = Unit
    }

    private val today = LocalDate.of(2026, 11, 28)

    @Test
    fun `missing rates are fetched, and nothing more once they are there`() = runBlocking {
        val rates = FakeRates()
        val useCase = KeepRatesUpToDateUseCase(NoCurrencies, rates)
        val firstUses = mapOf("PLN" to LocalDate.of(2024, 1, 1), "EUR" to LocalDate.of(2025, 6, 1))

        assertTrue(useCase.fetchMissing(firstUses, "PLN", today))
        assertEquals(listOf("EUR", "EUR"), rates.asked.map { it.currencyCode })
        assertEquals(DateRange(LocalDate.of(2025, 5, 11), today.minusDays(1)), rates.fetched["EUR"])

        rates.asked.clear()
        assertTrue(useCase.fetchMissing(firstUses, "PLN", today))
        assertEquals(emptyList<RateRequest>(), rates.asked)
    }

    @Test
    fun `a currency stops at its failed request while the others go on`() = runBlocking {
        // The first of EUR's two requests fails, so its second, which would leave a gap, isn't sent.
        val rates = FakeRates(failing = { it.currencyCode == "EUR" })
        val useCase = KeepRatesUpToDateUseCase(NoCurrencies, rates)
        val firstUses = mapOf("EUR" to LocalDate.of(2025, 6, 1), "USD" to LocalDate.of(2026, 10, 1))

        assertFalse(useCase.fetchMissing(firstUses, "PLN", today))
        assertEquals(listOf("EUR", "USD"), rates.asked.map { it.currencyCode })
        assertEquals(setOf("USD"), rates.fetched.keys)
    }
}
