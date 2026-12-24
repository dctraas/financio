package com.financio.core.model

import java.time.LocalDate

/** [MANUAL] = typed in by hand (contant betaald, of nog niet in een bankbestand). */
enum class SourceFormat { CSV, MT940, MANUAL }

/**
 * A transaction as parsed straight out of a bank export, before it has an id, a category,
 * or has been checked against the database for duplicates.
 */
data class ParsedTransaction(
    val accountId: Long,
    val date: LocalDate,
    val amount: Money,
    val counterpartyIban: String?,
    val counterpartyName: String,
    val description: String,
    val balanceAfter: Money?,
    val sourceFormat: SourceFormat,
    /** ING's own CSV "Tag" column (set from within the ING app) — always null for MT940, which has no equivalent field. */
    val tag: String? = null,
) {
    /** Identity for dedup: same account, date, amount, counterparty and description = same transaction. */
    val dedupKey: String
        get() = listOf(accountId, date, amount.cents, counterpartyIban.orEmpty(), description)
            .joinToString("|")
}

/** A transaction once it has been persisted and (maybe) categorized. */
data class Transaction(
    val id: Long = 0,
    val accountId: Long,
    val date: LocalDate,
    val amount: Money,
    val counterpartyIban: String?,
    val counterpartyName: String,
    val description: String,
    val categoryId: Long?,
    val sourceFormat: SourceFormat,
    val dedupHash: String,
    /** Account balance right after this transaction, if the export included one — powers the saldoverloop chart. */
    val balanceAfter: Money? = null,
    val tag: String? = null,
    /** A free-text note the user typed on the transaction detail screen — never imported, never touched by categorization. Added in schema v3. */
    val note: String? = null,
    /** "Dit is een overboeking" - money moved between own accounts: never counts as spending or income, has no category. Added in schema v8. */
    val isTransfer: Boolean = false,
    /** The import this transaction arrived with ([ImportBatch.id]), or null for older rows and restored backups. Added in schema v9. */
    val importBatchId: Long? = null,
    /** Who paid, for a shared household account ("Huishouden") - a free name from the household list, or null. Added in schema v11. */
    val person: String? = null,
)

/** One confirmed import - "Importgeschiedenis" lists these so a whole import can be undone. */
data class ImportBatch(
    val id: Long = 0,
    val accountId: Long,
    /** ISO date-time of the import. */
    val importedAt: String,
    val transactionCount: Int,
    /** ISO dates of the oldest/newest transaction in the import, or blank when it was empty. */
    val periodStart: String,
    val periodEnd: String,
)
