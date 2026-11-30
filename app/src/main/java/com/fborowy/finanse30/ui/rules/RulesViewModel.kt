package com.fborowy.finanse30.ui.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * A rule with the name of what it fills in. [type] is the category's type, or null for a
 * transfer to [targetName], one of the user's Konta.
 */
data class RuleItem(val rule: PayeeRule, val type: TransactionType?, val targetName: String)

data class RulesUiState(
    val rules: List<RuleItem> = emptyList(),
    val isLoaded: Boolean = false,
)

/** The payee rules imports remember, so the user can see and change them. */
@HiltViewModel
class RulesViewModel @Inject constructor(
    importRepository: ImportRepository,
    categoryRepository: CategoryRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    private val categories = combine(
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
    ) { expense, income -> (expense + income).associateBy { it.id } }

    val uiState: StateFlow<RulesUiState> = combine(
        importRepository.observePayeeRules(),
        categories,
        accountRepository.observeAccounts(),
    ) { rules, categories, accounts ->
        val accountNames = accounts.associate { it.id to it.name }
        RulesUiState(
            rules = rules.map { rule ->
                when (val target = rule.target) {
                    is PayeeRuleTarget.Category -> {
                        val category = categories[target.categoryId]
                        RuleItem(rule, category?.type ?: TransactionType.EXPENSE, category?.name.orEmpty())
                    }
                    is PayeeRuleTarget.OwnAccount -> RuleItem(rule, null, accountNames[target.accountId].orEmpty())
                }
            },
            isLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())
}
