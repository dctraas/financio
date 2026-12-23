package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ImportImpactTest {
    @Test
    fun `splits the import into what changes`() {
        val list = listOf(
            tx(1, date = LocalDate.of(2026, 11, 3), cents = -1000, categoryId = 1),            // by rule
            tx(2, date = LocalDate.of(2026, 11, 9), cents = -2000, categoryId = 2),            // by hand
            tx(3, date = LocalDate.of(2026, 11, 20), cents = -500),                            // open
            tx(4, date = LocalDate.of(2026, 11, 21), cents = 250_000, categoryId = 1),         // income by rule
            tx(5, date = LocalDate.of(2026, 11, 22), cents = -90_000, isTransfer = true),      // own account
        )
        val impact = ImportImpactCalculator.compute(list, autoCategorizedHashes = setOf("h1", "h4"), duplicateCount = 6, newRules = 1)
        assertEquals(5, impact.newCount)
        assertEquals(6, impact.duplicateCount)
        assertEquals(2, impact.autoCategorized)
        assertEquals(1, impact.manuallyCategorized)
        assertEquals(1, impact.uncategorized)
        assertEquals(1, impact.transfers)
        assertEquals(Money(250_000), impact.incoming)
        assertEquals(Money(-3_500), impact.outgoing)
        assertEquals(Money(246_500), impact.net)
        assertEquals(LocalDate.of(2026, 11, 3), impact.periodStart)
        assertEquals(LocalDate.of(2026, 11, 22), impact.periodEnd)
        assertEquals(1, impact.newRules)
        assertEquals(1L, impact.topCategories.first().categoryId, "income category has the biggest absolute total")
    }

    @Test
    fun `empty import`() {
        val impact = ImportImpactCalculator.compute(emptyList(), emptySet(), 0, 0)
        assertEquals(0, impact.newCount)
        assertEquals(null, impact.periodStart)
    }
}
