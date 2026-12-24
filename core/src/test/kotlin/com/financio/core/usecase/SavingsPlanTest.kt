package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class SavingsPlanTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `spreads the remainder over the months to the target date, rounding up`() {
        // Dec, Jan, Feb, Mar, Apr = 5 months; 100_000 / 5 = 20_000
        assertEquals(Money(20_000), SavingsPlan.monthlyContribution(Money(150_000), Money(50_000), LocalDate.of(2027, 4, 30), today))
        assertEquals(Money(33_334), SavingsPlan.monthlyContribution(Money(100_000), Money(0), LocalDate.of(2027, 2, 28), today))
    }

    @Test
    fun `reached or dateless goals ask nothing`() {
        assertNull(SavingsPlan.monthlyContribution(Money(100_000), Money(100_000), LocalDate.of(2027, 4, 30), today))
        assertNull(SavingsPlan.monthlyContribution(Money(100_000), Money(0), null, today))
        assertNull(SavingsPlan.monthlyContribution(Money(100_000), Money(0), today, today))
    }

    @Test
    fun `contributions stop at the target date`() {
        val recurring = SavingsPlan.asRecurring("Vakantie", Money(20_000), LocalDate.of(2027, 2, 15), today)
        val result = CashflowForecast.project(Money(1_000_000), today, 180, listOf(recurring), Money.ZERO)
        assertEquals(listOf(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 1)), result.events.map { it.date })
        assertEquals(Money(1_000_000 - 40_000), result.endBalance)
    }
}
