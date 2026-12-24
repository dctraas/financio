package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class PlannedItemsTest {
    private val item = PlannedItem("a1", "Waterschap", Money(-34_000), LocalDate.of(2027, 3, 15), 12)

    @Test
    fun `survives encoding`() {
        assertEquals(item, PlannedItem.decode(PlannedItem.encode(item)))
    }

    @Test
    fun `label with separator-like text and pipes is kept readable`() {
        val odd = item.copy(label = "Energie | jaarafrekening: 2026")
        assertEquals(odd, PlannedItem.decode(PlannedItem.encode(odd)))
    }

    @Test
    fun `garbage is ignored`() {
        assertNull(PlannedItem.decode("niks"))
        assertEquals(emptyList<PlannedItem>(), PlannedItem.decodeAll(setOf("x", "a\u001Fb\u001Fnope\u001F2027-01-01\u001F1")))
    }

    @Test
    fun `a yearly item shows up once inside a 90 day window and not before its date`() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(emptyList<CashflowForecast.Event>(), item.occurrences(today, today.plusDays(30)))
        assertEquals(listOf(LocalDate.of(2027, 3, 15)), item.occurrences(today, today.plusDays(120)).map { it.date })
    }

    @Test
    fun `a one-off item happens once`() {
        val once = item.copy(everyMonths = 0, firstDate = LocalDate.of(2026, 12, 28))
        assertEquals(1, once.occurrences(LocalDate.of(2026, 12, 20), LocalDate.of(2027, 6, 1)).size)
        assertEquals(0, once.occurrences(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 6, 1)).size)
    }

    @Test
    fun `income is positive`() {
        assertEquals(true, item.copy(amount = Money(100_000)).isIncome)
        assertEquals(false, item.isIncome)
    }

    @Test
    fun `repeat options start with once`() {
        assertEquals(0, PlannedItem.REPEAT_OPTIONS.first().first)
    }
}
