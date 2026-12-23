package com.financio.core.usecase

import com.financio.core.model.Category
import com.financio.core.model.Money

/**
 * Categories can nest one level deep ("Boodschappen › Drogisterij"): a parent is always a
 * top-level category. Two levels keeps every picker and chart readable; deeper nesting would need
 * indentation and roll-up rules the screens don't have room for.
 */
object CategoryTree {
    const val SEPARATOR = " › "

    /** "Boodschappen › Drogisterij" for a child, just the name for a top-level category (or when the parent no longer exists). */
    fun path(category: Category, all: List<Category>): String {
        val parent = category.parentId?.let { id -> all.firstOrNull { it.id == id } } ?: return category.name
        return parent.name + SEPARATOR + category.name
    }

    fun childrenOf(parentId: Long, all: List<Category>): List<Category> =
        all.filter { it.parentId == parentId }.sortedBy { it.name.lowercase() }

    /** Top-level categories A-Z, each directly followed by its children A-Z, with the nesting depth (0 or 1). An orphaned child (its parent is gone) counts as top-level. */
    fun ordered(all: List<Category>): List<Pair<Category, Int>> {
        val ids = all.map { it.id }.toSet()
        val roots = all.filter { it.parentId == null || it.parentId !in ids }.sortedBy { it.name.lowercase() }
        return roots.flatMap { root -> listOf(root to 0) + childrenOf(root.id, all).map { it to 1 } }
    }

    /** Can [categoryId] be moved under [newParentId] (null = make it top-level)? Not under itself, not under a child, and not when it has children of its own. */
    fun canSetParent(categoryId: Long, newParentId: Long?, all: List<Category>): Boolean {
        if (newParentId == null) return true
        if (newParentId == categoryId) return false
        val parent = all.firstOrNull { it.id == newParentId } ?: return false
        if (parent.parentId != null) return false
        return all.none { it.parentId == categoryId }
    }

    /** The categories that may be offered as parent for [categoryId]: top-level ones, never itself, and none at all when it has children. */
    fun parentCandidates(categoryId: Long, all: List<Category>): List<Category> =
        all.filter { canSetParent(categoryId, it.id, all) }.sortedBy { it.name.lowercase() }

    /** [categoryId] plus the ids of every category below it. */
    fun withDescendants(categoryId: Long, all: List<Category>): Set<Long> =
        setOf(categoryId) + all.filter { it.parentId == categoryId }.map { it.id }

    /** A parent's total includes its children's; a child keeps its own. Ids absent from [totals] count as zero. */
    fun rollUp(totals: Map<Long, Money>, all: List<Category>): Map<Long, Money> {
        val result = totals.toMutableMap()
        for (category in all) {
            val parentId = category.parentId ?: continue
            val own = totals[category.id] ?: continue
            result[parentId] = (result[parentId] ?: Money.ZERO) + own
        }
        return result
    }
}
