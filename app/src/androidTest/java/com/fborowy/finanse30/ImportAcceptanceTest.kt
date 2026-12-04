package com.fborowy.finanse30

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.domain.model.formatAccountNumber
import com.fborowy.finanse30.ui.components.WideLayoutMinWidth
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Imports a made-up ING statement through the real import screen. The system file picker is
 * replaced by Espresso-Intents, which answers it with a file the test writes.
 */
@RunWith(AndroidJUnit4::class)
class ImportAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() = Intents.init()

    @After
    fun tearDown() = Intents.release()

    // The account with a statement's number is chosen for it, so each test's statement has its own,
    // as the database is shared between tests and runs.
    private val statementAccount = "611050" + (1..20).joinToString("") { Random.nextInt(10).toString() }

    @Test
    fun anAccountNumberTypedOnAKontoMakesItTheOneAStatementWithThatNumberIsImportedInto() {
        val account = "Personal ${Random.nextInt(1000, 10000)}"
        addAccount(account)
        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(account)) }.isSuccess
        }
        composeRule.onNodeWithText(account).performClick()
        waitUntilExists(hasText(string(R.string.account_numbers_empty)))

        composeRule.onNodeWithText(string(R.string.account_number_add)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.account_number_label)).performTextInput("123")
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        waitUntilExists(hasText(string(R.string.error_account_number)))
        composeRule.onNodeWithText(string(R.string.account_number_label)).performTextReplacement("PL $statementAccount")
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        waitUntilExists(hasText(formatAccountNumber(statementAccount)))

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        answerFilePickerWith(statementFile(uniquePayee()))
        openImport()

        // The account isn't named like the bank, but it has the statement's number.
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        waitUntilExists(hasText(account))
    }

    @Test
    fun aWideWindowShowsTheStatementAndTheSaveButtonBesideTheRows() {
        composeRule.runOnUiThread {
            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        try {
            composeRule.waitUntil(TIMEOUT_MILLIS) {
                with(composeRule.density) { composeRule.onRoot().fetchSemanticsNode().size.width.toDp() } >= WideLayoutMinWidth
            }
            val account = "Wide ${Random.nextInt(1000, 10000)}"
            val shop = uniquePayee()
            answerFilePickerWith(statementFile(shop))

            openImport()
            // No account has the statement's number or the bank's name, so one is made here;
            // the rows show once it's chosen.
            waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
            composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
            chooseFromMenu(string(R.string.account_new))
            addInDialog(account)
            waitUntilCount(hasText(shop), 2)

            // The details, the rules and the save button are in a pane left of the rows.
            val row = boundsOfFirst(hasText(shop))
            for (left in listOf(
                hasText(string(R.string.import_recognised, "ING")),
                hasText(string(R.string.import_open_rules)),
                hasText(string(R.string.import_save)),
            )) {
                val bounds = boundsOfFirst(left)
                assertTrue("$bounds is not left of $row", bounds.right <= row.left)
            }
            composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        } finally {
            composeRule.runOnUiThread {
                composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    private fun boundsOfFirst(matcher: SemanticsMatcher): Rect =
        composeRule.onAllNodes(matcher).onFirst().fetchSemanticsNode().boundsInRoot

    @Test
    fun aStatementIsImportedOnceAndACategoryChosenOnceCoversTheSamePayee() {
        val account = "ING ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        addAccount(account)
        answerFilePickerWith(statementFile(shop))

        openImport()
        // The account named like the bank is chosen by itself.
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        waitUntilExists(hasText(account))
        waitUntilCount(hasText(shop), 2)

        // The statement's closing balance is shown, to be saved with the rows.
        val balance = string(R.string.amount_plain, amount("80,25"), PLN)
        waitUntilExists(hasText(string(R.string.import_balance, balance, "").substringBefore(" ("), substring = true))

        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performClick()
        chooseFromMenu(GROCERY)
        composeRule.onNodeWithText(string(R.string.import_save)).performClick()

        // Both rows were saved with the category chosen for the first one.
        waitUntilCount(hasText(shop) and hasText("$GROCERY · $account ·", substring = true), 2)

        // And the account has the statement's balance.
        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        waitUntilExists(hasText(account) and hasText(balance))
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()

        openImport()
        waitUntilExists(hasText(string(R.string.import_already_imported, 2)))
        composeRule.onNodeWithText(string(R.string.import_nothing_new)).assertExists()
        // The statement still has a balance, so the save button stays and says it only saves that.
        composeRule.onNodeWithText(string(R.string.import_only_balance)).assertExists()
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        repeat(2) { deleteTransaction(shop) }
    }

    @Test
    fun missingAccountsAndCategoriesAreAddedMidImportAndRowsGetTypedTitles() {
        // Not named like the bank, so the other test's "ING" account recognition isn't affected.
        val account = "Main ${Random.nextInt(1000, 10000)}"
        val savings = "Savings ${Random.nextInt(1000, 10000)}"
        val category = "Coffee ${Random.nextInt(1000, 10000)}"
        val coffee = "Coffee out ${Random.nextInt(1000, 10000)}"
        val saving = "For the holiday ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        answerFilePickerWith(statementFile(shop))

        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        addInDialog(account)
        waitUntilExists(hasText(account))
        waitUntilCount(hasText(shop), 2)

        // The first row is a transfer to an account that doesn't exist yet.
        composeRule.onAllNodesWithText(string(R.string.type_transfer)).onFirst().performClick()
        composeRule.onNodeWithText(string(R.string.field_other_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        addInDialog(savings)
        waitUntilExists(hasText(savings))
        // A transfer starts untitled; this one gets a title.
        composeRule.onNodeWithText(string(R.string.field_title_optional)).performTextInput(saving)
        Espresso.closeSoftKeyboard()

        // The second row needs a category that doesn't exist yet.
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(string(R.string.field_category)))
        composeRule.onNodeWithText(string(R.string.field_category)).performClick()
        chooseFromMenu(string(R.string.category_new))
        addInDialog(category)
        waitUntilExists(hasText(category))
        // The expense starts titled with the payee, which is replaced.
        composeRule.onNode(hasSetTextAction() and hasText(shop)).performScrollTo().performTextReplacement(coffee)
        Espresso.closeSoftKeyboard()

        composeRule.onNodeWithText(string(R.string.import_save)).performClick()

        waitUntilExists(hasText(coffee) and hasText("$category · $account ·", substring = true))
        waitUntilExists(hasText(saving) and hasText(string(R.string.transfer_route, account, savings), substring = true))

        deleteTransaction(coffee)
        deleteTransaction(saving)
    }

    @Test
    fun aTitleTypedOnARememberedRowIsUsedForTheSamePayeeNowAndInLaterImports() {
        val account = "Main ${Random.nextInt(1000, 10000)}"
        val title = "Corner cafe ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        answerFilePickerWith(statementFile(shop))

        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        addInDialog(account)
        waitUntilCount(hasText(shop), 2)

        // The category and the title chosen on the first row cover the second, which has the same payee.
        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performClick()
        chooseFromMenu(GROCERY)
        composeRule.onAllNodes(hasSetTextAction() and hasText(shop)).onFirst().performTextReplacement(title)
        Espresso.closeSoftKeyboard()
        waitUntilCount(hasSetTextAction() and hasText(title), 2)
        composeRule.onNodeWithText(string(R.string.import_save)).performClick()
        waitUntilCount(hasText(title) and hasText("$GROCERY · $account ·", substring = true), 2)

        // The saved rule gives new payments at the same payee its title.
        answerFilePickerWith(statementFile(shop, firstReference = 3, amounts = "3,10" to "4,20"))
        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(account)
        waitUntilExists(hasText(string(R.string.import_rule, shop.uppercase())))
        waitUntilCount(hasSetTextAction() and hasText(title), 2)
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        repeat(2) { deleteTransaction(title) }
    }

    @Test
    fun aTitleTypedOnARowARuleFilledInUpdatesTheRule() {
        val account = "Main ${Random.nextInt(1000, 10000)}"
        val oldTitle = "Corner cafe ${Random.nextInt(1000, 10000)}"
        val newTitle = "Park cafe ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        val keyword = shop.uppercase()
        val ruleHint = hasText(string(R.string.import_rule, keyword))

        // The first import saves a rule that gives the payee's entries the old title.
        answerFilePickerWith(statementFile(shop))
        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        addInDialog(account)
        waitUntilCount(hasText(shop), 2)
        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performClick()
        chooseFromMenu(GROCERY)
        composeRule.onAllNodes(hasSetTextAction() and hasText(shop)).onFirst().performTextReplacement(oldTitle)
        Espresso.closeSoftKeyboard()
        waitUntilCount(hasSetTextAction() and hasText(oldTitle), 2)
        composeRule.onNodeWithText(string(R.string.import_save)).performClick()
        waitUntilCount(hasText(oldTitle) and hasText("$GROCERY · $account ·", substring = true), 2)

        // In the next import the rule fills in both rows; a title typed on one makes it the user's own.
        answerFilePickerWith(statementFile(shop, firstReference = 3, amounts = "3,10" to "4,20"))
        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(account)
        waitUntilCount(ruleHint, 2)
        waitUntilCount(hasSetTextAction() and hasText(oldTitle), 2)
        composeRule.onAllNodes(hasSetTextAction() and hasText(oldTitle)).onFirst().performTextReplacement(newTitle)
        Espresso.closeSoftKeyboard()
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(ruleHint).fetchSemanticsNodes().size == 1 }
        composeRule.onNode(hasSetTextAction() and hasText(oldTitle)).assertExists()
        composeRule.onNodeWithText(string(R.string.import_save)).performClick()
        waitUntilExists(hasText(newTitle) and hasText("$GROCERY · $account ·", substring = true))

        // Saving gave the rule the new title.
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        chooseFromMenu(string(R.string.rules_title))
        val rule = hasText(keyword) and hasText(string(R.string.rule_title_value, newTitle))
        waitUntilExists(rule)
        composeRule.onNode(rule).performClick()
        waitUntilExists(hasText(string(R.string.rule_edit_title)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.rule_delete_title, keyword)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitUntilNoNodes(hasText(keyword), TIMEOUT_MILLIS)
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))

        repeat(3) { deleteTransaction(oldTitle) }
        deleteTransaction(newTitle)
    }

    @Test
    fun switchingTheAccountAfterChangingRowsAsksFirstBecauseTheChangesAreLost() {
        val first = "Main ${Random.nextInt(1000, 10000)}"
        val second = "Personal ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        answerFilePickerWith(statementFile(shop))

        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        // Nothing has been changed yet, so the account is switched without asking.
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        addInDialog(first)
        waitUntilCount(hasText(shop), 2)

        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performClick()
        chooseFromMenu(GROCERY)
        waitUntilExists(hasText(GROCERY))

        // Cancelling keeps the account and the chosen category.
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        waitUntilExists(hasText(string(R.string.import_switch_account_title)))
        composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()
        composeRule.onNodeWithText(first).assertExists()
        waitUntilExists(hasText(GROCERY))

        // Confirming switches, and the rows start again without the category.
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        composeRule.onNodeWithText(string(R.string.import_switch_account_confirm)).performClick()
        addInDialog(second)
        waitUntilExists(hasText(second))
        composeRule.waitUntilNoNodes(hasText(GROCERY), TIMEOUT_MILLIS)

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    }

    @Test
    fun anUnknownBanksColumnsAreMatchedOnceAndRecognisedNextTime() {
        val bank = "Test ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        answerFilePickerWith(unknownBankFile(shop))

        openImport()
        waitUntilExists(hasText(string(R.string.match_intro)))
        // The columns are guessed, so the two rows are already read correctly.
        waitUntilExists(hasText(string(R.string.match_check, 2, 0)))
        composeRule.onNodeWithText(string(R.string.match_bank_name)).performTextInput(bank)
        composeRule.onNodeWithText(string(R.string.match_confirm)).performScrollTo().performClick()

        // There's no account for this bank yet, so it's added here; its name starts as the bank's.
        waitUntilExists(hasText(string(R.string.import_recognised, bank)))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(string(R.string.account_new))
        waitUntilExists(hasSetTextAction() and hasText(bank))
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        waitUntilCount(hasText(shop), 2)
        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performClick()
        chooseFromMenu(GROCERY)
        composeRule.onNodeWithText(string(R.string.import_save)).performClick()
        waitUntilCount(hasText(shop) and hasText("$GROCERY · $bank ·", substring = true), 2)

        // The saved profile recognises the bank, so no matching is asked for.
        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, bank)))
        waitUntilExists(hasText(string(R.string.import_already_imported, 2)))
        composeRule.onNodeWithText(string(R.string.match_intro)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        // Deleting the profile asks for matching again, and the rows imported before are still known.
        deleteProfile(bank)
        openImport()
        waitUntilExists(hasText(string(R.string.match_intro)))
        waitUntilExists(hasText(string(R.string.match_check, 2, 0)))
        composeRule.onNodeWithText(string(R.string.match_bank_name)).performTextInput(bank)
        composeRule.onNodeWithText(string(R.string.match_confirm)).performScrollTo().performClick()
        waitUntilExists(hasText(string(R.string.import_already_imported, 2)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        repeat(2) { deleteTransaction(shop) }
        deleteProfile(bank)
    }

    @Test
    fun aRevolutExchangeIsImportedAsOneExchangeOnceItsCurrencyIsAddedAndSpentCurrencyBecomesAnExpense() {
        // Named like the bank, so the statement, which has no account number, is imported into it.
        val account = "Revolut ${Random.nextInt(1000, 10000)}"
        val trip = "Yen for the trip ${Random.nextInt(1000, 10000)}"
        addAccount(account)
        answerFilePickerWith(revolutExchangeFile())

        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "Revolut")))
        waitUntilExists(hasText(account))

        // Neither EUR nor JPY is on the list yet, so the exchanges stay apart and their foreign sides are skipped.
        waitUntilExists(hasText(string(R.string.import_skipped_currency, "EUR")))
        waitUntilExists(hasText(string(R.string.import_exchange_currency, "EUR")))
        // The payment in JPY is last, below the screen, and skipped like the yen it was paid with.
        scrollPreviewTo(hasText("Ramen Ichiran"))
        waitUntilExists(hasText(string(R.string.import_skipped_currency, "JPY")))
        val receivedEuro = hasText(string(R.string.amount_received, amount("23,40"), "EUR"))
        composeRule.onAllNodes(receivedEuro).fetchSemanticsNodes().let { check(it.isEmpty()) { "EUR side shown as received too early" } }

        // Adding EUR joins its exchange into one row suggested as one.
        scrollPreviewTo(hasText(string(R.string.import_add_currency, "EUR")))
        composeRule.onAllNodesWithText(string(R.string.import_add_currency, "EUR")).onFirst().performClick()
        scrollPreviewTo(receivedEuro)
        composeRule.onAllNodes(hasText(string(R.string.import_skipped_currency, "EUR"))).fetchSemanticsNodes()
            .let { check(it.isEmpty()) { "EUR row still skipped after adding EUR" } }
        composeRule.onNodeWithText(string(R.string.import_exchange)).assertExists()
        // JPY isn't added, so the złoty spent on it is an expense to fill in.
        scrollPreviewTo(hasText(string(R.string.import_exchange_currency, "JPY")))
        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performScrollTo().performClick()
        chooseFromMenu(ENTERTAINMENT)
        // Its title names the yen it bought, as the bank's text may name only one side.
        val boughtYen = string(R.string.import_split_exchange_title, "PLN", string(R.string.amount_plain, amount("1950,00"), "JPY"))
        composeRule.onNode(hasSetTextAction() and hasText(boughtYen)).performScrollTo().performTextReplacement(trip)
        Espresso.closeSoftKeyboard()
        // Filled in, the row still says why it isn't an exchange, so JPY can still be added.
        waitUntilExists(hasText(string(R.string.import_exchange_currency, "JPY")))

        composeRule.onNodeWithText(string(R.string.import_save)).performClick()

        val exchangeRoute = string(R.string.exchange_route, account, "PLN", "EUR")
        // Untitled, so the route is its headline and the label leads the line under it.
        waitUntilExists(hasText(exchangeRoute) and hasText("${string(R.string.exchange_label)} ·", substring = true))
        waitUntilExists(hasText(trip) and hasText("$ENTERTAINMENT · $account ·", substring = true))

        // Both sides of the exchange and the złoty spent on JPY count as imported; the JPY rows don't.
        openImport()
        waitUntilExists(hasText(string(R.string.import_already_imported, 3)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        deleteTransaction(trip)
        composeRule.onNodeWithText(exchangeRoute).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitUntilNoNodes(hasText(exchangeRoute), TIMEOUT_MILLIS)
    }

    @Test
    fun anExchangeTypedByHandIsTheOneImportedLaterAndOneCurrencyIsntAnExchange() {
        // Not named like the bank, so the Revolut statement isn't imported into it by itself.
        val account = "Multi-currency ${Random.nextInt(1000, 10000)}"
        addAccount(account)
        addCurrencyIfMissing("EUR")

        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        // The form is ready once it has preselected the cash account.
        waitUntilExists(hasText(CASH))
        composeRule.onNode(hasText(string(R.string.type_transfer)) and hasClickAction()).performClick()
        composeRule.onNodeWithText(string(R.string.field_amount)).performScrollTo().performTextInput("100")
        composeRule.onNodeWithText(string(R.string.field_from)).performScrollTo().performClick()
        chooseFromMenu(account)
        composeRule.onNodeWithText(string(R.string.field_to)).performScrollTo().performClick()
        chooseFromMenu(account)
        // The same account in one currency moves nothing.
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()
        waitUntilExists(hasText(string(R.string.error_same_account)))

        composeRule.onNodeWithText(string(R.string.field_received_currency)).performScrollTo().performClick()
        chooseFromMenu("EUR")
        composeRule.onNodeWithText(string(R.string.field_received_amount)).performScrollTo().performTextInput(amount("23,40"))
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()

        val exchangeRoute = string(R.string.exchange_route, account, "PLN", "EUR")
        val exchangeRow = hasText(exchangeRoute) and hasText(string(R.string.amount_received, amount("23,40"), "EUR"))
        waitUntilExists(exchangeRow)

        answerFilePickerWith(revolutEuroExchangeFile())
        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "Revolut")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(account)
        waitUntilExists(hasText(string(R.string.import_existing, exchangeRoute, ""), substring = true))
        composeRule.onNodeWithText(string(R.string.import_save)).performClick()

        // Still one exchange, which now has both rows' keys.
        waitUntilExists(exchangeRow)
        check(composeRule.onAllNodes(hasText(exchangeRoute)).fetchSemanticsNodes().size == 1) { "The exchange was added again" }
        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "Revolut")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(account)
        waitUntilExists(hasText(string(R.string.import_already_imported, 2)))
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()

        composeRule.onNode(exchangeRow).performClick()
        waitUntilExists(hasText(string(R.string.edit_transfer_title)))
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitUntilNoNodes(hasText(exchangeRoute), TIMEOUT_MILLIS)
    }

    @Test
    fun anImportedExpenseIsCoveredByASavedIncomeWhichTheOtherRowsThenCantUseAgain() {
        val account = "Spare ${Random.nextInt(1000, 10000)}"
        val fromAnia = "Refund from Ania ${Random.nextInt(1000, 10000)}"
        val shop = uniquePayee()
        addAccount(account)
        composeRule.onNodeWithContentDescription(string(R.string.add_transaction_title)).performClick()
        waitUntilExists(hasText(CASH))
        composeRule.onNodeWithText(string(R.string.type_income)).performClick()
        composeRule.onNodeWithText(string(R.string.field_title)).performTextInput(fromAnia)
        composeRule.onNodeWithText(string(R.string.field_amount)).performTextInput("10")
        Espresso.closeSoftKeyboard()
        composeRule.onNodeWithText(string(R.string.field_category)).performScrollTo().performClick()
        chooseFromMenu(SALARY)
        composeRule.onNodeWithText(string(R.string.action_save)).performScrollTo().performClick()
        composeRule.waitUntilNoNodes(hasText(string(R.string.action_save)), TIMEOUT_MILLIS)
        // Both rows are more than the income, so either one takes all of it.
        answerFilePickerWith(statementFile(shop, amounts = "12,50" to "15,00"))

        openImport()
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        composeRule.onNodeWithText(string(R.string.field_import_account)).performClick()
        chooseFromMenu(account)
        waitUntilCount(hasText(shop), 2)
        composeRule.onAllNodesWithText(string(R.string.field_category)).onFirst().performClick()
        chooseFromMenu(GROCERY)

        // The first row, PLN 12.50, is covered by the whole income, as much as is left of both.
        val coverLabel = string(R.string.cover_section_title)
        composeRule.onAllNodesWithText(coverLabel).onFirst().performScrollTo().performClick()
        val inDialog = hasAnyAncestor(isDialog())
        waitUntilExists(hasText(string(R.string.cover_add)) and inDialog)
        composeRule.onNode(hasText(string(R.string.cover_add)) and inDialog).performClick()
        waitUntilExists(hasText(fromAnia) and inDialog)
        composeRule.onNode(hasText(fromAnia) and inDialog).performClick()
        waitUntilExists(hasSetTextAction() and hasText(amount("10,00")))
        composeRule.onNode(hasText(string(R.string.action_ok)) and inDialog).performClick()
        composeRule.waitUntilNoNodes(isDialog(), TIMEOUT_MILLIS)
        waitUntilExists(hasText(string(R.string.import_links_count, coverLabel, 1)))

        // Nothing of the income is left for the second row.
        composeRule.onNodeWithText(coverLabel).performScrollTo().performClick()
        waitUntilExists(hasText(string(R.string.cover_add)) and inDialog)
        composeRule.onNode(hasText(string(R.string.cover_add)) and inDialog).performClick()
        waitUntilExists(hasText(string(R.string.cover_none_to_choose)))
        composeRule.onNode(hasText(string(R.string.action_cancel)) and inDialog).performClick()
        waitUntilExists(hasText(string(R.string.action_cancel)) and inDialog)
        composeRule.onNode(hasText(string(R.string.action_cancel)) and inDialog).performClick()
        composeRule.waitUntilNoNodes(isDialog(), TIMEOUT_MILLIS)

        composeRule.onNodeWithText(string(R.string.import_save)).performClick()

        // The income shows what it covers, and the expense what was paid back of it.
        waitUntilExists(hasText(fromAnia) and hasContentDescription(string(R.string.linked_covered)))
        waitUntilExists(
            hasText(shop) and hasContentDescription(string(R.string.linked_paid_back)),
        )

        repeat(2) { deleteTransaction(shop) }
        deleteTransaction(fromAnia)
    }

    /** Adds [code] on the Currencies screen unless it is on the list already, as tests share the database. */
    private fun addCurrencyIfMissing(code: String) {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.currencies_title)).performClick()
        waitUntilExists(hasText("PLN"))
        if (composeRule.onAllNodes(hasContentDescription(string(R.string.currencies_remove, code))).fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithContentDescription(string(R.string.currencies_add)).performClick()
            composeRule.onNodeWithText(string(R.string.currencies_search)).performTextInput(code)
            val choice = hasText(code) and hasClickAction() and hasSetTextAction().not()
            waitUntilExists(choice)
            composeRule.onNode(choice).performClick()
            waitUntilExists(hasContentDescription(string(R.string.currencies_remove, code)))
        }
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))
    }

    /**
     * Today's Revolut export with only 100 PLN exchanged into 23,40 EUR. It has no balance column, as
     * balance entries outlive the entries deleted after a test and crowd the list for other tests.
     */
    private fun revolutEuroExchangeFile(): File {
        val time = LocalDateTime.now().withNano(0).minusMinutes(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        val text = """
            Rodzaj,Produkt,Data rozpoczęcia,Data zrealizowania,Opis,Kwota,Opłata,Waluta,State
            Wymiana,Bieżące,$time,$time,Wymieniono na EUR,-100.00,0.00,PLN,ZAKOŃCZONO
            Wymiana,Bieżące,$time,$time,Wymieniono z PLN,23.40,0.00,EUR,ZAKOŃCZONO
        """.trimIndent()
        return File(composeRule.activity.cacheDir, "revolut-euro.csv").apply { writeText(text) }
    }

    /**
     * Today's Revolut export with PLN exchanged into EUR, PLN exchanged into JPY, and a payment in
     * JPY. The times come from the test's start, so a run never meets rows imported in another, and
     * like [revolutEuroExchangeFile] it has no balance column.
     */
    private fun revolutExchangeFile(): File {
        val now = LocalDateTime.now().withNano(0)
        val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val euro = now.minusMinutes(3).format(format)
        val yen = now.minusMinutes(2).format(format)
        val ramen = now.minusMinutes(1).format(format)
        val text = """
            Rodzaj,Produkt,Data rozpoczęcia,Data zrealizowania,Opis,Kwota,Opłata,Waluta,State
            Wymiana,Bieżące,$euro,$euro,Wymieniono na EUR,-100.00,0.00,PLN,ZAKOŃCZONO
            Wymiana,Bieżące,$euro,$euro,Wymieniono z PLN,23.40,0.00,EUR,ZAKOŃCZONO
            Wymiana,Bieżące,$yen,$yen,Wymieniono na JPY,-50.00,0.00,PLN,ZAKOŃCZONO
            Wymiana,Bieżące,$yen,$yen,Wymieniono z PLN,1950.00,0.00,JPY,ZAKOŃCZONO
            Płatność kartą,Bieżące,$ramen,$ramen,Ramen Ichiran,-1200.00,0.00,JPY,ZAKOŃCZONO
        """.trimIndent()
        return File(composeRule.activity.cacheDir, "revolut.csv").apply { writeText(text) }
    }

    private fun deleteProfile(bankName: String) {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        chooseFromMenu(string(R.string.profiles_title))
        waitUntilExists(hasText(bankName))
        composeRule.onNodeWithText(bankName).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.profile_delete_title, bankName)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitUntilNoNodes(hasText(bankName), TIMEOUT_MILLIS)
        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))
    }

    /**
     * Two payments at [shop] today from a made-up bank: lines about the account first, then money
     * in and money out in separate columns.
     */
    private fun unknownBankFile(shop: String): File {
        val today = LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        val text = """
            #Klient;JAN PRZYKŁADOWY;
            #Za okres:;01.01.2026;31.12.2026;
            Data operacji;Kontrahent;Tytuł;Uznania;Obciążenia;Waluta
            $today;$shop;Zakupy;;12,50;PLN
            $today;$shop;Zakupy;;7,25;PLN
        """.trimIndent()
        return File(composeRule.activity.cacheDir, "unknown-bank.csv").apply { writeText(text) }
    }

    /**
     * Two card payments at [shop] today, laid out like ING's MT940 export. Another
     * [firstReference] and [amounts] make rows that are neither imported before nor matched to
     * entries saved from the default statement.
     */
    private fun statementFile(
        shop: String,
        firstReference: Int = 1,
        amounts: Pair<String, String> = "12,50" to "7,25",
    ): File {
        val today = LocalDate.now()
        val yymmdd = today.format(DateTimeFormatter.ofPattern("yyMMdd"))
        val mmdd = today.format(DateTimeFormatter.ofPattern("MMdd"))
        val text = """
            :20:MT940
            :25:/PL$statementAccount
            :28C:00001
            :60F:C${yymmdd}PLN100,00
            :61:$yymmdd${mmdd}D${amounts.first}S041${"%011d".format(firstReference)}
            :86:041~00IK07
            ~20Platnosc BLIK
            ~32$shop
            :61:$yymmdd${mmdd}D${amounts.second}S041${"%011d".format(firstReference + 1)}
            :86:041~00IK07
            ~20Platnosc BLIK
            ~32$shop
            :62F:C${yymmdd}PLN80,25
        """.trimIndent().replace("\n", "\r\n")
        return File(composeRule.activity.cacheDir, "statement.sta").apply { writeText(text) }
    }

    private fun answerFilePickerWith(file: File) {
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            .respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))))
    }

    /**
     * A payee no rule from an earlier run can match. Rule keywords leave out words with numbers,
     * so the unique part is made of letters.
     */
    private fun uniquePayee() = "Kawiarnia " + (1..6).map { ('A'..'Z').random() }.joinToString("")

    /**
     * Picks [item] in the open dropdown, then waits for the popup to close so later taps reach the
     * screen. The item is scrolled into view first, because the menu scrolls once earlier tests have
     * added many accounts or categories, and a tap below its visible part would land outside it.
     */
    private fun chooseFromMenu(item: String) {
        val inMenu = hasText(item) and hasAnyAncestor(isPopup())
        waitUntilExists(inMenu)
        composeRule.onNode(inMenu).performScrollTo().performClick()
        composeRule.waitUntilNoNodes(isPopup(), TIMEOUT_MILLIS)
    }

    /** Types [name] into the open new-name dialog, replacing any suggestion, and waits for it to close. */
    private fun addInDialog(name: String) {
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        waitUntilExists(field)
        composeRule.onNode(field).performTextReplacement(name)
        composeRule.onNode(hasText(string(R.string.action_add)) and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitUntilNoNodes(isDialog(), TIMEOUT_MILLIS)
    }

    private fun openImport() {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.import_title)).performClick()
    }

    private fun addAccount(name: String) {
        composeRule.onNodeWithText(string(R.string.accounts_title)).performClick()
        composeRule.onNodeWithText(string(R.string.accounts_new)).performTextInput(name)
        composeRule.onNodeWithText(string(R.string.action_add)).performClick()
        // A keyboard left open can cover the menus opened later.
        Espresso.closeSoftKeyboard()
        // A row below the visible part of the list isn't drawn, so it can't be found.
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name)) }.isSuccess
        }
        waitUntilExists(hasText(name) and hasSetTextAction().not())
        composeRule.onNodeWithText(string(R.string.transactions_title)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))
    }

    private fun deleteTransaction(title: String) {
        waitUntilExists(hasText(title))
        composeRule.onAllNodesWithText(title).onFirst().performScrollTo().performClick()
        waitUntilExists(hasText(title) and hasSetTextAction())
        composeRule.onNodeWithContentDescription(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.transactions_title)))
    }

    /** Scrolls the import preview until a node matching [matcher] is drawn, as rows below the screen aren't. */
    private fun scrollPreviewTo(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            runCatching { composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher) }.isSuccess
        }
    }

    private fun waitUntilExists(matcher: SemanticsMatcher) = waitUntilCount(matcher, atLeast = 1)

    private fun waitUntilCount(matcher: SemanticsMatcher, atLeast: Int) =
        composeRule.waitUntilNodes(matcher, atLeast, TIMEOUT_MILLIS)

    private fun string(@StringRes id: Int, vararg args: Any): String =
        composeRule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L
    }
}
