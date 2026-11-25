package com.fborowy.finanse30.ui.accounts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.SourceEntries
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.SourceBalances
import com.fborowy.finanse30.domain.money.formatAmount
import com.fborowy.finanse30.domain.money.parseSignedAmount
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.usecase.ObserveSourceBalancesUseCase
import com.fborowy.finanse30.domain.usecase.RenameSourceUseCase
import com.fborowy.finanse30.ui.components.NameDialog
import com.fborowy.finanse30.ui.components.NameEditor
import com.fborowy.finanse30.ui.components.NamedItem
import com.fborowy.finanse30.ui.components.NamedItemOperations
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.absoluteValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val SOURCE_ID_ARG = "sourceId"

/** The balance entry being added ([entryId] null) or edited. The amount text lives in the ViewModel. */
data class EntryDialog(
    val entryId: Long?,
    val date: LocalDate,
    val currencyCode: String,
    val isAmountError: Boolean = false,
)

/**
 * Confirming that a source is deleted with its entries. Its transfers with other sources stay on
 * those in the categories chosen here, which are needed only for the directions that have any.
 */
data class DeleteWithEntriesDialog(
    val sourceName: String,
    val entries: SourceEntries,
    val expenseCategory: Category? = null,
    val incomeCategory: Category? = null,
) {
    val canConfirm: Boolean
        get() = (!entries.needsExpenseCategory || expenseCategory != null) &&
            (!entries.needsIncomeCategory || incomeCategory != null)
}

data class AccountUiState(
    val isLoading: Boolean = true,
    /** Null once the source has been deleted or merged into another, so the screen can close. */
    val source: Source? = null,
    /** Every source, which a deleted or merged one can move its entries to. */
    val allSources: List<Source> = emptyList(),
    /** Today's balance in each currency the source has an entry in. */
    val balances: List<CurrencyAmount> = emptyList(),
    /** This source's entries, newest first, each with what it adds to the calculated balance. */
    val entries: List<BalanceCorrection> = emptyList(),
    val currencies: List<String> = emptyList(),
    val entryDialog: EntryDialog? = null,
    val nameDialog: NameDialog? = null,
    val deleteDialog: DeleteWithEntriesDialog? = null,
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sourceRepository: SourceRepository,
    private val balanceRepository: BalanceRepository,
    currencyRepository: CurrencyRepository,
    categoryRepository: CategoryRepository,
    private val observeBalances: ObserveSourceBalancesUseCase,
    private val renameSource: RenameSourceUseCase,
) : ViewModel() {

    private val sourceId: Long = checkNotNull(savedStateHandle[SOURCE_ID_ARG])
    private val entryDialog = MutableStateFlow<EntryDialog?>(null)
    private val deleteDialog = MutableStateFlow<DeleteWithEntriesDialog?>(null)

    /** The amount typed in the entry dialog. */
    var entryAmount by mutableStateOf("")
        private set

    val editor = NameEditor(
        scope = viewModelScope,
        items = { uiState.value.allSources.map { NamedItem(it.id, it.name) } },
        operations = object : NamedItemOperations {
            override suspend fun rename(id: Long, name: String) = renameSource(id, name)
            override suspend fun countUses(id: Long) = sourceRepository.countSourceUses(id)
            override suspend fun delete(id: Long, replacementId: Long?) =
                sourceRepository.deleteSource(id, replacementId)

            override val canDeleteWithEntries = true

            override fun deleteWithEntries(item: NamedItem) {
                viewModelScope.launch {
                    deleteDialog.value = DeleteWithEntriesDialog(item.name, sourceRepository.getSourceEntries(item.id))
                }
            }
        },
    )

    private val deletion = combine(
        deleteDialog,
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
    ) { dialog, expenses, incomes -> Triple(dialog, expenses, incomes) }

    val uiState: StateFlow<AccountUiState> = combine(
        combine(
            sourceRepository.observeSources(),
            observeBalances(),
            currencyRepository.observeCurrencyCodes(),
            entryDialog,
            editor.dialog,
            ::Screen,
        ),
        deletion,
    ) { (sources, balances, currencies, entryDialog, nameDialog), (deleteDialog, expenses, incomes) ->
        AccountUiState(
            isLoading = false,
            source = sources.firstOrNull { it.id == sourceId },
            allSources = sources,
            balances = balances.balances(sourceId, LocalDate.now()),
            entries = balances.corrections()
                .filter { it.entry.sourceId == sourceId }
                .sortedWith(compareByDescending<BalanceCorrection> { it.entry.date }.thenBy { it.entry.currencyCode }),
            currencies = currencies,
            entryDialog = entryDialog,
            nameDialog = nameDialog,
            deleteDialog = deleteDialog,
            expenseCategories = expenses,
            incomeCategories = incomes,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState())

    /** What the screen's own flows gave, before the deletion dialog is added. */
    private data class Screen(
        val sources: List<Source>,
        val balances: SourceBalances,
        val currencies: List<String>,
        val entryDialog: EntryDialog?,
        val nameDialog: NameDialog?,
    )

    fun chooseDeleteExpenseCategory(category: Category) = deleteDialog.update { it?.copy(expenseCategory = category) }

    fun chooseDeleteIncomeCategory(category: Category) = deleteDialog.update { it?.copy(incomeCategory = category) }

    fun confirmDeleteWithEntries() {
        val dialog = deleteDialog.value ?: return
        if (!dialog.canConfirm) return
        deleteDialog.value = null
        viewModelScope.launch {
            sourceRepository.deleteSourceWithEntries(sourceId, dialog.expenseCategory?.id, dialog.incomeCategory?.id)
        }
    }

    fun dismissDeleteWithEntries() {
        deleteDialog.value = null
    }

    fun startNewEntry() {
        val state = uiState.value
        // The currency of the newest entry, as a later one is most likely in the same currency.
        val currency = state.entries.firstOrNull()?.entry?.currencyCode ?: DEFAULT_CURRENCY_CODE
        entryAmount = ""
        entryDialog.value = EntryDialog(entryId = null, date = LocalDate.now(), currencyCode = currency)
    }

    fun editEntry(entry: BalanceEntry) {
        val magnitude = formatAmount(entry.amountMinor.absoluteValue)
        entryAmount = if (entry.amountMinor < 0) "-$magnitude" else magnitude
        entryDialog.value = EntryDialog(entryId = entry.id, date = entry.date, currencyCode = entry.currencyCode)
    }

    fun onEntryAmountChange(value: String) {
        entryAmount = value
        entryDialog.value = entryDialog.value?.copy(isAmountError = false)
    }

    fun onEntryDateChange(date: LocalDate) {
        entryDialog.value = entryDialog.value?.copy(date = date)
    }

    fun onEntryCurrencyChange(code: String) {
        entryDialog.value = entryDialog.value?.copy(currencyCode = code)
    }

    fun saveEntry() {
        val dialog = entryDialog.value ?: return
        val amount = parseSignedAmount(entryAmount)
        if (amount == null) {
            entryDialog.value = dialog.copy(isAmountError = true)
            return
        }
        entryDialog.value = null
        viewModelScope.launch {
            balanceRepository.saveBalanceEntry(
                dialog.entryId,
                BalanceEntryInput(sourceId, dialog.date, amount, dialog.currencyCode),
            )
        }
    }

    fun deleteEntry() {
        val id = entryDialog.value?.entryId ?: return
        entryDialog.value = null
        viewModelScope.launch { balanceRepository.deleteBalanceEntry(id) }
    }

    fun dismissEntry() {
        entryDialog.value = null
    }

    /** Starts the balance at 0 before the account's first entry, so it's counted from its entries. */
    fun startAtZero() {
        viewModelScope.launch {
            observeBalances().first().openingAtZero(sourceId, LocalDate.now()).forEach {
                balanceRepository.saveBalanceEntry(null, it)
            }
        }
    }

    fun editName() {
        val source = uiState.value.source ?: return
        editor.open(NamedItem(source.id, source.name))
    }

    fun setInvestment(isInvestment: Boolean) {
        viewModelScope.launch { sourceRepository.setInvestment(sourceId, isInvestment) }
    }
}
