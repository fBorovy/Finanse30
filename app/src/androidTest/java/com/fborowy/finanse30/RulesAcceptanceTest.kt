package com.fborowy.finanse30

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.random.Random
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Adding, editing and deleting payee rules on Reguły importu, through the real app and database. */
@RunWith(AndroidJUnit4::class)
class RulesAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun aRuleTypedByHandIsCheckedEditedAndDeleted() {
        val keyword = keyword("kawiarnia")
        openRules()

        // Saving an empty rule points at both missing fields.
        composeRule.onNodeWithContentDescription(string(R.string.rule_new_title)).performClick()
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(string(R.string.rule_keyword_blank)))
        waitUntilExists(hasText(string(R.string.error_missing_category)))
        composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()

        addRule(keyword.lowercase())
        waitUntilExists(hasText(keyword))
        waitUntilExists(hasText(target(R.string.type_expense, GROCERY)))

        // Another rule can't have the same keyword, whatever its case.
        composeRule.onNodeWithContentDescription(string(R.string.rule_new_title)).performClick()
        composeRule.onNodeWithText(string(R.string.rule_keyword)).performTextInput(keyword)
        chooseFrom(R.string.field_category, GROCERY)
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(string(R.string.rule_keyword_taken)))
        composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()

        openRule(keyword)
        composeRule.onNodeWithText(string(R.string.type_transfer)).performClick()
        chooseFrom(R.string.field_account, CASH)
        composeRule.onNodeWithText(string(R.string.field_title_optional)).performTextInput("Kawa")
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(target(R.string.type_transfer, CASH)))
        waitUntilExists(hasText(string(R.string.rule_title_value, "Kawa")))

        openRule(keyword)
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.rule_delete_title, keyword)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilGone(hasText(keyword))
    }

    @Test
    fun selectedRulesAreDeletedTogether() {
        val first = keyword("piekarnia")
        val second = keyword("apteka")
        openRules()
        addRule(first)
        addRule(second)
        waitUntilExists(hasText(second))

        composeRule.onNodeWithText(first).performTouchInput { longClick() }
        waitUntilExists(hasText(string(R.string.selection_count, 1)))
        composeRule.onNodeWithText(second).performClick()
        waitUntilExists(hasText(string(R.string.selection_count, 2)))

        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(plural(R.plurals.rules_delete_title, 2)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilGone(hasText(first))
        waitUntilGone(hasText(second))
        waitUntilExists(hasText(string(R.string.rules_title)))
    }

    private fun openRules() {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.rules_title)).performClick()
        waitUntilExists(hasText(string(R.string.rules_title)))
    }

    /** Adds an expense rule for groceries with [keyword]. */
    private fun addRule(keyword: String) {
        composeRule.onNodeWithContentDescription(string(R.string.rule_new_title)).performClick()
        composeRule.onNodeWithText(string(R.string.rule_keyword)).performTextInput(keyword)
        chooseFrom(R.string.field_category, GROCERY)
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()
        waitUntilExists(hasText(keyword.uppercase()))
    }

    private fun openRule(keyword: String) {
        composeRule.onNodeWithText(keyword).performClick()
        waitUntilExists(hasText(string(R.string.rule_edit_title)))
    }

    private fun chooseFrom(@StringRes field: Int, option: String) {
        composeRule.onNodeWithText(string(field)).performClick()
        waitUntilExists(hasText(option) and hasClickAction())
        composeRule.onNode(hasText(option) and hasClickAction()).performClick()
    }

    private fun target(@StringRes type: Int, name: String) = string(R.string.rule_target, string(type), name)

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

    private fun plural(id: Int, count: Int): String =
        composeRule.activity.resources.getQuantityString(id, count, count)

    /** A keyword no other test run has left behind, as rules store it. */
    private fun keyword(word: String) = "${word.uppercase()} ${Random.nextInt(1000, 10000)}"

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val CASH = "Gotówka"
        const val GROCERY = "Zakupy spożywcze"
    }
}
