package com.fborowy.finanse30

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.ui.transactions.TOTALS_TAG
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * Drives the real app, from the UI down to the real database, the way a user would.
 *
 * Tests use a unique title and delete their own transaction, because the database isn't replaced.
 */
@RunWith(AndroidJUnit4::class)
class TransactionAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    /**
     * Shows the newest first, so an entry a test adds today is at the top of the list. The tests
     * share one database, and oldest first, entries left by earlier tests push it below the screen,
     * where the list hasn't drawn it.
     */
    @Before
    fun showNewestFirst() {
        composeRule.onNodeWithContentDescription(string(R.string.action_sort)).performClick()
        val newest = hasText(string(R.string.sort_newest)) and hasAnyAncestor(isPopup())
        waitUntilExists(newest)
        composeRule.onNode(newest).performClick()
        composeRule.waitUntilNoNodes(isPopup(), TIMEOUT_MILLIS)
    }

    @Test
    fun addedExpenseAppearsInTheListWithItsDetails() {
        val title = named("Biedronka")

        openNewTransactionForm()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, "12,50")
        chooseCategory(GROCERY)
        tapSave()

        val row = hasText(title) and
            hasText(string(R.string.amount_expense, amount("12,50"), PLN)) and
            hasText("$GROCERY · $CASH ·", substring = true)
        waitUntilExists(row)
        composeRule.onNode(row).assertIsDisplayed()

        deleteTransaction(title)
    }

    @Test
    fun aCategoryAndAnAccountAddedFromTheFormAreChosenForTheExpense() {
        val title = named("Ice cream")
        val category = named("Sweets")
        val account = named("Wallet")

        openNewTransactionForm()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, "8")

        openCategoryMenu()
        chooseInMenu(string(R.string.category_new))
        addInDialog(category)
        waitUntilExists(hasText(category))

        openMenu(R.string.field_account)
        chooseInMenu(string(R.string.account_new))
        addInDialog(account)
        waitUntilExists(hasText(account))
        tapSave()

        waitUntilExists(hasText(title) and hasText("$category · $account ·", substring = true))
        deleteTransaction(title)
    }

    @Test
    fun addedIncomeUsesTheIncomeCategoriesAndAppearsInTheList() {
        val title = named("Withdrawal")

        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_income)).performClick()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, "100")

        openCategoryMenu()
        waitUntilExists(hasText(SALARY))
        composeRule.onNodeWithText(GROCERY).assertDoesNotExist()
        composeRule.onNodeWithText(ENTERTAINMENT).assertDoesNotExist()
        composeRule.onNodeWithText(SALARY).performClick()
        tapSave()

        val row = hasText(title) and
            hasText(string(R.string.amount_income, amount("100,00"), PLN)) and
            hasText("$SALARY · $CASH ·", substring = true)
        waitUntilExists(row)
        composeRule.onNode(row).assertIsDisplayed()

        deleteTransaction(title)
    }

    @Test
    fun savingWithoutATitleShowsAnErrorAndStaysOnTheForm() {
        openNewTransactionForm()
        enterText(R.string.field_amount, "12,50")
        chooseCategory(GROCERY)
        tapSaveExpectingError()

        waitUntilExists(hasText(string(R.string.error_missing_title)))
        composeRule.onNodeWithText(string(R.string.action_save)).assertExists()
    }

    @Test
    fun savingAnEmptyFormMarksEveryFieldThatNeedsFilling() {
        openNewTransactionForm()
        tapSaveExpectingError()

        waitUntilExists(hasText(string(R.string.error_missing_title)))
        composeRule.onNodeWithText(string(R.string.error_invalid_amount)).assertExists()
        composeRule.onNodeWithText(string(R.string.error_missing_category)).assertExists()
    }

    @Test
    fun savingAnEmptyTransferMarksEveryFieldThatNeedsFilling() {
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        tapSaveExpectingError()

        waitUntilExists(hasText(string(R.string.error_invalid_amount)))
        composeRule.onNodeWithText(string(R.string.error_missing_to_account)).assertExists()
    }

    @Test
    fun theListStartsOnTheCurrentMonthAndTheArrowsChangeIt() {
        val now = YearMonth.now()
        val previous = now.minusMonths(1)

        composeRule.onNodeWithText(monthLabel(now)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(string(R.string.period_previous_month)).performClick()
        composeRule.onNodeWithText(monthLabel(previous)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(string(R.string.period_next_month)).performClick()
        composeRule.onNodeWithText(monthLabel(now)).assertIsDisplayed()
    }

    @Test
    fun anExpenseAddedTodayIsCountedInTheCurrentMonthOnly() {
        val title = named("Coffee")

        openNewTransactionForm()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, "1")
        chooseCategory(GROCERY)
        tapSave()
        waitUntilExists(hasText(title))

        composeRule.onNodeWithContentDescription(string(R.string.period_previous_month)).performClick()
        composeRule.waitUntilNoNodes(hasText(title), TIMEOUT_MILLIS)

        composeRule.onNodeWithContentDescription(string(R.string.period_next_month)).performClick()
        waitUntilExists(hasText(title))
        deleteTransaction(title)
    }

    @Test
    fun theWholeHistoryListsEverythingWithoutMonthArrows() {
        val title = named("Coffee")
        addExpense(title, "1")
        waitUntilExists(hasText(title))

        composeRule.onNodeWithText(monthLabel(YearMonth.now())).performClick()
        composeRule.onNodeWithText(string(R.string.period_all)).performClick()

        waitUntilExists(hasText(string(R.string.period_all)))
        composeRule.onNodeWithContentDescription(string(R.string.period_previous_month)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.period_next_month)).assertDoesNotExist()
        waitUntilExists(hasText(title))
        deleteTransaction(title)
    }

    @Test
    fun aChosenYearIsShownWholeAndTheArrowsMoveByAYear() {
        val title = named("Coffee")
        val year = YearMonth.now().year
        addExpense(title, "1")
        waitUntilExists(hasText(title))

        composeRule.onNodeWithText(monthLabel(YearMonth.now())).performClick()
        composeRule.onNodeWithText(string(R.string.period_pick_year)).performClick()
        composeRule.onNodeWithText(string(R.string.action_ok)).performClick()

        waitUntilExists(hasText(year.toString()))
        waitUntilExists(hasText(title))
        composeRule.onNodeWithContentDescription(string(R.string.period_previous_year)).performClick()
        waitUntilExists(hasText((year - 1).toString()))
        composeRule.waitUntilNoNodes(hasText(title), TIMEOUT_MILLIS)

        composeRule.onNodeWithContentDescription(string(R.string.period_next_year)).performClick()
        waitUntilExists(hasText(title))
        deleteTransaction(title)
    }

    @Test
    fun expensesInANewGroupShowAsOneRowThatExpandsToShowThem() {
        val group = named("Trip")
        val first = named("Hotel")
        val second = named("Dinner")

        openNewTransactionForm()
        enterText(R.string.field_title, first)
        enterText(R.string.field_amount, "10")
        chooseCategory(GROCERY)
        openGroupMenu()
        composeRule.onNodeWithText(string(R.string.group_new)).performClick()
        composeRule.onNodeWithText(string(R.string.group_name)).performTextInput(group)
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        // The group is saved off the main thread; the dialog closes once it's selected.
        composeRule.waitUntilNoNodes(hasText(string(R.string.group_name)), TIMEOUT_MILLIS)
        composeRule.onNodeWithText(group).assertExists()
        tapSave()

        openNewTransactionForm()
        enterText(R.string.field_title, second)
        enterText(R.string.field_amount, "20")
        chooseCategory(GROCERY)
        openGroupMenu()
        waitUntilExists(hasText(group))
        composeRule.onNodeWithText(group).performClick()
        tapSave()

        val groupRow = hasText(group) and
            hasText(groupCount(2), substring = true) and
            hasText(string(R.string.amount_expense, amount("30,00"), PLN))
        waitUntilExists(groupRow)
        composeRule.onNodeWithText(first).assertDoesNotExist()
        composeRule.onNodeWithText(second).assertDoesNotExist()

        composeRule.onNode(groupRow).performClick()
        waitUntilExists(hasText(first))
        waitUntilExists(hasText(second))

        deleteTransaction(first)
        deleteTransaction(second)
    }

    @Test
    fun selectedTransactionsCanBeMovedIntoANewGroupAndOutAgain() {
        val group = named("Renovation")
        val first = named("Farba")
        val second = named("Brushes")
        addExpense(first, "10")
        addExpense(second, "20")
        waitUntilExists(hasText(first))
        waitUntilExists(hasText(second))

        composeRule.onNodeWithText(first).performTouchInput { longClick() }
        composeRule.onNodeWithText(string(R.string.selection_count, 1)).assertExists()
        composeRule.onNodeWithText(second).performClick()
        composeRule.onNodeWithText(string(R.string.selection_count, 2)).assertExists()

        composeRule.onNodeWithText(string(R.string.action_to_group)).performClick()
        composeRule.onNodeWithText(string(R.string.group_new)).performClick()
        composeRule.onNodeWithText(string(R.string.group_name)).performTextInput(group)
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()

        val groupRow = hasText(group) and hasText(groupCount(2), substring = true)
        waitUntilExists(groupRow)
        composeRule.onNodeWithText(first).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.selection_count, 2)).assertDoesNotExist()

        composeRule.onNode(groupRow).performTouchInput { longClick() }
        composeRule.onNodeWithText(string(R.string.selection_count, 2)).assertExists()
        composeRule.onNodeWithText(string(R.string.action_to_group)).performClick()
        composeRule.onNodeWithText(string(R.string.group_remove)).performClick()

        waitUntilExists(hasText(first))
        waitUntilExists(hasText(second))
        composeRule.onNodeWithText(group).assertDoesNotExist()

        deleteTransaction(first)
        deleteTransaction(second)
    }

    @Test
    fun selectedTransactionsAndAGroupTheyEmptyCanBeDeletedTogether() {
        val group = named("Trip")
        val first = named("Hotel")
        val second = named("Train")
        val kept = named("Bread")
        addExpense(first, "10")
        addExpense(second, "20")
        addExpense(kept, "5")
        waitUntilExists(hasText(second))

        composeRule.onNodeWithText(first).performTouchInput { longClick() }
        composeRule.onNodeWithText(second).performClick()
        composeRule.onNodeWithText(string(R.string.action_to_group)).performClick()
        composeRule.onNodeWithText(string(R.string.group_new)).performClick()
        composeRule.onNodeWithText(string(R.string.group_name)).performTextInput(group)
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        val groupRow = hasText(group) and hasText(groupCount(2), substring = true)
        waitUntilExists(groupRow)

        composeRule.onNode(groupRow).performTouchInput { longClick() }
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        val title = composeRule.activity.resources.getQuantityString(R.plurals.delete_transactions_title, 2, 2)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        composeRule.waitUntilNoNodes(hasText(group), TIMEOUT_MILLIS)
        composeRule.onNodeWithText(string(R.string.selection_count, 2)).assertDoesNotExist()
        composeRule.onNodeWithText(first).assertDoesNotExist()
        composeRule.onNodeWithText(kept).assertExists()

        deleteTransaction(kept)
    }

    @Test
    fun anAccountDeletedWithItsEntriesLeavesItsTransferOnCashAsAnExpense() {
        val account = named("Main account")
        val title = named("Top-up")
        addAccount(account)
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        enterText(R.string.field_title_optional, title)
        enterText(R.string.field_amount, "40")
        openMenu(R.string.field_to)
        chooseInMenu(account)
        tapSave()
        waitUntilExists(hasText(title))

        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(account)) }.isSuccess
        }
        composeRule.onNodeWithText(account).performClick()
        waitUntilExists(hasContentDescription(string(R.string.balance_add)))
        composeRule.onNodeWithContentDescription(string(R.string.action_edit)).performClick()
        waitUntilExists(hasText(string(R.string.name_edit_title)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        // Deleting entries can't be undone, so nothing is chosen to begin with.
        waitUntilExists(hasText(string(R.string.delete_with_entries)))
        composeRule.onNodeWithText(string(R.string.action_delete)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.delete_with_entries)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        waitUntilExists(hasText(string(R.string.delete_with_entries_title, account)))
        composeRule.onNodeWithText(string(R.string.action_delete)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.delete_expense_category)).performClick()
        waitUntilExists(hasText(GROCERY))
        composeRule.onNodeWithText(GROCERY).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        // The account's screen closes, and the money that left cash stays there as an expense.
        waitUntilExists(hasText(string(R.string.accounts_new)))
        composeRule.onNodeWithText(account).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        waitUntilExists(hasText(title) and hasText(string(R.string.amount_expense, amount("40,00"), PLN)))
        deleteTransaction(title)
    }

    @Test
    fun aTransferAndABalanceCorrectionAreSelectedAndDeletedTogetherButCantBeGrouped() {
        val account = named("Main account")
        val title = named("Top-up")
        addAccount(account)
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        enterText(R.string.field_title_optional, title)
        enterText(R.string.field_amount, "40")
        openMenu(R.string.field_to)
        chooseInMenu(account)
        tapSave()
        waitUntilExists(hasText(title))

        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(account)) }.isSuccess
        }
        composeRule.onNodeWithText(account).performClick()
        waitUntilExists(hasContentDescription(string(R.string.balance_add)))
        composeRule.onNodeWithContentDescription(string(R.string.balance_add)).performClick()
        composeRule.onNodeWithText(string(R.string.field_balance)).performTextInput("100")
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(string(R.string.balance_today)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()

        val correction = hasText(string(R.string.correction_opening_title)) and hasText("$account · ", substring = true)
        // Each row is brought on screen before it's tapped: starting the selection moves the list.
        waitUntilExists(hasText(title))
        composeRule.onNodeWithText(title).performScrollTo().performTouchInput { longClick() }
        waitUntilExists(hasText(string(R.string.selection_count, 1)))
        // Earlier tests' corrections on the same day can push it off the screen, where the list
        // hasn't drawn it yet.
        // The innermost list: the month pager around it scrolls too, to other months.
        val innermostList = hasScrollToNodeAction() and !hasAnyDescendant(hasScrollToNodeAction())
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(innermostList).performScrollToNode(correction) }.isSuccess
        }
        composeRule.onNode(correction).performScrollTo().performClick()
        waitUntilExists(hasText(string(R.string.selection_count, 2)))
        composeRule.onNodeWithText(string(R.string.action_to_group)).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        val dialogTitle = composeRule.activity.resources.getQuantityString(R.plurals.delete_entries_title, 2, 2)
        composeRule.onNodeWithText(dialogTitle).assertExists()
        composeRule.onNodeWithText(string(R.string.delete_corrections_note)).assertExists()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodes(correction).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(string(R.string.selection_count, 2)).assertDoesNotExist()
    }

    @Test
    fun aTransferAppearsInTheListWithoutChangingTotalsAndCanBeEditedAndDeleted() {
        val broker = named("XTB")
        val title = named("Deposit to XTB")
        addAccount(broker)
        val totalsBefore = totalsText()
        assertTrue(totalsBefore.contains(string(R.string.totals_expenses)))

        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        enterText(R.string.field_amount, "250")
        openMenu(R.string.field_to)
        chooseInMenu(broker)
        tapSave()

        val row = hasText(string(R.string.transfer_route, CASH, broker)) and
            hasText(string(R.string.amount_plain, amount("250,00"), PLN))
        waitUntilExists(row)
        assertEquals(totalsBefore, totalsText())

        composeRule.onNode(row).performClick()
        waitUntilExists(hasText(string(R.string.edit_transfer_title)))
        waitUntilExists(hasText(broker))
        composeRule.onNodeWithText(string(R.string.type_expense)).assertIsNotEnabled()
        enterText(R.string.field_title_optional, title)
        tapSave()

        waitUntilExists(hasText(title) and hasText(string(R.string.amount_plain, amount("250,00"), PLN)))
        deleteTransaction(title)
    }

    @Test
    fun anAccountsScreenOpensItsBalanceChart() {
        val account = named("Main account")
        addAccount(account)
        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(account)) }.isSuccess
        }
        composeRule.onNode(hasText(account) and hasClickAction()).performClick()
        waitUntilExists(hasText(string(R.string.entered_balances_empty)))

        val showOnChart = hasText(string(R.string.balance_show_on_chart)) and hasClickAction()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(showOnChart)
        composeRule.onNode(showOnChart).performClick()

        // The Charts tab scrolls down to the balance, far below the first charts, and picks the account.
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onAllNodesWithText(string(R.string.charts_balance)).onFirst().assertIsDisplayed() }.isSuccess
        }
        // The account's own screen is gone by now, so its name is the account chip's.
        composeRule.onNode(hasText(account) and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun aBalanceEnteredOnAnAccountShowsOnItsScreenAndOnTheKontaTab() {
        val account = named("Main account")
        val balance = string(R.string.amount_plain, amount("500,00"), PLN)
        addAccount(account)
        val totalsBefore = totalsText()

        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        waitUntilExists(hasText(account) and hasText(string(R.string.amount_plain, amount("0,00"), PLN)))
        composeRule.onNodeWithText(account).performClick()
        waitUntilExists(hasText(string(R.string.entered_balances_empty)))

        composeRule.onNodeWithContentDescription(string(R.string.balance_add)).performClick()
        composeRule.onNodeWithText(string(R.string.field_balance)).performTextInput("500")
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()

        waitUntilExists(hasText(string(R.string.balance_today)) and hasText(balance))
        // With nothing recorded before it, the whole first balance is what the account started with.
        waitUntilExists(hasText(string(R.string.balance_opening, string(R.string.amount_income, amount("500,00"), PLN)), substring = true))

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        waitUntilExists(hasText(account) and hasText(balance))

        // The list shows the entry as the account's starting balance, without counting it as income.
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        val row = hasText(string(R.string.correction_opening_title)) and
            hasText("$account · ", substring = true) and
            hasText(string(R.string.amount_income, amount("500,00"), PLN))
        waitUntilExists(row)
        composeRule.onNode(row).performScrollTo().assertIsDisplayed()
        assertEquals(totalsBefore, totalsText())
    }

    @Test
    fun aTransferToAnInvestmentAccountShowsAsPaidInAndItsValueGivesTheGain() {
        val broker = named("XTB")
        val title = named("Deposit to XTB")
        addAccount(broker)

        composeRule.onNodeWithText(string(R.string.investments_title)).performClick()
        waitUntilExists(hasText(string(R.string.investments_choose_accounts)))
        composeRule.onNodeWithText(string(R.string.investments_choose_accounts)).performClick()
        waitUntilExists(hasText(broker))
        composeRule.onNodeWithText(broker).performClick()
        composeRule.onNodeWithText(string(R.string.action_ok)).performClick()
        val emptyAccount = hasText(broker) and hasText(string(R.string.amount_plain, amount("0,00"), PLN))
        waitUntilExists(emptyAccount)

        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        enterText(R.string.field_title_optional, title)
        enterText(R.string.field_amount, "250")
        openMenu(R.string.field_to)
        chooseInMenu(broker)
        tapSave()
        waitUntilExists(hasText(title))

        composeRule.onNodeWithText(string(R.string.investments_title)).performClick()
        val paidAccount = hasText(broker) and hasText(string(R.string.amount_plain, amount("250,00"), PLN))
        waitUntilExists(paidAccount)
        composeRule.onNode(paidAccount).performScrollTo().assertIsDisplayed()

        // The account is worth PLN 300 after PLN 250 went in: a gain of PLN 50, which is 20%.
        composeRule.onNode(paidAccount).performClick()
        waitUntilExists(hasText(string(R.string.entered_balances_empty)))
        composeRule.onNodeWithContentDescription(string(R.string.balance_add)).performClick()
        composeRule.onNodeWithText(string(R.string.field_balance)).performTextInput("300")
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(string(R.string.balance_today)) and hasText(string(R.string.amount_plain, amount("300,00"), PLN)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        val gain = string(
            R.string.gain_with_percent,
            string(R.string.amount_income, amount("50,00"), PLN),
            string(R.string.percent_positive, amount("20,00")),
        )
        val valuedAccount = hasText(broker) and hasText(gain)
        waitUntilExists(valuedAccount)
        composeRule.onNode(valuedAccount).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        waitUntilExists(hasText(title))
        deleteTransaction(title)
    }

    @Test
    fun anAccountWithoutABalanceCountsItsBalanceFromZero() {
        val account = named("ING inwestycje")
        val title = named("Deposit")
        addAccount(account)
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        enterText(R.string.field_title_optional, title)
        enterText(R.string.field_amount, "250")
        openMenu(R.string.field_to)
        chooseInMenu(account)
        tapSave()
        waitUntilExists(hasText(title))

        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(account))
        composeRule.onNodeWithText(account).performClick()
        waitUntilExists(hasText(string(R.string.balance_today)) and hasText(string(R.string.amount_plain, amount("250,00"), PLN)))
        waitUntilExists(hasText(string(R.string.entered_balances_empty)))

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        waitUntilExists(hasText(title))
        deleteTransaction(title)
    }

    @Test
    fun kindChipsNarrowTheListAndTheTotals() {
        val expense = named("Cinema")
        val income = named("Bonus")
        addExpense(expense, "30")
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_income)).performClick()
        enterText(R.string.field_title, income)
        enterText(R.string.field_amount, "100")
        chooseCategory(SALARY)
        tapSave()
        waitUntilExists(hasText(income))

        tapKindChip(R.string.totals_incomes)
        waitUntilExists(hasText(income))
        composeRule.onNodeWithText(expense).assertDoesNotExist()
        val totals = totalsText()
        assertTrue(totals.contains(string(R.string.totals_incomes)))
        assertTrue(!totals.contains(string(R.string.totals_expenses)))

        tapKindChip(R.string.totals_incomes)
        tapKindChip(R.string.filter_transfers)
        composeRule.onNodeWithTag(TOTALS_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(income).assertDoesNotExist()

        tapKindChip(R.string.filter_transfers)
        waitUntilExists(hasText(expense))
        deleteTransaction(expense)
        deleteTransaction(income)
    }

    @Test
    fun theAccountChipNarrowsTheListAndTheTotalsToOneAccount() {
        val account = named("Test account")
        val onAccount = named("Book")
        val inCash = named("Ticket")
        addAccount(account)
        openNewTransactionForm()
        enterText(R.string.field_title, onAccount)
        enterText(R.string.field_amount, "12")
        chooseCategory(GROCERY)
        openMenu(R.string.field_account)
        composeRule.onNodeWithText(account).performScrollTo().performClick()
        tapSave()
        waitUntilExists(hasText(onAccount))
        addExpense(inCash, "34")
        waitUntilExists(hasText(inCash))

        tapChip(string(R.string.filter_all_accounts))
        composeRule.onNodeWithText(account).performScrollTo().performClick()
        waitUntilExists(hasText(onAccount))
        composeRule.onNodeWithText(inCash).assertDoesNotExist()
        val totals = totalsText()
        assertTrue(totals.contains(amount("12,00")))
        assertTrue(!totals.contains(amount("34,00")))

        // Back to every account.
        tapChip(account)
        composeRule.onNodeWithText(string(R.string.filter_all_accounts)).performClick()
        waitUntilExists(hasText(inCash))
        deleteTransaction(onAccount)
        deleteTransaction(inCash)
    }

    @Test
    fun theCategoryChipNarrowsTheListAndTheTotalsToTheTickedCategories() {
        val groceries = named("Bread")
        val fun_ = named("Cinema")
        addExpense(groceries, "12")
        waitUntilExists(hasText(groceries))
        openNewTransactionForm()
        enterText(R.string.field_title, fun_)
        enterText(R.string.field_amount, "34")
        chooseCategory(ENTERTAINMENT)
        tapSave()
        waitUntilExists(hasText(fun_))

        tapChip(string(R.string.filter_all_categories))
        composeRule.onNode(hasText(ENTERTAINMENT) and hasClickAction()).performClick()
        composeRule.onNodeWithText(string(R.string.action_ok)).performClick()
        waitUntilExists(hasText(fun_))
        composeRule.onNodeWithText(groceries).assertDoesNotExist()
        val totals = totalsText()
        assertTrue(totals.contains(amount("34,00")))
        assertTrue(!totals.contains(amount("12,00")))

        // Clearing the ticks shows every category again.
        tapChip(ENTERTAINMENT)
        composeRule.onNodeWithText(string(R.string.action_clear)).performClick()
        composeRule.onNodeWithText(string(R.string.action_ok)).performClick()
        waitUntilExists(hasText(groceries))
        deleteTransaction(groceries)
        deleteTransaction(fun_)
    }

    @Test
    fun anIncomePayingBackAnExpenseCountsOnlyItsRestAsIncome() {
        val present = named("Present for Mum")
        val fromMum = named("From Mum")
        addExpense(present, "200")
        waitUntilExists(hasText(present))

        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_income)).performClick()
        enterText(R.string.field_title, fromMum)
        enterText(R.string.field_amount, "250")
        chooseCategory(SALARY)
        composeRule.onNodeWithText(string(R.string.refund_add)).performScrollTo().performClick()
        val inPicker = hasText(present) and hasAnyAncestor(isDialog())
        waitUntilExists(inPicker)
        composeRule.onNode(inPicker).performClick()
        // The amount starts at what's left of both: all PLN 200 of the present.
        waitUntilExists(hasSetTextAction() and hasText(amount("200,00")))
        tapSave()

        // Each row shows what it counts, with the full and linked amounts under it, each with its arrow.
        waitUntilExists(
            hasText(present) and hasText(string(R.string.amount_plain, amount("200,00"), PLN)) and
                hasContentDescription(string(R.string.linked_spent)) and hasContentDescription(string(R.string.linked_paid_back)),
        )
        waitUntilExists(
            hasText(fromMum) and hasText(string(R.string.amount_plain, amount("250,00"), PLN)) and hasText(string(R.string.amount_plain, amount("200,00"), PLN)) and
                hasContentDescription(string(R.string.linked_received)) and hasContentDescription(string(R.string.linked_covered)),
        )
        waitUntilExists(hasText(string(R.string.amount_plain, amount("0,00"), PLN)))
        waitUntilExists(hasText(string(R.string.amount_income, amount("50,00"), PLN)))
        assertTrue(totalsText().contains(amount("50,00")))

        // Paying back more than the present cost is refused.
        composeRule.onNodeWithText(fromMum).performClick()
        waitUntilExists(hasSetTextAction() and hasText(amount("200,00")))
        composeRule.onNode(hasSetTextAction() and hasText(amount("200,00"))).performScrollTo().performTextReplacement("300")
        tapSaveExpectingError()
        waitUntilExists(hasText(string(R.string.error_refund_more_than_left, amount("200,00"), PLN)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        deleteTransaction(fromMum)
        deleteTransaction(present)
    }

    @Test
    fun anExpenseCanBeCoveredByAnIncomeFromItsOwnForm() {
        val fromAnia = named("From Ania for the ticket")
        val concert = named("Concert tickets")
        openNewTransactionForm()
        composeRule.onNodeWithText(string(R.string.type_income)).performClick()
        enterText(R.string.field_title, fromAnia)
        enterText(R.string.field_amount, "100")
        chooseCategory(SALARY)
        tapSave()
        waitUntilExists(hasText(fromAnia))

        openNewTransactionForm()
        enterText(R.string.field_title, concert)
        enterText(R.string.field_amount, "250")
        chooseCategory(GROCERY)
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText(string(R.string.cover_add)).performScrollTo().performClick()
        val inPicker = hasText(fromAnia) and hasAnyAncestor(isDialog())
        waitUntilExists(inPicker)
        composeRule.onNode(inPicker).performClick()
        // The amount starts at what's left of both: all PLN 100 of the income.
        waitUntilExists(hasSetTextAction() and hasText(amount("100,00")))
        tapSave()

        // The income shows what it covers, and the expense what was paid back of it.
        waitUntilExists(
            hasText(fromAnia) and hasContentDescription(string(R.string.linked_covered)),
        )
        waitUntilExists(
            hasText(concert) and hasText(string(R.string.amount_plain, amount("250,00"), PLN)) and
                hasContentDescription(string(R.string.linked_paid_back)),
        )

        // Covering with more than the income has is refused.
        composeRule.onNodeWithText(concert).performClick()
        waitUntilExists(hasSetTextAction() and hasText(amount("100,00")))
        composeRule.onNode(hasSetTextAction() and hasText(amount("100,00"))).performScrollTo().performTextReplacement("150")
        tapSaveExpectingError()
        waitUntilExists(hasText(string(R.string.error_cover_more_than_left, amount("100,00"), PLN)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        deleteTransaction(concert)
        deleteTransaction(fromAnia)
    }

    /**
     * Taps the chip labelled [label]: the clickable node with it, other than the totals, which show
     * the same labels and can be tapped for their details. The chip row scrolls sideways on a narrow
     * screen, so the chip is scrolled into view first.
     */
    private fun tapChip(label: String) {
        composeRule.onNode(hasText(label) and hasClickAction() and !hasTestTag(TOTALS_TAG)).performScrollTo().performClick()
    }

    /** The chip, not the totals line with the same label. */
    private fun tapKindChip(@StringRes label: Int) = tapChip(string(label))

    private fun addAccount(name: String) {
        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.onNodeWithText(string(R.string.accounts_new)).performTextInput(name)
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        // An open keyboard shrinks the list, and a row below it isn't drawn, so it can't be found.
        Espresso.closeSoftKeyboard()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name)) }.isSuccess
        }
        waitUntilExists(hasText(name) and hasSetTextAction().not())
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))
    }

    private fun totalsText(): String =
        composeRule.onNodeWithTag(TOTALS_TAG).fetchSemanticsNode().config
            .getOrElse(SemanticsProperties.Text) { emptyList() }
            .joinToString(" ") { it.text }

    private fun addExpense(title: String, amount: String) {
        openNewTransactionForm()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, amount)
        chooseCategory(GROCERY)
        tapSave()
    }

    private fun openGroupMenu() {
        openMenu(R.string.field_group)
    }

    private fun groupCount(count: Int): String =
        composeRule.activity.resources.getQuantityString(R.plurals.transaction_count, count, count)

    private fun monthLabel(month: YearMonth): String {
        val name = composeRule.activity.resources.getStringArray(R.array.months)[month.monthValue - 1]
        return string(R.string.period_month, name, month.year)
    }

    private fun openNewTransactionForm() {
        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        // The account is preselected once the accounts and categories have loaded.
        waitUntilExists(hasText(CASH))
    }

    private fun enterText(@StringRes label: Int, text: String) {
        composeRule.onNodeWithText(string(label)).performScrollTo().performTextInput(text)
    }

    private fun openCategoryMenu() {
        openMenu(R.string.field_category)
    }

    private fun chooseCategory(name: String) {
        openCategoryMenu()
        chooseInMenu(name)
    }

    /**
     * Opens the drop-down field labelled [label] and waits for its menu. The keyboard is closed
     * first: a tap on the field right after typing, with the keyboard still open, left the menu
     * closed on a slow emulator.
     */
    private fun openMenu(@StringRes label: Int) {
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText(string(label)).performScrollTo().performClick()
        waitUntilExists(isPopup())
    }

    /**
     * Taps [text] in the open drop-down menu. The menu scrolls once earlier tests have added many
     * accounts or categories, and a tap on an item below its visible part would land outside it.
     */
    private fun chooseInMenu(text: String) {
        waitUntilExists(hasText(text))
        composeRule.onNodeWithText(text).performScrollTo().performClick()
    }

    /** Types [name] into the open new-name dialog and waits for it to close. */
    private fun addInDialog(name: String) {
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        waitUntilExists(field)
        composeRule.onNode(field).performTextInput(name)
        composeRule.onNode(hasText(string(R.string.action_add)) and hasAnyAncestor(isDialog())).performClick()
        // The item is saved off the main thread; the dialog closes once it's chosen.
        composeRule.waitUntilNoNodes(isDialog(), TIMEOUT_MILLIS)
    }

    /**
     * Saves and waits for the form to close. On a slow emulator the form is still shown for a
     * while, and its title field alone would satisfy a wait for the new row's title.
     */
    private fun tapSave() {
        tapSaveExpectingError()
        composeRule.waitUntilNoNodes(hasText(string(R.string.action_save)), TIMEOUT_MILLIS)
    }

    /**
     * Saves a form that is expected to stay open with an error. The keyboard is closed first, as for
     * a menu: a tap right after typing, while the keyboard was still opening, missed Save on CI.
     */
    private fun tapSaveExpectingError() {
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()
    }

    private fun deleteTransaction(title: String) {
        composeRule.onNodeWithText(title).performClick()
        // Deleting is ignored until the form has loaded, which is when its title field is filled.
        waitUntilExists(hasText(title) and hasSetTextAction())
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        composeRule.waitUntilNoNodes(hasText(title), TIMEOUT_MILLIS)
    }

    /** Database work runs off the main thread, so the test rule can't wait for it by itself. */
    private fun waitUntilExists(matcher: SemanticsMatcher) = composeRule.waitUntilNodes(matcher, timeoutMillis = TIMEOUT_MILLIS)

    private fun string(@StringRes id: Int, vararg args: Any): String =
        composeRule.activity.getString(id, *args)

    // The database is shared between tests and runs, so a number keeps each name apart.
    private fun named(name: String) = "$name ${Random.nextInt(1000, 10000)}"

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L

        // The starting data the product promises, written out so that a change to it fails here.
    }
}
