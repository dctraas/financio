package com.financio.core.categorize

import com.financio.core.model.CategoryRule
import com.financio.core.model.MatchType
import com.financio.core.model.ParsedTransaction
import com.financio.core.model.Transaction

/**
 * Applies categorization rules in priority order (lowest number first) and returns the
 * category id of the first match — or null, meaning "te categoriseren": the app asks the
 * user once and remembers the answer as a new rule, rather than guessing.
 */
class RuleMatcher(private val rules: List<CategoryRule>) {

    private val sortedRules = rules.sortedBy { it.priority }

    fun categorize(transaction: ParsedTransaction): Long? = matchingRule(transaction)?.categoryId

    fun matchingRule(transaction: ParsedTransaction): CategoryRule? =
        sortedRules.firstOrNull { rule -> matches(rule, transaction.counterpartyIban, transaction.counterpartyName, transaction.description, transaction.amount.cents) }

    /**
     * Same lookup, for an already-persisted transaction — the transaction detail screen shows
     * this alongside the category so a wrong pick is traceable to the rule that caused it,
     * rather than only being explainable at import time.
     */
    fun matchingRule(transaction: Transaction): CategoryRule? =
        sortedRules.firstOrNull { rule -> matches(rule, transaction.counterpartyIban, transaction.counterpartyName, transaction.description, transaction.amount.cents) }

    companion object {
        /** The one definition of "does this rule fire on this transaction": pattern first, then the optional amount window on the absolute amount. */
        fun matches(rule: CategoryRule, counterpartyIban: String?, counterpartyName: String, description: String, amountCents: Long): Boolean {
            val patternMatches = when (rule.matchType) {
                MatchType.COUNTERPARTY_EXACT -> counterpartyIban?.equals(rule.pattern, ignoreCase = true) == true
                MatchType.KEYWORD -> "$counterpartyName $description".contains(rule.pattern, ignoreCase = true)
            }
            if (!patternMatches) return false
            val absolute = kotlin.math.abs(amountCents)
            if (rule.minAmountCents != null && absolute < rule.minAmountCents) return false
            if (rule.maxAmountCents != null && absolute > rule.maxAmountCents) return false
            return true
        }

        fun matches(rule: CategoryRule, transaction: Transaction): Boolean =
            matches(rule, transaction.counterpartyIban, transaction.counterpartyName, transaction.description, transaction.amount.cents)
    }
}
