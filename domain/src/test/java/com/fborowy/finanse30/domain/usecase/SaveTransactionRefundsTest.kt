package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.money.RateRequest
import com.fborowy.finanse30.domain.model.RefundConversion
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.RefundDraft
import com.fborowy.finanse30.domain.money.RefundProblem
import com.fborowy.finanse30.domain.money.RefundProblems
import com.fborowy.finanse30.domain.money.checkRefunds
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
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

    private class FakeRates(private val rates: List<ExchangeRate>) : ExchangeRateRepository {
        override fun observeRates(): Flow<List<ExchangeRate>> = flowOf(rates)
        override suspend fun getFetchedRanges(): Map<String, DateRange> = emptyMap()
        override suspend fun fetchRates(request: RateRequest): Boolean = false
    }

    private val account = Account(id = 1, name = "Gotówka", isInvestment = false)
    private val salary = Category(id = 2, name = "Wynagrodzenie", type = TransactionType.INCOME)
    private val shopping = Category(id = 3, name = "Prezenty", type = TransactionType.EXPENSE)
    private val date = LocalDate.of(2026, 12, 2)

    private val present = expense(id = 1, amountMinor = 20000)
    private val subscription = expense(id = 2, amountMinor = 6000)
    private val concertInEuro = expense(id = 3, amountMinor = 5000).copy(currencyCode = "EUR")
    private val transactions = FakeTransactions().apply {
        stored[present.id] = present
        stored[subscription.id] = subscription
        stored[concertInEuro.id] = concertInEuro
    }
    private val refunds = FakeRefunds()
    // Rates for the income's date come from the table of the day before.
    private val euroRate = ExchangeRate("EUR", date.minusDays(1), BigDecimal("4.00"))
    private val save = SaveTransactionUseCase(transactions, refunds, FakeRates(listOf(euroRate)))

    private suspend fun saveIncome(id: Long?, amount: String, vararg paybacks: RefundInput, currency: String = "PLN") =
        save(id, "Od mamy", amount, currency, account, salary, date, null, paybacks.toList())

    @Test
    fun `a new income is saved with its paybacks`() = runBlocking {
        val result = saveIncome(null, "250", RefundInput(present.id, "200"))

        assertEquals(emptySet<TransactionProblem>(), result)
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
        assertEquals(setOf(TransactionProblem.INVALID_REFUNDS), saveIncome(null, "50", RefundInput(subscription.id, "20")))
        // More than the income.
        assertEquals(setOf(TransactionProblem.INVALID_REFUNDS), saveIncome(null, "50", RefundInput(present.id, "60")))
        assertEquals(listOf(RefundLink(50, subscription.id, 5000)), refunds.links)
    }

    @Test
    fun `editing an income replaces its paybacks and doesn't count its own old ones`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = subscription.id, amountMinor = 6000)
        transactions.stored[7] = income(id = 7, amountMinor = 6000)

        val result = saveIncome(7, "60", RefundInput(subscription.id, "60"))

        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(listOf(RefundLink(7, subscription.id, 6000)), refunds.links)
    }

    @Test
    fun `a paid back expense can't drop below what was paid back or change currency or type`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 15000)

        assertEquals(
            setOf(TransactionProblem.AMOUNT_BELOW_PAID_BACK),
            save(present.id, "Prezent", "100", "PLN", account, shopping, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Prezent", "200", "EUR", account, shopping, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Prezent", "200", "PLN", account, salary, date, null),
        )
        assertEquals(emptySet<TransactionProblem>(), save(present.id, "Prezent", "150", "PLN", account, shopping, date, null))
        assertEquals(listOf(RefundLink(7, present.id, 15000)), refunds.links)
    }

    @Test
    fun `an income saved as an expense loses its paybacks`() = runBlocking {
        refunds.links += RefundLink(incomeId = 7, expenseId = present.id, amountMinor = 15000)
        transactions.stored[7] = income(id = 7, amountMinor = 15000)

        save(7, "Zwrot", "150", "PLN", account, shopping, date, null)

        assertEquals(emptyList<RefundLink>(), refunds.links)
    }

    @Test
    fun `an income pays back an expense in another currency in its own currency`() = runBlocking {
        // 100 zł at 4 zł a euro covers 25 € of the 50 € concert.
        val result = saveIncome(null, "100", RefundInput(concertInEuro.id, "100"))

        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(listOf(RefundLink(100, concertInEuro.id, 10000)), refunds.links)
    }

    @Test
    fun `a payback in another currency can't come to more than is left of the expense`() = runBlocking {
        refunds.links += RefundLink(
            incomeId = 50,
            expenseId = concertInEuro.id,
            amountMinor = 10000,
            conversion = RefundConversion("PLN", date, "EUR"),
        )

        // 25 € is left, and 120 zł comes to 30 €.
        assertEquals(setOf(TransactionProblem.INVALID_REFUNDS), saveIncome(null, "120", RefundInput(concertInEuro.id, "120")))
        assertEquals(emptySet<TransactionProblem>(), saveIncome(null, "100", RefundInput(concertInEuro.id, "100")))
    }

    @Test
    fun `a payback waiting for its rate still keeps the expense's currency`() = runBlocking {
        refunds.links += RefundLink(
            incomeId = 50,
            expenseId = present.id,
            amountMinor = 1000,
            conversion = RefundConversion("USD", date, "PLN"),
        )

        assertEquals(
            setOf(TransactionProblem.PAID_BACK_EXPENSE_CHANGED),
            save(present.id, "Prezent", "200", "EUR", account, shopping, date, null),
        )
    }

    @Test
    fun `checking reports each expense's problem and whether the sum exceeds the income`() {
        val euroTrip = expense(id = 3, amountMinor = 10000).copy(currencyCode = "EUR")
        val problems = checkRefunds(
            incomeAmountMinor = 5000,
            incomeCurrencyCode = "PLN",
            incomeDate = date,
            drafts = listOf(
                RefundDraft(subscription, 7000),
                RefundDraft(present, null),
                RefundDraft(euroTrip, 1000),
            ),
            otherLinks = emptyList(),
            rates = Rates(emptyList()),
        )

        assertEquals(
            mapOf(
                subscription.id to RefundProblem.MORE_THAN_LEFT,
                present.id to RefundProblem.INVALID_AMOUNT,
                euroTrip.id to RefundProblem.NO_RATE,
            ),
            problems.byExpenseId,
        )
        assertEquals(true, problems.moreThanIncome)
        assertEquals(
            RefundProblems.NONE,
            checkRefunds(5000, "PLN", date, listOf(RefundDraft(subscription, 5000)), emptyList(), Rates(emptyList())),
        )
    }

    @Test
    fun `checking converts a payback into the expense's currency at the rate before the income's day`() {
        val euroTrip = expense(id = 3, amountMinor = 10000).copy(currencyCode = "EUR")
        val rates = Rates(listOf(euroRate, ExchangeRate("EUR", date, BigDecimal("5.00"))))

        // At the day before's 4 zł, 400 zł is all 100 € of the trip, and 404 zł is more.
        assertEquals(
            RefundProblems.NONE,
            checkRefunds(50000, "PLN", date, listOf(RefundDraft(euroTrip, 40000)), emptyList(), rates),
        )
        assertEquals(
            mapOf(euroTrip.id to RefundProblem.MORE_THAN_LEFT),
            checkRefunds(50000, "PLN", date, listOf(RefundDraft(euroTrip, 40400)), emptyList(), rates).byExpenseId,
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
        accountId = 1,
        accountName = "Gotówka",
        categoryId = if (type == TransactionType.EXPENSE) 3 else 2,
        categoryName = "",
        groupId = null,
        groupName = null,
    )
}
