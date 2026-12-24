package com.financio.app.ui.common

import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.CategoryTree
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.YearMonth

/**
 * What a category spent in [month], including its subcategories (Boodschappen › Drogisterij) -
 * what a budget on a parent category is measured against. [excluded] leaves out subcategories that
 * are reported on their own (they have a budget of their own).
 */
fun TransactionRepository.observeRolledUpSpent(
    categoryId: Long,
    month: YearMonth,
    categories: List<Category>,
    excluded: Set<Long> = emptySet(),
): Flow<Money> {
    val ids = (CategoryTree.withDescendants(categoryId, categories) - excluded + categoryId).toList()
    if (ids.size == 1) return observeCategorySpent(categoryId, month)
    return combine(ids.map { observeCategorySpent(it, month) }) { amounts -> Money(amounts.sumOf { it.cents }) }
}
