package com.financio.core.usecase

import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.model.SourceFormat
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class YearTableTest {
    private var nextId = 1L
    private val food = Category(id = 1, name = "Boodschappen", colorHex = "#000000")
    private val fun_ = Category(id = 2, name = "Uit; eten", colorHex = "#000000")

    private fun tx(date: String, cents: Long, categoryId: Long?) = Transaction(
        id = nextId++, accountId = 1, date = LocalDate.parse(date), amount = Money(cents), counterpartyIban = null,
        counterpartyName = "X", description = "", categoryId = categoryId, sourceFormat = SourceFormat.CSV, dedupHash = "h$nextId",
    )

    @Test
    fun `groups debits per category and month with last year's total`() {
        val result = YearTable.build(
            2026,
            listOf(tx("2026-01-10", -1000, 1), tx("2026-01-20", -500, 1), tx("2026-03-02", -700, 2), tx("2026-02-01", 300000, null), tx("2025-05-05", -4000, 1), tx("2026-04-01", -250, null)),
            emptyMap(),
            listOf(food, fun_),
        )
        val boodschappen = result.rows.first { it.name == "Boodschappen" }
        assertEquals(1500L, boodschappen.months[0])
        assertEquals(1500L, boodschappen.total)
        assertEquals(4000L, boodschappen.previousTotal)
        assertEquals(YearTable.UNCATEGORIZED, result.rows.last().name)
        assertEquals(300000L, result.incomeTotal)
        assertEquals(2450L, result.spentTotal)
        assertEquals("Boodschappen", result.rows.first().name)
    }

    @Test
    fun `splits are counted under their own categories`() {
        val split = tx("2026-06-01", -1000, null)
        val result = YearTable.build(2026, listOf(split), mapOf(split.id to listOf(TransactionSplit(transactionId = split.id, categoryId = 1, amount = Money(-600)), TransactionSplit(transactionId = split.id, categoryId = 2, amount = Money(-400)))), listOf(food, fun_))
        assertEquals(600L, result.rows.first { it.name == "Boodschappen" }.total)
        assertEquals(400L, result.rows.first { it.name == "Uit; eten" }.total)
    }

    @Test
    fun `csv uses semicolons, decimal commas and quotes names that need it`() {
        val result = YearTable.build(2026, listOf(tx("2026-01-10", -1050, 2)), emptyMap(), listOf(food, fun_))
        val lines = YearTable.toCsv(result).lines()
        assertTrue(lines[0].startsWith("Categorie;jan;feb"))
        assertTrue(lines[1].startsWith("\"Uit; eten\";10,50;0,00"))
        assertTrue(lines.any { it.startsWith("Uitgaven totaal;10,50") })
    }
}
