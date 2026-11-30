package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.ImportBatch
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.statement.TableProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavePayeeRuleUseCaseTest {

    private class FakeImports : ImportRepository {
        /** Saved rules by id, as the repository would store them. */
        val rules = mutableMapOf<Long, NewPayeeRule>()

        override suspend fun savePayeeRule(id: Long?, rule: NewPayeeRule): Boolean {
            if (rules.any { (otherId, other) -> otherId != id && other.keyword == rule.keyword }) return false
            rules[id ?: (rules.size + 1L)] = rule
            return true
        }

        override suspend fun findImportedKeys(keys: Collection<String>): Set<String> = emptySet()
        override suspend fun getPayeeRules(): List<PayeeRule> = emptyList()
        override fun observePayeeRules(): Flow<List<PayeeRule>> = emptyFlow()
        override suspend fun deletePayeeRules(ids: Collection<Long>) = Unit
        override suspend fun saveImport(batch: ImportBatch) = Unit
        override suspend fun getSavedProfiles(): List<TableProfile> = emptyList()
        override fun observeSavedProfiles(): Flow<List<TableProfile>> = emptyFlow()
        override suspend fun renameProfile(id: String, bankName: String) = Unit
        override suspend fun deleteProfile(id: String) = Unit
        override suspend fun saveProfile(profile: TableProfile): TableProfile = profile
    }

    private val imports = FakeImports()
    private val save = SavePayeeRuleUseCase(imports)
    private val grocery = PayeeRuleTarget.Category(1)

    @Test
    fun aRuleIsSavedWithItsKeywordTrimmedInUpperCaseAndABlankTitleLeftOut() = runBlocking {
        val result = save(id = null, keyword = "  żabka ", target = grocery, title = "  ")

        assertEquals(SaveRuleResult.SAVED, result)
        assertEquals(NewPayeeRule("ŻABKA", grocery, title = null), imports.rules.values.single())
    }

    @Test
    fun aTitleIsTrimmed() = runBlocking {
        save(id = null, keyword = "KINO", target = grocery, title = " Kino ")

        assertEquals("Kino", imports.rules.values.single().title)
    }

    @Test
    fun aBlankKeywordIsRefused() = runBlocking {
        val result = save(id = null, keyword = "   ", target = grocery, title = null)

        assertEquals(SaveRuleResult.BLANK_KEYWORD, result)
        assertTrue(imports.rules.isEmpty())
    }

    @Test
    fun aKeywordAnotherRuleHasIsRefusedWhateverItsCase() = runBlocking {
        save(id = null, keyword = "ŻABKA", target = grocery, title = null)

        val result = save(id = null, keyword = "żabka", target = PayeeRuleTarget.OwnAccount(2), title = null)

        assertEquals(SaveRuleResult.KEYWORD_TAKEN, result)
        assertEquals(grocery, imports.rules.values.single().target)
    }

    @Test
    fun anEditedRuleMayKeepItsOwnKeyword() = runBlocking {
        save(id = null, keyword = "ŻABKA", target = grocery, title = null)
        val id = imports.rules.keys.single()

        val result = save(id = id, keyword = "Żabka", target = grocery, title = "Przekąski")

        assertEquals(SaveRuleResult.SAVED, result)
        assertEquals(NewPayeeRule("ŻABKA", grocery, "Przekąski"), imports.rules.getValue(id))
    }
}
