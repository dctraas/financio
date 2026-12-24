package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.YearMonth

class MortgageCalculatorTest {
    private val start = YearMonth.of(2027, 1)

    @Test
    fun `monthly interest`() {
        // 300.000 at 3,6% -> 900 per month
        assertEquals(Money(90_000), MortgageCalculator.monthlyInterest(Money(30_000_000), 360))
    }

    @Test
    fun `zero rate annuity divides evenly`() {
        assertEquals(Money(10_000), MortgageCalculator.annuityPayment(Money(120_000), 0, 12))
    }

    @Test
    fun `annuity payment pays the loan off in the given term`() {
        val balance = Money(20_000_000)
        val payment = MortgageCalculator.annuityPayment(balance, 400, 240)
        val projection = MortgageCalculator.project(balance, 400, payment, start)
        assertTrue(projection.paysOff)
        assertTrue(projection.monthsRemaining in 239..241, "was ${projection.monthsRemaining}")
    }

    @Test
    fun `balance and totals add up`() {
        val balance = Money(10_000_000)
        val p = MortgageCalculator.project(balance, 300, Money(60_000), start)
        assertTrue(p.paysOff)
        assertEquals(balance.cents, p.months.sumOf { it.principal.cents })
        assertEquals(p.totalInterest.cents, p.months.sumOf { it.interest.cents })
        assertEquals(Money.ZERO, p.months.last().balanceAfter)
        assertEquals(p.months.sumOf { it.payment.cents }, balance.cents + p.totalInterest.cents)
    }

    @Test
    fun `last payment is capped to what is left`() {
        val p = MortgageCalculator.project(Money(100_000), 0, Money(60_000), start)
        assertEquals(2, p.monthsRemaining)
        assertEquals(Money(40_000), p.months.last().payment)
    }

    @Test
    fun `payment below interest never pays off`() {
        val p = MortgageCalculator.project(Money(30_000_000), 360, Money(50_000), start)
        assertFalse(p.paysOff)
        assertEquals(null, p.payoffMonth)
    }

    @Test
    fun `interest share shrinks over time`() {
        val p = MortgageCalculator.project(Money(20_000_000), 400, Money(120_000), start)
        assertTrue(p.months.first().interest > p.months.last().interest)
        assertTrue(p.months.first().principal < p.months.last().principal)
    }

    @Test
    fun `yearly rows group by calendar year`() {
        val p = MortgageCalculator.project(Money(20_000_000), 400, Money(150_000), YearMonth.of(2027, 7))
        val years = MortgageCalculator.yearly(p)
        assertEquals(2027, years.first().year)
        assertEquals(6, p.months.count { it.month.year == 2027 })
        assertEquals(p.months.filter { it.month.year == 2027 }.sumOf { it.payment.cents }, years.first().payments.cents)
        assertEquals(Money.ZERO, years.last().endBalance)
    }

    @Test
    fun `extra repayment saves months and interest`() {
        val effect = MortgageCalculator.extraEffect(Money(20_000_000), 400, Money(130_000), start, Money(20_000))
        assertNotNull(effect)
        assertTrue(effect!!.monthsSaved > 0)
        assertTrue(effect.interestSaved.cents > 0)
    }

    @Test
    fun `a rate change recalculates the payment but keeps the end date`() {
        val start = YearMonth.of(2026, 12)
        val plain = MortgageCalculator.project(Money(20_000_000), 300, Money(100_000), start)
        val changed = MortgageCalculator.project(
            Money(20_000_000), 300, Money(100_000), start,
            rateChange = MortgageCalculator.RateChange(start.plusMonths(24), 500),
        )
        // rounding the new payment to a cent can leave a few cents for one extra month
        assertTrue(kotlin.math.abs(plain.monthsRemaining - changed.monthsRemaining) <= 1)
        // a higher rate with the same end date means more interest paid in total
        assertTrue(changed.totalInterest.cents > plain.totalInterest.cents)
        // the payment goes up when the rate goes up
        assertTrue(changed.months[30].payment.cents > changed.months[0].payment.cents)
    }

    @Test
    fun `a one-off repayment shortens the loan and saves interest`() {
        val start = YearMonth.of(2026, 12)
        val plain = MortgageCalculator.project(Money(20_000_000), 300, Money(100_000), start)
        val withOneOff = MortgageCalculator.project(
            Money(20_000_000), 300, Money(100_000), start,
            oneOff = MortgageCalculator.OneOffPayment(start.plusMonths(6), Money(2_000_000)),
        )
        assertTrue(withOneOff.monthsRemaining < plain.monthsRemaining)
        assertTrue(withOneOff.totalInterest.cents < plain.totalInterest.cents)
        assertEquals(0L, withOneOff.months.last().balanceAfter.cents)
    }
}
