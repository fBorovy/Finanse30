package com.fborowy.finanse30

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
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
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import org.junit.After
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

    // The Konto with a statement's number is chosen for it, so each test's statement has its own,
    // as the database is shared between tests and runs.
    private val statementAccount = "611050" + (1..20).joinToString("") { Random.nextInt(10).toString() }

    @Test
    fun anAccountNumberTypedOnAKontoMakesItTheOneAStatementWithThatNumberIsImportedInto() {
        val account = "Osobiste ${Random.nextInt(1000, 10000)}"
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

        // The Konto isn't named like the bank, but it has the statement's number.
        waitUntilExists(hasText(string(R.string.import_recognised, "ING")))
        waitUntilExists(hasText(account))
    }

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
        val balance = string(R.string.amount_plain, "80,25", "zł")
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
        val account = "Rachunek ${Random.nextInt(1000, 10000)}"
        val savings = "Oszczędności ${Random.nextInt(1000, 10000)}"
        val category = "Kawa ${Random.nextInt(1000, 10000)}"
        val coffee = "Kawa na mieście ${Random.nextInt(1000, 10000)}"
        val saving = "Na wakacje ${Random.nextInt(1000, 10000)}"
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
        val account = "Rachunek ${Random.nextInt(1000, 10000)}"
        val title = "Kawiarnia na rogu ${Random.nextInt(1000, 10000)}"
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
    fun switchingTheAccountAfterChangingRowsAsksFirstBecauseTheChangesAreLost() {
        val first = "Rachunek ${Random.nextInt(1000, 10000)}"
        val second = "Rachunek ${Random.nextInt(1000, 10000)}"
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
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(hasText(GROCERY)).fetchSemanticsNodes().isEmpty() }

        composeRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    }

    @Test
    fun anUnknownBanksColumnsAreMatchedOnceAndRecognisedNextTime() {
        val bank = "Testowy ${Random.nextInt(1000, 10000)}"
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

    private fun deleteProfile(bankName: String) {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        chooseFromMenu(string(R.string.profiles_title))
        waitUntilExists(hasText(bankName))
        composeRule.onNodeWithText(bankName).performClick()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        waitUntilExists(hasText(string(R.string.profile_delete_title, bankName)))
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(bankName)).fetchSemanticsNodes().isEmpty()
        }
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

    /** Picks [item] in the open dropdown, then waits for the popup to close so later taps reach the screen. */
    private fun chooseFromMenu(item: String) {
        val inMenu = hasText(item) and hasAnyAncestor(isPopup())
        waitUntilExists(inMenu)
        composeRule.onNode(inMenu).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty() }
    }

    /** Types [name] into the open new-name dialog, replacing any suggestion, and waits for it to close. */
    private fun addInDialog(name: String) {
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        waitUntilExists(field)
        composeRule.onNode(field).performTextReplacement(name)
        composeRule.onNode(hasText(string(R.string.action_add)) and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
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

    private fun waitUntilExists(matcher: SemanticsMatcher) = waitUntilCount(matcher, atLeast = 1)

    private fun waitUntilCount(matcher: SemanticsMatcher, atLeast: Int) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().size >= atLeast
        }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String =
        composeRule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val GROCERY = "Zakupy spożywcze"
    }
}
