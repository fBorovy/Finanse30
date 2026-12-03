package com.fborowy.finanse30.ui.rules

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.usecase.AddAccountUseCase
import com.fborowy.finanse30.domain.usecase.AddCategoryUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.SavePayeeRuleUseCase
import com.fborowy.finanse30.domain.usecase.SaveRuleResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A rule with the name of what it fills in. [type] is the category's type, or null for a
 * transfer to [targetName], one of the user's accounts.
 */
data class RuleItem(val rule: PayeeRule, val type: TransactionType?, val targetName: String)

/** What a rule fills in: an expense or an income in a category, or a transfer to an account. */
enum class RuleKind(val type: TransactionType?) {
    EXPENSE(TransactionType.EXPENSE),
    INCOME(TransactionType.INCOME),
    TRANSFER(null),
}

/**
 * The rule being edited, without its keyword and title, which the ViewModel holds as Compose state.
 * [id] is null for a new rule. [keywordError] is BLANK_KEYWORD or KEYWORD_TAKEN.
 */
data class RuleEditor(
    val id: Long?,
    val kind: RuleKind,
    val categoryId: Long? = null,
    val accountId: Long? = null,
    val keywordError: SaveRuleResult? = null,
    val isTargetMissing: Boolean = false,
    /** True while the name of a new category or account for this rule is asked for. */
    val isCreatingTarget: Boolean = false,
    val newTargetError: AddNameResult? = null,
)

/** Rules waiting for the user to confirm their deletion. [keyword] names a single rule. */
data class RuleDeletion(val ids: List<Long>, val keyword: String?)

data class RulesUiState(
    val rules: List<RuleItem> = emptyList(),
    val isLoaded: Boolean = false,
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val editor: RuleEditor? = null,
    val deletion: RuleDeletion? = null,
    /** Ids of the rules selected for deleting together; empty when not selecting. */
    val selected: Set<Long> = emptySet(),
) {
    val isSelecting: Boolean get() = selected.isNotEmpty()

    fun categoriesOf(kind: RuleKind): List<Category> = when (kind) {
        RuleKind.EXPENSE -> expenseCategories
        RuleKind.INCOME -> incomeCategories
        RuleKind.TRANSFER -> emptyList()
    }
}

/** The payee rules imports remember, so the user can see and change them. */
@HiltViewModel
class RulesViewModel @Inject constructor(
    private val importRepository: ImportRepository,
    private val categoryRepository: CategoryRepository,
    private val accountRepository: AccountRepository,
    private val savePayeeRule: SavePayeeRuleUseCase,
    private val addCategory: AddCategoryUseCase,
    private val addAccount: AddAccountUseCase,
) : ViewModel() {

    private val editor = MutableStateFlow<RuleEditor?>(null)
    private val deletion = MutableStateFlow<RuleDeletion?>(null)
    private val selected = MutableStateFlow<Set<Long>>(emptySet())

    var keyword by mutableStateOf("")
        private set

    var title by mutableStateOf("")
        private set

    /** The name of a new category or account typed from the rule dialog. */
    var newTargetName by mutableStateOf("")
        private set

    val uiState: StateFlow<RulesUiState> = combine(
        importRepository.observePayeeRules(),
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
        accountRepository.observeAccounts(),
        combine(editor, deletion, selected, ::Triple),
    ) { rules, expenseCategories, incomeCategories, accounts, (editor, deletion, selected) ->
        val categories = (expenseCategories + incomeCategories).associateBy { it.id }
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
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            accounts = accounts,
            editor = editor,
            deletion = deletion,
            // A rule that's gone, such as with its deleted account, is no longer selected.
            selected = selected.filterTo(mutableSetOf()) { id -> rules.any { it.id == id } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    fun open(item: RuleItem) {
        keyword = item.rule.keyword
        title = item.rule.title.orEmpty()
        editor.value = when (val target = item.rule.target) {
            is PayeeRuleTarget.Category -> RuleEditor(
                id = item.rule.id,
                kind = if (item.type == TransactionType.INCOME) RuleKind.INCOME else RuleKind.EXPENSE,
                categoryId = target.categoryId,
            )
            is PayeeRuleTarget.OwnAccount -> RuleEditor(item.rule.id, RuleKind.TRANSFER, accountId = target.accountId)
        }
    }

    /** Opens an empty dialog for a rule typed by hand, an expense by default. */
    fun startNew() {
        keyword = ""
        title = ""
        editor.value = RuleEditor(id = null, kind = RuleKind.EXPENSE)
    }

    fun onKeywordChange(value: String) {
        keyword = value
        editor.update { it?.copy(keywordError = null) }
    }

    fun onTitleChange(value: String) {
        title = value
    }

    /** A category of the other type doesn't fit, so it's cleared; a chosen account is kept. */
    fun setKind(kind: RuleKind) = editor.update { current ->
        current ?: return@update null
        val categoryFits = current.categoryId != null &&
            uiState.value.categoriesOf(kind).any { it.id == current.categoryId }
        current.copy(
            kind = kind,
            categoryId = current.categoryId.takeIf { categoryFits },
            isTargetMissing = false,
        )
    }

    fun selectCategory(id: Long) = editor.update { it?.copy(categoryId = id, isTargetMissing = false) }

    fun selectAccount(id: Long) = editor.update { it?.copy(accountId = id, isTargetMissing = false) }

    /** Asks for the name of a new category of the rule's type, or of a new account for a transfer. */
    fun startNewTarget() {
        newTargetName = ""
        editor.update { it?.copy(isCreatingTarget = true, newTargetError = null) }
    }

    fun onNewTargetNameChange(value: String) {
        newTargetName = value
        editor.update { it?.copy(newTargetError = null) }
    }

    fun cancelNewTarget() = editor.update { it?.copy(isCreatingTarget = false, newTargetError = null) }

    /** Adds the category or account and picks it for the rule. */
    fun createNewTarget() {
        val kind = editor.value?.kind ?: return
        val name = newTargetName.trim()
        viewModelScope.launch {
            val type = kind.type
            val result = if (type == null) addAccount(name) else addCategory(name, type)
            if (result != AddNameResult.ADDED) {
                editor.update { it?.copy(newTargetError = result) }
                return@launch
            }
            if (type == null) {
                val id = accountRepository.observeAccounts().first().first { it.name.equals(name, ignoreCase = true) }.id
                editor.update { it?.copy(accountId = id, isCreatingTarget = false, isTargetMissing = false) }
            } else {
                val id = categoryRepository.observeCategories(type).first()
                    .first { it.name.equals(name, ignoreCase = true) }.id
                editor.update { it?.copy(categoryId = id, isCreatingTarget = false, isTargetMissing = false) }
            }
        }
    }

    fun save() {
        val current = editor.value ?: return
        val target = when (current.kind) {
            RuleKind.TRANSFER -> current.accountId?.let { PayeeRuleTarget.OwnAccount(it) }
            else -> current.categoryId?.let { PayeeRuleTarget.Category(it) }
        }
        // Both mistakes are shown at once, each under its field.
        val isKeywordBlank = keyword.isBlank()
        if (target == null || isKeywordBlank) {
            editor.value = current.copy(
                keywordError = SaveRuleResult.BLANK_KEYWORD.takeIf { isKeywordBlank },
                isTargetMissing = target == null,
            )
            return
        }
        viewModelScope.launch {
            when (val result = savePayeeRule(current.id, keyword, target, title)) {
                SaveRuleResult.SAVED -> editor.value = null
                else -> editor.update { it?.copy(keywordError = result) }
            }
        }
    }

    fun dismiss() {
        editor.value = null
    }

    /** Asks to confirm deleting the rule being edited, in place of its dialog. */
    fun startDeleteEdited() {
        val current = editor.value ?: return
        if (current.id == null) return
        val keyword = uiState.value.rules.find { it.rule.id == current.id }?.rule?.keyword
        editor.value = null
        deletion.value = RuleDeletion(listOf(current.id), keyword)
    }

    fun toggleSelection(id: Long) = selected.update { if (id in it) it - id else it + id }

    fun clearSelection() {
        selected.value = emptySet()
    }

    fun startDeleteSelected() {
        val ids = uiState.value.selected.toList()
        if (ids.isNotEmpty()) deletion.value = RuleDeletion(ids, keyword = null)
    }

    fun confirmDelete() {
        val ids = deletion.value?.ids ?: return
        deletion.value = null
        selected.update { it - ids.toSet() }
        viewModelScope.launch { importRepository.deletePayeeRules(ids) }
    }

    fun cancelDelete() {
        deletion.value = null
    }
}
