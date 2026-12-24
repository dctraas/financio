package com.financio.core.usecase

import com.financio.core.model.Money
import java.time.YearMonth
import kotlin.math.pow
import kotlin.math.round

/**
 * Month-by-month projection of a loan with a fixed payment: each month the interest on the
 * remaining balance is paid first, the rest of the payment reduces the balance. Annuity-style
 * (the payment stays the same, the interest share shrinks); good enough for an overview, not a
 * replacement for the lender's own statement - the restschuld can always be corrected by hand.
 */
object MortgageCalculator {

    data class Month(
        val month: YearMonth,
        val payment: Money,
        val interest: Money,
        val principal: Money,
        val balanceAfter: Money,
    )

    data class Projection(
        val months: List<Month>,
        val totalInterest: Money,
        /** False when the payment does not even cover the monthly interest (or the loan outlasts the horizon). */
        val paysOff: Boolean,
    ) {
        val monthsRemaining: Int get() = months.size
        val payoffMonth: YearMonth? get() = if (paysOff) months.lastOrNull()?.month else null
    }

    data class Year(val year: Int, val payments: Money, val interest: Money, val principal: Money, val endBalance: Money)

    data class ExtraEffect(val monthsSaved: Int, val interestSaved: Money)

    const val MAX_MONTHS = 600 // 50 years

    /** One month's interest on [balance] at [annualRateBasisPoints] (350 = 3,50%), rounded to the cent. */
    fun monthlyInterest(balance: Money, annualRateBasisPoints: Int): Money =
        Money(round(balance.cents * annualRateBasisPoints / 10_000.0 / 12.0).toLong())

    /** The fixed monthly payment that pays [balance] off in exactly [months] months. */
    fun annuityPayment(balance: Money, annualRateBasisPoints: Int, months: Int): Money {
        if (balance.cents <= 0 || months <= 0) return Money.ZERO
        val r = annualRateBasisPoints / 10_000.0 / 12.0
        if (r == 0.0) return Money(round(balance.cents.toDouble() / months).toLong())
        val factor = r / (1 - (1 + r).pow(-months))
        return Money(round(balance.cents * factor).toLong())
    }

    /** From [month] on the rate is [newRateBasisPoints] (the end of the rentevastperiode). */
    data class RateChange(val month: YearMonth, val newRateBasisPoints: Int)

    /** A one-time extra repayment of [amount] in [month], on top of the regular payment. */
    data class OneOffPayment(val month: YearMonth, val amount: Money)

    /**
     * With a [rateChange] the lender recalculates the payment so the loan still ends on the same
     * month as before the change (an annuity over the remaining term); [extraMonthly] keeps being
     * paid on top. A [oneOff] repayment shortens the term instead, because the payment stays.
     */
    fun project(
        balance: Money,
        annualRateBasisPoints: Int,
        monthlyPayment: Money,
        firstMonth: YearMonth,
        extraMonthly: Money = Money.ZERO,
        rateChange: RateChange? = null,
        oneOff: OneOffPayment? = null,
    ): Projection {
        val months = mutableListOf<Month>()
        var remaining = balance.cents
        var totalInterest = 0L
        var month = firstMonth
        var rate = annualRateBasisPoints
        var pay = monthlyPayment.cents + extraMonthly.cents
        var rateApplied = false
        while (remaining > 0 && months.size < MAX_MONTHS) {
            if (rateChange != null && !rateApplied && month >= rateChange.month) {
                rateApplied = true
                // Months this loan would still have run under the old terms -> the new annuity keeps that end date.
                val oldTerm = project(Money(remaining), rate, monthlyPayment, month)
                rate = rateChange.newRateBasisPoints
                if (oldTerm.paysOff) {
                    pay = annuityPayment(Money(remaining), rate, oldTerm.monthsRemaining).cents + extraMonthly.cents
                }
            }
            val interest = monthlyInterest(Money(remaining), rate).cents
            if (pay <= interest) {
                return Projection(months, Money(totalInterest), paysOff = false)
            }
            val oneOffNow = if (oneOff != null && oneOff.month == month) oneOff.amount.cents else 0L
            val payment = minOf(pay + oneOffNow, remaining + interest)
            val principal = payment - interest
            remaining -= principal
            totalInterest += interest
            months += Month(month, Money(payment), Money(interest), Money(principal), Money(remaining))
            month = month.plusMonths(1)
        }
        return Projection(months, Money(totalInterest), paysOff = remaining <= 0)
    }

    fun yearly(projection: Projection): List<Year> =
        projection.months.groupBy { it.month.year }.map { (year, rows) ->
            Year(
                year = year,
                payments = Money(rows.sumOf { it.payment.cents }),
                interest = Money(rows.sumOf { it.interest.cents }),
                principal = Money(rows.sumOf { it.principal.cents }),
                endBalance = rows.last().balanceAfter,
            )
        }

    /** What paying [extraMonthly] more every month would save, compared with the plain projection. Null when either projection never pays off. */
    fun extraEffect(
        balance: Money,
        annualRateBasisPoints: Int,
        monthlyPayment: Money,
        firstMonth: YearMonth,
        extraMonthly: Money,
        rateChange: RateChange? = null,
    ): ExtraEffect? {
        val base = project(balance, annualRateBasisPoints, monthlyPayment, firstMonth, rateChange = rateChange)
        val faster = project(balance, annualRateBasisPoints, monthlyPayment, firstMonth, extraMonthly, rateChange)
        if (!base.paysOff || !faster.paysOff) return null
        return ExtraEffect(base.monthsRemaining - faster.monthsRemaining, base.totalInterest - faster.totalInterest)
    }

    /** What a single extra repayment of [oneOff] saves, compared with the plain projection. Null when either never pays off. */
    fun oneOffEffect(
        balance: Money,
        annualRateBasisPoints: Int,
        monthlyPayment: Money,
        firstMonth: YearMonth,
        oneOff: OneOffPayment,
        rateChange: RateChange? = null,
    ): ExtraEffect? {
        val base = project(balance, annualRateBasisPoints, monthlyPayment, firstMonth, rateChange = rateChange)
        val faster = project(balance, annualRateBasisPoints, monthlyPayment, firstMonth, rateChange = rateChange, oneOff = oneOff)
        if (!base.paysOff || !faster.paysOff) return null
        return ExtraEffect(base.monthsRemaining - faster.monthsRemaining, base.totalInterest - faster.totalInterest)
    }
}
