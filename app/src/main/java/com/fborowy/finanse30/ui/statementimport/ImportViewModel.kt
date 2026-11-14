package com.fborowy.finanse30.ui.statementimport

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.statement.BatchResult
import com.fborowy.finanse30.domain.statement.ImportDecision
import com.fborowy.finanse30.domain.statement.ImportProblem
import com.fborowy.finanse30.domain.statement.PreviewRow
import com.fborowy.finanse30.domain.statement.StatementReadResult
import com.fborowy.finanse30.domain.statement.StatementRow
import com.fborowy.finanse30.domain.statement.readStatement
import com.fborowy.finanse30.domain.statement.suggestKeyword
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

enum class ImportStage { CHOOSING_FILE, READING, UNREADABLE, UNKNOWN_BANK, CHOOSING_SOURCE, PREVIEW }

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
    val sources: List<Source> = emptyList(),
    val selectedSource: Source? = null,
    val rows: List<ImportRowState> = emptyList(),
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
    val currencies: Set<String> = emptySet(),
    val isSaving: Boolean = false,
    val importedCount: Int? = null,
) {
    val problemCount: Int get() = rows.count { it.problem != null }
}

@HiltViewModel
class ImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sourceRepository: SourceRepository,
    categoryRepository: CategoryRepository,
    private val currencyRepository: CurrencyRepository,
    private val prepareImport: PrepareImportUseCase,
    private val saveImport: SaveImportUseCase,
) : ViewModel() {

    private data class Session(
        val stage: ImportStage = ImportStage.CHOOSING_FILE,
        val bankName: String = "",
        val statementRows: List<StatementRow> = emptyList(),
        val skippedCount: Int = 0,
        val alreadyImportedCount: Int = 0,
        val sourceId: Long? = null,
        val rows: List<ImportRowState> = emptyList(),
        val isSaving: Boolean = false,
        val importedCount: Int? = null,
    )

    private val session = MutableStateFlow(Session())

    /** Rule keywords per row, held as Compose state because the user types them. */
    val keywords = mutableStateMapOf<Int, String>()

    val uiState: StateFlow<ImportUiState> = combine(
        session,
        sourceRepository.observeSources(),
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
        currencyRepository.observeCurrencyCodes(),
    ) { session, sources, expense, income, currencies ->
        ImportUiState(
            stage = session.stage,
            bankName = session.bankName,
            skippedCount = session.skippedCount,
            alreadyImportedCount = session.alreadyImportedCount,
            sources = sources,
            selectedSource = sources.firstOrNull { it.id == session.sourceId },
            rows = session.rows,
            expenseCategories = expense,
            incomeCategories = income,
            currencies = currencies.toSet(),
            isSaving = session.isSaving,
            importedCount = session.importedCount,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportUiState())

    fun onFileChosen(uri: Uri) {
        session.value = Session(stage = ImportStage.READING)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_FILE_BYTES + 1) }
                }.getOrNull()
                if (bytes == null || bytes.size > MAX_FILE_BYTES) StatementReadResult.Unreadable else readStatement(bytes)
            }
            when (result) {
                StatementReadResult.Unreadable -> session.value = Session(stage = ImportStage.UNREADABLE)
                is StatementReadResult.UnknownTable -> session.value = Session(stage = ImportStage.UNKNOWN_BANK)
                is StatementReadResult.Read -> {
                    session.value = Session(
                        stage = ImportStage.CHOOSING_SOURCE,
                        bankName = result.bankName,
                        statementRows = result.rows,
                        skippedCount = result.skippedCount,
                    )
                    // A source named like the bank, such as "ING" or "mBank osobiste", is most likely it.
                    sourceRepository.observeSources().first()
                        .firstOrNull { it.name.contains(result.bankName, ignoreCase = true) }
                        ?.let(::onSourceChange)
                }
            }
        }
    }

    /** Builds the preview for [source]; choosing another source starts the choices again. */
    fun onSourceChange(source: Source) {
        val rows = session.value.statementRows
        session.update { it.copy(sourceId = source.id) }
        viewModelScope.launch {
            val preview = prepareImport(source.id, rows)
            keywords.clear()
            preview.rows.forEachIndexed { index, row -> keywords[index] = row.rule ?: suggestKeyword(row.row.payee) }
            session.update {
                if (it.sourceId != source.id) return@update it
                it.copy(
                    stage = ImportStage.PREVIEW,
                    rows = preview.rows.map { row -> ImportRowState(row) },
                    alreadyImportedCount = preview.alreadyImportedCount,
                )
            }
        }
    }

    /** Switches between expense, income, transfer and skip; a category for the other type is dropped. */
    fun onDecisionKindChange(index: Int, kind: DecisionKind) = updateRow(index) {
        val decision = when (kind) {
            DecisionKind.EXPENSE -> ImportDecision.Expense((it.preview.decision as? ImportDecision.Expense)?.categoryId)
            DecisionKind.INCOME -> ImportDecision.Income((it.preview.decision as? ImportDecision.Income)?.categoryId)
            DecisionKind.TRANSFER -> ImportDecision.Transfer((it.preview.decision as? ImportDecision.Transfer)?.otherSourceId)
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

    /** Sets the other source of a transfer, and fills it in for similar transfers like [onCategoryChange]. */
    fun onOtherSourceChange(index: Int, source: Source) {
        applyToSimilar(index, ImportDecision.Transfer(source.id)) {
            it is ImportDecision.Transfer && it.otherSourceId == null
        }
    }

    fun onUseMatchChange(index: Int, useMatch: Boolean) = updateRow(index) {
        it.copy(preview = it.preview.copy(useMatch = useMatch))
    }

    fun onRememberChange(index: Int, remember: Boolean) = updateRow(index) { it.copy(remember = remember) }

    fun onKeywordChange(index: Int, keyword: String) {
        keywords[index] = keyword
    }

    fun addCurrency(code: String) {
        viewModelScope.launch {
            currencyRepository.addCurrency(code)
            session.update { it.copy(rows = it.rows.map { row -> row.copy(problem = null) }) }
        }
    }

    fun save() {
        val current = session.value
        val sourceId = current.sourceId ?: return
        if (current.isSaving || current.importedCount != null) return
        session.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val result = saveImport(sourceId, current.rows.map { it.preview }, rulesToSave(current.rows))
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
    private fun rulesToSave(rows: List<ImportRowState>): List<Pair<String, PayeeRuleTarget>> =
        rows.withIndex().mapNotNull { (index, row) ->
            val keyword = keywords[index]?.trim().orEmpty()
            val preview = row.preview
            if (!row.remember || preview.rule != null || keyword.isEmpty() || preview.match != null && preview.useMatch) {
                return@mapNotNull null
            }
            val target = when (val decision = preview.decision) {
                is ImportDecision.Expense -> decision.categoryId?.let { PayeeRuleTarget.Category(it) }
                is ImportDecision.Income -> decision.categoryId?.let { PayeeRuleTarget.Category(it) }
                is ImportDecision.Transfer -> decision.otherSourceId?.let { PayeeRuleTarget.OwnSource(it) }
                ImportDecision.Skip -> null
            }
            target?.let { keyword.uppercase() to it }
        }.distinctBy { it.first }

    private fun applyToSimilar(index: Int, decision: ImportDecision, isOpen: (ImportDecision) -> Boolean) {
        val rows = session.value.rows
        val chosen = rows.getOrNull(index) ?: return
        val keyword = keywords[index]?.trim()?.uppercase().orEmpty()
        session.update { state ->
            state.copy(
                rows = state.rows.mapIndexed { i, row ->
                    val preview = row.preview
                    when {
                        i == index -> row.copy(preview = preview.copy(decision = decision, rule = null), problem = null)
                        chosen.remember && keyword.isNotEmpty() && isOpen(preview.decision) &&
                            !(preview.match != null && preview.useMatch) &&
                            preview.row.payee.uppercase().contains(keyword) ->
                            // Marked with the keyword, so only the chosen row saves the rule.
                            row.copy(preview = preview.copy(decision = decision, rule = keyword), problem = null)
                        else -> row
                    }
                },
            )
        }
    }

    private fun updateRow(index: Int, change: (ImportRowState) -> ImportRowState) = session.update { state ->
        state.copy(rows = state.rows.mapIndexed { i, row -> if (i == index) change(row).copy(problem = null) else row })
    }
}

enum class DecisionKind { EXPENSE, INCOME, TRANSFER, SKIP }

val ImportDecision.kind: DecisionKind
    get() = when (this) {
        is ImportDecision.Expense -> DecisionKind.EXPENSE
        is ImportDecision.Income -> DecisionKind.INCOME
        is ImportDecision.Transfer -> DecisionKind.TRANSFER
        ImportDecision.Skip -> DecisionKind.SKIP
    }
