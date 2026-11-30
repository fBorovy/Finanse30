package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.normalizedRuleKeyword
import com.fborowy.finanse30.domain.model.normalizedRuleTitle
import com.fborowy.finanse30.domain.repository.ImportRepository
import javax.inject.Inject

enum class SaveRuleResult { SAVED, BLANK_KEYWORD, KEYWORD_TAKEN }

/** Saves a payee rule typed on the rules screen: a new one when [id] is null, else an edit. */
class SavePayeeRuleUseCase @Inject constructor(
    private val repository: ImportRepository,
) {
    suspend operator fun invoke(id: Long?, keyword: String, target: PayeeRuleTarget, title: String?): SaveRuleResult {
        val normalized = normalizedRuleKeyword(keyword)
        if (normalized.isEmpty()) return SaveRuleResult.BLANK_KEYWORD
        val rule = NewPayeeRule(normalized, target, normalizedRuleTitle(title))
        return if (repository.savePayeeRule(id, rule)) SaveRuleResult.SAVED else SaveRuleResult.KEYWORD_TAKEN
    }
}
