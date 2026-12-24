package com.financio.core.usecase

import com.financio.core.model.Money
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What a savings goal with a streefdatum asks of you each month, for the cashflow forecast. */
object SavingsPlan {

    /**
     * What is still missing, spread over the months until [targetDate] (a started month counts, minimum one).
     * Null when the goal is reached, has no future date, or [targetDate] is today or past.
     */
    fun monthlyContribution(target: Money, saved: Money, targetDate: LocalDate?, today: LocalDate): Money? {
        if (targetDate == null || !targetDate.isAfter(today)) return null
        val remaining = target.cents - saved.cents
        if (remaining <= 0) return null
        val months = (ChronoUnit.MONTHS.between(today.withDayOfMonth(1), targetDate.withDayOfMonth(1)) + 1).coerceAtLeast(1)
        return Money((remaining + months - 1) / months)
    }

    /** One transfer on the first of every coming month, up to and including the month of [targetDate]. */
    fun asRecurring(name: String, contribution: Money, targetDate: LocalDate, today: LocalDate) = CashflowForecast.Recurring(
        label = "Sparen: $name",
        amount = Money(-contribution.cents),
        firstDate = today.withDayOfMonth(1).plusMonths(1),
        everyMonths = 1,
        lastDate = targetDate,
    )
}
