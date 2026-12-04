package com.fborowy.finanse30.ui.transactionform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.CoverDraft
import com.fborowy.finanse30.domain.money.CoverProblems
import com.fborowy.finanse30.domain.money.checkCovers
import com.fborowy.finanse30.domain.usecase.CoverInput
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.RefundDraft
import com.fborowy.finanse30.domain.money.RefundProblems
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.checkRefunds
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.suggestedRefund
import com.fborowy.finanse30.ui.components.displayAmount
import com.fborowy.finanse30.domain.money.parseAmount
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.usecase.AddCategoryUseCase
import com.fborowy.finanse30.domain.usecase.AddGroupUseCase
import com.fborowy.finanse30.domain.usecase.AddNameResult
import com.fborowy.finanse30.domain.usecase.AddAccountUseCase
import com.fborowy.finanse30.domain.usecase.RefundInput
import com.fborowy.finanse30.domain.usecase.TransactionProblem
import com.fborowy.finanse30.domain.statement.sharedWordCount
import com.fborowy.finanse30.domain.usecase.SaveTransactionUseCase
import com.fborowy.finanse30.domain.usecase.TransferProblem
import com.fborowy.finanse30.domain.usecase.SaveTransferUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The navigation argument holding the transaction to edit. Absent when adding a new one. */
const val TRANSACTION_ID_ARG = "transactionId"

/** The navigation argument holding the transfer to edit. */
const val TRANSFER_ID_ARG = "transferId"

/** What the form creates or edits. */
enum class FormKind(val transactionType: TransactionType?) {
    EXPENSE(TransactionType.EXPENSE),
    INCOME(TransactionType.INCOME),
    TRANSFER(null),
}

/** A dropdown on the form whose last item adds a new entry to its list. */
enum class NewItem { GROUP, CATEGORY, ACCOUNT, TO_ACCOUNT }

/** An expense with what's left to pay back of it, not counting the income being edited. */
data class RefundTarget(val expense: Transaction, val leftMinor: Long)

/** An income with what's left of it to cover expenses with, not counting the expense being edited. */
data class CoverSource(val income: Transaction, val leftMinor: Long)

data class TransactionFormUiState(
    val isEditing: Boolean = false,
    val isLoading: Boolean = false,
    val kind: FormKind = FormKind.EXPENSE,
    val date: LocalDate = LocalDate.now(),
    val currencies: List<String> = emptyList(),
    val selectedCurrency: String? = null,
    val accounts: List<Account> = emptyList(),
    /** The transaction's account, or where a transfer comes from. */
    val selectedAccount: Account? = null,
    val selectedToAccount: Account? = null,
    val selectedReceivedCurrency: String? = null,
    val categories: List<Category> = emptyList(),
    val selectedCategory: Category? = null,
    val groups: List<TransactionGroup> = emptyList(),
    val selectedGroup: TransactionGroup? = null,
    /** The dropdown whose "new" item was picked, while its name is asked for. */
    val creating: NewItem? = null,
    val newItemError: AddNameResult? = null,
    /** Every problem the last save found, until the field it is about changes. */
    val errors: Set<TransactionProblem> = emptySet(),
    val transferErrors: Set<TransferProblem> = emptySet(),
    val isFinished: Boolean = false,
    /** The expenses an income pays back, in the order they were added. */
    val refunds: List<RefundTarget> = emptyList(),
    /** Set after a save failed because of the paybacks. */
    val refundProblems: RefundProblems = RefundProblems.NONE,
    val isChoosingRefund: Boolean = false,
    /** Expenses in any currency with something left to pay back, newest first. */
    val refundCandidates: List<RefundTarget> = emptyList(),
    /** The incomes covering an expense, in the order they were added. */
    val covers: List<CoverSource> = emptyList(),
    /** Set after a save failed because of the covers. */
    val coverProblems: CoverProblems = CoverProblems.NONE,
    val isChoosingCover: Boolean = false,
    /** Incomes in any currency with something left, newest first. */
    val coverCandidates: List<CoverSource> = emptyList(),
    /** NBP rates, which convert what pays back an expense in another currency. */
    val rates: Rates = Rates(emptyList()),
) {
    /** An entry can't change between a transaction and a transfer once it exists. */
    val isKindLocked: Boolean get() = isEditing

    val showsReceivedAmount: Boolean get() = selectedReceivedCurrency != selectedCurrency

    /**
     * What [amountText] of this income pays back of [target]'s expense, in the expense's currency.
     * Null when the expense is in the income's currency, or the amount or the rate is missing.
     */
    fun coveredInExpenseCurrency(target: RefundTarget, amountText: String): Long? {
        val incomeCurrency = selectedCurrency ?: return null
        if (incomeCurrency == target.expense.currencyCode) return null
        val amount = parseAmount(amountText) ?: return null
        return rates.convert(CurrencyAmount(incomeCurrency, amount), date, target.expense.currencyCode)
    }

    /**
     * What [amountText] of [source]'s income covers of this expense, in the expense's currency.
     * Null when the income is in the expense's currency, or the amount or the rate is missing.
     */
    fun coveredInExpenseCurrency(source: CoverSource, amountText: String): Long? {
        val expenseCurrency = selectedCurrency ?: return null
        if (expenseCurrency == source.income.currencyCode) return null
        val amount = parseAmount(amountText) ?: return null
        return rates.convert(CurrencyAmount(source.income.currencyCode, amount), source.income.date, expenseCurrency)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
    private val refundRepository: RefundRepository,
    exchangeRateRepository: ExchangeRateRepository,
    groupRepository: GroupRepository,
    private val saveTransaction: SaveTransactionUseCase,
    private val saveTransfer: SaveTransferUseCase,
    private val addGroup: AddGroupUseCase,
    private val addCategory: AddCategoryUseCase,
    private val addAccount: AddAccountUseCase,
) : ViewModel() {

    private data class RefundData(
        val form: Form,
        val transactions: List<Transaction>,
        val allLinks: List<RefundLink>,
        val rates: Rates,
    )

    private data class Form(
        val isLoading: Boolean,
        val kind: FormKind = FormKind.EXPENSE,
        val date: LocalDate = LocalDate.now(),
        val currencyCode: String? = null,
        val accountId: Long? = null,
        val categoryId: Long? = null,
        // Kept so that editing a transaction doesn't take it out of its group.
        val groupId: Long? = null,
        val toAccountId: Long? = null,
        // Null means the same as the currency sent.
        val receivedCurrencyCode: String? = null,
        val creating: NewItem? = null,
        val newItemError: AddNameResult? = null,
        val errors: Set<TransactionProblem> = emptySet(),
        val transferErrors: Set<TransferProblem> = emptySet(),
        val isBusy: Boolean = false,
        val isFinished: Boolean = false,
        val refundExpenseIds: List<Long> = emptyList(),
        val refundProblems: RefundProblems = RefundProblems.NONE,
        val isChoosingRefund: Boolean = false,
        // The income's title when the picker opened; expenses sharing a word with it come first.
        val refundMatchTitle: String = "",
        val coverIncomeIds: List<Long> = emptyList(),
        val coverProblems: CoverProblems = CoverProblems.NONE,
        val isChoosingCover: Boolean = false,
        // The expense's title when the picker opened; incomes sharing a word with it come first.
        val coverMatchTitle: String = "",
    )

    private val transactionId: Long? = savedStateHandle[TRANSACTION_ID_ARG]
    private val transferId: Long? = savedStateHandle[TRANSFER_ID_ARG]
    private val isEditing = transactionId != null || transferId != null

    private val form = MutableStateFlow(Form(isLoading = isEditing))

    var title by mutableStateOf("")
        private set

    var amount by mutableStateOf("")
        private set

    var receivedAmount by mutableStateOf("")
        private set

    var newItemName by mutableStateOf("")
        private set

    /** The amount typed for each expense the income pays back. */
    val refundAmounts = mutableStateMapOf<Long, String>()

    var refundSearch by mutableStateOf("")
        private set

    /** The amount typed for each income covering the expense, in the income's currency. */
    val coverAmounts = mutableStateMapOf<Long, String>()

    var coverSearch by mutableStateOf("")
        private set

    private val groups = groupRepository.observeGroups()

    /**
     * Every link but the ones of the transaction being edited, which are what the form holds.
     * Read once, as only this form changes them.
     */
    private val otherLinks = MutableStateFlow<List<RefundLink>>(emptyList())

    private val transactions = transactionRepository.observeAllTransactions()

    private val rates = exchangeRateRepository.observeRates().map(::Rates)

    private val categories = form
        .map { it.kind.transactionType }
        .distinctUntilChanged()
        .flatMapLatest { type -> type?.let(categoryRepository::observeCategories) ?: flowOf(emptyList()) }

    val uiState: StateFlow<TransactionFormUiState> = combine(
        form,
        accountRepository.observeAccounts(),
        categories,
        currencyRepository.observeCurrencyCodes(),
        groups,
    ) { form, accounts, categories, currencies, groups ->
        // The two type flows can briefly disagree after a switch, so keep only matching rows.
        val matchingCategories = categories.filter { it.type == form.kind.transactionType }
        // The list starts with the default currency, so a new entry preselects it.
        val selectedCurrency = currencies.firstOrNull { it == form.currencyCode } ?: currencies.firstOrNull()
        TransactionFormUiState(
            isEditing = isEditing,
            isLoading = form.isLoading,
            kind = form.kind,
            date = form.date,
            currencies = currencies,
            selectedCurrency = selectedCurrency,
            accounts = accounts,
            // Preselected so that a user with one account doesn't have to choose it.
            selectedAccount = accounts.firstOrNull { it.id == form.accountId } ?: accounts.firstOrNull(),
            selectedToAccount = accounts.firstOrNull { it.id == form.toAccountId },
            selectedReceivedCurrency = currencies.firstOrNull { it == form.receivedCurrencyCode }
                ?: selectedCurrency,
            categories = matchingCategories,
            selectedCategory = matchingCategories.firstOrNull { it.id == form.categoryId },
            groups = groups,
            selectedGroup = groups.firstOrNull { it.id == form.groupId },
            creating = form.creating,
            newItemError = form.newItemError,
            errors = form.errors,
            transferErrors = form.transferErrors,
            isFinished = form.isFinished,
            refundProblems = form.refundProblems,
            isChoosingRefund = form.isChoosingRefund,
            coverProblems = form.coverProblems,
            isChoosingCover = form.isChoosingCover,
        )
    }.combine(combine(form, transactions, otherLinks, rates, ::RefundData)) { state, (form, transactions, links, rates) ->
        val others = Refunds(links, rates)
        when (form.kind) {
            FormKind.INCOME -> {
                val targets = transactions.filter { it.type == TransactionType.EXPENSE }
                    .associate { it.id to RefundTarget(it, it.amountMinor - others.paidBackOf(it.id)) }
                state.copy(
                    rates = rates,
                    refunds = form.refundExpenseIds.mapNotNull(targets::get),
                    refundCandidates = targets.values
                        .filter { it.leftMinor > 0 && it.expense.id !in form.refundExpenseIds }
                        .sortedWith(compareByDescending<RefundTarget> { it.expense.date }.thenByDescending { it.expense.id })
                        // Those sharing words with the income's title first; newest first among equals.
                        .sortedByDescending { sharedWordCount(form.refundMatchTitle, it.expense.title) },
                )
            }
            FormKind.EXPENSE -> {
                val sources = transactions.filter { it.type == TransactionType.INCOME }
                    .associate { it.id to CoverSource(it, it.amountMinor - others.usedOf(it.id)) }
                state.copy(
                    rates = rates,
                    covers = form.coverIncomeIds.mapNotNull(sources::get),
                    coverCandidates = sources.values
                        .filter { it.leftMinor > 0 && it.income.id !in form.coverIncomeIds }
                        .sortedWith(compareByDescending<CoverSource> { it.income.date }.thenByDescending { it.income.id })
                        // Those sharing words with the expense's title first; newest first among equals.
                        .sortedByDescending { sharedWordCount(form.coverMatchTitle, it.income.title) },
                )
            }
            FormKind.TRANSFER -> state
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        TransactionFormUiState(isEditing = isEditing, isLoading = isEditing),
    )

    init {
        viewModelScope.launch {
            // An entry is only an income or an expense, so this drops the links of one side.
            otherLinks.value = refundRepository.getAllLinks()
                .filter { it.incomeId != transactionId && it.expenseId != transactionId }
        }
        when {
            transactionId != null -> viewModelScope.launch { loadTransaction(transactionId) }
            transferId != null -> viewModelScope.launch { loadTransfer(transferId) }
        }
    }

    private suspend fun loadTransaction(id: Long) {
        val transaction = transactionRepository.getTransaction(id)
        if (transaction == null) {
            form.update { it.copy(isLoading = false, isFinished = true) }
            return
        }
        title = transaction.title
        amount = displayAmount(transaction.amountMinor)
        val links = refundRepository.getLinksOfIncome(id)
        links.forEach { refundAmounts[it.expenseId] = displayAmount(it.amountMinor) }
        val covers = refundRepository.getLinksOfExpense(id)
        covers.forEach { coverAmounts[it.incomeId] = displayAmount(it.amountMinor) }
        form.update {
            it.copy(
                isLoading = false,
                kind = if (transaction.type == TransactionType.INCOME) FormKind.INCOME else FormKind.EXPENSE,
                date = transaction.date,
                currencyCode = transaction.currencyCode,
                accountId = transaction.accountId,
                categoryId = transaction.categoryId,
                groupId = transaction.groupId,
                refundExpenseIds = links.map(RefundLink::expenseId),
                coverIncomeIds = covers.map(RefundLink::incomeId),
            )
        }
    }

    private suspend fun loadTransfer(id: Long) {
        val transfer = transferRepository.getTransfer(id)
        if (transfer == null) {
            form.update { it.copy(isLoading = false, isFinished = true) }
            return
        }
        title = transfer.title.orEmpty()
        amount = displayAmount(transfer.sentAmountMinor)
        receivedAmount = displayAmount(transfer.receivedAmountMinor)
        form.update {
            it.copy(
                isLoading = false,
                kind = FormKind.TRANSFER,
                date = transfer.date,
                currencyCode = transfer.sentCurrencyCode,
                accountId = transfer.fromAccountId,
                toAccountId = transfer.toAccountId,
                receivedCurrencyCode = transfer.receivedCurrencyCode,
                groupId = transfer.groupId,
            )
        }
    }

    fun onTitleChange(value: String) {
        title = value
        form.update { it.fixing(TransactionProblem.MISSING_TITLE) }
    }

    fun onAmountChange(value: String) {
        amount = value
        form.update { it.fixing(*AMOUNT_PROBLEMS).fixingTransfer(TransferProblem.INVALID_AMOUNT) }
    }

    fun onReceivedAmountChange(value: String) {
        receivedAmount = value
        form.update { it.fixingTransfer(TransferProblem.INVALID_RECEIVED_AMOUNT) }
    }

    /** Clears the category because the lists are separate for each type. */
    fun onKindChange(kind: FormKind) {
        if (isEditing) return
        form.update {
            if (it.kind == kind) it else it.copy(kind = kind, categoryId = null, errors = emptySet(), transferErrors = emptySet(), refundProblems = RefundProblems.NONE, coverProblems = CoverProblems.NONE)
        }
    }

    fun onDateChange(date: LocalDate) {
        form.update { it.copy(date = date).fixing(TransactionProblem.INVALID_REFUNDS) }
    }

    fun onCurrencyChange(currencyCode: String) {
        form.update {
            it.copy(currencyCode = currencyCode).fixing(*CURRENCY_PROBLEMS).fixingTransfer(*TRANSFER_CURRENCY_PROBLEMS)
        }
    }

    fun onReceivedCurrencyChange(currencyCode: String) {
        form.update { it.copy(receivedCurrencyCode = currencyCode).fixingTransfer(*TRANSFER_CURRENCY_PROBLEMS) }
    }

    fun onAccountChange(account: Account) {
        form.update { it.copy(accountId = account.id).fixing(TransactionProblem.MISSING_ACCOUNT).fixingTransfer(TransferProblem.MISSING_FROM_ACCOUNT, TransferProblem.SAME_ACCOUNT) }
    }

    fun onToAccountChange(account: Account) {
        form.update { it.copy(toAccountId = account.id).fixingTransfer(TransferProblem.MISSING_TO_ACCOUNT, TransferProblem.SAME_ACCOUNT) }
    }

    fun onCategoryChange(category: Category) {
        form.update { it.copy(categoryId = category.id).fixing(*CATEGORY_PROBLEMS) }
    }

    /** [group] is null for no group. */
    fun onGroupChange(group: TransactionGroup?) {
        form.update { it.copy(groupId = group?.id) }
    }

    fun startChoosingRefund() {
        refundSearch = ""
        form.update { it.copy(isChoosingRefund = true, refundMatchTitle = title) }
    }

    fun cancelChoosingRefund() = form.update { it.copy(isChoosingRefund = false) }

    fun onRefundSearchChange(value: String) {
        refundSearch = value
    }

    /**
     * Adds [target] to what the income pays back, for as much as is left of both. An expense in
     * another currency gets what's left of it converted into the income's currency, or nothing to
     * start with when there's no rate for it.
     */
    fun addRefund(target: RefundTarget) {
        val state = uiState.value
        val income = parseAmount(amount)
        val alreadyLinked = form.value.refundExpenseIds.sumOf { parseAmount(refundAmounts[it].orEmpty()) ?: 0 }
        val incomeLeft = income?.let { it - alreadyLinked }?.takeIf { it > 0 }
        val leftInIncomeCurrency = state.selectedCurrency?.let { currency ->
            suggestedRefund(target.leftMinor, target.expense.currencyCode, currency, form.value.date, state.rates)
        }
        refundAmounts[target.expense.id] = leftInIncomeCurrency?.let { displayAmount(minOf(it, incomeLeft ?: it)) }.orEmpty()
        form.update {
            it.copy(
                refundExpenseIds = it.refundExpenseIds + target.expense.id,
                isChoosingRefund = false,
            ).fixing(TransactionProblem.INVALID_REFUNDS)
        }
    }

    fun onRefundAmountChange(expenseId: Long, value: String) {
        refundAmounts[expenseId] = value
        form.update { it.fixing(TransactionProblem.INVALID_REFUNDS) }
    }

    fun removeRefund(expenseId: Long) {
        refundAmounts.remove(expenseId)
        form.update {
            it.copy(refundExpenseIds = it.refundExpenseIds - expenseId).fixing(TransactionProblem.INVALID_REFUNDS)
        }
    }

    fun startChoosingCover() {
        coverSearch = ""
        form.update { it.copy(isChoosingCover = true, coverMatchTitle = title) }
    }

    fun cancelChoosingCover() = form.update { it.copy(isChoosingCover = false) }

    fun onCoverSearchChange(value: String) {
        coverSearch = value
    }

    /**
     * Adds [source] to what covers the expense, for as much as is left of both, in the income's
     * currency. An income in another currency starts with nothing typed when there's no rate for it.
     */
    fun addCover(source: CoverSource) {
        val state = uiState.value
        val income = source.income
        val expenseCurrency = state.selectedCurrency
        val expenseLeft = parseAmount(amount)?.let { expense ->
            expenseCurrency ?: return@let null
            val covered = state.covers.map { cover ->
                val typed = parseAmount(coverAmounts[cover.income.id].orEmpty()) ?: 0
                state.rates.convert(CurrencyAmount(cover.income.currencyCode, typed), cover.income.date, expenseCurrency)
                    ?: return@let null
            }.sum()
            expense - covered
        }
        val suggested = when {
            expenseLeft == null -> source.leftMinor
            expenseLeft <= 0 -> null
            else -> suggestedRefund(expenseLeft, expenseCurrency!!, income.currencyCode, income.date, state.rates)
                ?.let { minOf(it, source.leftMinor) }
        }
        coverAmounts[income.id] = suggested?.let(::displayAmount).orEmpty()
        form.update {
            it.copy(
                coverIncomeIds = it.coverIncomeIds + income.id,
                isChoosingCover = false,
            ).fixing(TransactionProblem.INVALID_COVERS)
        }
    }

    fun onCoverAmountChange(incomeId: Long, value: String) {
        coverAmounts[incomeId] = value
        form.update { it.fixing(TransactionProblem.INVALID_COVERS) }
    }

    fun removeCover(incomeId: Long) {
        coverAmounts.remove(incomeId)
        form.update {
            it.copy(coverIncomeIds = it.coverIncomeIds - incomeId).fixing(TransactionProblem.INVALID_COVERS)
        }
    }

    /** Asks for the name of a new item for [item]'s dropdown. */
    fun startNewItem(item: NewItem) {
        newItemName = ""
        form.update { it.copy(creating = item, newItemError = null) }
    }

    fun onNewItemNameChange(value: String) {
        newItemName = value
        form.update { it.copy(newItemError = null) }
    }

    fun cancelNewItem() {
        form.update { it.copy(creating = null, newItemError = null) }
    }

    /** Adds the item and picks it in the dropdown it was asked for from. */
    fun createNewItem() {
        val item = form.value.creating ?: return
        val type = form.value.kind.transactionType
        viewModelScope.launch {
            val name = newItemName.trim()
            val result = when (item) {
                NewItem.GROUP -> addGroup(name)
                NewItem.CATEGORY -> addCategory(name, type ?: return@launch)
                NewItem.ACCOUNT, NewItem.TO_ACCOUNT -> addAccount(name)
            }
            if (result != AddNameResult.ADDED) {
                form.update { it.copy(newItemError = result) }
                return@launch
            }
            val id = when (item) {
                NewItem.GROUP -> groups.first().first { it.name.equals(name, ignoreCase = true) }.id
                NewItem.CATEGORY -> categoryRepository.observeCategories(type ?: return@launch).first()
                    .first { it.name.equals(name, ignoreCase = true) }.id
                NewItem.ACCOUNT, NewItem.TO_ACCOUNT -> accountRepository.observeAccounts().first()
                    .first { it.name.equals(name, ignoreCase = true) }.id
            }
            form.update {
                val picked = when (item) {
                    NewItem.GROUP -> it.copy(groupId = id)
                    NewItem.CATEGORY -> it.copy(categoryId = id).fixing(*CATEGORY_PROBLEMS)
                    NewItem.ACCOUNT -> it.copy(accountId = id).fixing(TransactionProblem.MISSING_ACCOUNT).fixingTransfer(TransferProblem.MISSING_FROM_ACCOUNT, TransferProblem.SAME_ACCOUNT)
                    NewItem.TO_ACCOUNT -> it.copy(toAccountId = id).fixingTransfer(TransferProblem.MISSING_TO_ACCOUNT, TransferProblem.SAME_ACCOUNT)
                }
                picked.copy(creating = null, newItemError = null)
            }
        }
    }

    fun save() {
        if (!startWork()) return

        val state = uiState.value
        viewModelScope.launch {
            if (state.kind == FormKind.TRANSFER) {
                val result = saveTransfer(
                    id = transferId,
                    title = title,
                    amountText = amount,
                    currencyCode = state.selectedCurrency,
                    receivedCurrencyCode = state.selectedReceivedCurrency,
                    receivedAmountText = receivedAmount,
                    from = state.selectedAccount,
                    to = state.selectedToAccount,
                    date = form.value.date,
                    groupId = form.value.groupId,
                )
                finishWork(saved = result.isEmpty()) {
                    it.copy(transferErrors = result)
                }
            } else {
                val result = saveTransaction(
                    id = transactionId,
                    title = title,
                    amountText = amount,
                    currencyCode = state.selectedCurrency,
                    account = state.selectedAccount,
                    category = state.selectedCategory,
                    date = form.value.date,
                    groupId = form.value.groupId,
                    refunds = if (state.kind == FormKind.INCOME) {
                        state.refunds.map { RefundInput(it.expense.id, refundAmounts[it.expense.id].orEmpty()) }
                    } else {
                        emptyList()
                    },
                    covers = if (state.kind == FormKind.EXPENSE) {
                        state.covers.map { CoverInput(it.income.id, coverAmounts[it.income.id].orEmpty()) }
                    } else {
                        null
                    },
                )
                val coverProblems = if (TransactionProblem.INVALID_COVERS in result) {
                    checkCovers(
                        expenseAmountMinor = parseAmount(amount),
                        expenseCurrencyCode = state.selectedCurrency,
                        drafts = state.covers.map { CoverDraft(it.income, parseAmount(coverAmounts[it.income.id].orEmpty())) },
                        otherLinks = otherLinks.value,
                        rates = state.rates,
                    )
                } else {
                    CoverProblems.NONE
                }
                val problems = if (TransactionProblem.INVALID_REFUNDS in result) {
                    checkRefunds(
                        incomeAmountMinor = parseAmount(amount),
                        incomeCurrencyCode = state.selectedCurrency,
                        incomeDate = form.value.date,
                        drafts = state.refunds.map { RefundDraft(it.expense, parseAmount(refundAmounts[it.expense.id].orEmpty())) },
                        otherLinks = otherLinks.value,
                        rates = state.rates,
                    )
                } else {
                    RefundProblems.NONE
                }
                finishWork(saved = result.isEmpty()) {
                    it.copy(errors = result, refundProblems = problems, coverProblems = coverProblems)
                }
            }
        }
    }

    fun delete() {
        if (!isEditing || !startWork()) return

        viewModelScope.launch {
            transactionId?.let { transactionRepository.deleteTransaction(it) }
            transferId?.let { transferRepository.deleteTransfer(it) }
            finishWork(saved = true) { it }
        }
    }

    // A paybacks problem may come from any of them, so each clears it along with its own.
    private companion object {
        val AMOUNT_PROBLEMS = arrayOf(
            TransactionProblem.INVALID_AMOUNT, TransactionProblem.AMOUNT_BELOW_PAID_BACK, TransactionProblem.INVALID_REFUNDS,
            TransactionProblem.INVALID_COVERS,
        )
        val CURRENCY_PROBLEMS = arrayOf(
            TransactionProblem.MISSING_CURRENCY, TransactionProblem.PAID_BACK_EXPENSE_CHANGED, TransactionProblem.INVALID_REFUNDS,
            TransactionProblem.INVALID_COVERS,
        )
        val CATEGORY_PROBLEMS = arrayOf(
            TransactionProblem.MISSING_CATEGORY, TransactionProblem.PAID_BACK_EXPENSE_CHANGED, TransactionProblem.INVALID_REFUNDS,
        )

        // Whether a transfer is an exchange, and so may stay in one account, follows both currencies.
        val TRANSFER_CURRENCY_PROBLEMS = arrayOf(
            TransferProblem.MISSING_CURRENCY, TransferProblem.SAME_ACCOUNT, TransferProblem.INVALID_RECEIVED_AMOUNT,
        )
    }

    /** Without [problems], as the field they are about has changed. The paybacks' and covers' own marks go with theirs. */
    private fun Form.fixing(vararg problems: TransactionProblem): Form = copy(
        errors = errors - problems.toSet(),
        refundProblems = if (TransactionProblem.INVALID_REFUNDS in problems) RefundProblems.NONE else refundProblems,
        coverProblems = if (TransactionProblem.INVALID_COVERS in problems) CoverProblems.NONE else coverProblems,
    )

    private fun Form.fixingTransfer(vararg problems: TransferProblem): Form =
        copy(transferErrors = transferErrors - problems.toSet())

    /** Returns false if the form can't accept work now, which stops a double tap saving twice. */
    private fun startWork(): Boolean {
        val current = form.value
        if (current.isLoading || current.isBusy || current.isFinished) return false
        form.update { it.copy(isBusy = true, errors = emptySet(), transferErrors = emptySet()) }
        return true
    }

    private fun finishWork(saved: Boolean, withError: (Form) -> Form) = form.update {
        withError(it.copy(isBusy = false, isFinished = saved))
    }
}
