package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.ImportedTransaction
import com.fborowy.finanse30.domain.money.NewLinkedTransaction
import com.fborowy.finanse30.domain.money.NewLinksProblems
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.checkNewLinks
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.statement.ImportProblem
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.AccountNumberRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.repository.OwnerNameRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.statement.BatchResult
import com.fborowy.finanse30.domain.statement.ImportPreview
import com.fborowy.finanse30.domain.statement.MATCH_DAYS
import com.fborowy.finanse30.domain.statement.PreviewRow
import com.fborowy.finanse30.domain.statement.StatementBalance
import com.fborowy.finanse30.domain.statement.StatementRow
import com.fborowy.finanse30.domain.statement.buildImportBatch
import com.fborowy.finanse30.domain.statement.buildImportPreview
import com.fborowy.finanse30.domain.statement.newOwnerNames
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Prepares statement rows of one account for the user to check before importing. [ownerNames] are
 * the names the statement gives for its account's owner, used along with those already stored. The
 * stored account numbers tell which rows are transfers to the user's other accounts.
 */
class PrepareImportUseCase @Inject constructor(
    private val importRepository: ImportRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
    private val currencyRepository: CurrencyRepository,
    private val ownerNameRepository: OwnerNameRepository,
    private val accountNumberRepository: AccountNumberRepository,
) {
    suspend operator fun invoke(
        accountId: Long,
        rows: List<StatementRow>,
        ownerNames: Collection<String> = emptyList(),
    ): ImportPreview {
        if (rows.isEmpty()) return ImportPreview(emptyList(), alreadyImportedCount = 0)

        // Entries typed by hand can be dated a few days off the bank's date.
        val range = DateRange(
            rows.minOf { it.date }.minusDays(MATCH_DAYS.toLong()),
            rows.maxOf { it.date }.plusDays(MATCH_DAYS.toLong()),
        )
        val categories = TransactionType.entries.flatMap { categoryRepository.observeCategories(it).first() }
        return buildImportPreview(
            accountId = accountId,
            rows = rows,
            importedKeys = importRepository.findImportedKeys(rows.map { it.importKey }),
            rules = importRepository.getPayeeRules(),
            categories = categories,
            existingTransactions = transactionRepository.observeTransactions(range).first(),
            existingTransfers = transferRepository.observeTransfers(range).first(),
            currencyCodes = currencyRepository.observeCurrencyCodes().first().toSet(),
            ownerNames = ownerNameRepository.observeOwnerNames().first().map { it.name } + ownerNames,
            accountsByNumber = accountNumberRepository.observeAccountNumbers().first().associate { it.number to it.accountId },
        )
    }
}

/**
 * Saves a checked preview, or reports what still has to be fixed. The statement's [ownerNames]
 * not stored yet are stored with it, to recognise transfers in later imports from other banks, and
 * so is its [accountNumber] on [accountId], unless another account has it already. The rows' links
 * to saved transactions are checked like the form's, all together.
 */
class SaveImportUseCase @Inject constructor(
    private val importRepository: ImportRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val refundRepository: RefundRepository,
    private val exchangeRateRepository: ExchangeRateRepository,
    private val ownerNameRepository: OwnerNameRepository,
    private val accountNumberRepository: AccountNumberRepository,
) {
    suspend operator fun invoke(
        accountId: Long,
        rows: List<PreviewRow>,
        rules: List<NewPayeeRule>,
        balances: List<StatementBalance> = emptyList(),
        ownerNames: Collection<String> = emptyList(),
        accountNumber: String? = null,
    ): BatchResult {
        val currencies = currencyRepository.observeCurrencyCodes().first().toSet()
        val result = when (val built = buildImportBatch(accountId, rows, currencies, rules, balances)) {
            is BatchResult.Problems -> built
            is BatchResult.Ready -> {
                val wrong = linkProblems(built.batch.transactions).keys
                if (wrong.isEmpty()) {
                    built
                } else {
                    BatchResult.Problems(rows.filter { it.row.importKey in wrong }.map { ImportProblem.InvalidLinks(it.row) })
                }
            }
        }
        if (result is BatchResult.Ready) {
            importRepository.saveImport(result.batch)
            val known = ownerNameRepository.observeOwnerNames().first().map { it.name }
            newOwnerNames(ownerNames, known).forEach { ownerNameRepository.addOwnerName(it) }
            // Kept on the account that has it: importing into another was most likely a slip.
            accountNumber?.let { accountNumberRepository.addAccountNumber(accountId, it) }
        }
        return result
    }

    private suspend fun linkProblems(transactions: List<ImportedTransaction>): Map<String, NewLinksProblems> {
        val linked = transactions.filter { it.linkedExpenses.isNotEmpty() || it.linkedIncomes.isNotEmpty() }
        if (linked.isEmpty()) return emptyMap()
        val saved = linked.flatMap { it.linkedExpenses + it.linkedIncomes }
            .map { it.transactionId }
            .distinct()
            .mapNotNull { transactionRepository.getTransaction(it) }
            .associateBy { it.id }
        return checkNewLinks(
            linked.map {
                NewLinkedTransaction(
                    key = it.importKey,
                    isIncome = it.linkedExpenses.isNotEmpty(),
                    amountMinor = it.input.amountMinor,
                    currencyCode = it.input.currencyCode,
                    date = it.input.date,
                    links = it.linkedExpenses + it.linkedIncomes,
                )
            },
            saved,
            refundRepository.getAllLinks(),
            Rates(exchangeRateRepository.observeRates().first()),
        )
    }
}
