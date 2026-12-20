package com.financio.core.categorize

import com.financio.core.model.Category
import com.financio.core.usecase.MerchantGrouper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CounterpartyCleanerTest {

    @Test
    fun `known merchant gets its display name`() {
        assertEquals("Albert Heijn", CounterpartyCleaner.clean("Albert Heijn 2200 GORINCHEM NLD"))
        assertEquals("HBO Max", CounterpartyCleaner.clean("help.hbomax.com"))
    }

    @Test
    fun `payment prefix and trailing city are removed`() {
        assertEquals("Van Mossel Gorinch", CounterpartyCleaner.clean("CCV*Van Mossel Gorinch GORINCHEM"))
    }

    @Test
    fun `legal suffix is removed`() {
        assertEquals("Coolblue", CounterpartyCleaner.clean("Coolblue B.V."))
        assertEquals("Foo Trading", CounterpartyCleaner.clean("Foo Trading BV"))
    }

    @Test
    fun `all caps name becomes title case`() {
        assertEquals("Gemeente Gorinchem", CounterpartyCleaner.clean("GEMEENTE GORINCHEM"))
    }

    @Test
    fun `known merchant keyword must be a whole word`() {
        assertNull(KnownMerchants.match("Huber Installatie"))
        assertEquals("Uber Eats", KnownMerchants.match("UBER *EATS Amsterdam")?.displayName)
        assertEquals("Uber", KnownMerchants.match("Uber BV")?.displayName)
    }

    @Test
    fun `name without anything to clean stays as is`() {
        assertEquals("Jan de Vries", CounterpartyCleaner.clean("Jan de Vries"))
    }

    @Test
    fun `known merchant suggests the users own category by name`() {
        val categories = listOf(Category(id = 1, name = "Boodschappen", colorHex = "#000"), Category(id = 2, name = "Uit eten", colorHex = "#000"))
        val ranked = CategorySuggester.rank(emptyList(), "Jumbo 456 Utrecht", categories)
        assertEquals(1L, ranked.first().categoryId)
        assertTrue(ranked.first().isKnownMerchant)
    }

    @Test
    fun `no suggestion when the user has no matching category`() {
        val categories = listOf(Category(id = 2, name = "Uit eten", colorHex = "#000"))
        assertTrue(CategorySuggester.rank(emptyList(), "Jumbo 456 Utrecht", categories).none { it.isKnownMerchant })
    }

    @Test
    fun `cleaned groups propose a confident single rename but not a plain name`() {
        val groups = MerchantGrouper.cleanedCandidateGroups(listOf("CCV*Bakkerij Smit ROTTERDAM", "Jan de Vries"))
        assertEquals(1, groups.size)
        assertEquals("Bakkerij Smit", groups.single().canonicalName)
        assertFalse(groups.any { it.rawNames.contains("Jan de Vries") })
    }
}
