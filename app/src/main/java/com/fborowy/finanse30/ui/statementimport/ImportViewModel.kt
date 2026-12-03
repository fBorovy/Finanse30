package com.fborowy.finanse30.ui.statementimport

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.AccountNumberRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.statement.BUILT_IN_PROFILES
import com.fborowy.finanse30.domain.statement.BatchResult
import com.fborowy.finanse30.domain.statement.CUSTOM_PROFILE_PREFIX
import com.fborowy.finanse30.domain.statement.customProfileId
import com.fborowy.finanse30.domain.statement.ColumnMapping
import com.fborowy.finanse30.domain.statement.ImportDecision
import com.fborowy.finanse30.domain.statement.ImportProblem
import com.fborowy.finanse30.domain.statement.MappingCheck
import com.fborowy.finanse30.domain.statement.PreviewRow
import com.fborowy.finanse30.domain.statement.RawTable
import com.fborowy.finanse30.domain.statement.StatementBalance
import com.fborowy.finanse30.domain.statement.StatementReadResult
import com.fborowy.finanse30.domain.statement.StatementRow
import com.fborowy.finanse30.domain.statement.Table
import com.fborowy.finanse30.domain.statement.checkMapping
import com.fborowy.finanse30.domain.statement.detectHeaderIndex
import com.fborowy.finanse30.domain.statement.guessMapping
import com.fborowy.finanse30.domain.statement.readStatement
import com.fborowy.finanse30.domain.statement.readTable
import com.fborowy.finanse30.domain.statement.resuggestWithCurrency
import com.fborowy.finanse30.domain.statement.suggestKeyword
import com.fborowy.finanse30.domain.statement.suggestedTitle
import com.fborowy.finanse30.R
import com.fborowy.finanse30.ui.components.displayAmount
import kotlin.math.absoluteValue
import com.fborowy.finanse30.domain.usecase.AddCategoryUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddAccountUseCase
import com.fborowy.finanse30.domain.usecase.PrepareImportUseCase
import com.fborowy.finanse30.domain.usecase.SaveImportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bank exports are small; anything bigger isn't a statement and could exhaust memory. */
private const val MAX_FILE_BYTES = 10 * 1024 * 1024

/** How many rows at the top of a file are offered as the header. */
private const val HEADER_CHOICES = 30

enum class ImportStage { CHOOSING_FILE, READING, UNREADABLE, MATCHING_COLUMNS, CHOOSING_ACCOUNT, PREVIEW }

/**
 * Matching the columns of a bank without a profile. [headerChoices] are rows that could be the
 * header; [check] shows what [mapping] reads, and is null until the mapping is complete.
 */
data class ColumnMatchingState(
    val account: RawTable,
    val headerIndex: Int,
    val headerChoices: List<Int>,
    val table: Table,
    val mapping: ColumnMapping,
    val check: MappingCheck?,
    val isSaving: Boolean = false,
)

/**
 * One row of the preview with what the user chose for it. [remember] saves a rule with the row's
 * keyword when the decision didn't come from a rule. [problem] is why saving refused the row.
 */
data class ImportRowState(
    val preview: PreviewRow,
    val remember: Boolean = true,
    val problem: ImportProblem? = null,
)

data class ImportUiState(
    val stage: ImportStage = ImportStage.CHOOSING_FILE,
    val bankName: String = "",
    val skippedCount: Int = 0,
    val alreadyImportedCount: Int = 0,
    val accounts: List<Account> = emptyList(),
    val selectedAccount: Account? = null,
    val rows: List<ImportRowState> = emptyList(),
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
    val currencies: Set<String> = emptySet(),
    val isSaving: Boolean = false,
    val importedCount: Int? = null,
    val matching: ColumnMatchingState? = null,
    /** True when a profile the user made read nothing, so its columns may be matched wrongly. */
    val canMatchAgain: Boolean = false,
    /** What a name is being asked for, while the new-item dialog is open. */
    val creating: ImportNewItem? = null,
    val newItemError: AddNameResult? = null,
    /** Set while asking whether to drop the changes made to the rows by switching to another account. */
    val pendingAccountSwitch: AccountSwitch? = null,
    /** Balances the statement states, saved as the account's balance entries. */
    val balances: List<StatementBalance> = emptyList(),
) {
    val problemCount: Int get() = rows.count { it.problem != null }

    /** Whether saving does anything: there are rows to import or a balance to keep. */
    val hasAnythingToSave: Boolean get() = rows.isNotEmpty() || balances.any { it.currencyCode in currencies }
}

@HiltViewModel
class ImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val importRepository: ImportRepository,
    private val accountNumberRepository: AccountNumberRepository,
    private val prepareImport: PrepareImportUseCase,
    private val saveImport: SaveImportUseCase,
    private val addAccount: AddAccountUseCase,
    private val addCategory: AddCategoryUseCase,
) : ViewModel() {

    private data class Session(
        val stage: ImportStage = ImportStage.CHOOSING_FILE,
        val bankName: String = "",
        val statementRows: List<StatementRow> = emptyList(),
        val balances: List<StatementBalance> = emptyList(),
        val ownerNames: Set<String> = emptySet(),
        val accountNumber: String? = null,
        val skippedCount: Int = 0,
        val alreadyImportedCount: Int = 0,
        val accountId: Long? = null,
        val rows: List<ImportRowState> = emptyList(),
        val isSaving: Boolean = false,
        val importedCount: Int? = null,
        val matching: ColumnMatchingState? = null,
        val account: RawTable? = null,
        val canMatchAgain: Boolean = false,
        val creating: ImportNewItem? = null,
        val newItemError: AddNameResult? = null,
        // Whether the user changed anything in the rows, which switching the account would lose.
        val isEdited: Boolean = false,
        val pendingAccountSwitch: AccountSwitch? = null,
    )

    private val session = MutableStateFlow(Session())

    /** Rule keywords per row, held as Compose state because the user types them. */
    val keywords = mutableStateMapOf<Int, String>()

    /** Titles the user typed, per row. A row without one shows and saves its default title. */
    private val titles = mutableStateMapOf<Int, String>()

    /** The bank name typed while matching columns. */
    var matchingBankName by mutableStateOf("")
        private set

    /** The name typed for an account or category added from the import screen. */
    var newItemName by mutableStateOf("")
        private set

    val uiState: StateFlow<ImportUiState> = combine(
        session,
        accountRepository.observeAccounts(),
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
        currencyRepository.observeCurrencyCodes(),
    ) { session, accounts, expense, income, currencies ->
        ImportUiState(
            stage = session.stage,
            bankName = session.bankName,
            skippedCount = session.skippedCount,
            alreadyImportedCount = session.alreadyImportedCount,
            accounts = accounts,
            selectedAccount = accounts.firstOrNull { it.id == session.accountId },
            rows = session.rows,
            expenseCategories = expense,
            incomeCategories = income,
            currencies = currencies.toSet(),
            isSaving = session.isSaving,
            importedCount = session.importedCount,
            matching = session.matching,
            canMatchAgain = session.canMatchAgain,
            creating = session.creating,
            newItemError = session.newItemError,
            pendingAccountSwitch = session.pendingAccountSwitch,
            balances = session.balances,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportUiState())

    fun onFileChosen(uri: Uri) {
        session.value = Session(stage = ImportStage.READING)
        viewModelScope.launch {
            val profiles = BUILT_IN_PROFILES + importRepository.getSavedProfiles()
            val result = withContext(Dispatchers.IO) {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_FILE_BYTES + 1) }
                }.getOrNull()
                if (bytes == null || bytes.size > MAX_FILE_BYTES) {
                    StatementReadResult.Unreadable
                } else {
                    readStatement(bytes, profiles)
                }
            }
            when (result) {
                StatementReadResult.Unreadable -> session.value = Session(stage = ImportStage.UNREADABLE)
                is StatementReadResult.UnknownTable -> startMatching(result.account, result.headerIndex, bankName = "")
                is StatementReadResult.Read -> showStatement(result)
            }
        }
    }

    /** Offered when a profile the user made reads nothing from a file with its header. */
    fun matchColumnsAgain() {
        val current = session.value
        val account = current.account ?: return
        startMatching(account, detectHeaderIndex(account), bankName = current.bankName)
    }

    fun onMatchingBankNameChange(name: String) {
        matchingBankName = name
    }

    /** Uses another row as the header, and guesses the columns again from it. */
    fun onHeaderRowChange(index: Int) {
        val matching = session.value.matching ?: return
        val table = matching.account.withHeaderAt(index)
        val mapping = guessMapping(table)
        updateMatching { it.copy(headerIndex = index, table = table, mapping = mapping, check = checkMapping(table, mapping)) }
    }

    fun onMappingChange(mapping: ColumnMapping) = updateMatching {
        it.copy(mapping = mapping, check = checkMapping(it.table, mapping))
    }

    /** Saves the profile and goes on to the import with the file read by it. */
    fun confirmMatching() {
        val matching = session.value.matching ?: return
        val bankName = matchingBankName.trim()
        if (bankName.isEmpty() || matching.isSaving || (matching.check?.readCount ?: 0) == 0) return
        val profile = matching.mapping.toProfile(
            id = customProfileId(matching.table.header),
            bankName = bankName,
            header = matching.table.header,
        ) ?: return
        updateMatching { it.copy(isSaving = true) }
        viewModelScope.launch {
            val saved = importRepository.saveProfile(profile)
            showStatement(readTable(matching.table, saved).copy(account = matching.account))
        }
    }

    private fun startMatching(account: RawTable, headerIndex: Int, bankName: String) {
        val table = account.withHeaderAt(headerIndex)
        val mapping = guessMapping(table)
        matchingBankName = bankName
        session.value = Session(
            stage = ImportStage.MATCHING_COLUMNS,
            matching = ColumnMatchingState(
                account = account,
                headerIndex = headerIndex,
                headerChoices = account.rows.take(HEADER_CHOICES).indices.filter { index ->
                    account.rows[index].count { it.isNotBlank() } >= 2
                },
                table = table,
                mapping = mapping,
                check = checkMapping(table, mapping),
            ),
        )
    }

    private suspend fun showStatement(result: StatementReadResult.Read) {
        session.value = Session(
            stage = ImportStage.CHOOSING_ACCOUNT,
            bankName = result.bankName,
            statementRows = result.rows,
            balances = result.balances,
            ownerNames = result.ownerNames,
            accountNumber = result.accountNumber,
            skippedCount = result.skippedCount,
            account = result.account,
            canMatchAgain = result.rows.isEmpty() && result.account != null &&
                result.profileId.orEmpty().startsWith(CUSTOM_PROFILE_PREFIX),
        )
        // The account with the statement's account number is it. Otherwise one named like the bank,
        // such as "ING" or "mBank osobiste", most likely is.
        val accounts = accountRepository.observeAccounts().first()
        val numberedId = result.accountNumber?.let { number ->
            accountNumberRepository.observeAccountNumbers().first().firstOrNull { it.number == number }?.accountId
        }
        (accounts.firstOrNull { it.id == numberedId } ?: accounts.firstOrNull { it.name.contains(result.bankName, ignoreCase = true) })
            ?.let(::onAccountChange)
    }

    private fun updateMatching(change: (ColumnMatchingState) -> ColumnMatchingState) = session.update { state ->
        state.copy(matching = state.matching?.let(change))
    }

    /**
     * Imports into [account], first asking whether to drop the changes made to the rows, because
     * the rows are prepared again for the new account.
     */
    fun chooseAccount(account: Account) {
        val current = session.value
        when {
            account.id == current.accountId -> Unit
            current.isEdited -> session.update { it.copy(pendingAccountSwitch = AccountSwitch.To(account)) }
            else -> onAccountChange(account)
        }
    }

    /** Adds an account to import into, asking first like [chooseAccount]. */
    fun chooseNewAccount() {
        if (session.value.isEdited) {
            session.update { it.copy(pendingAccountSwitch = AccountSwitch.ToNew) }
        } else {
            startNewItem(ImportNewItem.StatementAccount)
        }
    }

    fun confirmAccountSwitch() {
        val switch = session.value.pendingAccountSwitch ?: return
        session.update { it.copy(pendingAccountSwitch = null) }
        when (switch) {
            is AccountSwitch.To -> onAccountChange(switch.account)
            AccountSwitch.ToNew -> startNewItem(ImportNewItem.StatementAccount)
        }
    }

    fun cancelAccountSwitch() {
        session.update { it.copy(pendingAccountSwitch = null) }
    }

    /** Builds the preview for [account]; choosing another account starts the choices again. */
    private fun onAccountChange(account: Account) {
        val rows = session.value.statementRows
        session.update { it.copy(accountId = account.id, isEdited = false) }
        viewModelScope.launch {
            val preview = prepareImport(account.id, rows, session.value.ownerNames)
            keywords.clear()
            titles.clear()
            preview.rows.forEachIndexed { index, row -> keywords[index] = row.rule ?: suggestKeyword(row.row.payee) }
            session.update {
                if (it.accountId != account.id) return@update it
                it.copy(
                    stage = ImportStage.PREVIEW,
                    rows = preview.rows.map { row -> ImportRowState(row) },
                    alreadyImportedCount = preview.alreadyImportedCount,
                )
            }
        }
    }

    /** Asks for a name for [item]. An account for the statement is named after its bank to begin with. */
    fun startNewItem(item: ImportNewItem) {
        newItemName = if (item == ImportNewItem.StatementAccount) session.value.bankName else ""
        session.update { it.copy(creating = item, newItemError = null) }
    }

    fun onNewItemNameChange(value: String) {
        newItemName = value
        session.update { it.copy(newItemError = null) }
    }

    fun cancelNewItem() {
        session.update { it.copy(creating = null, newItemError = null) }
    }

    /**
     * Adds the item and picks it where it was asked for, as if it had been chosen from the list:
     * the statement is imported into a new account, and a row's new category or other account also
     * fills in similar rows.
     */
    fun createNewItem() {
        val item = session.value.creating ?: return
        viewModelScope.launch {
            val name = newItemName.trim()
            val result = when (item) {
                is ImportNewItem.Category -> addCategory(name, item.type)
                ImportNewItem.StatementAccount, is ImportNewItem.OtherAccount -> addAccount(name)
            }
            if (result != AddNameResult.ADDED) {
                session.update { it.copy(newItemError = result) }
                return@launch
            }
            session.update { it.copy(creating = null, newItemError = null) }
            when (item) {
                is ImportNewItem.Category -> categoryRepository.observeCategories(item.type).first()
                    .firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?.let { onCategoryChange(item.rowIndex, it) }
                ImportNewItem.StatementAccount -> findAccount(name)?.let(::onAccountChange)
                is ImportNewItem.OtherAccount -> findAccount(name)?.let { onOtherAccountChange(item.rowIndex, it) }
            }
        }
    }

    private suspend fun findAccount(name: String): Account? =
        accountRepository.observeAccounts().first().firstOrNull { it.name.equals(name, ignoreCase = true) }

    /**
     * Switches between a transaction, a transfer, an exchange and skipping. A transaction is an expense when money
     * went out and an income when it came in, so it can't be recorded going the wrong way.
     */
    fun onDecisionKindChange(index: Int, kind: DecisionKind) = updateRow(index) {
        val decision = when (kind) {
            DecisionKind.TRANSACTION -> if (it.preview.row.amountMinor < 0) {
                ImportDecision.Expense((it.preview.decision as? ImportDecision.Expense)?.categoryId)
            } else {
                ImportDecision.Income((it.preview.decision as? ImportDecision.Income)?.categoryId)
            }
            DecisionKind.TRANSFER -> ImportDecision.Transfer((it.preview.decision as? ImportDecision.Transfer)?.otherAccountId)
            // Only both sides of an exchange together can be saved as one.
            DecisionKind.EXCHANGE -> if (it.preview.exchangeReceived != null) ImportDecision.Exchange else it.preview.decision
            DecisionKind.SKIP -> ImportDecision.Skip
        }
        it.copy(preview = it.preview.copy(decision = decision, rule = null))
    }

    /**
     * Sets the category, and when the row is to be remembered also fills it in for other rows of
     * the same kind whose payee has the keyword and no category yet.
     */
    fun onCategoryChange(index: Int, category: Category) {
        val decision = if (category.type == TransactionType.EXPENSE) {
            ImportDecision.Expense(category.id)
        } else {
            ImportDecision.Income(category.id)
        }
        applyToSimilar(index, decision) { open ->
            open == ImportDecision.Expense(null) && decision is ImportDecision.Expense ||
                open == ImportDecision.Income(null) && decision is ImportDecision.Income
        }
    }

    /** Sets the other account of a transfer, and fills it in for similar transfers like [onCategoryChange]. */
    fun onOtherAccountChange(index: Int, account: Account) {
        applyToSimilar(index, ImportDecision.Transfer(account.id)) {
            it is ImportDecision.Transfer && it.otherAccountId == null
        }
    }

    fun onUseMatchChange(index: Int, useMatch: Boolean) = updateRow(index) {
        it.copy(preview = it.preview.copy(useMatch = useMatch))
    }

    fun onRememberChange(index: Int, remember: Boolean) = updateRow(index) { it.copy(remember = remember) }

    fun onKeywordChange(index: Int, keyword: String) {
        keywords[index] = keyword
        markEdited()
    }

    /**
     * The row's title as typed, or until then its rule's title, or else the bank's payee or
     * description. A transfer or exchange without a rule title starts untitled, so the list shows its route.
     */
    fun titleOf(index: Int): String = titles[index] ?: session.value.rows.getOrNull(index)?.preview?.let {
        it.title ?: when (it.decision) {
            is ImportDecision.Transfer, ImportDecision.Exchange -> ""
            else -> it.suggestedTitle()
        }
    }.orEmpty()

    /**
     * Sets the row's title. A row filled in by a rule becomes one the user decided on, so it can
     * update the rule. A row to be remembered passes the title on to the rows it filled in.
     */
    fun onTitleChange(index: Int, title: String) {
        titles[index] = title
        val row = session.value.rows.getOrNull(index) ?: return
        if (row.preview.rule != null) {
            updateRow(index) { it.copy(preview = it.preview.copy(rule = null)) }
            return
        }
        val keyword = keywords[index]?.trim()?.uppercase().orEmpty()
        val passedOn = title.takeIf { it.isNotBlank() }
        session.update { state ->
            state.copy(
                isEdited = true,
                rows = state.rows.mapIndexed { i, other ->
                    when {
                        i == index -> other.copy(
                            problem = other.problem.takeUnless { it is ImportProblem.MissingTitle },
                            preview = other.preview.copy(isDecided = true),
                        )
                        row.remember && keyword.isNotEmpty() && other.preview.rule == keyword && titles[i] == null ->
                            other.copy(preview = other.preview.copy(title = passedOn))
                        else -> other
                    }
                },
            )
        }
    }

    /**
     * Adds [code] to the currency list, and suggests again the rows suggested without it, such as
     * rows skipped in it or the sides of an exchange into it. Rows the user decided on stay, except
     * that the two sides of an exchange become one again.
     */
    fun addCurrency(code: String) {
        viewModelScope.launch {
            currencyRepository.addCurrency(code)
            val before = session.value
            val accountId = before.accountId ?: return@launch
            val fresh = prepareImport(accountId, before.statementRows, before.ownerNames)
            val current = session.value
            if (current.accountId != accountId) return@launch

            val oldIndexByKey = current.rows.withIndex().associate { (index, row) -> row.preview.row.importKey to index }
            val merged = resuggestWithCurrency(current.rows.map { it.preview }, fresh.rows, code)
            val oldKeywords = keywords.toMap()
            val oldTitles = titles.toMap()
            keywords.clear()
            titles.clear()
            val rows = merged.mapIndexed { index, preview ->
                val oldIndex = oldIndexByKey[preview.row.importKey]
                val old = oldIndex?.let { current.rows[it] }?.takeIf { it.preview == preview }
                if (old != null) {
                    oldKeywords[oldIndex]?.let { keywords[index] = it }
                    oldTitles[oldIndex]?.let { titles[index] = it }
                    old.copy(problem = null)
                } else {
                    keywords[index] = preview.rule ?: suggestKeyword(preview.row.payee)
                    ImportRowState(preview)
                }
            }
            session.update { it.copy(rows = rows) }
        }
    }

    fun save() {
        val current = session.value
        val accountId = current.accountId ?: return
        if (current.isSaving || current.importedCount != null) return
        session.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val result = saveImport(
                accountId,
                current.rows.mapIndexed { index, row ->
                    row.preview.copy(title = titles[index] ?: row.preview.title ?: row.preview.splitExchangeTitle())
                },
                rulesToSave(current.rows),
                current.balances,
                current.ownerNames,
                current.accountNumber,
            )
            session.update { state ->
                when (result) {
                    is BatchResult.Ready -> state.copy(
                        isSaving = false,
                        importedCount = result.batch.transactions.size + result.batch.transfers.size,
                    )
                    is BatchResult.Problems -> {
                        val byKey = result.problems.associateBy { it.row.importKey }
                        state.copy(
                            isSaving = false,
                            rows = state.rows.map { it.copy(problem = byKey[it.preview.row.importKey]) },
                        )
                    }
                }
            }
        }
    }

    /** New rules from rows the user decided on and asked to remember, one per keyword. */
    private fun rulesToSave(rows: List<ImportRowState>): List<NewPayeeRule> =
        rows.withIndex().mapNotNull { (index, row) ->
            val keyword = keywords[index]?.trim().orEmpty()
            val preview = row.preview
            if (!row.remember || preview.rule != null || keyword.isEmpty() || preview.match != null && preview.useMatch) {
                return@mapNotNull null
            }
            val target = when (val decision = preview.decision) {
                is ImportDecision.Expense -> decision.categoryId?.let { PayeeRuleTarget.Category(it) }
                is ImportDecision.Income -> decision.categoryId?.let { PayeeRuleTarget.Category(it) }
                is ImportDecision.Transfer -> decision.otherAccountId?.let { PayeeRuleTarget.OwnAccount(it) }
                ImportDecision.Exchange, ImportDecision.Skip -> null
            }
            // Only a title that differs from the bank's text is worth remembering.
            val title = (titles[index] ?: preview.title)?.trim()
                ?.takeIf { it.isNotEmpty() && it != preview.suggestedTitle() }
            target?.let { NewPayeeRule(keyword.uppercase(), it, title) }
        }.distinctBy { it.keyword }

    private fun applyToSimilar(index: Int, decision: ImportDecision, isOpen: (ImportDecision) -> Boolean) {
        val rows = session.value.rows
        val chosen = rows.getOrNull(index) ?: return
        val keyword = keywords[index]?.trim()?.uppercase().orEmpty()
        session.update { state ->
            state.copy(
                isEdited = true,
                rows = state.rows.mapIndexed { i, row ->
                    val preview = row.preview
                    when {
                        i == index -> row.copy(preview = preview.copy(decision = decision, rule = null)).decided()
                        chosen.remember && keyword.isNotEmpty() && isOpen(preview.decision) &&
                            !(preview.match != null && preview.useMatch) &&
                            preview.row.payee.uppercase().contains(keyword) ->
                            // Marked with the keyword, so only the chosen row saves the rule. A title typed
                            // on the chosen row is passed on as well.
                            row.copy(
                                preview = preview.copy(
                                    decision = decision,
                                    rule = keyword,
                                    title = titles[index]?.takeIf { it.isNotBlank() } ?: preview.title,
                                ),
                            ).decided()
                        else -> row
                    }
                },
            )
        }
    }

    private fun markEdited() {
        if (!session.value.isEdited) session.update { it.copy(isEdited = true) }
    }

    private fun updateRow(index: Int, change: (ImportRowState) -> ImportRowState) = session.update { state ->
        state.copy(isEdited = true, rows = state.rows.mapIndexed { i, row -> if (i == index) change(row).decided() else row })
    }

    /** The title a transaction from this row gets unless the user types another. */
    private fun PreviewRow.suggestedTitle(): String = splitExchangeTitle() ?: row.suggestedTitle()

    /**
     * For a side of an exchange split up because the other currency isn't on the list, a title
     * naming both sides, such as "Wymiana 100,00 USD → PLN". The bank's own text may name only the
     * currency that came in, so several exchanges on one day can't be told apart without it.
     */
    private fun PreviewRow.splitExchangeTitle(): String? {
        val other = exchangeOtherSide ?: return null
        if (decision !is ImportDecision.Expense && decision !is ImportDecision.Income) return null
        val otherAmount = context.getString(R.string.amount_plain, displayAmount(other.amountMinor.absoluteValue), other.currencyCode)
        return if (row.amountMinor < 0) {
            context.getString(R.string.import_split_exchange_title, row.currencyCode, otherAmount)
        } else {
            context.getString(R.string.import_split_exchange_title, otherAmount, row.currencyCode)
        }
    }

    /** The row as the user decided it, which adding a currency leaves, unless it joins an exchange. */
    private fun ImportRowState.decided(): ImportRowState = copy(problem = null, preview = preview.copy(isDecided = true))
}

enum class DecisionKind { TRANSACTION, TRANSFER, EXCHANGE, SKIP }

/** A switch of the account the statement is imported into, waiting for the user to confirm it. */
sealed interface AccountSwitch {
    data class To(val account: Account) : AccountSwitch
    data object ToNew : AccountSwitch
}

/** Something added from the import screen without leaving it. */
sealed interface ImportNewItem {
    /** The account the statement belongs to. */
    data object StatementAccount : ImportNewItem

    /** A category for the row at [rowIndex]. */
    data class Category(val rowIndex: Int, val type: TransactionType) : ImportNewItem

    /** The other account of the transfer at [rowIndex]. */
    data class OtherAccount(val rowIndex: Int) : ImportNewItem
}

val ImportDecision.kind: DecisionKind
    get() = when (this) {
        is ImportDecision.Expense, is ImportDecision.Income -> DecisionKind.TRANSACTION
        is ImportDecision.Transfer -> DecisionKind.TRANSFER
        ImportDecision.Exchange -> DecisionKind.EXCHANGE
        ImportDecision.Skip -> DecisionKind.SKIP
    }
