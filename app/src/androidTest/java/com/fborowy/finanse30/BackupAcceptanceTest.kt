package com.fborowy.finanse30

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saving a backup, and refusing a file that isn't one, through the real Backup screen. The system
 * file picker is answered with a file in the app's cache. A restore that succeeds starts the app
 * again, which would end the test run, so the data tests cover that.
 */
@RunWith(AndroidJUnit4::class)
class BackupAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() = Intents.init()

    @After
    fun tearDown() = Intents.release()

    @Test
    fun aSavedBackupIsADatabaseFile() {
        val file = File(composeRule.activity.cacheDir, "test-backup.db").apply { delete() }
        answerPicker(Intent.ACTION_CREATE_DOCUMENT, file)
        openBackup()

        composeRule.onNodeWithText(string(R.string.backup_save)).performClick()

        waitUntilExists(hasText(string(R.string.backup_saved)))
        assertEquals("SQLite format 3", file.readBytes().copyOf(15).decodeToString())
        file.delete()
    }

    @Test
    fun aFileThatIsNotABackupIsRefusedAfterConfirming() {
        val file = File(composeRule.activity.cacheDir, "not-a-backup.csv").apply { writeText("Data;Kwota\n2026-12-01;-12,50\n") }
        answerPicker(Intent.ACTION_OPEN_DOCUMENT, file)
        openBackup()

        composeRule.onNodeWithText(string(R.string.backup_restore)).performClick()
        waitUntilExists(hasText(string(R.string.backup_restore_confirm_title)))
        composeRule.onNodeWithText(string(R.string.backup_restore_confirm)).performClick()

        waitUntilExists(hasText(string(R.string.backup_not_a_backup)))
        file.delete()
    }

    private fun openBackup() {
        composeRule.onNodeWithContentDescription(string(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(string(R.string.backup_title)).performClick()
        waitUntilExists(hasText(string(R.string.backup_save)))
    }

    private fun answerPicker(action: String, file: File) {
        intending(hasAction(action)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))))
    }

    private fun waitUntilExists(matcher: SemanticsMatcher) = composeRule.waitUntilNodes(matcher, atLeast = 1)

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)
}
