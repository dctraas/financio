package com.financio.core.usecase

import com.financio.core.categorize.RuleMatcher
import com.financio.core.model.CategoryRule
import com.financio.core.model.MatchType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RuleTesterTest {
    private fun rule(id: Long, cat: Long, pattern: String, priority: Int = 10, min: Long? = null, max: Long? = null) =
        CategoryRule(id, cat, MatchType.KEYWORD, pattern, priority, min, max)

    private val txs = listOf(
        tx(1, cents = -2500, name = "Jumbo", categoryId = null),
        tx(2, cents = -4800, name = "Jumbo", categoryId = 5),
        tx(3, cents = -900, name = "Jumbo", categoryId = 7),
        tx(4, cents = -1500, name = "Shell", categoryId = null),
    )

    @Test
    fun `counts changes, already correct and where it comes from`() {
        val result = RuleTester.test(rule(-1, 7, "jumbo"), emptyList(), txs)
        assertEquals(3, result.matched.size)
        assertEquals(2, result.changes.size)
        assertEquals(1, result.alreadyCorrect)
        assertEquals(1, result.fromUncategorized)
        assertEquals(1, result.fromOtherCategory)
        assertEquals(0, result.shadowed)
        assertEquals(8200, result.totalAmount.cents)
    }

    @Test
    fun `a higher priority rule shadows the draft`() {
        val winner = rule(1, 9, "jumbo", priority = 1)
        val result = RuleTester.test(rule(-1, 7, "jumbo"), listOf(winner), txs)
        assertEquals(3, result.shadowed)
        assertTrue(result.changes.isEmpty())
    }

    @Test
    fun `on a priority tie the draft wins`() {
        val other = rule(1, 9, "jumbo", priority = 10)
        val result = RuleTester.test(rule(-1, 7, "jumbo"), listOf(other), txs)
        assertEquals(2, result.changes.size)
    }

    @Test
    fun `amount window narrows the matches`() {
        val result = RuleTester.test(rule(-1, 7, "jumbo", min = 2000, max = 3000), emptyList(), txs)
        assertEquals(listOf(1L), result.matched.map { it.id })
    }

    @Test
    fun `editing a rule ignores its own old version`() {
        val old = rule(4, 9, "jumbo", priority = 1)
        val edited = old.copy(categoryId = 7)
        val result = RuleTester.test(edited, listOf(old), txs)
        assertEquals(0, result.shadowed)
        assertEquals(2, result.changes.size)
    }

    @Test
    fun `split transactions are never changed`() {
        val result = RuleTester.test(rule(-1, 7, "jumbo"), emptyList(), txs, splitTransactionIds = setOf(1L))
        assertEquals(1, result.skippedSplit)
        assertEquals(1, result.changes.size)
    }

    @Test
    fun `amount window uses the absolute amount and is inclusive`() {
        val r = rule(1, 1, "x", min = 1000, max = 2000)
        assertTrue(RuleMatcher.matches(r, null, "X", "", -1000))
        assertTrue(RuleMatcher.matches(r, null, "X", "", 2000))
        assertFalse(RuleMatcher.matches(r, null, "X", "", -2001))
        assertFalse(RuleMatcher.matches(r, null, "X", "", 999))
    }
}
