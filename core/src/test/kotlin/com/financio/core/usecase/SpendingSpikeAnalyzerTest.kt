package com.financio.core.usecase

import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.model.SourceFormat
import com.financio.core.model.Transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class SpendingSpikeAnalyzerTest {
    private val groceries = Category(id = 1, name = "Boodschappen", colorHex = "#000")
    private val month = YearMonth.of(2026, 12)
    private var counter = 0

    private fun txn(name: String, cents: Long, date: LocalDate, categoryId: Long? = 1, transfer: Boolean = false) = Transaction(
        accountId = 1, date = date, amount = Money(-cents), counterpartyIban = null, counterpartyName = name,
        description = "", categoryId = categoryId, sourceFormat = SourceFormat.CSV, dedupHash = "h${counter++}", isTransfer = transfer,
    )

    private fun normalMonths() = (9..11).flatMap { m ->
        listOf(txn("Albert Heijn", 10_000, LocalDate.of(2026, m, 3)), txn("Albert Heijn", 10_000, LocalDate.of(2026, m, 17)))
    }

    @Test
    fun `flags a clearly higher month and names the counterparty behind it`() {
        val now = listOf(
            txn("Albert Heijn", 10_000, LocalDate.of(2026, 12, 3)),
            txn("Albert Heijn", 10_000, LocalDate.of(2026, 12, 10)),
            txn("Jumbo", 15_000, LocalDate.of(2026, 12, 12)),
        )
        val spike = SpendingSpikeAnalyzer.find(normalMonths() + now, listOf(groceries), month).single()

        assertEquals(35_000, spike.spentCents)
        assertEquals(20_000, spike.trailingAverageCents)
        assertEquals(15_000, spike.extraCents)
        assertEquals("Jumbo", spike.topDriver?.counterpartyName)
        assertTrue(spike.topDriver!!.isNew)
        assertEquals(spike.monthDeltaCents, spike.volumeEffectCents + spike.priceEffectCents)
    }

    @Test
    fun `a normal month is not flagged`() {
        val now = listOf(txn("Albert Heijn", 10_500, LocalDate.of(2026, 12, 3)), txn("Albert Heijn", 10_000, LocalDate.of(2026, 12, 17)))
        assertTrue(SpendingSpikeAnalyzer.find(normalMonths() + now, listOf(groceries), month).isEmpty())
    }

    @Test
    fun `transfers between own accounts never make a spike`() {
        val now = listOf(txn("Eigen spaarrekening", 90_000, LocalDate.of(2026, 12, 3), transfer = true))
        assertTrue(SpendingSpikeAnalyzer.find(normalMonths() + now, listOf(groceries), month).isEmpty())
    }

    @Test
    fun `more purchases at the same price is a volume effect`() {
        val now = (1..4).map { txn("Albert Heijn", 10_000, LocalDate.of(2026, 12, it)) }
        val spike = SpendingSpikeAnalyzer.find(normalMonths() + now, listOf(groceries), month).first()
        assertEquals("VOLUME", SpendingSpikeAnalyzer.mainEffect(spike))
    }
}
