package com.financio.core.usecase

import com.financio.core.model.Category
import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CategoryTreeTest {
    private val boodschappen = Category(1, "Boodschappen", "#000")
    private val drogisterij = Category(2, "Drogisterij", "#000", parentId = 1)
    private val vervoer = Category(3, "Vervoer", "#000")
    private val all = listOf(vervoer, drogisterij, boodschappen)

    @Test
    fun `path shows parent for a child only`() {
        assertEquals("Boodschappen › Drogisterij", CategoryTree.path(drogisterij, all))
        assertEquals("Boodschappen", CategoryTree.path(boodschappen, all))
    }

    @Test
    fun `ordered puts children right below their parent`() {
        val names = CategoryTree.ordered(all).map { it.first.name to it.second }
        assertEquals(listOf("Boodschappen" to 0, "Drogisterij" to 1, "Vervoer" to 0), names)
    }

    @Test
    fun `orphaned child counts as top level`() {
        val orphan = Category(9, "Weeskind", "#000", parentId = 77)
        assertEquals(0, CategoryTree.ordered(listOf(orphan)).single().second)
    }

    @Test
    fun `parent rules`() {
        assertFalse(CategoryTree.canSetParent(1, 1, all), "not under itself")
        assertFalse(CategoryTree.canSetParent(1, 2, all), "not under its own child")
        assertFalse(CategoryTree.canSetParent(3, 2, all), "not under a child (max two levels)")
        assertFalse(CategoryTree.canSetParent(1, 3, all), "a category with children cannot become a child")
        assertTrue(CategoryTree.canSetParent(3, 1, all))
        assertTrue(CategoryTree.canSetParent(2, null, all))
        assertEquals(listOf(boodschappen), CategoryTree.parentCandidates(3, all).filter { it.id == 1L })
    }

    @Test
    fun `roll up adds children to the parent`() {
        val totals = mapOf(1L to Money(1000), 2L to Money(250), 3L to Money(400))
        val rolled = CategoryTree.rollUp(totals, all)
        assertEquals(Money(1250), rolled[1L])
        assertEquals(Money(250), rolled[2L])
        assertEquals(Money(400), rolled[3L])
    }

    @Test
    fun `roll up creates the parent entry when only the child has spending`() {
        val rolled = CategoryTree.rollUp(mapOf(2L to Money(300)), all)
        assertEquals(Money(300), rolled[1L])
    }
}
