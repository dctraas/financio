package com.financio.core.usecase

import com.financio.core.model.Account
import com.financio.core.model.AccountGroup
import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class HouseholdSpendingTest {
    private val shared = Account(id = 1, name = "Samen", ibanMasked = "NL00 **** 1", group = AccountGroup.GEZAMENLIJK)
    private val own = Account(id = 2, name = "Privé", ibanMasked = "NL00 **** 2", group = AccountGroup.PRIVE)
    private val dec = YearMonth.of(2026, 12)

    @Test
    fun `splits shared spending per person and leaves other accounts out`() {
        val transactions = listOf(
            tx(1, accountId = 1, date = LocalDate.of(2026, 12, 3), cents = -3_000, person = "Dennis", categoryId = 10),
            tx(2, accountId = 1, date = LocalDate.of(2026, 12, 4), cents = -2_000, person = "Sam", categoryId = 10),
            tx(3, accountId = 1, date = LocalDate.of(2026, 12, 5), cents = -1_000),
            tx(4, accountId = 2, date = LocalDate.of(2026, 12, 5), cents = -9_999, person = "Dennis"),
            tx(5, accountId = 1, date = LocalDate.of(2026, 11, 30), cents = -7_000, person = "Dennis"),
            tx(6, accountId = 1, date = LocalDate.of(2026, 12, 6), cents = 50_000, person = "Dennis"),
            tx(7, accountId = 1, date = LocalDate.of(2026, 12, 7), cents = -4_000, person = "Dennis", isTransfer = true),
        )
        val summary = HouseholdSpending.summarize(transactions, listOf(shared, own), listOf("Dennis", "Sam"), dec)
        assertEquals(Money(6_000), summary.total)
        assertEquals(Money(3_000), summary.people[0].spent)
        assertEquals(Money(2_000), summary.people[1].spent)
        assertEquals(Money(1_000), summary.unassigned?.spent)
    }

    @Test
    fun `a removed member's transactions count as unassigned`() {
        val transactions = listOf(tx(1, accountId = 1, date = LocalDate.of(2026, 12, 3), cents = -3_000, person = "Oud-lid"))
        val summary = HouseholdSpending.summarize(transactions, listOf(shared), listOf("Dennis"), dec)
        assertEquals(Money(3_000), summary.unassigned?.spent)
        assertEquals(Money.ZERO, summary.people[0].spent)
    }

    @Test
    fun `nothing assigned gives no unassigned block`() {
        val summary = HouseholdSpending.summarize(emptyList(), listOf(shared), listOf("Dennis"), dec)
        assertNull(summary.unassigned)
        assertEquals(false, summary.hasData)
    }
}
