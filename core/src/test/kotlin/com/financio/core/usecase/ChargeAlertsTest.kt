package com.financio.core.usecase

import com.financio.core.model.Money
import com.financio.core.model.SourceFormat
import com.financio.core.model.Transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ChargeAlertsTest {
    private val today = LocalDate.of(2026, 12, 24)
    private var nextId = 1L

    private fun tx(date: LocalDate, cents: Long, name: String = "Shop", account: Long = 1) = Transaction(
        id = nextId++, accountId = account, date = date, amount = Money(cents), counterpartyIban = null,
        counterpartyName = name, description = "", categoryId = null, sourceFormat = SourceFormat.CSV, dedupHash = "h$nextId",
    )

    @Test
    fun `same charge twice within days is a duplicate`() {
        val first = tx(today.minusDays(2), -2500)
        val second = tx(today.minusDays(1), -2500)
        val alerts = ChargeAlerts.find(listOf(first, second), today)
        assertEquals(1, alerts.size)
        val duplicate = alerts.single() as ChargeAlerts.Duplicate
        assertEquals(second.id, duplicate.transaction.id)
        assertEquals(first.id, duplicate.earlier.id)
    }

    @Test
    fun `small amounts, other amounts and other accounts are not duplicates`() {
        assertTrue(ChargeAlerts.find(listOf(tx(today.minusDays(2), -300), tx(today.minusDays(1), -300)), today).isEmpty())
        assertTrue(ChargeAlerts.find(listOf(tx(today.minusDays(2), -2500), tx(today.minusDays(1), -2600)), today).isEmpty())
        assertTrue(ChargeAlerts.find(listOf(tx(today.minusDays(2), -2500, account = 1), tx(today.minusDays(1), -2500, account = 2)), today).isEmpty())
    }

    @Test
    fun `a habitual charge is not flagged`() {
        val habitual = (0..5).map { tx(today.minusDays(it.toLong()), -1000, "OV") }
        assertTrue(ChargeAlerts.find(habitual, today).isEmpty())
    }

    @Test
    fun `monthly charge that gets more expensive is flagged`() {
        val history = listOf(90L, 60L, 30L).map { tx(today.minusDays(it), -999, "Streaming") }
        val raised = tx(today, -1299, "Streaming")
        val alert = ChargeAlerts.find(history + raised, today).single() as ChargeAlerts.PriceIncrease
        assertEquals(Money(999), alert.previous)
        assertEquals(raised.id, alert.transaction.id)
    }

    @Test
    fun `an unchanged or irregular charge is not flagged`() {
        val steady = listOf(90L, 60L, 30L, 0L).map { tx(today.minusDays(it), -999, "Streaming") }
        assertTrue(ChargeAlerts.find(steady, today).isEmpty())
        val irregular = listOf(70L, 40L, 10L).map { tx(today.minusDays(it), -999, "Streaming") } + tx(today, -1299, "Streaming")
        assertTrue(ChargeAlerts.find(irregular, today).isEmpty())
    }
}
