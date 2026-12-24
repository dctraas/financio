package com.financio.core.usecase

import com.financio.core.model.Money

/** Overwaarde van een woning: what the house is worth minus what is still owed on the hypotheek. */
object HomeEquity {
    data class Result(val homeValue: Money, val mortgageBalance: Money, val equity: Money, /** Restschuld as a percentage of the woningwaarde (loan-to-value), null without a value. */ val loanToValuePercent: Int?)

    fun of(homeValue: Money, mortgageBalances: List<Money>): Result {
        val owed = Money(mortgageBalances.sumOf { it.cents.coerceAtLeast(0) })
        val ltv = if (homeValue.cents > 0) (owed.cents * 100 / homeValue.cents).toInt() else null
        return Result(homeValue, owed, Money(homeValue.cents - owed.cents), ltv)
    }
}
