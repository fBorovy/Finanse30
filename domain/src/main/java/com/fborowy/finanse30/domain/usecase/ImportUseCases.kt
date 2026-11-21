package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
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
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Prepares statement rows of one source for the user to check before importing. */
class PrepareImportUseCase @Inject constructor(
    private val importRepository: ImportRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val transferRepository: TransferRepository,
) {
    suspend operator fun invoke(sourceId: Long, rows: List<StatementRow>): ImportPreview {
        if (rows.isEmpty()) return ImportPreview(emptyList(), alreadyImportedCount = 0)

        // Entries typed by hand can be dated a few days off the bank's date.
        val range = DateRange(
            rows.minOf { it.date }.minusDays(MATCH_DAYS.toLong()),
            rows.maxOf { it.date }.plusDays(MATCH_DAYS.toLong()),
        )
        val categories = TransactionType.entries.flatMap { categoryRepository.observeCategories(it).first() }
        return buildImportPreview(
            sourceId = sourceId,
            rows = rows,
            importedKeys = importRepository.findImportedKeys(rows.map { it.importKey }),
            rules = importRepository.getPayeeRules(),
            categories = categories,
            existingTransactions = transactionRepository.observeTransactions(range).first(),
            existingTransfers = transferRepository.observeTransfers(range).first(),
        )
    }
}

/** Saves a checked preview, or reports what still has to be fixed. */
class SaveImportUseCase @Inject constructor(
    private val importRepository: ImportRepository,
    private val currencyRepository: CurrencyRepository,
) {
    suspend operator fun invoke(
        sourceId: Long,
        rows: List<PreviewRow>,
        rules: List<NewPayeeRule>,
        balances: List<StatementBalance> = emptyList(),
    ): BatchResult {
        val currencies = currencyRepository.observeCurrencyCodes().first().toSet()
        val result = buildImportBatch(sourceId, rows, currencies, rules, balances)
        if (result is BatchResult.Ready) importRepository.saveImport(result.batch)
        return result
    }
}
