package com.fborowy.finanse30

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.YearMonth
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the real app, from the UI down to the real database, the way a user would.
 *
 * Tests use a unique title and delete their own transaction, because the database isn't replaced.
 */
@RunWith(AndroidJUnit4::class)
class TransactionAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun addedExpenseAppearsInTheListWithItsDetails() {
        val title = uniqueTitle()

        openNewTransactionForm()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, "12,50")
        chooseCategory(GROCERY)
        tapSave()

        val row = hasText(title) and
            hasText(string(R.string.amount_expense, "12,50", "zł")) and
            hasText("$GROCERY · $CASH ·", substring = true)
        waitUntilExists(row)
        composeRule.onNode(row).assertIsDisplayed()

        deleteTransaction(title)
    }

    @Test
    fun addedIncomeUsesTheIncomeCategoriesAndAppearsInTheList() {
        val title = uniqueTitle()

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
            hasText(string(R.string.amount_income, "100,00", "zł")) and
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
        tapSave()

        waitUntilExists(hasText(string(R.string.error_missing_title)))
        composeRule.onNodeWithText(string(R.string.action_save)).assertExists()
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
        val title = uniqueTitle()

        openNewTransactionForm()
        enterText(R.string.field_title, title)
        enterText(R.string.field_amount, "1")
        chooseCategory(GROCERY)
        tapSave()
        waitUntilExists(hasText(title))

        composeRule.onNodeWithContentDescription(string(R.string.period_previous_month)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithContentDescription(string(R.string.period_next_month)).performClick()
        waitUntilExists(hasText(title))
        deleteTransaction(title)
    }

    private fun monthLabel(month: YearMonth): String {
        val name = composeRule.activity.resources.getStringArray(R.array.months)[month.monthValue - 1]
        return string(R.string.period_month, name, month.year)
    }

    private fun openNewTransactionForm() {
        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        // The source is preselected once the sources and categories have loaded.
        waitUntilExists(hasText(CASH))
    }

    private fun enterText(@StringRes label: Int, text: String) {
        composeRule.onNodeWithText(string(label)).performScrollTo().performTextInput(text)
    }

    private fun openCategoryMenu() {
        composeRule.onNodeWithText(string(R.string.field_category)).performScrollTo().performClick()
    }

    private fun chooseCategory(name: String) {
        openCategoryMenu()
        waitUntilExists(hasText(name))
        composeRule.onNodeWithText(name).performClick()
    }

    private fun tapSave() {
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()
    }

    private fun deleteTransaction(title: String) {
        composeRule.onNodeWithText(title).performClick()
        // Deleting is ignored until the form has loaded, which is when its title field is filled.
        waitUntilExists(hasText(title) and hasSetTextAction())
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty()
        }
    }

    /** Database work runs off the main thread, so the test rule can't wait for it by itself. */
    private fun waitUntilExists(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String =
        composeRule.activity.getString(id, *args)

    private fun uniqueTitle() = "Test ${UUID.randomUUID()}"

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L

        // The starting data the product promises, written out so that a change to it fails here.
        const val CASH = "Gotówka"
        const val GROCERY = "Zakupy spożywcze"
        const val ENTERTAINMENT = "Rozrywka"
        const val SALARY = "Wynagrodzenie"
    }
}
