package com.financio.app.ui.budgets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.core.budget.BudgetEvaluator
import com.financio.core.budget.BudgetStatus
import com.financio.app.ui.common.observeRolledUpSpent
import com.financio.core.model.Budget
import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.repository.BudgetRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

data class BudgetRow(
    val category: Category?,
    val budget: Budget,
    val spent: Money,
    /** [budget.limit] plus any rolled-over headroom from last month — see [BudgetEvaluator.effectiveLimit]. */
    val effectiveLimit: Money,
) {
    val status: BudgetStatus get() = BudgetEvaluator.evaluate(spent, effectiveLimit)
    val percentage: Int get() = BudgetEvaluator.percentage(spent, effectiveLimit)
}

/** A category with spend this month but no limit set — shown as a dotted "set a limit?" chip. */
data class UnlimitedCategorySpend(val category: Category, val spent: Money)

data class BudgetsUiState(
    val yearMonth: YearMonth = YearMonth.now(),
    /** Rows sorted by urgency: OVER first, then WARNING, then OK — see [BudgetsViewModel.spentRowsFor]. */
    val rows: List<BudgetRow> = emptyList(),
    val unlimitedSpend: List<UnlimitedCategorySpend> = emptyList(),
    val totalSpent: Money = Money.ZERO,
    val totalLimit: Money = Money.ZERO,
    /** The day-of-month fraction (e.g. 0.6 on the 18th of a 30-day month) that the pace tick marks on each bar — null for any month other than the current one, where "how far through the month are we" doesn't apply. */
    val pace: Float? = null,
    /**
     * Per category, its average spend over the 3 months *before* [yearMonth] - a "voorspeld
     * budget" hint offered in [BudgetLimitDialog], never applied on its own. Missing entirely for
     * a category with no spend at all in that window (nothing to predict from yet).
     */
    val suggestedLimitByCategory: Map<Long, Money> = emptyMap(),
) {
    val canGoToNextPeriod: Boolean get() = yearMonth.isBefore(YearMonth.now())
    val referenceLabel: String
        get() = (yearMonth.month.getDisplayName(TextStyle.FULL, Locale("nl")) + " " + yearMonth.year).replaceFirstChar { it.uppercase() }
}

@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
) : ViewModel() {

    private val referenceMonth = MutableStateFlow(YearMonth.now())

    val uiState: StateFlow<BudgetsUiState> = referenceMonth.flatMapLatest { month ->
        combine(
            budgetRepository.observeBudgets(month),
            categoryRepository.observeCategories(),
        ) { budgets, categories -> budgets to categories }
            .flatMapLatest { (budgets, categories) ->
                combine(
                    combinedRowsFor(month, budgets, categories),
                    suggestedLimitsFor(month, categories),
                ) { (rows, unlimited), suggestions -> buildState(month, rows, unlimited, suggestions) }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetsUiState())

    private fun buildState(
        month: YearMonth,
        rows: List<BudgetRow>,
        unlimited: List<UnlimitedCategorySpend>,
        suggestions: Map<Long, Money>,
    ): BudgetsUiState {
        val budgetedIds = rows.mapNotNull { it.category?.id }.toSet()
        val totalRows = rows.filter { row -> row.category?.parentId.let { it == null || it !in budgetedIds } }
        val sortedRows = rows.sortedWith(compareByDescending<BudgetRow> { it.status.ordinal }.thenByDescending { it.percentage })
        val today = LocalDate.now()
        val pace = if (month == YearMonth.now()) today.dayOfMonth / month.lengthOfMonth().toFloat() else null
        return BudgetsUiState(
            yearMonth = month,
            rows = sortedRows,
            unlimitedSpend = unlimited,
            // A subcategory's budget lives inside its budgeted parent's total - counting both would double it.
            totalSpent = Money(totalRows.sumOf { it.spent.cents }),
            totalLimit = Money(totalRows.sumOf { it.effectiveLimit.cents }),
            pace = pace,
            suggestedLimitByCategory = suggestions,
        )
    }

    /** Every category's average spend over the 3 months before [month] - see [BudgetsUiState.suggestedLimitByCategory]. */
    private fun suggestedLimitsFor(month: YearMonth, categories: List<Category>): Flow<Map<Long, Money>> {
        if (categories.isEmpty()) return flowOf(emptyMap())
        val trailingMonths = (1..3).map { month.minusMonths(it.toLong()) }
        return combine(
            categories.map { category ->
                combine(trailingMonths.map { m -> transactionRepository.observeCategorySpent(category.id, m) }) { it.toList() }
                    .map { amounts -> category.id to trailingAverageOrNull(amounts) }
            },
        ) { pairs -> pairs.mapNotNull { (id, average) -> average?.let { id to it } }.toMap() }
    }

    private fun trailingAverageOrNull(amounts: List<Money>): Money? =
        amounts.takeIf { it.any { m -> m.cents > 0 } }?.let { Money(it.sumOf { m -> m.cents } / it.size) }

    private fun combinedRowsFor(
        month: YearMonth,
        budgets: List<Budget>,
        categories: List<Category>,
    ): Flow<Pair<List<BudgetRow>, List<UnlimitedCategorySpend>>> {
        val categoriesById = categories.associateBy { it.id }
        val budgetedCategoryIds = budgets.map { it.categoryId }.toSet()
        // A subcategory is part of its parent's total (budgeted or not), so only top-level categories get a "set a limit?" chip,
        // unless the subcategory is budgeted itself - then it has its own row.
        val categoryIds = categories.map { it.id }.toSet()
        val unbudgetedCategories = categories.filter { it.id !in budgetedCategoryIds && (it.parentId == null || it.parentId !in categoryIds) }

        val rowsFlow = if (budgets.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(budgets.map { budget -> rowFlow(month, budget, categoriesById[budget.categoryId], categories) }) { it.toList() }
        }
        val unlimitedFlow = if (unbudgetedCategories.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(unbudgetedCategories.map { category -> unlimitedSpendFlow(month, category, categories, budgetedCategoryIds) }) { it.toList() }
        }
        return combine(rowsFlow, unlimitedFlow) { rows, unlimited ->
            rows to unlimited.filter { it.spent.cents != 0L }
        }
    }

    private fun unlimitedSpendFlow(month: YearMonth, category: Category, categories: List<Category>, budgetedIds: Set<Long>): Flow<UnlimitedCategorySpend> =
        transactionRepository.observeRolledUpSpent(category.id, month, categories, excluded = budgetedIds).map { spent -> UnlimitedCategorySpend(category, spent) }

    /**
     * Without rollover this is just spent-vs-own-limit. With it, also pulls last month's budget
     * row (if any) and last month's spend for the same category, so [BudgetEvaluator.effectiveLimit]
     * can add on whatever headroom was left unused — the whole point of the toggle.
     */
    private fun rowFlow(month: YearMonth, budget: Budget, category: Category?, categories: List<Category>): Flow<BudgetRow> {
        // A budget on a parent category counts its subcategories too.
        val spentFlow = transactionRepository.observeRolledUpSpent(budget.categoryId, month, categories)
        if (!budget.rollover) {
            return spentFlow.map { spent -> BudgetRow(category, budget, spent, budget.limit) }
        }
        val previousMonth = month.minusMonths(1)
        return combine(
            spentFlow,
            budgetRepository.observeBudgets(previousMonth),
            transactionRepository.observeRolledUpSpent(budget.categoryId, previousMonth, categories),
        ) { spent, previousBudgets, previousSpent ->
            val previousBudget = previousBudgets.find { it.categoryId == budget.categoryId }
            val effectiveLimit = BudgetEvaluator.effectiveLimit(
                baseLimit = budget.limit,
                rollover = true,
                previousLimit = previousBudget?.limit,
                previousSpent = previousBudget?.let { previousSpent },
            )
            BudgetRow(category, budget, spent, effectiveLimit)
        }
    }

    fun goToPreviousPeriod() {
        referenceMonth.value = referenceMonth.value.minusMonths(1)
    }

    fun goToNextPeriod() {
        val candidate = referenceMonth.value.plusMonths(1)
        if (!candidate.isAfter(YearMonth.now())) referenceMonth.value = candidate
    }

    /** Sets or replaces a category's limit for the month currently being viewed — see [BudgetLimitDialog]. */
    fun setLimit(categoryId: Long, limit: Money, rollover: Boolean) {
        val month = referenceMonth.value
        viewModelScope.launch {
            budgetRepository.setLimit(categoryId, month, limit)
            budgetRepository.setRollover(categoryId, month, rollover)
        }
    }
}
