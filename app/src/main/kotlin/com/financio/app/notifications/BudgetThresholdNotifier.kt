package com.financio.app.notifications

import android.content.Context
import com.financio.app.data.local.AppPreferences
import com.financio.core.budget.BudgetEvaluator
import com.financio.app.ui.common.observeRolledUpSpent
import com.financio.core.model.Money
import com.financio.core.repository.BudgetRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.YearMonth
import javax.inject.Inject

/**
 * Fires the "this budget just got worse" notification right after a categorization changes a
 * category's spend — not on a timer, since by then the moment (and the "why did this just
 * happen" context) has passed. Callers snapshot the category's spend *before* making their write
 * (see [TransactionsViewModel.categorize] and [ImportViewModel.confirm]) and hand it to
 * [checkAndNotify] afterwards; the decision itself is [BudgetEvaluator.crossedIntoWorseStatus],
 * already unit-tested in `:core`.
 */
class BudgetThresholdNotifier @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val budgetRepository: BudgetRepository,
    private val categoryRepository: CategoryRepository,
    private val appPreferences: AppPreferences,
    @ApplicationContext private val context: Context,
) {
    suspend fun checkAndNotify(categoryId: Long, previousSpent: Money) {
        if (!appPreferences.budgetThresholdNotificationsEnabled.first()) return
        if (categoryId in appPreferences.mutedBudgetCategoryIds.first()) return

        val currentMonth = YearMonth.now()
        val categories = categoryRepository.observeCategories().first()
        val budgets = budgetRepository.observeBudgets(currentMonth).first()
        val budget = budgetOwner(categoryId, categories, budgets.map { it.categoryId }.toSet())?.let { owner -> budgets.firstOrNull { it.categoryId == owner } } ?: return
        val newSpent = transactionRepository.observeRolledUpSpent(budget.categoryId, currentMonth, categories).first()
        val ownerId = budget.categoryId
        if (!BudgetEvaluator.crossedIntoWorseStatus(previousSpent, newSpent, budget.limit)) return

        val categoryName = categories.firstOrNull { it.id == ownerId }?.name ?: return
        val status = BudgetEvaluator.evaluate(newSpent, budget.limit)
        NotificationHelper.notifyBudgetThreshold(context, ownerId, categoryName, status, newSpent, budget.limit)
    }

    /** The snapshot [checkAndNotify] needs *before* the write that might change [categoryId]'s spend. */
    suspend fun currentSpent(categoryId: Long): Money {
        val categories = categoryRepository.observeCategories().first()
        val budgeted = budgetRepository.observeBudgets(YearMonth.now()).first().map { it.categoryId }.toSet()
        val owner = budgetOwner(categoryId, categories, budgeted) ?: categoryId
        return transactionRepository.observeRolledUpSpent(owner, YearMonth.now(), categories).first()
    }

    /** The category whose budget a change in [categoryId] counts against: its own budget, else its parent's. */
    private fun budgetOwner(categoryId: Long, categories: List<com.financio.core.model.Category>, budgeted: Set<Long>): Long? {
        if (categoryId in budgeted) return categoryId
        val parentId = categories.firstOrNull { it.id == categoryId }?.parentId
        return parentId?.takeIf { it in budgeted }
    }
}
