package com.financio.core.usecase

import com.financio.core.categorize.RuleMatcher
import com.financio.core.model.CategoryRule
import com.financio.core.model.Money
import com.financio.core.model.Transaction

/**
 * "Regel testen op historie": what a rule would really do to the transactions already in the app,
 * before it is saved - including that a rule with a higher priority can still win, and that a
 * rule only counts as a change where the category actually differs.
 */
object RuleTester {

    data class Change(val transaction: Transaction, val fromCategoryId: Long?)

    data class Result(
        /** Every transaction the pattern (and amount window) fits, whatever else happens to it. */
        val matched: List<Transaction>,
        /** Transactions this rule would move to its category (they are uncategorized now, or in another category). */
        val changes: List<Change>,
        /** Matches already in the rule's own category - the rule changes nothing for them. */
        val alreadyCorrect: Int,
        /** Matches where another rule with a higher priority wins, so this rule never gets to act. */
        val shadowed: Int,
        /** Matches left alone because they are split over several categories. */
        val skippedSplit: Int,
    ) {
        val totalAmount: Money get() = Money(matched.sumOf { kotlin.math.abs(it.amount.cents) })
        val fromUncategorized: Int get() = changes.count { it.fromCategoryId == null }
        val fromOtherCategory: Int get() = changes.count { it.fromCategoryId != null }
    }

    /**
     * [draft] is the rule being tried (use id -1 for a new one, or the edited rule's id, which is then
     * left out of [existingRules]). On a priority tie the draft goes first: a rule someone is typing
     * in right now is the more deliberate one.
     */
    fun test(draft: CategoryRule, existingRules: List<CategoryRule>, transactions: List<Transaction>, splitTransactionIds: Set<Long> = emptySet()): Result {
        val others = existingRules.filter { it.id != draft.id }
        val matcher = RuleMatcher(listOf(draft) + others)
        val matched = mutableListOf<Transaction>()
        val changes = mutableListOf<Change>()
        var alreadyCorrect = 0
        var shadowed = 0
        var skippedSplit = 0
        for (transaction in transactions) {
            if (!RuleMatcher.matches(draft, transaction)) continue
            matched += transaction
            if (transaction.id in splitTransactionIds) { skippedSplit++; continue }
            val winner = matcher.matchingRule(transaction)
            when {
                winner == null || winner.id != draft.id -> shadowed++
                transaction.categoryId == draft.categoryId -> alreadyCorrect++
                else -> changes += Change(transaction, transaction.categoryId)
            }
        }
        return Result(matched, changes, alreadyCorrect, shadowed, skippedSplit)
    }
}
