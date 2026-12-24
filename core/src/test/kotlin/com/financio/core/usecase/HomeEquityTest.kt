package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HomeEquityTest {
    @Test
    fun `equity is value minus all mortgages`() {
        val result = HomeEquity.of(Money(40_000_000), listOf(Money(20_000_000), Money(5_000_000)))
        assertEquals(Money(25_000_000), result.mortgageBalance)
        assertEquals(Money(15_000_000), result.equity)
        assertEquals(62, result.loanToValuePercent)
    }

    @Test
    fun `underwater shows negative equity`() {
        assertEquals(Money(-5_000_000), HomeEquity.of(Money(30_000_000), listOf(Money(35_000_000))).equity)
    }

    @Test
    fun `no value gives no ltv`() {
        assertNull(HomeEquity.of(Money.ZERO, listOf(Money(1_000))).loanToValuePercent)
    }
}
