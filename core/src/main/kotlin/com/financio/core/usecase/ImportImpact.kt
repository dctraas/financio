package com.financio.core.usecase

import com.financio.core.model.Money
import com.financio.core.model.Transaction
import java.time.LocalDate

/** "Import-voorbeeld": what confirming an import will change, shown before anything is written. */
data class ImportImpact(
    val newCount: Int,
    val duplicateCount: Int,
    /** Categorized by the user's existing rules. */
    val autoCategorized: Int,
    /** Categorized by hand in the card flow just now. */
    val manuallyCategorized: Int,
    val uncategorized: Int,
    /** Own-account transfers: imported, but never counted as spending or income. */
    val transfers: Int,
    val incoming: Money,
    val outgoing: Money,
    val periodStart: LocalDate?,
    val periodEnd: LocalDate?,
    val topCategories: List<CategoryImpact>,
    /** Rules that will be remembered from the choices made in the card flow. */
    val newRules: Int,
) {
    data class CategoryImpact(val categoryId: Long, val count: Int, val total: Money)

    val net: Money get() = incoming + outgoing
}

object ImportImpactCalculator {
    /**
     * [transactions] is exactly what will be inserted. [autoCategorizedHashes] are the dedup hashes of
     * those the rules already categorized before any card was answered.
     */
    fun compute(
        transactions: List<Transaction>,
        autoCategorizedHashes: Set<String>,
        duplicateCount: Int,
        newRules: Int,
        topCategoryLimit: Int = 4,
    ): ImportImpact {
        val spending = transactions.filter { !it.isTransfer }
        val incoming = spending.filter { it.amount.cents > 0 }.sumOf { it.amount.cents }
        val outgoing = spending.filter { it.amount.cents < 0 }.sumOf { it.amount.cents }
        val categorized = spending.filter { it.categoryId != null }
        val auto = categorized.count { it.dedupHash in autoCategorizedHashes }
        val top = categorized
            .groupBy { it.categoryId!! }
            .map { (id, rows) -> ImportImpact.CategoryImpact(id, rows.size, Money(rows.sumOf { it.amount.cents })) }
            .sortedByDescending { kotlin.math.abs(it.total.cents) }
            .take(topCategoryLimit)
        return ImportImpact(
            newCount = transactions.size,
            duplicateCount = duplicateCount,
            autoCategorized = auto,
            manuallyCategorized = categorized.size - auto,
            uncategorized = spending.size - categorized.size,
            transfers = transactions.size - spending.size,
            incoming = Money(incoming),
            outgoing = Money(outgoing),
            periodStart = transactions.minOfOrNull { it.date },
            periodEnd = transactions.maxOfOrNull { it.date },
            topCategories = top,
            newRules = newRules,
        )
    }
}
