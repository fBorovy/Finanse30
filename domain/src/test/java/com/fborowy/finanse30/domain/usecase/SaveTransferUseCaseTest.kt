package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.repository.TransferRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveTransferUseCaseTest {

    private class FakeTransfers : TransferRepository {
        val added = mutableListOf<TransferInput>()
        val updated = mutableListOf<Pair<Long, TransferInput>>()
        override fun observeTransfers(range: DateRange): Flow<List<Transfer>> = emptyFlow()
        override fun observeAllTransfers(): Flow<List<Transfer>> = emptyFlow()
        override suspend fun getTransfer(id: Long): Transfer? = null
        override suspend fun addTransfer(input: TransferInput) {
            added.add(input)
        }
        override suspend fun updateTransfer(id: Long, input: TransferInput) {
            updated.add(id to input)
        }
        override suspend fun deleteTransfer(id: Long) = Unit
    }

    private val bank = Account(id = 1, name = "mBank", isInvestment = false)
    private val broker = Account(id = 2, name = "XTB", isInvestment = true)
    private val date = LocalDate.of(2026, 11, 14)
    private val repository = FakeTransfers()
    private val save = SaveTransferUseCase(repository)

    @Test
    fun `a transfer in one currency receives the amount sent and a blank title is no title`() = runBlocking {
        val result = save(null, "  ", "1 000", "PLN", null, "", bank, broker, date, null)

        assertEquals(emptySet<TransferProblem>(), result)
        assertEquals(
            listOf(TransferInput(null, date, 1, 100000, "PLN", 2, 100000, "PLN")),
            repository.added,
        )
    }

    @Test
    fun `choosing the same currency to receive ignores the received amount`() = runBlocking {
        save(null, "Deposit", "50", "PLN", "PLN", "999", bank, broker, date, null)

        assertEquals(5000L, repository.added.single().receivedAmountMinor)
        assertEquals("Deposit", repository.added.single().title)
    }

    @Test
    fun `a transfer into another currency keeps both amounts and its group`() = runBlocking {
        val result = save(7, " Deposit to XTB ", "4 000", "PLN", "EUR", "925,40", bank, broker, date, groupId = 3)

        assertEquals(emptySet<TransferProblem>(), result)
        assertEquals(
            listOf(7L to TransferInput("Deposit to XTB", date, 1, 400000, "PLN", 2, 92540, "EUR", groupId = 3)),
            repository.updated,
        )
        assertTrue(repository.added.isEmpty())
    }

    @Test
    fun `a transfer to the same account in another currency is a currency exchange`() = runBlocking {
        val result = save(null, "", "100", "PLN", "EUR", "23,40", bank, bank, date, null)

        assertEquals(emptySet<TransferProblem>(), result)
        assertEquals(
            listOf(TransferInput(null, date, 1, 10000, "PLN", 1, 2340, "EUR")),
            repository.added,
        )
    }

    @Test
    fun `a transfer to the same account in the same currency is refused`() = runBlocking {
        assertEquals(setOf(TransferProblem.SAME_ACCOUNT), save(null, "", "10", "PLN", "PLN", "", bank, bank, date, null))
        assertTrue(repository.added.isEmpty())
    }

    @Test
    fun `an incomplete transfer is reported and not stored`() = runBlocking {
        assertEquals(setOf(TransferProblem.INVALID_AMOUNT), save(null, "", "0", "PLN", null, "", bank, broker, date, null))
        assertEquals(setOf(TransferProblem.MISSING_CURRENCY), save(null, "", "10", null, null, "", bank, broker, date, null))
        assertEquals(setOf(TransferProblem.MISSING_FROM_ACCOUNT), save(null, "", "10", "PLN", null, "", null, broker, date, null))
        assertEquals(setOf(TransferProblem.MISSING_TO_ACCOUNT), save(null, "", "10", "PLN", null, "", bank, null, date, null))
        assertEquals(setOf(TransferProblem.SAME_ACCOUNT), save(null, "", "10", "PLN", null, "", bank, bank, date, null))
        assertEquals(
            setOf(TransferProblem.INVALID_RECEIVED_AMOUNT),
            save(null, "", "10", "PLN", "EUR", "", bank, broker, date, null),
        )
        assertTrue(repository.added.isEmpty())
        assertTrue(repository.updated.isEmpty())
    }

    @Test
    fun `every problem of a transfer is reported at once`() = runBlocking {
        assertEquals(
            setOf(
                TransferProblem.INVALID_AMOUNT,
                TransferProblem.MISSING_CURRENCY,
                TransferProblem.MISSING_FROM_ACCOUNT,
                TransferProblem.MISSING_TO_ACCOUNT,
            ),
            save(null, "", "", null, null, "", null, null, date, null),
        )
        assertEquals(
            setOf(TransferProblem.INVALID_AMOUNT, TransferProblem.INVALID_RECEIVED_AMOUNT),
            save(null, "", "", "PLN", "EUR", "", bank, bank, date, null),
        )
        assertTrue(repository.added.isEmpty())
    }
}
