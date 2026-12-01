package com.fborowy.finanse30

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.random.Random
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Renaming, merging and deleting on the list screens, through the real app and database. */
@RunWith(AndroidJUnit4::class)
class NameEditingAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun renamingACategoryToATakenNameMergesItAndDeletingItMovesItsExpenses() {
        val food = named("Jedzenie")
        val shopping = named("Sklep")
        val title = named("Obiad")

        openCategories()
        addName(R.string.categories_new, food)
        addName(R.string.categories_new, shopping)
        goBack()
        addExpense(title, category = food)
        waitUntilExists(hasText("$food · $CASH ·", substring = true))

        openCategories()
        openItem(food)
        composeRule.onNode(hasSetTextAction() and hasText(food)).performTextReplacement(shopping)
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(string(R.string.merge_title)))
        composeRule.onNodeWithText(string(R.string.action_merge)).performClick()
        waitUntilGone(hasText(food))
        goBack()
        waitUntilExists(hasText("$shopping · $CASH ·", substring = true))

        openCategories()
        openItem(shopping)
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.delete_named_title, shopping)))
        // The category list behind the dialog shows the name too.
        composeRule.onNode(hasText(GROCERY) and isSelectable()).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilGone(hasText(shopping))
        goBack()
        waitUntilExists(hasText("$GROCERY · $CASH ·", substring = true) and hasText(title))

        deleteTransaction(title)
    }

    @Test
    fun anOwnersNameIsAddedOnceAndCanBeDeleted() {
        val name = named("Anna Testowa")
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.owners_title)).performClick()
        waitUntilExists(hasText(string(R.string.owners_hint)))

        addName(R.string.owners_new, name)
        composeRule.onNodeWithText(string(R.string.owners_new)).performTextInput(name.uppercase())
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        waitUntilExists(hasText(string(R.string.error_name_exists)))
        composeRule.onNodeWithText(string(R.string.owners_new)).performTextReplacement("")

        openItem(name)
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.delete_named_title, name)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilGone(hasText(name))
    }

    @Test
    fun anAddedCurrencyCanBeRemovedButTheDefaultOneCannot() {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.currencies_title)).performClick()
        waitUntilExists(hasText("PLN"))
        composeRule.onNodeWithContentDescription(string(R.string.currencies_add)).performClick()
        composeRule.onNodeWithText(string(R.string.currencies_search)).performTextInput("ISK")
        waitUntilExists(hasText("ISK") and hasClickAction() and hasSetTextAction().not())
        composeRule.onNode(hasText("ISK") and hasClickAction() and hasSetTextAction().not()).performClick()

        waitUntilExists(hasContentDescription(string(R.string.currencies_remove, "ISK")))
        composeRule.onNodeWithContentDescription(string(R.string.currencies_remove, "PLN")).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.currencies_remove, "ISK")).performClick()

        waitUntilGone(hasText("ISK"))
    }

    private fun openCategories() {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.categories_title)).performClick()
        waitUntilExists(hasText(GROCERY))
    }

    private fun addName(@StringRes label: Int, name: String) {
        composeRule.onNodeWithText(string(label)).performTextInput(name)
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        waitUntilExists(hasText(name) and hasSetTextAction().not())
    }

    private fun openItem(name: String) {
        waitUntilExists(hasText(name) and hasClickAction())
        composeRule.onNode(hasText(name) and hasClickAction()).performScrollTo().performClick()
        waitUntilExists(hasText(string(R.string.name_edit_title)))
    }

    private fun goBack() {
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))
    }

    private fun addExpense(title: String, category: String) {
        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        waitUntilExists(hasText(CASH))
        composeRule.onNodeWithText(string(R.string.field_title)).performScrollTo().performTextInput(title)
        composeRule.onNodeWithText(string(R.string.field_amount)).performScrollTo().performTextInput("15")
        // The keyboard is closed first: a tap on the field with it still open can leave the menu closed.
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText(string(R.string.field_category)).performScrollTo().performClick()
        waitUntilExists(isPopup())
        waitUntilExists(hasText(category))
        composeRule.onNodeWithText(category).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()
    }

    private fun deleteTransaction(title: String) {
        composeRule.onNodeWithText(title).performClick()
        waitUntilExists(hasText(title) and hasSetTextAction())
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilGone(hasText(title))
    }

    private fun waitUntilExists(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitUntilGone(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String =
        composeRule.activity.getString(id, *args)

    private fun named(name: String) = "$name ${Random.nextInt(1000, 10000)}"

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L
    }
}
