package com.fborowy.finanse30.domain.model

/** What an import does with operations whose payee contains a rule's keyword. */
sealed interface PayeeRuleTarget {
    data class Category(val categoryId: Long) : PayeeRuleTarget

    /** A transfer between the imported account and this one, such as a top-up of another account. */
    data class OwnAccount(val accountId: Long) : PayeeRuleTarget
}

/**
 * [keyword] is matched against payees ignoring case, so "BIEDRONKA" covers every Biedronka shop.
 * [title], when set, is the title of the entries the rule fills in instead of the bank's text.
 */
data class PayeeRule(val id: Long, val keyword: String, val target: PayeeRuleTarget, val title: String?)

/** A rule an import saves, replacing any rule with the same keyword, ignoring case. */
data class NewPayeeRule(val keyword: String, val target: PayeeRuleTarget, val title: String? = null)

/** A keyword as rules store it: trimmed and in upper case, because SQLite's NOCASE doesn't fold Polish letters. */
fun normalizedRuleKeyword(keyword: String): String = keyword.trim().uppercase()

/** A title as rules store it: trimmed, and null when nothing is left. */
fun normalizedRuleTitle(title: String?): String? = title?.trim()?.takeIf { it.isNotEmpty() }

/**
 * A saved transaction linked to one an import creates: an expense the new income pays back, or an
 * income covering the new expense. [amountMinor] is in the income's currency, as in every link.
 */
data class LinkToSaved(val transactionId: Long, val amountMinor: Long)

/**
 * A transaction created by an import, with the key of the statement row it came from. An income
 * pays back [linkedExpenses]; an expense is covered by [linkedIncomes].
 */
data class ImportedTransaction(
    val input: TransactionInput,
    val importKey: String,
    val linkedExpenses: List<LinkToSaved> = emptyList(),
    val linkedIncomes: List<LinkToSaved> = emptyList(),
)

/**
 * A transfer created by an import. Each of the two accounts' statements lists it under its own
 * key, so it keeps one for the account it left and one for the account it reached.
 */
data class ImportedTransfer(val input: TransferInput, val fromImportKey: String?, val toImportKey: String?)

/** Keys of statement rows that turned out to be entries already in the app. */
data class ExistingEntryKeys(
    val transactionKeys: Map<Long, String> = emptyMap(),
    /** Transfer id to its (from, to) keys; a null key leaves the stored one as it is. */
    val transferKeys: Map<Long, Pair<String?, String?>> = emptyMap(),
)

/** Everything one import stores, saved all at once or not at all. */
data class ImportBatch(
    val transactions: List<ImportedTransaction> = emptyList(),
    val transfers: List<ImportedTransfer> = emptyList(),
    val existingEntryKeys: ExistingEntryKeys = ExistingEntryKeys(),
    /** New or changed rules; a rule with the same keyword, ignoring case, is replaced. */
    val rules: List<NewPayeeRule> = emptyList(),
    /** Balances the statement states; each replaces any entry for the same account, currency and day. */
    val balances: List<BalanceEntryInput> = emptyList(),
)
