package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class CashflowForecastTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `salary and rent land on their dates`() {
        val recurring = listOf(
            CashflowForecast.Recurring("Huur", Money(-100_000), LocalDate.of(2026, 12, 28), 1),
            CashflowForecast.Recurring("Salaris", Money(300_000), LocalDate.of(2026, 12, 25), 1),
        )
        val result = CashflowForecast.project(Money(50_000), today, 30, recurring, Money.ZERO)
        assertEquals(Money(50_000), result.points.first().balance)
        val onThe25th = result.points.first { it.date == LocalDate.of(2026, 12, 25) }
        assertEquals(Money(350_000), onThe25th.balance)
        val onThe28th = result.points.first { it.date == LocalDate.of(2026, 12, 28) }
        assertEquals(Money(250_000), onThe28th.balance)
        assertEquals(listOf("Salaris", "Huur"), result.events.map { it.label })
    }

    @Test
    fun `a yearly cost shows up once`() {
        val recurring = listOf(CashflowForecast.Recurring("Verzekering", Money(-120_000), LocalDate.of(2027, 1, 5), 12))
        val result = CashflowForecast.project(Money(500_000), today, 90, recurring, Money.ZERO)
        assertEquals(1, result.events.size)
    }

    @Test
    fun `flags the first negative day and the lowest point`() {
        val result = CashflowForecast.project(Money(10_000), today, 10, emptyList(), Money(2_000))
        assertEquals(LocalDate.of(2026, 12, 26), result.firstNegative)
        assertEquals(LocalDate.of(2026, 12, 30), result.lowest.date)
        assertEquals(Money(-10_000), result.lowest.balance)
    }

    @Test
    fun `no negative day gives null`() {
        val result = CashflowForecast.project(Money(1_000_000), today, 30, emptyList(), Money(1_000))
        assertNull(result.firstNegative)
    }

    @Test
    fun `month end 31st does not drift`() {
        val recurring = listOf(CashflowForecast.Recurring("Lening", Money(-1_000), LocalDate.of(2026, 12, 31), 1))
        val result = CashflowForecast.project(Money(0), today, 90, recurring, Money.ZERO)
        assertEquals(listOf(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28)), result.events.map { it.date })
    }

    @Test
    fun `daily variable spend ignores transfers, credits and the recurring counterparties`() {
        val transactions = listOf(
            tx(1, date = today.minusDays(3), cents = -6_000, name = "Albert Heijn"),
            tx(2, date = today.minusDays(4), cents = -90_000, name = "Huur"),
            tx(3, date = today.minusDays(5), cents = -50_000, name = "Spaarrekening", isTransfer = true),
            tx(4, date = today.minusDays(6), cents = 200_000, name = "Werkgever"),
            tx(5, date = today.minusDays(90), cents = -60_000, name = "Oud"),
        )
        assertEquals(Money(100), CashflowForecast.dailyVariableSpend(transactions, setOf("Huur"), today, 60))
        assertTrue(CashflowForecast.dailyVariableSpend(emptyList(), emptySet(), today).cents == 0L)
    }
}
