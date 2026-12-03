package com.fborowy.finanse30

import android.content.pm.ActivityInfo
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.ui.components.ReadableMaxWidth
import com.fborowy.finanse30.ui.components.WideLayoutMinWidth
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The layouts for a wide window, seen by turning the phone sideways: a phone's landscape is wider
 * than [WideLayoutMinWidth], as is the CI emulator's. Positions are checked rather than pictures,
 * so the tests hold on any wide screen.
 */
@RunWith(AndroidJUnit4::class)
class WideLayoutAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun turnSideways() {
        composeRule.runOnUiThread {
            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        composeRule.waitUntil(TIMEOUT_MILLIS) { rootWidthDp() >= WideLayoutMinWidth.value }
    }

    @After
    fun turnBack() {
        composeRule.runOnUiThread {
            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    @Test
    fun theTabsMoveToARailAndTheListSitsBesideItsControls() {
        val title = "Szeroki ${Random.nextInt(1000, 9999)}"
        waitUntilExists(hasText(string(R.string.filter_all_accounts)))

        // The tabs are in a column at the left edge, not a bar along the bottom.
        val accountsTab = bounds(hasText(string(R.string.accounts_title)))
        val controls = bounds(hasText(string(R.string.filter_all_accounts)))
        assertTrue("$accountsTab is not left of $controls", accountsTab.right <= controls.left)
        assertTrue("$accountsTab is at the bottom", accountsTab.bottom < rootBounds().height * 0.9f)

        addExpense(title, "12,34")

        // The new row is in the pane right of the filters, and in view.
        waitUntilExists(hasText(title))
        val row = bounds(hasText(title))
        assertTrue("$row is not right of $controls", row.left >= controls.right)
        // The title bar heads the filters pane, so the list starts beside it, at the top.
        val menu = bounds(hasContentDescription(string(R.string.action_more_options)))
        assertTrue("$menu is not left of $row", menu.right <= row.left)
        assertTrue("$row starts under the title bar $menu", row.top < menu.bottom)

        deleteTransaction(title)
    }

    @Test
    fun theFormKeepsAPhonesWidth() {
        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        waitUntilExists(hasText(CASH))

        val field = bounds(hasText(string(R.string.field_title)) and hasSetTextAction())
        val maxWidthPx = with(composeRule.density) { ReadableMaxWidth.toPx() }
        assertTrue("The title field is ${field.width} px wide", field.width <= maxWidthPx)
        assertTrue("The title field isn't centred", field.left > 0f)

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    }

    private fun addExpense(title: String, amount: String) {
        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        waitUntilExists(hasText(CASH))
        composeRule.onNodeWithText(string(R.string.field_title)).performScrollTo().performTextInput(title)
        composeRule.onNodeWithText(string(R.string.field_amount)).performScrollTo().performTextInput(amount)
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText(string(R.string.field_category)).performScrollTo().performClick()
        waitUntilExists(isPopup())
        waitUntilExists(hasText(GROCERY))
        composeRule.onNodeWithText(GROCERY).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()
        composeRule.waitUntilNoNodes(hasText(string(R.string.action_save)), TIMEOUT_MILLIS)
    }

    private fun deleteTransaction(title: String) {
        composeRule.onNodeWithText(title).performClick()
        waitUntilExists(hasText(title) and hasSetTextAction())
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitUntilNoNodes(hasText(title), TIMEOUT_MILLIS)
    }

    private fun bounds(matcher: SemanticsMatcher): Rect = composeRule.onNode(matcher).fetchSemanticsNode().boundsInRoot

    private fun rootBounds(): Rect = composeRule.onAllNodes(SemanticsMatcher("root") { it.parent == null })
        .fetchSemanticsNodes().first().boundsInRoot

    private fun rootWidthDp(): Float = with(composeRule.density) { rootBounds().width.toDp().value }

    private fun waitUntilExists(matcher: SemanticsMatcher) = composeRule.waitUntilNodes(matcher, timeoutMillis = TIMEOUT_MILLIS)

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L
    }
}
