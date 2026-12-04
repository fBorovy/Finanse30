package com.fborowy.finanse30.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.SeedCallback
import com.fborowy.finanse30.data.repository.AccountNumberRepositoryImpl
import com.fborowy.finanse30.data.repository.BalanceRepositoryImpl
import com.fborowy.finanse30.data.repository.CategoryRepositoryImpl
import com.fborowy.finanse30.data.repository.CurrencyRepositoryImpl
import com.fborowy.finanse30.data.repository.EntryRepositoryImpl
import com.fborowy.finanse30.data.repository.GroupRepositoryImpl
import com.fborowy.finanse30.data.repository.ImportRepositoryImpl
import com.fborowy.finanse30.data.repository.OwnerNameRepositoryImpl
import com.fborowy.finanse30.data.repository.RefundRepositoryImpl
import com.fborowy.finanse30.data.repository.SettingsRepositoryImpl
import com.fborowy.finanse30.data.repository.AccountRepositoryImpl
import com.fborowy.finanse30.data.repository.TransactionRepositoryImpl
import com.fborowy.finanse30.data.repository.TransferRepositoryImpl
import com.fborowy.finanse30.domain.chart.ChartPeriod
import com.fborowy.finanse30.domain.chart.ChartStep
import com.fborowy.finanse30.domain.chart.ChartView
import com.fborowy.finanse30.domain.model.AccountNumber
import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.EntryIds
import com.fborowy.finanse30.domain.model.ExistingEntryKeys
import com.fborowy.finanse30.domain.model.ImportBatch
import com.fborowy.finanse30.domain.model.ImportedTransaction
import com.fborowy.finanse30.domain.model.LinkToSaved
import com.fborowy.finanse30.domain.model.ImportedTransfer
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.RefundConversion
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.AccountEntries
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.statement.TableProfile
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinanseDatabaseTest {

    private lateinit var database: FinanseDatabase
    private lateinit var accounts: AccountRepositoryImpl
    private lateinit var categories: CategoryRepositoryImpl
    private lateinit var currencies: CurrencyRepositoryImpl
    private lateinit var transactions: TransactionRepositoryImpl
    private lateinit var groups: GroupRepositoryImpl
    private lateinit var transfers: TransferRepositoryImpl
    private lateinit var imports: ImportRepositoryImpl
    private lateinit var balances: BalanceRepositoryImpl
    private lateinit var refunds: RefundRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Seeded as on a phone in Polish, whatever the test device's language, so names such as
        // "Gotówka" are known and the Polish sorting checks see Polish letters.
        val polish = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("pl-PL")) }
        database = Room.inMemoryDatabaseBuilder(context, FinanseDatabase::class.java)
            .addCallback(SeedCallback(context.createConfigurationContext(polish)))
            .build()
        accounts = AccountRepositoryImpl(
            database,
            database.accountDao(),
            database.transactionDao(),
            database.transferDao(),
            database.payeeRuleDao(),
            database.balanceEntryDao(),
            database.groupDao(),
            database.accountNumberDao(),
        )
        categories = CategoryRepositoryImpl(
            database,
            database.categoryDao(),
            database.transactionDao(),
            database.payeeRuleDao(),
            database.groupDao(),
        )
        currencies = CurrencyRepositoryImpl(database.currencyDao())
        transactions = TransactionRepositoryImpl(database, database.transactionDao(), database.groupDao())
        groups = GroupRepositoryImpl(database, database.groupDao(), database.transactionDao(), database.transferDao())
        transfers = TransferRepositoryImpl(database, database.transferDao(), database.groupDao())
        balances = BalanceRepositoryImpl(database, database.balanceEntryDao())
        refunds = RefundRepositoryImpl(database, database.refundLinkDao())
        imports = ImportRepositoryImpl(
            database,
            database.transactionDao(),
            database.transferDao(),
            database.payeeRuleDao(),
            database.importProfileDao(),
            database.balanceEntryDao(),
            database.refundLinkDao(),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun newDatabaseHasStartingAccountCategoriesAndCurrency() = runBlocking {
        assertEquals(listOf("PLN"), currencies.observeCurrencyCodes().first())
        assertEquals(listOf("Gotówka"), accounts.observeAccounts().first().map { it.name })
        assertEquals(
            listOf("Rozrywka", "Zakupy spożywcze"),
            categories.observeCategories(TransactionType.EXPENSE).first().map { it.name },
        )
        assertEquals(
            listOf("Wynagrodzenie"),
            categories.observeCategories(TransactionType.INCOME).first().map { it.name },
        )
    }

    @Test
    fun transactionSortStartsOldestFirstAndKeepsTheLastChoice() = runBlocking {
        val settings = SettingsRepositoryImpl(database.settingsDao())
        assertEquals(TransactionSort.OLDEST, settings.observeTransactionSort().first())

        settings.setTransactionSort(TransactionSort.HIGHEST)

        assertEquals(TransactionSort.HIGHEST, settings.observeTransactionSort().first())
    }

    @Test
    fun chartsStartAtTwelveMonthsByMonthWithTenRowsAndKeepTheLastChoices() = runBlocking {
        val settings = SettingsRepositoryImpl(database.settingsDao())
        assertEquals(ChartView(ChartPeriod.TWELVE_MONTHS, ChartStep.MONTH, 10, 10), settings.observeChartView().first())

        settings.setChartPeriod(ChartPeriod.ALL)
        settings.setChartStep(ChartStep.WEEK)
        settings.setLargestCount(20)
        settings.setGroupsCount(5)

        assertEquals(ChartView(ChartPeriod.ALL, ChartStep.WEEK, 20, 5), settings.observeChartView().first())
    }

    @Test
    fun appLockStartsOffAndCanBeTurnedOnAndOff() = runBlocking {
        val settings = SettingsRepositoryImpl(database.settingsDao())
        assertFalse(settings.observeAppLockEnabled().first())

        settings.setAppLockEnabled(true)
        assertTrue(settings.observeAppLockEnabled().first())

        settings.setAppLockEnabled(false)
        assertFalse(settings.observeAppLockEnabled().first())
    }

    @Test
    fun duplicateNamesAreRejectedIgnoringCase() = runBlocking {
        assertTrue(accounts.addAccount("mBank"))
        assertFalse(accounts.addAccount("MBANK"))
        assertFalse(categories.addCategory("rozrywka", TransactionType.EXPENSE))
    }

    @Test
    fun sameCategoryNameIsAllowedForTheOtherType() = runBlocking {
        assertTrue(categories.addCategory("Rozrywka", TransactionType.INCOME))
    }

    @Test
    fun currenciesAreReturnedWithPlnFirstAndCannotBeAddedTwice() = runBlocking {
        assertTrue(currencies.addCurrency("USD"))
        assertTrue(currencies.addCurrency("EUR"))
        assertTrue(currencies.addCurrency("ZAR"))
        assertFalse(currencies.addCurrency("EUR"))
        assertFalse(currencies.addCurrency("PLN"))

        assertEquals(listOf("PLN", "EUR", "USD", "ZAR"), currencies.observeCurrencyCodes().first())
    }

    @Test
    fun aTransactionKeepsItsCurrency() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        currencies.addCurrency("EUR")

        transactions.addTransaction(
            TransactionInput("Cinema", 1999, "EUR", LocalDate.of(2026, 11, 5), account.id, expense.id, null),
        )

        assertEquals("EUR", allTransactions().single().currencyCode)
    }

    @Test
    fun aTransactionCannotUseACurrencyThatIsNotOnTheList() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()

        val result = runCatching {
            transactions.addTransaction(
                TransactionInput("Cinema", 1999, "EUR", LocalDate.of(2026, 11, 5), account.id, expense.id, null),
            )
        }

        assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
        assertTrue(allTransactions().isEmpty())
    }

    @Test
    fun transactionsAreReturnedNewestFirstWithNamesAndType() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().single()
        val older = LocalDate.of(2026, 11, 1)
        val newer = LocalDate.of(2026, 11, 5)

        transactions.addTransaction(TransactionInput("Cinema", 1999, "PLN", newer, account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("Pay", 500000, "PLN", older, account.id, income.id, null))

        val result = allTransactions()
        assertEquals(listOf("Cinema", "Pay"), result.map { it.title })
        assertEquals(listOf(newer, older), result.map { it.date })
        assertEquals(listOf(TransactionType.EXPENSE, TransactionType.INCOME), result.map { it.type })
        assertEquals(listOf(1999L, 500000L), result.map { it.amountMinor })
        assertEquals(expense.name, result[0].categoryName)
        assertEquals("Gotówka", result[0].accountName)
    }

    @Test
    fun updatingATransactionChangesOnlyThatTransaction() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val income = categories.observeCategories(TransactionType.INCOME).first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 5)
        transactions.addTransaction(TransactionInput("A", 100, "PLN", date, account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("B", 200, "PLN", date, account.id, expense.id, null))
        val edited = allTransactions().first { it.amountMinor == 100L }
        val newDate = LocalDate.of(2026, 10, 1)

        transactions.updateTransaction(
            edited.id,
            TransactionInput("C", 150, "PLN", newDate, account.id, income.id, null),
        )

        val updated = transactions.getTransaction(edited.id)!!
        assertEquals("C", updated.title)
        assertEquals(150L, updated.amountMinor)
        assertEquals(newDate, updated.date)
        assertEquals(income.id, updated.categoryId)
        assertEquals(TransactionType.INCOME, updated.type)
        assertEquals(
            listOf(200L, 150L),
            allTransactions().map { it.amountMinor },
        )
    }

    @Test
    fun deletingATransactionRemovesOnlyThatTransaction() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 5)
        transactions.addTransaction(TransactionInput("A", 100, "PLN", date, account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("B", 200, "PLN", date, account.id, expense.id, null))
        val deleted = allTransactions().first { it.amountMinor == 100L }

        transactions.deleteTransaction(deleted.id)

        assertNull(transactions.getTransaction(deleted.id))
        assertEquals(
            listOf(200L),
            allTransactions().map { it.amountMinor },
        )
    }

    @Test
    fun aDateRangeIncludesBothEndDaysAndNothingOutside() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        suspend fun add(title: String, date: LocalDate) =
            transactions.addTransaction(TransactionInput(title, 100, "PLN", date, account.id, expense.id, null))
        add("Before", LocalDate.of(2026, 10, 31))
        add("First day", LocalDate.of(2026, 11, 1))
        add("Last day", LocalDate.of(2026, 11, 30))
        add("After", LocalDate.of(2026, 12, 1))

        val november = transactions.observeTransactions(DateRange.month(YearMonth.of(2026, 11))).first()

        assertEquals(listOf("Last day", "First day"), november.map { it.title })
    }

    @Test
    fun ownerNamesAreSortedRejectDuplicatesIgnoringCaseAndCanBeRenamedAndDeleted() = runBlocking {
        val owners = OwnerNameRepositoryImpl(database.ownerNameDao())
        assertTrue(owners.observeOwnerNames().first().isEmpty())

        assertTrue(owners.addOwnerName("Piotr Zawada"))
        assertTrue(owners.addOwnerName("Anna Zawada"))
        assertFalse(owners.addOwnerName("PIOTR ZAWADA"))
        assertEquals(listOf("Anna Zawada", "Piotr Zawada"), owners.observeOwnerNames().first().map { it.name })

        val (anna, piotr) = owners.observeOwnerNames().first()
        owners.renameOwnerName(piotr.id, "Piotr Jan Zawada")
        owners.deleteOwnerName(anna.id)

        assertEquals(listOf("Piotr Jan Zawada"), owners.observeOwnerNames().first().map { it.name })
    }

    @Test
    fun groupsAreSortedByNameAndDuplicatesAreRejectedIgnoringCase() = runBlocking {
        assertTrue(groups.addGroup("Trip"))
        assertTrue(groups.addGroup("Renovation"))
        assertFalse(groups.addGroup("TRIP"))

        assertEquals(listOf("Renovation", "Trip"), groups.observeGroups().first().map { it.name })
    }

    @Test
    fun transactionsCanBeMovedIntoAndOutOfAGroup() = runBlocking {
        addThree()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        val (a, b, c) = allTransactions().sortedBy { it.title }

        groups.assignToGroup(listOf(a.id, b.id), trip.id)

        val grouped = allTransactions().associateBy { it.title }
        assertEquals(trip.id, grouped.getValue("A").groupId)
        assertEquals("Trip", grouped.getValue("A").groupName)
        assertEquals(trip.id, grouped.getValue("B").groupId)
        assertNull(grouped.getValue("C").groupId)
        assertNull(grouped.getValue("C").groupName)
        assertEquals(trip.id, transactions.getTransaction(a.id)!!.groupId)

        groups.assignToGroup(listOf(a.id), null)

        assertNull(transactions.getTransaction(a.id)!!.groupId)
        assertEquals(trip.id, transactions.getTransaction(b.id)!!.groupId)
        assertNull(transactions.getTransaction(c.id)!!.groupId)
    }

    @Test
    fun aTransactionCanBeSavedInAGroupAndKeepsItWhenUpdated() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        val date = LocalDate.of(2026, 11, 5)

        transactions.addTransaction(TransactionInput("Hotel", 800, "PLN", date, account.id, expense.id, trip.id))
        val saved = allTransactions().single()
        transactions.updateTransaction(
            saved.id,
            TransactionInput("Hotel nad morzem", 900, "PLN", date, account.id, expense.id, trip.id),
        )

        assertEquals(trip.id, transactions.getTransaction(saved.id)!!.groupId)
    }

    @Test
    fun entriesOfEveryKindAreDeletedTogetherWithTheGroupTheyEmpty() = runBlocking {
        val entries = EntryRepositoryImpl(
            database,
            database.transactionDao(),
            database.transferDao(),
            database.balanceEntryDao(),
            database.groupDao(),
        )
        addThree()
        val (cash, broker) = twoAccounts()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        val (a, b, c) = allTransactions().sortedBy { it.title }
        groups.assignToGroup(listOf(a.id, b.id), trip.id)
        val date = LocalDate.of(2026, 11, 5)
        transfers.addTransfer(TransferInput("Deposit", date, cash.id, 100, "PLN", broker.id, 100, "PLN"))
        transfers.addTransfer(TransferInput("Withdrawal", date, broker.id, 50, "PLN", cash.id, 50, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, date, 1000, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(broker.id, date, 500, "PLN"))
        val deposit = allTransfers().single { it.title == "Deposit" }
        val cashEntry = balances.observeBalanceEntries().first().single { it.accountId == cash.id }

        entries.deleteEntries(EntryIds(setOf(a.id, b.id), setOf(deposit.id), setOf(cashEntry.id)))

        assertEquals(listOf(c.id), allTransactions().map { it.id })
        assertEquals(listOf("Withdrawal"), allTransfers().map { it.title })
        assertEquals(listOf(broker.id), balances.observeBalanceEntries().first().map { it.accountId })
        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun aGroupIsDeletedWhenItsLastTransactionIsMovedOut() = runBlocking {
        addThree()
        groups.addGroup("Trip")
        groups.addGroup("Holiday")
        val (trip, holiday) = groups.observeGroups().first().sortedBy { it.id }
        val (a, b, c) = allTransactions().sortedBy { it.title }
        groups.assignToGroup(listOf(a.id, b.id), trip.id)
        groups.assignToGroup(listOf(c.id), holiday.id)

        groups.assignToGroup(listOf(a.id), null)
        assertEquals(listOf("Holiday", "Trip"), groups.observeGroups().first().map { it.name })

        groups.assignToGroup(listOf(b.id, c.id), null)
        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun aGroupIsDeletedWhenItsLastTransactionMovesToAnotherGroupInTheForm() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        groups.addGroup("Trip")
        groups.addGroup("Holiday")
        val (trip, holiday) = groups.observeGroups().first().sortedBy { it.id }
        val date = LocalDate.of(2026, 11, 5)
        val id = transactions.addTransaction(TransactionInput("Hotel", 800, "PLN", date, account.id, expense.id, trip.id))

        transactions.updateTransaction(id, TransactionInput("Hotel", 800, "PLN", date, account.id, expense.id, holiday.id))

        assertEquals(listOf("Holiday"), groups.observeGroups().first().map { it.name })
    }

    @Test
    fun deletingTheLastTransactionOfAGroupDeletesItButNotWhileOneIsLeftInAnotherMonth() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        val november = transactions.addTransaction(
            TransactionInput("Hotel", 800, "PLN", LocalDate.of(2026, 11, 5), account.id, expense.id, trip.id),
        )
        val december = transactions.addTransaction(
            TransactionInput("Train", 100, "PLN", LocalDate.of(2026, 12, 1), account.id, expense.id, trip.id),
        )

        transactions.deleteTransaction(november)
        assertEquals(listOf("Trip"), groups.observeGroups().first().map { it.name })

        transactions.deleteTransaction(december)
        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun anEmptyGroupIsKeptWhenTransactionsOutsideItChange() = runBlocking {
        addThree()
        groups.addGroup("Trip")
        val (a, b, _) = allTransactions().sortedBy { it.title }

        transactions.deleteTransaction(a.id)
        groups.assignToGroup(listOf(b.id), null)

        assertEquals(listOf("Trip"), groups.observeGroups().first().map { it.name })
    }

    @Test
    fun deletingAGroupKeepsItsTransactions() = runBlocking {
        addThree()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        groups.assignToGroup(allTransactions().map { it.id }, trip.id)
        assertEquals(3, groups.countGroupUses(trip.id))

        groups.deleteGroup(trip.id, replacementId = null)

        val remaining = allTransactions()
        assertEquals(3, remaining.size)
        assertTrue(remaining.all { it.groupId == null && it.groupName == null })
        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun deletingAGroupIntoAnotherMovesItsTransactionsThere() = runBlocking {
        addThree()
        groups.addGroup("Trip")
        groups.addGroup("Holiday")
        val (trip, holiday) = groups.observeGroups().first().sortedBy { it.id }
        val (a, b, _) = allTransactions().sortedBy { it.title }
        groups.assignToGroup(listOf(a.id), trip.id)
        groups.assignToGroup(listOf(b.id), holiday.id)

        groups.deleteGroup(trip.id, replacementId = holiday.id)

        assertEquals(
            mapOf("A" to "Holiday", "B" to "Holiday", "C" to null),
            allTransactions().associate { it.title to it.groupName },
        )
        assertEquals(listOf("Holiday"), groups.observeGroups().first().map { it.name })
    }

    @Test
    fun aTransferInAGroupKeepsItUntilTheTransferLeaves() = runBlocking {
        addThree()
        val (cash, broker) = twoAccounts()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        val a = allTransactions().minBy { it.title }
        groups.assignToGroup(listOf(a.id), trip.id)
        val date = LocalDate.of(2026, 11, 5)
        transfers.addTransfer(TransferInput("Top-up", date, cash.id, 400, "PLN", broker.id, 400, "PLN", trip.id))
        val topUp = allTransfers().single()
        assertEquals(trip.id to "Trip", topUp.groupId to topUp.groupName)
        assertEquals(2, groups.countGroupUses(trip.id))

        // The transfer is still in the group once its last transaction leaves.
        groups.assignToGroup(listOf(a.id), null)
        assertEquals(listOf("Trip"), groups.observeGroups().first().map { it.name })

        transfers.updateTransfer(topUp.id, TransferInput("Top-up", date, cash.id, 400, "PLN", broker.id, 400, "PLN"))
        assertNull(allTransfers().single().groupId)
        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun deletingTheLastTransferOfAGroupDeletesIt() = runBlocking {
        val (cash, broker) = twoAccounts()
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        val date = LocalDate.of(2026, 11, 5)
        transfers.addTransfer(TransferInput("Top-up", date, cash.id, 400, "PLN", broker.id, 400, "PLN", trip.id))

        transfers.deleteTransfer(allTransfers().single().id)

        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun deletingAGroupMovesItsTransfersIntoTheOtherGroupOrOutOfAny() = runBlocking {
        val (cash, broker) = twoAccounts()
        groups.addGroup("Trip")
        groups.addGroup("Holiday")
        val (trip, holiday) = groups.observeGroups().first().sortedBy { it.id }
        val date = LocalDate.of(2026, 11, 5)
        transfers.addTransfer(TransferInput("Top-up", date, cash.id, 400, "PLN", broker.id, 400, "PLN", trip.id))
        transfers.addTransfer(TransferInput("Withdrawal", date, broker.id, 200, "PLN", cash.id, 200, "PLN", holiday.id))

        groups.deleteGroup(trip.id, replacementId = holiday.id)
        assertEquals(listOf("Holiday", "Holiday"), allTransfers().map { it.groupName })

        groups.deleteGroup(holiday.id, replacementId = null)
        assertEquals(listOf<Long?>(null, null), allTransfers().map { it.groupId })
    }

    @Test
    fun renamedAccountsCategoriesAndGroupsShowTheirNewNamesOnTransactions() = runBlocking {
        addThree()
        groups.addGroup("Trip")
        val group = groups.observeGroups().first().single()
        val first = allTransactions().first()
        groups.assignToGroup(listOf(first.id), group.id)

        accounts.renameAccount(first.accountId, "Wallet")
        categories.renameCategory(first.categoryId, "Food")
        groups.renameGroup(group.id, "Holiday")

        val renamed = transactions.getTransaction(first.id)!!
        assertEquals(listOf("Wallet", "Food", "Holiday"), listOf(renamed.accountName, renamed.categoryName, renamed.groupName))
    }

    @Test
    fun aAccountCountsItsTransactionsAndBothSidesOfItsTransfers() = runBlocking {
        val (cash, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 15)
        transactions.addTransaction(TransactionInput("Coffee", 1500, "PLN", date, cash.id, expense.id, null))
        transfers.addTransfer(TransferInput(null, date, cash.id, 100, "PLN", broker.id, 100, "PLN"))
        transfers.addTransfer(TransferInput(null, date, broker.id, 50, "PLN", cash.id, 50, "PLN"))

        assertEquals(3, accounts.countAccountUses(cash.id))
        assertEquals(2, accounts.countAccountUses(broker.id))
    }

    @Test
    fun deletingAAccountIntoAnotherMovesItsEntriesAndRules() = runBlocking {
        val (cash, broker) = twoAccounts()
        accounts.addAccount("Revolut")
        val revolut = accounts.observeAccounts().first().single { it.name == "Revolut" }
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 15)
        transactions.addTransaction(TransactionInput("Cinema", 3000, "PLN", date, revolut.id, expense.id, null))
        transfers.addTransfer(TransferInput("Recharge", date, cash.id, 100, "PLN", revolut.id, 100, "PLN"))
        // Paid with a fee, so it changed the merged account's balance and stays.
        transfers.addTransfer(TransferInput("Z opłatą", date, revolut.id, 500, "PLN", cash.id, 490, "PLN"))
        transfers.addTransfer(TransferInput("Investment", date, revolut.id, 200, "PLN", broker.id, 200, "PLN"))
        imports.saveImport(ImportBatch(rules = listOf(NewPayeeRule("REVOLUT", PayeeRuleTarget.OwnAccount(revolut.id)))))

        accounts.deleteAccount(revolut.id, replacementId = cash.id)

        assertEquals(listOf("Gotówka", "XTB"), accounts.observeAccounts().first().map { it.name })
        assertEquals(cash.id, allTransactions().single().accountId)
        assertEquals(
            // The top-up moved money within what is one account now, so it goes.
            mapOf("Z opłatą" to (cash.id to cash.id), "Investment" to (cash.id to broker.id)),
            allTransfers().associate { it.title to (it.fromAccountId to it.toAccountId) },
        )
        assertEquals(PayeeRuleTarget.OwnAccount(cash.id), imports.getPayeeRules().single().target)
    }

    @Test
    fun namesAreSortedByPolishAlphabetIgnoringCase() = runBlocking {
        listOf("Żabka", "zakupy", "Łódź", "lidl", "Ćma", "car", "Ania", "ąb").forEach { accounts.addAccount(it) }
        listOf("Żłobek", "Zoo", "łyżwy").forEach { categories.addCategory(it, TransactionType.EXPENSE) }
        listOf("Śląsk", "sopot", "Szczecin").forEach { groups.addGroup(it) }
        listOf("Łucznik", "Lublin").forEach { bank ->
            imports.saveProfile(
                TableProfile(
                    id = "custom-$bank",
                    bankName = bank,
                    date = "Data",
                    amount = "Kwota",
                    fixedCurrency = "PLN",
                    header = listOf("Data", "Kwota", bank),
                ),
            )
        }

        assertEquals(
            listOf("Ania", "ąb", "car", "Ćma", "Gotówka", "lidl", "Łódź", "zakupy", "Żabka"),
            accounts.observeAccounts().first().map { it.name },
        )
        assertEquals(
            listOf("łyżwy", "Rozrywka", "Zakupy spożywcze", "Zoo", "Żłobek"),
            categories.observeCategories(TransactionType.EXPENSE).first().map { it.name },
        )
        assertEquals(listOf("sopot", "Szczecin", "Śląsk"), groups.observeGroups().first().map { it.name })
        assertEquals(listOf("Lublin", "Łucznik"), imports.observeSavedProfiles().first().map { it.bankName })
    }

    @Test
    fun balanceEntriesAreReturnedNewestFirstAndCanBeUpdatedAndDeleted() = runBlocking {
        val (cash, broker) = twoAccounts()
        currencies.addCurrency("EUR")
        val first = LocalDate.of(2026, 11, 1)
        val second = LocalDate.of(2026, 11, 20)
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, first, 30000, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(broker.id, second, -1250, "EUR"))

        val saved = balances.observeBalanceEntries().first()
        assertEquals(
            listOf(
                BalanceEntry(saved[0].id, broker.id, second, -1250, "EUR"),
                BalanceEntry(saved[1].id, cash.id, first, 30000, "PLN"),
            ),
            saved,
        )

        balances.saveBalanceEntry(saved[1].id, BalanceEntryInput(cash.id, first, 31000, "PLN"))
        assertEquals(31000L, balances.getBalanceEntry(saved[1].id)?.amountMinor)

        balances.deleteBalanceEntry(saved[0].id)
        assertEquals(listOf(saved[1].id), balances.observeBalanceEntries().first().map { it.id })
        assertNull(balances.getBalanceEntry(saved[0].id))
    }

    @Test
    fun anImportSavesTheStatementBalanceOverOneTypedInForTheSameDay() = runBlocking {
        val (cash, _) = twoAccounts()
        val day = LocalDate.of(2026, 11, 7)
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, day, 99900, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, day.minusDays(1), 50000, "PLN"))

        imports.saveImport(ImportBatch(balances = listOf(BalanceEntryInput(cash.id, day, 123456, "PLN"))))

        assertEquals(
            listOf(day to 123456L, day.minusDays(1) to 50000L),
            balances.observeBalanceEntries().first().map { it.date to it.amountMinor },
        )
    }

    @Test
    fun aDayHasOneBalancePerAccountAndCurrency() = runBlocking {
        val (cash, broker) = twoAccounts()
        currencies.addCurrency("EUR")
        val day = LocalDate.of(2026, 11, 21)
        val otherDay = LocalDate.of(2026, 11, 22)
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, day, 10000, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, day, 5000, "EUR"))
        balances.saveBalanceEntry(null, BalanceEntryInput(broker.id, day, 70000, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, otherDay, 9000, "PLN"))

        // A second entry for the same account, currency and day replaces the first.
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, day, 12000, "PLN"))
        // Moving an entry onto a day that already has one replaces that one too.
        val moved = balances.observeBalanceEntries().first().single { it.date == otherDay }
        balances.saveBalanceEntry(moved.id, BalanceEntryInput(cash.id, day, 9500, "PLN"))

        val entries = balances.observeBalanceEntries().first()
        assertEquals(
            setOf(
                Triple(cash.id, "PLN", 9500L),
                Triple(cash.id, "EUR", 5000L),
                Triple(broker.id, "PLN", 70000L),
            ),
            entries.map { Triple(it.accountId, it.currencyCode, it.amountMinor) }.toSet(),
        )
        assertEquals(3, entries.size)
        assertTrue(entries.all { it.date == day })
    }

    @Test
    fun deletingAnUnusedAccountDeletesItsBalanceEntriesAndTheirCurrencyCountsAsUsed() = runBlocking {
        val (_, broker) = twoAccounts()
        currencies.addCurrency("USD")
        balances.saveBalanceEntry(null, BalanceEntryInput(broker.id, LocalDate.of(2026, 11, 21), 100, "USD"))

        assertTrue(currencies.isCurrencyUsed("USD"))

        accounts.deleteAccount(broker.id, replacementId = null)

        assertTrue(balances.observeBalanceEntries().first().isEmpty())
        assertFalse(currencies.isCurrencyUsed("USD"))
    }

    @Test
    fun mergingAAccountAddsItsBalanceHistoryToTheOneItMovesInto() = runBlocking {
        accounts.addAccount("Piggy bank")
        val (cash, jar) = accounts.observeAccounts().first().sortedBy { it.id }
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        transactions.addTransaction(TransactionInput("Coffee", 2000, "PLN", LocalDate.of(2026, 11, 8), cash.id, expense.id, null))
        transactions.addTransaction(TransactionInput("Cinema", 3000, "PLN", LocalDate.of(2026, 11, 15), cash.id, expense.id, null))
        transactions.addTransaction(TransactionInput("Present", 5000, "PLN", LocalDate.of(2026, 11, 5), jar.id, income.id, null))
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, LocalDate.of(2026, 11, 1), 30000, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(jar.id, LocalDate.of(2026, 11, 10), 20000, "PLN"))

        accounts.deleteAccount(jar.id, replacementId = cash.id)

        assertEquals(
            listOf(
                Triple(cash.id, LocalDate.of(2026, 11, 10), 48000L),
                Triple(cash.id, LocalDate.of(2026, 11, 1), 45000L),
            ),
            balances.observeBalanceEntries().first().map { Triple(it.accountId, it.date, it.amountMinor) },
        )
        assertEquals(setOf(cash.id), allTransactions().map { it.accountId }.toSet())
    }

    @Test
    fun aFailingMergeKeepsTheBalanceEntries() = runBlocking {
        val (cash, broker) = twoAccounts()
        balances.saveBalanceEntry(null, BalanceEntryInput(cash.id, LocalDate.of(2026, 11, 1), 30000, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(broker.id, LocalDate.of(2026, 11, 2), 70000, "PLN"))

        val result = runCatching { accounts.deleteAccount(broker.id, replacementId = 999) }

        assertTrue(result.isFailure)
        assertEquals(2, balances.observeBalanceEntries().first().size)
    }

    @Test
    fun aUsedAccountCannotBeDeletedWithoutAReplacement() = runBlocking {
        addThree()
        val cash = accounts.observeAccounts().first().single()

        val result = runCatching { accounts.deleteAccount(cash.id, replacementId = null) }

        assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
        assertEquals(listOf(cash), accounts.observeAccounts().first())
        assertEquals(3, allTransactions().size)
    }

    @Test
    fun deletingAAccountWithItsEntriesKeepsItsTransfersOnTheOtherAccounts() = runBlocking {
        val (cash, broker) = twoAccounts()
        accounts.addAccount("Revolut")
        val revolut = accounts.observeAccounts().first().single { it.name == "Revolut" }
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        val date = LocalDate.of(2026, 11, 15)
        groups.addGroup("Trip")
        val trip = groups.observeGroups().first().single()
        transactions.addTransaction(TransactionInput("Cinema", 3000, "PLN", date, revolut.id, expense.id, trip.id))
        val kept = transactions.addTransaction(TransactionInput("Bread", 500, "PLN", date, cash.id, expense.id, null))
        transfers.addTransfer(TransferInput("Recharge", date, cash.id, 10000, "PLN", revolut.id, 10000, "PLN"))
        transfers.addTransfer(TransferInput(null, date, revolut.id, 2000, "PLN", broker.id, 2000, "PLN"))
        transfers.addTransfer(TransferInput("Deposit", date, cash.id, 700, "PLN", broker.id, 700, "PLN"))
        balances.saveBalanceEntry(null, BalanceEntryInput(revolut.id, date, 7000, "PLN"))
        imports.saveImport(ImportBatch(rules = listOf(NewPayeeRule("REVOLUT", PayeeRuleTarget.OwnAccount(revolut.id)))))

        assertEquals(AccountEntries(transactionCount = 1, transfersInCount = 1, transfersOutCount = 1), accounts.getAccountEntries(revolut.id))

        accounts.deleteAccountWithEntries(revolut.id, expenseCategoryId = expense.id, incomeCategoryId = income.id)

        assertEquals(listOf("Gotówka", "XTB"), accounts.observeAccounts().first().map { it.name })
        assertEquals(
            setOf(
                Triple("Bread", cash.id, TransactionType.EXPENSE),
                // The top-up left cash, and the money sent on reached the broker.
                Triple("Recharge", cash.id, TransactionType.EXPENSE),
                Triple("Revolut", broker.id, TransactionType.INCOME),
            ),
            allTransactions().map { Triple(it.title, it.accountId, it.type) }.toSet(),
        )
        assertEquals(kept, allTransactions().single { it.title == "Bread" }.id)
        assertEquals(listOf("Deposit"), allTransfers().map { it.title })
        assertTrue(balances.observeBalanceEntries().first().isEmpty())
        assertTrue(imports.getPayeeRules().isEmpty())
        assertTrue(groups.observeGroups().first().isEmpty())
    }

    @Test
    fun aAccountWithTransfersToItselfCanBeDeletedWithItsEntries() = runBlocking {
        val (cash, broker) = twoAccounts()
        accounts.addAccount("Revolut")
        val revolut = accounts.observeAccounts().first().single { it.name == "Revolut" }
        val date = LocalDate.of(2026, 11, 15)
        transfers.addTransfer(TransferInput("Recharge", date, cash.id, 10000, "PLN", revolut.id, 9900, "PLN"))
        transfers.addTransfer(TransferInput("Deposit", date, cash.id, 700, "PLN", broker.id, 700, "PLN"))
        // Merging Revolut into cash leaves its top-up, paid with a fee, as a transfer from cash to itself.
        accounts.deleteAccount(revolut.id, replacementId = cash.id)

        assertEquals(AccountEntries(transactionCount = 0, transfersInCount = 0, transfersOutCount = 1), accounts.getAccountEntries(cash.id))

        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        accounts.deleteAccountWithEntries(cash.id, expenseCategoryId = null, incomeCategoryId = income.id)

        assertEquals(listOf("XTB"), accounts.observeAccounts().first().map { it.name })
        assertEquals(listOf(Triple("Deposit", broker.id, TransactionType.INCOME)), allTransactions().map { Triple(it.title, it.accountId, it.type) })
        assertTrue(allTransfers().isEmpty())
    }

    @Test
    fun anAccountNumberBelongsToOneAccountAndMovesWhenItsMergedOrGoesWhenItsDeleted() = runBlocking {
        val numbers = AccountNumberRepositoryImpl(database.accountNumberDao())
        val (cash, broker) = twoAccounts()
        accounts.addAccount("Revolut")
        val revolut = accounts.observeAccounts().first().single { it.name == "Revolut" }

        assertTrue(numbers.addAccountNumber(broker.id, "11111111111111111111111111"))
        assertFalse(numbers.addAccountNumber(cash.id, "11111111111111111111111111"))
        assertTrue(numbers.addAccountNumber(revolut.id, "LT123456789012345678"))

        accounts.deleteAccount(broker.id, replacementId = cash.id)
        assertEquals(
            setOf(AccountNumber("11111111111111111111111111", cash.id), AccountNumber("LT123456789012345678", revolut.id)),
            numbers.observeAccountNumbers().first().toSet(),
        )

        accounts.deleteAccount(revolut.id, replacementId = null)
        numbers.deleteAccountNumber("11111111111111111111111111")
        assertTrue(numbers.observeAccountNumbers().first().isEmpty())
    }

    @Test
    fun deletingAnUnusedAccountDeletesItsRules() = runBlocking {
        val (_, broker) = twoAccounts()
        imports.saveImport(ImportBatch(rules = listOf(NewPayeeRule("XTB", PayeeRuleTarget.OwnAccount(broker.id)))))

        accounts.deleteAccount(broker.id, replacementId = null)

        assertEquals(listOf("Gotówka"), accounts.observeAccounts().first().map { it.name })
        assertTrue(imports.getPayeeRules().isEmpty())
    }

    @Test
    fun aCurrencyCountsAsUsedByTransactionsAndEitherSideOfTransfers() = runBlocking {
        val (cash, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 15)
        listOf("EUR", "USD", "CHF").forEach { currencies.addCurrency(it) }
        transactions.addTransaction(TransactionInput("Museum", 1200, "EUR", date, cash.id, expense.id, null))
        transfers.addTransfer(TransferInput(null, date, cash.id, 400, "PLN", broker.id, 100, "USD"))

        assertEquals(
            mapOf("PLN" to true, "EUR" to true, "USD" to true, "CHF" to false),
            currencies.observeCurrencyCodes().first().associateWith { currencies.isCurrencyUsed(it) },
        )

        currencies.removeCurrency("CHF")
        assertEquals(listOf("PLN", "EUR", "USD"), currencies.observeCurrencyCodes().first())
    }

    @Test
    fun deletingACategoryIntoAnotherMovesItsTransactionsAndRules() = runBlocking {
        addThree()
        val (entertainment, grocery) = categories.observeCategories(TransactionType.EXPENSE).first()
        val used = allTransactions().first().categoryId
        val other = if (used == entertainment.id) grocery else entertainment
        imports.saveImport(ImportBatch(rules = listOf(NewPayeeRule("CINEMA", PayeeRuleTarget.Category(used)))))
        assertEquals(3, categories.countCategoryUses(used))

        categories.deleteCategory(used, replacementId = other.id)

        assertEquals(listOf(other), categories.observeCategories(TransactionType.EXPENSE).first())
        assertTrue(allTransactions().all { it.categoryId == other.id })
        assertEquals(PayeeRuleTarget.Category(other.id), imports.getPayeeRules().single().target)
    }

    @Test
    fun deletingACategoryWithItsTransactionsTakesTheirLinksEmptyGroupsAndRulesToo() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val (entertainment, grocery) = categories.observeCategories(TransactionType.EXPENSE).first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        groups.addGroup("Cinema")
        groups.addGroup("Trip")
        val (cinema, trip) = groups.observeGroups().first().sortedBy { it.name }
        val date = LocalDate.of(2026, 11, 5)
        transactions.addTransaction(TransactionInput("Tickets", 5000, "PLN", date, account.id, entertainment.id, cinema.id))
        transactions.addTransaction(TransactionInput("Concert", 9000, "PLN", date, account.id, entertainment.id, trip.id))
        transactions.addTransaction(TransactionInput("Lunch", 4000, "PLN", date, account.id, grocery.id, trip.id))
        transactions.addTransaction(TransactionInput("Ticket refund", 5000, "PLN", date, account.id, income.id, null))
        val byTitle = allTransactions().associateBy { it.title }
        val refund = byTitle.getValue("Ticket refund").id
        refunds.setLinksOfIncome(refund, listOf(RefundLink(refund, byTitle.getValue("Tickets").id, 5000)))
        imports.saveImport(ImportBatch(rules = listOf(NewPayeeRule("CINEMA", PayeeRuleTarget.Category(entertainment.id)))))

        categories.deleteCategoryWithTransactions(entertainment.id)

        assertEquals(listOf(grocery), categories.observeCategories(TransactionType.EXPENSE).first())
        assertEquals(setOf("Lunch", "Ticket refund"), allTransactions().map { it.title }.toSet())
        assertEquals(emptyList<RefundLink>(), refunds.getLinksOfIncome(refund))
        // The cinema group is left empty and goes; the trip still has the dinner.
        assertEquals(listOf("Trip"), groups.observeGroups().first().map { it.name })
        assertTrue(imports.getPayeeRules().isEmpty())
    }

    @Test
    fun aTransferIsReturnedWithBothAccountsAndAmountsAndCanBeUpdatedAndDeleted() = runBlocking {
        accounts.addAccount("XTB")
        val (cash, broker) = accounts.observeAccounts().first().sortedBy { it.id }
        currencies.addCurrency("EUR")
        val date = LocalDate.of(2026, 11, 14)

        transfers.addTransfer(TransferInput(null, date, cash.id, 400000, "PLN", broker.id, 92540, "EUR"))

        val saved = allTransfers().single()
        assertNull(saved.title)
        assertEquals(date, saved.date)
        assertEquals(cash.id to "Gotówka", saved.fromAccountId to saved.fromAccountName)
        assertEquals(400000L to "PLN", saved.sentAmountMinor to saved.sentCurrencyCode)
        assertEquals(broker.id to "XTB", saved.toAccountId to saved.toAccountName)
        assertEquals(92540L to "EUR", saved.receivedAmountMinor to saved.receivedCurrencyCode)

        transfers.updateTransfer(
            saved.id,
            TransferInput("Deposit", date, cash.id, 1000, "PLN", broker.id, 1000, "PLN"),
        )
        val updated = transfers.getTransfer(saved.id)!!
        assertEquals("Deposit", updated.title)
        assertEquals(1000L, updated.receivedAmountMinor)
        assertEquals("PLN", updated.receivedCurrencyCode)

        transfers.deleteTransfer(saved.id)
        assertNull(transfers.getTransfer(saved.id))
        assertTrue(allTransfers().isEmpty())
    }

    @Test
    fun transfersAreFilteredByDateNewestFirstAndKeptApartFromTransactions() = runBlocking {
        accounts.addAccount("XTB")
        val (cash, broker) = accounts.observeAccounts().first().sortedBy { it.id }
        suspend fun add(title: String, date: LocalDate) =
            transfers.addTransfer(TransferInput(title, date, cash.id, 100, "PLN", broker.id, 100, "PLN"))
        add("Before", LocalDate.of(2026, 10, 31))
        add("First day", LocalDate.of(2026, 11, 1))
        add("Last day", LocalDate.of(2026, 11, 30))

        val november = transfers.observeTransfers(DateRange.month(YearMonth.of(2026, 11))).first()

        assertEquals(listOf("Last day", "First day"), november.map { it.title })
        assertTrue(allTransactions().isEmpty())
    }

    @Test
    fun aTransferCannotUseACurrencyThatIsNotOnTheList() = runBlocking {
        accounts.addAccount("XTB")
        val (cash, broker) = accounts.observeAccounts().first().sortedBy { it.id }

        val result = runCatching {
            transfers.addTransfer(
                TransferInput(null, LocalDate.of(2026, 11, 14), cash.id, 100, "PLN", broker.id, 25, "EUR"),
            )
        }

        assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
        assertTrue(allTransfers().isEmpty())
    }

    @Test
    fun anImportStoresItsEntriesWithKeysThatAreFoundLater() = runBlocking {
        val (bank, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 14)

        imports.saveImport(
            ImportBatch(
                transactions = listOf(
                    ImportedTransaction(TransactionInput("Żabka", 1250, "PLN", date, bank.id, expense.id, null), "ing:1"),
                ),
                transfers = listOf(
                    ImportedTransfer(TransferInput(null, date, bank.id, 50000, "PLN", broker.id, 50000, "PLN"), "ing:2", null),
                ),
            ),
        )

        assertEquals(setOf("ing:1", "ing:2"), imports.findImportedKeys(listOf("ing:1", "ing:2", "ing:3")))
        assertEquals("Żabka", allTransactions().single().title)
        assertEquals(50000L, allTransfers().single().sentAmountMinor)
    }

    @Test
    fun anImportLinksItsNewTransactionsToSavedOnesFromEitherSide() = runBlocking {
        val (bank, _) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        val date = LocalDate.of(2026, 11, 14)
        transactions.addTransaction(TransactionInput("Concert", 20000, "PLN", date, bank.id, expense.id, null))
        transactions.addTransaction(TransactionInput("From Ania", 5000, "PLN", date, bank.id, income.id, null))
        val saved = allTransactions().associateBy { it.title }
        val concert = saved.getValue("Concert").id
        val fromAnia = saved.getValue("From Ania").id

        imports.saveImport(
            ImportBatch(
                transactions = listOf(
                    ImportedTransaction(
                        TransactionInput("Refund", 8000, "PLN", date, bank.id, income.id, null),
                        "ing:1",
                        linkedExpenses = listOf(LinkToSaved(concert, 8000)),
                    ),
                    ImportedTransaction(
                        TransactionInput("Ticket", 6000, "PLN", date, bank.id, expense.id, null),
                        "ing:2",
                        linkedIncomes = listOf(LinkToSaved(fromAnia, 3000)),
                    ),
                ),
            ),
        )

        val byTitle = allTransactions().associateBy { it.title }
        assertEquals(
            setOf(RefundLink(byTitle.getValue("Refund").id, concert, 8000), RefundLink(fromAnia, byTitle.getValue("Ticket").id, 3000)),
            refunds.getAllLinks().toSet(),
        )
    }

    @Test
    fun editingAnImportedEntryInTheFormKeepsItsKey() = runBlocking {
        val (bank, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 14)
        imports.saveImport(
            ImportBatch(
                transactions = listOf(
                    ImportedTransaction(TransactionInput("Żabka", 1250, "PLN", date, bank.id, expense.id, null), "ing:1"),
                ),
                transfers = listOf(
                    ImportedTransfer(TransferInput(null, date, bank.id, 100, "PLN", broker.id, 100, "PLN"), "ing:2", "rev:2"),
                ),
            ),
        )

        val transaction = allTransactions().single()
        transactions.updateTransaction(
            transaction.id,
            TransactionInput("Shopping", 1300, "PLN", date, bank.id, expense.id, null),
        )
        val transfer = allTransfers().single()
        transfers.updateTransfer(transfer.id, TransferInput("Deposit", date, bank.id, 200, "PLN", broker.id, 200, "PLN"))

        assertEquals("Shopping", transactions.getTransaction(transaction.id)!!.title)
        assertEquals("Deposit", transfers.getTransfer(transfer.id)!!.title)
        assertEquals(setOf("ing:1", "ing:2", "rev:2"), imports.findImportedKeys(listOf("ing:1", "ing:2", "rev:2")))
    }

    @Test
    fun keysCanBeAttachedToEntriesTypedInByHand() = runBlocking {
        val (bank, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 14)
        transactions.addTransaction(TransactionInput("Coffee", 900, "PLN", date, bank.id, expense.id, null))
        transfers.addTransfer(TransferInput(null, date, bank.id, 100, "PLN", broker.id, 100, "PLN"))
        val transaction = allTransactions().single()
        val transfer = allTransfers().single()

        imports.saveImport(
            ImportBatch(
                existingEntryKeys = ExistingEntryKeys(
                    transactionKeys = mapOf(transaction.id to "ing:9"),
                    transferKeys = mapOf(transfer.id to ("ing:10" to null)),
                ),
            ),
        )
        // The other account's statement later adds its own key and leaves the first one.
        imports.saveImport(
            ImportBatch(existingEntryKeys = ExistingEntryKeys(transferKeys = mapOf(transfer.id to (null to "rev:10")))),
        )

        assertEquals(
            setOf("ing:9", "ing:10", "rev:10"),
            imports.findImportedKeys(listOf("ing:9", "ing:10", "rev:10")),
        )
        assertEquals("Coffee", transactions.getTransaction(transaction.id)!!.title)
    }

    @Test
    fun aFailingImportStoresNothing() = runBlocking {
        val (bank, _) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 14)
        val input = TransactionInput("Coffee", 900, "PLN", date, bank.id, expense.id, null)

        // The second row repeats the first one's key, which the database refuses.
        val result = runCatching {
            imports.saveImport(
                ImportBatch(
                    transactions = listOf(ImportedTransaction(input, "ing:1"), ImportedTransaction(input, "ing:1")),
                    rules = listOf(NewPayeeRule("KAWIARNIA", PayeeRuleTarget.Category(expense.id))),
                ),
            )
        }

        assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
        assertTrue(allTransactions().isEmpty())
        assertTrue(imports.getPayeeRules().isEmpty())
    }

    @Test
    fun payeeRulesAreStoredInUpperCaseWithTheirTitleAndReplacedByTheSameKeyword() = runBlocking {
        val (_, broker) = twoAccounts()
        val (entertainment, grocery) = categories.observeCategories(TransactionType.EXPENSE).first()

        imports.saveImport(
            ImportBatch(
                rules = listOf(
                    NewPayeeRule("żabka", PayeeRuleTarget.Category(entertainment.id), title = "Snacks"),
                    NewPayeeRule("Revolut**", PayeeRuleTarget.OwnAccount(broker.id)),
                ),
            ),
        )
        imports.saveImport(
            ImportBatch(rules = listOf(NewPayeeRule(" ŻABKA ", PayeeRuleTarget.Category(grocery.id), title = " Żabka "))),
        )

        val rules = imports.getPayeeRules().associate { it.keyword to (it.target to it.title) }
        assertEquals(
            mapOf(
                "REVOLUT**" to (PayeeRuleTarget.OwnAccount(broker.id) to null),
                "ŻABKA" to (PayeeRuleTarget.Category(grocery.id) to "Żabka"),
            ),
            rules,
        )
    }

    @Test
    fun payeeRulesAreObservedInPolishOrderAndDeletedById() = runBlocking {
        val (_, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        imports.saveImport(
            ImportBatch(
                rules = listOf(
                    NewPayeeRule("ŻABKA", PayeeRuleTarget.Category(expense.id)),
                    NewPayeeRule("ZOO", PayeeRuleTarget.Category(expense.id)),
                    NewPayeeRule("REVOLUT", PayeeRuleTarget.OwnAccount(broker.id)),
                ),
            ),
        )

        val observed = imports.observePayeeRules().first()
        assertEquals(listOf("REVOLUT", "ZOO", "ŻABKA"), observed.map { it.keyword })

        imports.deletePayeeRules(observed.filter { it.keyword != "ZOO" }.map { it.id })

        assertEquals(listOf("ZOO"), imports.observePayeeRules().first().map { it.keyword })
    }

    @Test
    fun aPayeeRuleTypedByHandIsAddedAndEditedButNotGivenAnotherRulesKeyword() = runBlocking {
        val (_, broker) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()

        assertTrue(imports.savePayeeRule(null, NewPayeeRule("żabka", PayeeRuleTarget.Category(expense.id))))
        assertTrue(imports.savePayeeRule(null, NewPayeeRule("XTB", PayeeRuleTarget.OwnAccount(broker.id))))
        val zabka = imports.getPayeeRules().single { it.keyword == "ŻABKA" }

        assertFalse(imports.savePayeeRule(null, NewPayeeRule("Żabka", PayeeRuleTarget.OwnAccount(broker.id))))
        assertFalse(imports.savePayeeRule(zabka.id, NewPayeeRule("xtb", PayeeRuleTarget.Category(expense.id))))
        assertTrue(
            imports.savePayeeRule(zabka.id, NewPayeeRule("ŻABKA NR 1", PayeeRuleTarget.OwnAccount(broker.id), " Shop ")),
        )

        assertEquals(
            setOf(
                PayeeRule(zabka.id, "ŻABKA NR 1", PayeeRuleTarget.OwnAccount(broker.id), "Shop"),
                imports.getPayeeRules().single { it.keyword == "XTB" },
            ),
            imports.getPayeeRules().toSet(),
        )
    }

    @Test
    fun manyKeysAreLookedUpDespiteSqliteLimits() = runBlocking {
        val (bank, _) = twoAccounts()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 14)
        imports.saveImport(
            ImportBatch(
                transactions = (1..3).map {
                    ImportedTransaction(TransactionInput("T$it", 100, "PLN", date, bank.id, expense.id, null), "k:$it")
                },
            ),
        )

        val asked = (1..2_500).map { "k:$it" }

        assertEquals(setOf("k:1", "k:2", "k:3"), imports.findImportedKeys(asked))
    }

    @Test
    fun aSavedProfileComesBackWithAllItsColumns() = runBlocking {
        val profile = TableProfile(
            id = "custom-1",
            bankName = "Bank Przykładowy",
            date = "#Data operacji",
            amountIn = "Uznania",
            amountOut = "Obciążenia",
            fixedCurrency = "PLN",
            payeeWhenOut = listOf("Kontrahent"),
            description = listOf("Tytuł; opis"),
            header = listOf("#Data operacji", "Kontrahent", "Tytuł; opis", "Uznania", "Obciążenia", ""),
        )

        assertEquals(profile, imports.saveProfile(profile))
        assertEquals(listOf(profile), imports.getSavedProfiles())
    }

    @Test
    fun matchingTheSameHeaderAgainReplacesTheProfileAndKeepsItsId() = runBlocking {
        val header = listOf("Data", "Kwota", "Opis")
        val first = TableProfile(
            id = "custom-1",
            bankName = "Bank",
            date = "Data",
            amount = "Kwota",
            fixedCurrency = "PLN",
            header = header,
        )
        val other = TableProfile(
            id = "custom-2",
            bankName = "Other bank",
            date = "Dzień",
            amount = "Ile",
            fixedCurrency = "PLN",
            header = listOf("Dzień", "Ile"),
        )
        imports.saveProfile(first)
        imports.saveProfile(other)

        val saved = imports.saveProfile(
            first.copy(id = "custom-3", bankName = "Bank corrected", description = listOf("Opis")),
        )

        assertEquals("custom-1", saved.id)
        assertEquals(
            listOf("Bank corrected" to listOf("Opis"), "Other bank" to emptyList<String>()),
            imports.getSavedProfiles().map { it.bankName to it.description },
        )
    }

    @Test
    fun aSavedProfileCanBeRenamedAndDeleted() = runBlocking {
        fun profile(id: String, bankName: String) = TableProfile(
            id = id,
            bankName = bankName,
            date = "Data",
            amount = "Kwota",
            fixedCurrency = "PLN",
            header = listOf("Data", "Kwota", id),
        )
        imports.saveProfile(profile("custom-1", "Bank A"))
        imports.saveProfile(profile("custom-2", "Bank B"))

        imports.renameProfile("custom-2", "Alior")
        assertEquals(listOf("Alior", "Bank A"), imports.observeSavedProfiles().first().map { it.bankName })

        imports.deleteProfile("custom-2")
        assertEquals(listOf("custom-1"), imports.observeSavedProfiles().first().map { it.id })
    }

    private suspend fun twoAccounts(): Pair<Account, Account> {
        accounts.addAccount("XTB")
        val (cash, broker) = accounts.observeAccounts().first().sortedBy { it.id }
        return cash to broker
    }

    private suspend fun allTransfers() = transfers.observeTransfers(
        DateRange(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 12, 31)),
    ).first()

    private suspend fun addThree() {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 5)
        listOf("A", "B", "C").forEach {
            transactions.addTransaction(TransactionInput(it, 100, "PLN", date, account.id, expense.id, null))
        }
    }

    @Test
    fun refundLinksReachBothMonthsAndGoWithEitherTransaction() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        transactions.addTransaction(TransactionInput("Present", 20000, "PLN", LocalDate.of(2026, 11, 20), account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("From Mum", 25000, "PLN", LocalDate.of(2026, 12, 2), account.id, income.id, null))
        val (fromMum, present) = allTransactions()
        val link = RefundLink(fromMum.id, present.id, 20000)

        refunds.setLinksOfIncome(fromMum.id, listOf(link))

        // Each month gets the link, so the expense and the income can each be counted net.
        assertEquals(listOf(link), refunds.observeLinks(DateRange.month(YearMonth.of(2026, 11))).first())
        assertEquals(listOf(link), refunds.observeLinks(DateRange.month(YearMonth.of(2026, 12))).first())
        assertEquals(emptyList<RefundLink>(), refunds.observeLinks(DateRange.month(YearMonth.of(2026, 10))).first())

        // Setting links again replaces them.
        refunds.setLinksOfIncome(fromMum.id, listOf(link.copy(amountMinor = 15000)))
        assertEquals(listOf(link.copy(amountMinor = 15000)), refunds.getLinksOfIncome(fromMum.id))

        // Editing a transaction keeps its links; deleting one drops them.
        transactions.updateTransaction(
            present.id,
            TransactionInput("Present for Mum", 20000, "PLN", present.date, account.id, expense.id, null),
        )
        assertEquals(1, refunds.getLinksOfIncome(fromMum.id).size)
        transactions.deleteTransaction(present.id)
        assertEquals(emptyList<RefundLink>(), refunds.getLinksOfIncome(fromMum.id))
    }

    @Test
    fun anExpensesLinksAreReplacedWithoutTouchingWhatItsIncomesCoverElsewhere() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        val day = LocalDate.of(2026, 12, 2)
        transactions.addTransaction(TransactionInput("Concert", 20000, "PLN", day, account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("Netflix", 6000, "PLN", day, account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("From Ania", 25000, "PLN", day, account.id, income.id, null))
        val byTitle = allTransactions().associateBy { it.title }
        val fromAnia = byTitle.getValue("From Ania").id
        val concert = byTitle.getValue("Concert").id
        val netflix = byTitle.getValue("Netflix").id
        refunds.setLinksOfIncome(fromAnia, listOf(RefundLink(fromAnia, concert, 10000), RefundLink(fromAnia, netflix, 3000)))

        refunds.setLinksOfExpense(concert, listOf(RefundLink(fromAnia, concert, 15000)))

        assertEquals(listOf(RefundLink(fromAnia, concert, 15000)), refunds.getLinksOfExpense(concert))
        assertEquals(listOf(RefundLink(fromAnia, netflix, 3000)), refunds.getLinksOfExpense(netflix))
        refunds.setLinksOfExpense(concert, emptyList())
        assertEquals(listOf(RefundLink(fromAnia, netflix, 3000)), refunds.getAllLinks())
    }

    @Test
    fun aRefundLinkToAnExpenseInAnotherCurrencyComesWithWhatConvertsIt() = runBlocking {
        val account = accounts.observeAccounts().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().first()
        currencies.addCurrency("EUR")
        val paidOn = LocalDate.of(2026, 12, 2)
        transactions.addTransaction(TransactionInput("Concert", 5000, "EUR", LocalDate.of(2026, 11, 20), account.id, expense.id, null))
        transactions.addTransaction(TransactionInput("From Ania", 10000, "PLN", paidOn, account.id, income.id, null))
        val (fromAnia, concert) = allTransactions()

        refunds.setLinksOfIncome(fromAnia.id, listOf(RefundLink(fromAnia.id, concert.id, 10000)))

        val expected = RefundLink(fromAnia.id, concert.id, 10000, RefundConversion("PLN", paidOn, "EUR"))
        assertEquals(listOf(expected), refunds.getAllLinks())
        assertEquals(listOf(expected), refunds.getLinksOfIncome(fromAnia.id))
        assertEquals(listOf(expected), refunds.observeLinks(DateRange.month(YearMonth.of(2026, 11))).first())
    }

    private suspend fun allTransactions() = transactions.observeTransactions(
        DateRange(LocalDate.of(2000, 1, 1), LocalDate.of(2100, 12, 31)),
    ).first()
}
