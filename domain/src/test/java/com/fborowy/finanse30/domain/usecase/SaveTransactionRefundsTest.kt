package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.RefundDraft
import com.fborowy.finanse30.domain.money.RefundProblem
import com.fborowy.finanse30.domain.money.RefundProblems
import com.fborowy.finanse30.domain.money.checkRefunds
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveTransactionRefundsTest {

    private class FakeTransactions : TransactionRepository {
        val stored = mutableMapOf<Long, Transaction>()
        var nextId = 100L
        override fun observeTransactions(range: DateRange): Flow<List<Transaction>> = emptyFlow()
        override fun observeAllTransactions(): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getTransaction(id: Long): Transaction? = stored[id]
        override suspend fun addTransaction(input: TransactionInput): Long = nextId++
        override suspend fun updateTransaction(id: Long, input: TransactionInput) {
            stored[id] = stored.getValue(id).copy(amountMinor = input.amountMinor, currencyCode = input.currencyCode)
        }
        override suspend fun deleteTransaction(id: Long) = Unit
        override suspend fun deleteTransactions(ids: Collection<Long>) = Unit
    }

    private class FakeRefunds : RefundRepository {
        val links = mutableListOf<RefundLink>()
        override fun observeLinks(range: DateRange): Flow<List<RefundLink>> = emptyFlow()
        override suspend fun getAllLinks(): List<RefundLink> = links.toList()
        override suspend fun getLinksOfIncome(incomeId: Long): List<RefundLink> = links.filter { it.incomeId == incomeId }
        override suspend fun setLinksOfIncome(incomeId: Long, links: List<RefundLink>) {
            this.links.removeAll { it.incomeId == incomeId }
            this.links.addAll(links)
        }
    }

    private val source = Source(id = 1, name = "Gotówka", isInvestment = false)
    private val salary = Category(id = 2, name = "Wynagrodzenie", type = TransactionType.INCOME)
    private val shopping = Category(id = 3, name = "Prezenty", type = TransactionType.EXPENSE)
    private val date = LocalDate.of(2026, 12, 2)

    private val present = expense(id = 1, amountMinor = 20000)
    private val subscription = expense(id = 2, amountMinor = 6000)
    private val transactions = FakeTransactions().apply {
        stored[present.id] = present
        stored[subscription.id] = subscription
    }
    private val refunds = FakeRefunds()
    private val save = SaveTransactionUseCase(transactions, refunds)

    private suspend fun saveIncome(id: Long?, amount: String, vararg paybacks: RefundInput, currency: String = "PLN") =
        save(id, "Od mamy", amount, currency, source, salary, date, null, paybacks.toList())

    @Test
    fun `a new income is saved with its paybacks`() = runBlocking {
        val result = saveIncome(null, "250", RefundInput(present.id, "200"))

        assertEquals(SaveTransactionResult.SAVED, result)
        assertEquals(listOf(RefundLink(100, present.id, 20000)), refunds.links)
    }

    @Test
    fun `one income can pay back parts of several expenses`() = runBlocking {
        saveIncome(null, "50", RefundInput(subscription.id, "20"), RefundInput(present.id, "30"))

        assertEquals(
            listOf(RefundLink(100, subscription.id, 2000), RefundLink(100, present.id, 3000)),
            refunds.links,
        )
    }

    @Test
    fun `paybacks that don't add up are reported and nothing is saved`() = runBlocking {
        refunds.links += RefundLink(incomeId = 50, expenseId = subscription.id, amountMinor = 5000)

        // Only 10 zł of the subscription is left after another friend's share.
        assertEquals(SaveTransactionResult.INVALID_REFUNDS, saveIncome(null, "50", RefundInput(subscription.id, "20")))
        // More than the income.
        assertEquals(SaveTransactionResult.INVALID_REFUNDS, saveIncome(null, "50", RefundInput(present.id, "60")))
        assertEquals(listOf(RefundLink(50, subscription.id, 5000)), refunds.links)
    }

    @Test
    fun `editing an income replaces its paybacks and doesn't count its own old ones`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = subscription.id, amountMinor = 6000)
        transactions.stored[7] = income(id = 7, amountMinor = 6000)

        val result = saveIncome(7, "60", RefundInput(subscription.id, "60"))

        assertEquals(SaveTransactionResult.SAVED, result)
        assertEquals(listOf(RefundLink(7, subscription.id, 6000)), refunds.links)
    }

    @Test
    fun `a paid back expense can't drop below what was paid back or change currency or type`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 15000)

        assertEquals(
            SaveTransactionResult.AMOUNT_BELOW_PAID_BACK,
            save(present.id, "Prezent", "100", "PLN", source, shopping, date, null),
        )
        assertEquals(
            SaveTransactionResult.PAID_BACK_EXPENSE_CHANGED,
            save(present.id, "Prezent", "200", "EUR", source, shopping, date, null),
        )
        assertEquals(
            SaveTransactionResult.PAID_BACK_EXPENSE_CHANGED,
            save(present.id, "Prezent", "200", "PLN", source, salary, date, null),
        )
        assertEquals(SaveTransactionResult.SAVED, save(present.id, "Prezent", "150", "PLN", source, shopping, date, null))
        assertEquals(listOf(RefundLink(7, present.id, 15000)), refunds.links)
    }

    @Test
    fun `an income saved as an expense loses its paybacks`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 15000)
        transactions.stored[7] = income(id = 7, amountMinor = 15000)

        save(7, "Zwrot", "150", "PLN", source, shopping, date, null)

        assertEquals(emptyList<RefundLink>(), refunds.links)
    }

    @Test
    fun `checking reports each expense's problem and whether the sum exceeds the income`() {
        val euroTrip = expense(id = 3, amountMinor = 10000).copy(currencyCode = "EUR")
        val problems = checkRefunds(
            incomeAmountMinor = 5000,
            incomeCurrencyCode = "PLN",
            drafts = listOf(
                RefundDraft(subscription, 7000),
                RefundDraft(present, null),
                RefundDraft(euroTrip, 1000),
            ),
            otherLinks = emptyList(),
        )

        assertEquals(
            mapOf(
                subscription.id to RefundProblem.MORE_THAN_LEFT,
                present.id to RefundProblem.INVALID_AMOUNT,
                euroTrip.id to RefundProblem.OTHER_CURRENCY,
            ),
            problems.byExpenseId,
        )
        assertEquals(true, problems.moreThanIncome)
        assertEquals(
            RefundProblems.NONE,
            checkRefunds(5000, "PLN", listOf(RefundDraft(subscription, 5000)), emptyList()),
        )
    }

    private fun expense(id: Long, amountMinor: Long) = transaction(id, amountMinor, TransactionType.EXPENSE)

    private fun income(id: Long, amountMinor: Long) = transaction(id, amountMinor, TransactionType.INCOME)

    private fun transaction(id: Long, amountMinor: Long, type: TransactionType) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "PLN",
        date = LocalDate.of(2026, 11, 20),
        sourceId = 1,
        sourceName = "Gotówka",
        categoryId = if (type == TransactionType.EXPENSE) 3 else 2,
        categoryName = "",
        groupId = null,
        groupName = null,
    )
}
