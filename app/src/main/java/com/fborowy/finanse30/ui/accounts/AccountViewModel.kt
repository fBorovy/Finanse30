package com.fborowy.finanse30.ui.accounts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.ui.charts.ChartRequests
import com.fborowy.finanse30.domain.model.AccountNumber
import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.AccountEntries
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.normalizeAccountNumber
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.Conversion
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.AccountBalances
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.domain.money.parseSignedAmount
import com.fborowy.finanse30.domain.repository.AccountNumberRepository
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.usecase.ObserveAccountBalancesUseCase
import com.fborowy.finanse30.domain.usecase.RenameAccountUseCase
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

const val ACCOUNT_ID_ARG = "accountId"

/** The balance entry being added ([entryId] null) or edited. The amount text lives in the ViewModel. */
data class EntryDialog(
    val entryId: Long?,
    val date: LocalDate,
    val currencyCode: String,
    val isAmountError: Boolean = false,
)

/**
 * Confirming that an account is deleted with its entries. Its transfers with other accounts stay on
 * those in the categories chosen here, which are needed only for the directions that have any.
 */
data class DeleteWithEntriesDialog(
    val accountName: String,
    val entries: AccountEntries,
    val expenseCategory: Category? = null,
    val incomeCategory: Category? = null,
) {
    val canConfirm: Boolean
        get() = (!entries.needsExpenseCategory || expenseCategory != null) &&
            (!entries.needsIncomeCategory || incomeCategory != null)
}

data class AccountUiState(
    val isLoading: Boolean = true,
    /** Null once the account has been deleted or merged into another, so the screen can close. */
    val account: Account? = null,
    /** Every account, which a deleted or merged one can move its entries to. */
    val allAccounts: List<Account> = emptyList(),
    /** Today's balance in each currency the account has an entry in. */
    val balances: List<CurrencyAmount> = emptyList(),
    /** [balances] added up in the preferred currency, or null when they're all in it or one has no rate yet. */
    val convertedBalance: CurrencyAmount? = null,
    /** This account's entries, newest first, each with what it adds to the calculated balance. */
    val entries: List<BalanceCorrection> = emptyList(),
    val currencies: List<String> = emptyList(),
    val entryDialog: EntryDialog? = null,
    val nameDialog: NameDialog? = null,
    val deleteDialog: DeleteWithEntriesDialog? = null,
    val expenseCategories: List<Category> = emptyList(),
    val incomeCategories: List<Category> = emptyList(),
    /** This account's account numbers, normalized. */
    val accountNumbers: List<String> = emptyList(),
    val numberDialog: NumberDialog? = null,
    /**
     * How many transfers change today's balance that only another account's statement recorded, so
     * this account's own statement for that time is probably not imported yet.
     */
    val unconfirmedTransferCount: Int = 0,
)

/** Why a typed account number wasn't added. */
sealed interface NumberError {
    data object NotANumber : NumberError

    /** The account named [accountName] has it already. */
    data class Taken(val accountName: String) : NumberError
}

/** Adding an account number by hand. The text typed lives in the ViewModel. */
data class NumberDialog(val error: NumberError? = null)

@HiltViewModel
class AccountViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val accountRepository: AccountRepository,
    private val balanceRepository: BalanceRepository,
    currencyRepository: CurrencyRepository,
    categoryRepository: CategoryRepository,
    private val accountNumberRepository: AccountNumberRepository,
    transferRepository: TransferRepository,
    exchangeRateRepository: ExchangeRateRepository,
    private val observeBalances: ObserveAccountBalancesUseCase,
    private val renameAccount: RenameAccountUseCase,
    private val chartRequests: ChartRequests,
) : ViewModel() {

    private val accountId: Long = checkNotNull(savedStateHandle[ACCOUNT_ID_ARG])
    private val entryDialog = MutableStateFlow<EntryDialog?>(null)
    private val deleteDialog = MutableStateFlow<DeleteWithEntriesDialog?>(null)
    private val numberDialog = MutableStateFlow<NumberDialog?>(null)

    /** The account number typed in the number dialog. */
    var newNumber by mutableStateOf("")
        private set

    /** The amount typed in the entry dialog. */
    var entryAmount by mutableStateOf("")
        private set

    val editor = NameEditor(
        scope = viewModelScope,
        items = { uiState.value.allAccounts.map { NamedItem(it.id, it.name) } },
        operations = object : NamedItemOperations {
            override suspend fun rename(id: Long, name: String) = renameAccount(id, name)
            override suspend fun countUses(id: Long) = accountRepository.countAccountUses(id)
            override suspend fun delete(id: Long, replacementId: Long?) =
                accountRepository.deleteAccount(id, replacementId)

            override val canDeleteWithEntries = true

            override fun deleteWithEntries(item: NamedItem) {
                viewModelScope.launch {
                    deleteDialog.value = DeleteWithEntriesDialog(item.name, accountRepository.getAccountEntries(item.id))
                }
            }
        },
    )

    private val extras = combine(
        deleteDialog,
        categoryRepository.observeCategories(TransactionType.EXPENSE),
        categoryRepository.observeCategories(TransactionType.INCOME),
        accountNumberRepository.observeAccountNumbers(),
        numberDialog,
        ::Extras,
    )

    val uiState: StateFlow<AccountUiState> = combine(
        combine(
            accountRepository.observeAccounts(),
            observeBalances(),
            currencyRepository.observeCurrencyCodes(),
            entryDialog,
            editor.dialog,
            ::Screen,
        ),
        extras,
        transferRepository.observeAllTransfers(),
        combine(exchangeRateRepository.observeRates(), currencyRepository.observePreferredCurrencyCode()) { rates, code ->
            Conversion(Rates(rates), code)
        },
    ) { (accounts, balances, currencies, entryDialog, nameDialog), (deleteDialog, expenses, incomes, numbers, numberDialog), transfers, conversion ->
        val ownNumbers = numbers.filter { it.accountId == accountId }.map { it.number }
        val today = balances.balances(accountId, LocalDate.now())
        AccountUiState(
            isLoading = false,
            account = accounts.firstOrNull { it.id == accountId },
            allAccounts = accounts,
            balances = today,
            convertedBalance = conversion.totalAtLatest(today),
            entries = balances.corrections()
                .filter { it.entry.accountId == accountId }
                .sortedWith(compareByDescending<BalanceCorrection> { it.entry.date }.thenBy { it.entry.currencyCode }),
            currencies = currencies,
            entryDialog = entryDialog,
            nameDialog = nameDialog,
            deleteDialog = deleteDialog,
            expenseCategories = expenses,
            incomeCategories = incomes,
            accountNumbers = ownNumbers,
            numberDialog = numberDialog,
            unconfirmedTransferCount = balances.unconfirmedTransfers(accountId, transfers, ownNumbers.isNotEmpty()).size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState())

    /** What the screen's own flows gave, before the rest is added. */
    private data class Screen(
        val accounts: List<Account>,
        val balances: AccountBalances,
        val currencies: List<String>,
        val entryDialog: EntryDialog?,
        val nameDialog: NameDialog?,
    )

    /** Deleting with entries, and the account numbers. */
    private data class Extras(
        val deleteDialog: DeleteWithEntriesDialog?,
        val expenseCategories: List<Category>,
        val incomeCategories: List<Category>,
        val numbers: List<AccountNumber>,
        val numberDialog: NumberDialog?,
    )

    fun startNewNumber() {
        newNumber = ""
        numberDialog.value = NumberDialog()
    }

    fun onNewNumberChange(value: String) {
        newNumber = value
        numberDialog.update { it?.copy(error = null) }
    }

    /** Adds the typed number, unless it isn't one or another account has it. */
    fun addNumber() {
        val number = normalizeAccountNumber(newNumber)
        if (number == null) {
            numberDialog.update { it?.copy(error = NumberError.NotANumber) }
            return
        }
        viewModelScope.launch {
            if (accountNumberRepository.addAccountNumber(accountId, number)) {
                numberDialog.value = null
                return@launch
            }
            val ownerId = accountNumberRepository.observeAccountNumbers().first().firstOrNull { it.number == number }?.accountId
            val owner = uiState.value.allAccounts.firstOrNull { it.id == ownerId }?.name.orEmpty()
            numberDialog.update { it?.copy(error = NumberError.Taken(owner)) }
        }
    }

    fun dismissNumber() {
        numberDialog.value = null
    }

    fun deleteNumber(number: String) {
        viewModelScope.launch { accountNumberRepository.deleteAccountNumber(number) }
    }

    fun chooseDeleteExpenseCategory(category: Category) = deleteDialog.update { it?.copy(expenseCategory = category) }

    fun chooseDeleteIncomeCategory(category: Category) = deleteDialog.update { it?.copy(incomeCategory = category) }

    fun confirmDeleteWithEntries() {
        val dialog = deleteDialog.value ?: return
        if (!dialog.canConfirm) return
        deleteDialog.value = null
        viewModelScope.launch {
            accountRepository.deleteAccountWithEntries(accountId, dialog.expenseCategory?.id, dialog.incomeCategory?.id)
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

    /** Asks the Charts tab to show this account's balance; the screen then opens it. */
    fun showBalanceOnChart() = chartRequests.showBalanceOf(accountId)

    fun editEntry(entry: BalanceEntry) {
        val magnitude = displayAmount(entry.amountMinor.absoluteValue)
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
                BalanceEntryInput(accountId, dialog.date, amount, dialog.currencyCode),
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

    fun editName() {
        val account = uiState.value.account ?: return
        editor.open(NamedItem(account.id, account.name))
    }

    fun setInvestment(isInvestment: Boolean) {
        viewModelScope.launch { accountRepository.setInvestment(accountId, isInvestment) }
    }
}
