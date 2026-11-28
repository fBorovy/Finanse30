package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.repository.CurrencyRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoveCurrencyUseCaseTest {

    private class FakeCurrencies(
        vararg codes: String,
        private val used: Set<String> = emptySet(),
        private var preferred: String = "PLN",
    ) : CurrencyRepository {
        val codes = codes.toMutableList()
        override fun observeCurrencyCodes(): Flow<List<String>> = flow { emit(codes.toList()) }
        override suspend fun addCurrency(code: String): Boolean = codes.add(code)
        override suspend fun isCurrencyUsed(code: String): Boolean = code in used
        override suspend fun removeCurrency(code: String) {
            codes.remove(code)
        }
        override fun observeFirstUseDates(): Flow<Map<String, LocalDate>> = flowOf(emptyMap())
        override fun observePreferredCurrencyCode(): Flow<String> = flow { emit(preferred) }
        override suspend fun setPreferredCurrencyCode(code: String) {
            preferred = code
        }
    }

    @Test
    fun `an unused currency is removed`() = runBlocking {
        val repository = FakeCurrencies("PLN", "EUR")
        assertEquals(RemoveCurrencyResult.REMOVED, RemoveCurrencyUseCase(repository)("EUR"))
        assertEquals(listOf("PLN"), repository.codes)
    }

    @Test
    fun `a currency in use stays`() = runBlocking {
        val repository = FakeCurrencies("PLN", "EUR", used = setOf("EUR"))
        assertEquals(RemoveCurrencyResult.IN_USE, RemoveCurrencyUseCase(repository)("EUR"))
        assertEquals(listOf("PLN", "EUR"), repository.codes)
    }

    @Test
    fun `the default currency stays even when unused`() = runBlocking {
        val repository = FakeCurrencies("PLN")
        assertEquals(RemoveCurrencyResult.DEFAULT_CURRENCY, RemoveCurrencyUseCase(repository)("PLN"))
        assertEquals(listOf("PLN"), repository.codes)
    }

    @Test
    fun `the preferred currency stays even when unused`() = runBlocking {
        val repository = FakeCurrencies("PLN", "EUR", preferred = "EUR")
        assertEquals(RemoveCurrencyResult.PREFERRED_CURRENCY, RemoveCurrencyUseCase(repository)("EUR"))
        assertEquals(listOf("PLN", "EUR"), repository.codes)
    }
}
