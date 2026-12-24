package com.financio.app.ui.charts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.core.model.Budget
import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import com.financio.core.repository.BudgetRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.MerchantGrouper
import com.financio.core.usecase.SubscriptionDetector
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
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

enum class ChartMode { MONTH_OVER_MONTH, YEAR_OVER_YEAR }

data class ChartPoint(val label: String, val amount: Money, val isSelected: Boolean, val period: YearMonth)

/**
 * One category's spend for the overview's donut + top-4 — see [ChartsViewModel.overviewFor].
 * [trailingAverage] and [isAnomaly] exist purely to flag "opvallend hoog" on the overview list and
 * feed [SavingsTip]s - null trailingAverage means no spend at all in the 3 months before this one
 * (a brand-new or dormant category), which is deliberately never flagged as an anomaly.
 */
data class CategorySpend(
    val category: Category,
    val spent: Money,
    val trailingAverage: Money? = null,
    val isAnomaly: Boolean = false,
    /** How many subcategories were folded into this (parent) row - 0 for an ordinary category. */
    val childCount: Int = 0,
)

/**
 * One counterparty's share of a selected category's spend for the period on screen — the
 * "waar komt dit vandaan?" drill-down under the trend chart. [previousAverage] is that same
 * counterparty's average spend in this category over the other periods the chart shows; null
 * means they didn't appear in this category at all in that window (a genuinely new expense).
 * Deliberately a gross sum of that period's debits (and matching split shares), not the netted
 * figure [TransactionRepository.observeCategorySpent] returns — a refund from the same shop
 * nets against it there, but showing "you spent X at this shop" reads more naturally here.
 */
data class CounterpartySpend(
    val counterpartyName: String,
    val amount: Money,
    val previousAverage: Money?,
    /** The actual transactions (whole or split) behind [amount] for the period on screen, most recent first - "waar komt dit vandaan?"'s tap-to-expand. */
    val transactions: List<Transaction>,
)

/** One counterparty's change between the previous period and the one on screen - the "per winkel" list in [WhyHigher]. Cents are signed-free totals; [countBefore] == 0 means a new counterparty. */
data class DriverDelta(
    val counterpartyName: String,
    val countBefore: Int,
    val countNow: Int,
    val centsBefore: Long,
    val centsNow: Long,
) {
    val deltaCents: Long get() = centsNow - centsBefore
    val isNew: Boolean get() = countBefore == 0 && countNow > 0
}

/**
 * "Waarom hoger dan normaal?" for a selected category: the change versus the previous period split
 * into a volume effect (more/fewer purchases, at last period's average price) and a price effect
 * (a different average per purchase, over this period's purchases) - the two always add up to
 * [totalDeltaCents]. [drivers] is every counterparty that changed, biggest absolute change first.
 */
data class WhyHigher(
    val previousLabel: String,
    val countBefore: Int,
    val countNow: Int,
    val averageBeforeCents: Long,
    val averageNowCents: Long,
    val volumeEffectCents: Long,
    val priceEffectCents: Long,
    val totalDeltaCents: Long,
    val drivers: List<DriverDelta>,
)

enum class SavingsTipKind { CATEGORY_SPIKE, PRICE_INCREASE, UNCERTAIN_SUBSCRIPTION, NO_BUDGET_LIMIT }

/**
 * One actionable observation surfaced on the overview - Financio's own read of the data, not
 * something the user configured. [categoryId] is set when tapping the tip should jump straight to
 * that category's trend (see ChartsScreen); a subscription-related tip has no category and instead
 * points at Vaste lasten via its own callback.
 */
data class SavingsTip(
    val kind: SavingsTipKind,
    val title: String,
    val detail: String,
    val categoryId: Long? = null,
)

/** Categories whose direction of change is good when it goes *up*, not down — same name-based special-casing [com.financio.app.ui.common.categoryColorFor] already does for these two. */
private val positiveDirectionCategories = setOf("inkomsten", "sparen")

/** 30% above, and at least €15 extra — floors both a relative and absolute jump so a cheap category's normal wobble isn't flagged, and a huge category's trivial 5% wobble isn't either. Shared by the overview's per-category "opvallend hoog" flag and a selected category's own [ChartsViewModel.spikeInsightFor]. */
private const val SPIKE_RATIO_NUM = 13
private const val SPIKE_RATIO_DEN = 10
private const val SPIKE_MIN_EXTRA_CENTS = 1_500L

/** Floor for the "no budget limit" tip - a category with a few euros of unbudgeted spend isn't worth nagging about. */
private const val HIGH_SPEND_NO_LIMIT_CENTS = 5_000L

data class ChartsUiState(
    val categories: List<Category> = emptyList(),
    /** Null = the overview (donut + top-4) — see [overviewSpends]. Non-null = one category's own trend. */
    val selectedCategoryId: Long? = null,
    val mode: ChartMode = ChartMode.MONTH_OVER_MONTH,
    val points: List<ChartPoint> = emptyList(),
    val currentTotal: Money = Money.ZERO,
    val deltaLabel: String? = null,
    /** Whether [deltaLabel]'s direction is good news - green for a spending category going down, but also green for Inkomsten/Sparen going *up*. Replaces a plain "is this bigger than before" check, which colored every increase red regardless of what the category even was. */
    val deltaIsGood: Boolean = false,
    /** Whether the value actually went up (independent of [deltaIsGood] - Inkomsten going up is good news but still an increase) - the redesign's hero shows a ▲/▼ triangle for this, separate from the text's own color. */
    val deltaIsIncrease: Boolean = false,
    val limit: Money? = null,
    /** The flat average across every bar currently shown - drawn as its own reference line alongside the limit line. */
    val average: Money? = null,
    /** The rightmost bar's period, e.g. "september 2026" or "2026" — shown next to the ‹ › navigator. */
    val referenceLabel: String = "",
    val canGoToNextPeriod: Boolean = false,
    /** Every category with nonzero spend this month, sorted by spend descending — the overview's donut and top-4 list. Only populated when [selectedCategoryId] is null. */
    val overviewSpends: List<CategorySpend> = emptyList(),
    /** "62% van je inkomen" - null when there's no "Inkomsten" category or it has no spend yet this month to divide by. */
    val incomeRatioLabel: String? = null,
    /** Savings suggestions for the overview - category spikes, subscription price rises, unconfirmed recurring merchants, high spend with no budget limit. Only populated when [selectedCategoryId] is null. */
    val savingsTips: List<SavingsTip> = emptyList(),
    /** The selected category's spend for the period on screen, broken down by counterparty, biggest first — "waar komt dit vandaan?". Already merged by [ChartsViewModel.confirmMerchantGroup]'s confirmed aliases, if any apply. Only populated when [selectedCategoryId] is non-null. */
    val counterpartyBreakdown: List<CounterpartySpend> = emptyList(),
    /** A one-line "why is this higher than normal" explanation naming the counterparty behind most of the rise - null unless the period on screen is a genuine spike (see [SPIKE_RATIO_NUM]/[SPIKE_MIN_EXTRA_CENTS]). Only populated when [selectedCategoryId] is non-null. */
    val spikeInsight: String? = null,
    /** Overzicht: totale inkomsten van de periode op scherm. */
    val incomeTotal: Money = Money.ZERO,
    /** Overzicht: aantal transacties per categorie in de periode op scherm. */
    val categoryTransactionCounts: Map<Long, Int> = emptyMap(),
    /** Volume/price split and per-counterparty changes versus the previous period; null when there's no previous period with spend to compare against. Only populated when [selectedCategoryId] is non-null. */
    val whyHigher: WhyHigher? = null,
    /** A "these look like the same chain" suggestion relevant to what's in [counterpartyBreakdown] - e.g. "Albert Heijn 2200 Gorinchem NLD" and "Albert Heijn 1359 Gouda" both reducing to "Albert Heijn" - see [MerchantGrouper]. Null once there's nothing new to ask about (already confirmed, or dismissed). Only populated when [selectedCategoryId] is non-null. */
    val mergeSuggestion: MerchantGrouper.MerchantGroupCandidate? = null,
)

@HiltViewModel
class ChartsViewModel @Inject constructor(
    categoryRepository: CategoryRepository,
    private val budgetRepository: BudgetRepository,
    private val transactionRepository: TransactionRepository,
    private val appPreferences: AppPreferences,
    accountRepository: com.financio.core.repository.AccountRepository,
) : ViewModel() {

    /** The account ids the Privé / Gezamenlijk / Zakelijk chip limits Inzicht to; null = every account. */
    private val accountScope: Flow<Set<Long>?> = combine(accountRepository.observeAccounts(), appPreferences.accountGroupFilter) { accounts, group ->
        group?.let { selected -> accounts.filter { it.group == selected }.map { it.id }.toSet() }
    }

    /** [TransactionRepository.observeCategorySpent], through the account-group chip. */
    private fun spentFlow(categoryId: Long, month: YearMonth): Flow<Money> = accountScope.flatMapLatest { scope ->
        if (scope == null) transactionRepository.observeCategorySpent(categoryId, month)
        else transactionRepository.observeCategorySpentForAccounts(categoryId, month, scope)
    }

    /** [TransactionRepository.observeSpendingTransactions], through the same chip. */
    private fun scopedSpendingTransactions(): Flow<List<Transaction>> =
        combine(transactionRepository.observeSpendingTransactions(), accountScope) { transactions, scope ->
            if (scope == null) transactions else transactions.filter { it.accountId in scope }
        }

    /** Null = overview (donut + top-4). Deliberately never auto-resolved to "the first category" any more - the overview is a real default view now, not a placeholder before one gets picked. */
    private val selectedCategoryId = MutableStateFlow<Long?>(null)
    private val mode = MutableStateFlow(ChartMode.MONTH_OVER_MONTH)
    // The rightmost bar's period. Defaults to "now"; goToPreviousPeriod/goToNextPeriod shift the
    // whole 6-month/4-year window, which is how you get to see a month or year further back than
    // the fixed trailing window this screen used to show with no way to move it.
    private val referenceMonth = MutableStateFlow(YearMonth.now())
    // Which bar within the current window is highlighted and drives currentTotal/deltaLabel/the
    // counterparty breakdown - null means "default to the rightmost one" (the window's own
    // anchor). Tapping a bar sets this WITHOUT moving referenceMonth - see selectPeriod(). Reset
    // to null by every action that changes what window/category is even on screen, so a stale
    // selection never survives navigating away from it.
    private val selectedPeriod = MutableStateFlow<YearMonth?>(null)
    private val categories = categoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uiState: StateFlow<ChartsUiState> = combine(
        categories, selectedCategoryId, mode, referenceMonth, selectedPeriod,
    ) { cats, selected, m, anchor, selectedPer -> ChartQuery(cats, selected, m, anchor, selectedPer) }
        .flatMapLatest { query ->
            val categoryId = query.categoryId
            if (categoryId == null) {
                overviewFor(query.categories, query.anchor, query.mode)
            } else {
                seriesFor(query.categories, categoryId, query.mode, query.anchor, query.selectedPeriod)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChartsUiState())

    fun selectCategory(categoryId: Long) {
        selectedCategoryId.value = categoryId
        selectedPeriod.value = null
    }

    /** Back to the overview - the "Overzicht" chip, or after picking a donut segment once already viewing one category's trend. */
    fun clearCategorySelection() {
        selectedCategoryId.value = null
        selectedPeriod.value = null
    }

    fun selectMode(newMode: ChartMode) {
        mode.value = newMode
        selectedPeriod.value = null
    }

    /** Shifts the whole window one period back - the ‹ arrow, or a right-swipe on the chart. */
    fun goToPreviousPeriod() {
        referenceMonth.value = shift(referenceMonth.value, mode.value, -1)
        selectedPeriod.value = null
    }

    /** Shifts the whole window one period forward - the › arrow, or a left-swipe on the chart. */
    fun goToNextPeriod() {
        moveTo(shift(referenceMonth.value, mode.value, +1))
        selectedPeriod.value = null
    }

    /** Tapping a bar highlights that bar's own period - the window itself never moves, only goToPreviousPeriod/goToNextPeriod do that. */
    fun selectPeriod(period: YearMonth) {
        selectedPeriod.value = period
    }

    /** Never lets the anchor move past "now" — goToNextPeriod's step might land after it. */
    private fun moveTo(candidate: YearMonth) {
        if (!candidate.isAfter(YearMonth.now())) referenceMonth.value = candidate
    }

    private fun shift(anchor: YearMonth, m: ChartMode, steps: Long): YearMonth = when (m) {
        ChartMode.MONTH_OVER_MONTH -> anchor.plusMonths(steps)
        ChartMode.YEAR_OVER_YEAR -> anchor.plusYears(steps)
    }

    private data class ChartQuery(
        val categories: List<Category>,
        val categoryId: Long?,
        val mode: ChartMode,
        val anchor: YearMonth,
        val selectedPeriod: YearMonth?,
    )

    /**
     * The default view once no category is explicitly picked: every category's spend this month,
     * for the donut and its top-4 list, the spent-vs-income ratio, and the Bespaartips list. Always
     * scoped to one month regardless of the month/year trend toggle - a donut is a snapshot, not a
     * trend, so there's nothing for "jaar-op-jaar" to mean here (the toggle itself is hidden in
     * this view, see ChartsScreen).
     */
    private fun overviewFor(cats: List<Category>, anchor: YearMonth, m: ChartMode): Flow<ChartsUiState> {
        val year = m == ChartMode.YEAR_OVER_YEAR
        val base: Flow<ChartsUiState> = if (cats.isEmpty()) {
            flowOf(overviewState(cats, anchor, emptyList(), emptyList(), Money.ZERO, m))
        } else {
            combine(
                combine(cats.map { cat -> categorySpendFlow(cat, anchor, year) }) { it.toList() },
                previousExpenseTotalFlow(cats, anchor, year),
            ) { spends, previousExpenseTotal -> spends to previousExpenseTotal }
                .flatMapLatest { (spends, previousExpenseTotal) ->
                    if (year) {
                        flowOf(overviewState(cats, anchor, spends, emptyList(), previousExpenseTotal, m))
                    } else {
                        savingsTipsFor(anchor, spends).map { tips -> overviewState(cats, anchor, spends, tips, previousExpenseTotal, m) }
                    }
                }
        }
        return base.combine(scopedSpendingTransactions()) { state, transactions ->
            state.copy(
                categoryTransactionCounts = transactions
                    .filter { t -> t.categoryId != null && matchesPeriod(t.date, anchor, m) }
                    .groupingBy { it.categoryId!! }
                    .eachCount()
                    .let { counts ->
                        // A parent row's count includes its subcategories', like its amount.
                        val rolled = counts.toMutableMap()
                        state.categories.forEach { c ->
                            val parentId = c.parentId
                            val own = counts[c.id]
                            if (parentId != null && own != null) rolled[parentId] = (rolled[parentId] ?: 0) + own
                        }
                        rolled
                    },
            )
        }
    }

    /** Same "every category except Inkomsten" sum [overviewState] computes for the current month, one month earlier - the hero's "t.o.v. augustus" comparison. */
    private fun previousExpenseTotalFlow(cats: List<Category>, anchor: YearMonth, year: Boolean): Flow<Money> {
        val previousMonths = if (year) monthsOfYear(anchor.minusYears(1)) else listOf(anchor.minusMonths(1))
        val expenseCategories = cats.filterNot { it.name.equals("Inkomsten", ignoreCase = true) }
        if (expenseCategories.isEmpty()) return flowOf(Money.ZERO)
        return combine(expenseCategories.flatMap { cat -> previousMonths.map { month -> spentFlow(cat.id, month) } }) { amounts ->
            Money(amounts.sumOf { it.cents })
        }
    }

    private fun monthsOfYear(anchor: YearMonth): List<YearMonth> = (1..12).map { YearMonth.of(anchor.year, it) }

    private fun sumSpent(categoryId: Long, months: List<YearMonth>): Flow<Money> =
        combine(months.map { month -> spentFlow(categoryId, month) }) { amounts -> Money(amounts.sumOf { it.cents }) }

    /** One category's spend this month plus its own trailing 3-month average, which is all [CategorySpend.isAnomaly] needs. */
    private fun categorySpendFlow(cat: Category, anchor: YearMonth, year: Boolean): Flow<CategorySpend> {
        if (year) {
            // Jaarweergave: dit jaar tegenover het vorige jaar als totaal (niet als gemiddelde).
            return combine(sumSpent(cat.id, monthsOfYear(anchor)), sumSpent(cat.id, monthsOfYear(anchor.minusYears(1)))) { current, previous ->
                CategorySpend(cat, current, previous.takeIf { it.cents > 0 }, false)
            }
        }
        val trailingMonths = (1..3).map { anchor.minusMonths(it.toLong()) }
        return combine(
            spentFlow(cat.id, anchor),
            combine(trailingMonths.map { m -> spentFlow(cat.id, m) }) { it.toList() },
        ) { current, trailing ->
            val trailingAverage = trailing.takeIf { amounts -> amounts.any { it.cents > 0 } }
                ?.let { amounts -> Money(amounts.sumOf { it.cents } / amounts.size) }
            val isAnomaly = trailingAverage != null && trailingAverage.cents > 0 &&
                current.cents > trailingAverage.cents * SPIKE_RATIO_NUM / SPIKE_RATIO_DEN &&
                current.cents - trailingAverage.cents >= SPIKE_MIN_EXTRA_CENTS
            CategorySpend(cat, current, trailingAverage, isAnomaly)
        }
    }

    private fun savingsTipsFor(anchor: YearMonth, spends: List<CategorySpend>): Flow<List<SavingsTip>> =
        combine(
            scopedSpendingTransactions(),
            appPreferences.confirmedSubscriptionNames,
            appPreferences.dismissedSubscriptionNames,
            budgetRepository.observeBudgets(anchor),
        ) { transactions, confirmed, dismissed, budgets -> buildSavingsTips(transactions, confirmed, dismissed, budgets, spends) }

    private fun buildSavingsTips(
        transactions: List<Transaction>,
        confirmedNames: Set<String>,
        dismissedNames: Set<String>,
        budgets: List<Budget>,
        spends: List<CategorySpend>,
    ): List<SavingsTip> = buildList {
        spends.filter { it.isAnomaly }
            .sortedByDescending { it.spent.cents - (it.trailingAverage?.cents ?: 0L) }
            .take(2)
            .forEach { s ->
                val extra = Money(s.spent.cents - (s.trailingAverage?.cents ?: 0L))
                add(
                    SavingsTip(
                        kind = SavingsTipKind.CATEGORY_SPIKE,
                        title = "${s.category.name} is opvallend hoog",
                        detail = "${extra.toDisplayString()} meer dan een gemiddelde maand — tik voor de uitsplitsing.",
                        categoryId = s.category.id,
                    ),
                )
            }

        val priceIncreases = SubscriptionDetector.detect(transactions).filter { it.priceChange != null }
        if (priceIncreases.isNotEmpty()) {
            val extraYearlyCents = priceIncreases.sumOf { it.priceChange!!.yearlyDifference(it.cadence).cents }
            add(
                SavingsTip(
                    kind = SavingsTipKind.PRICE_INCREASE,
                    title = if (priceIncreases.size == 1) {
                        "${priceIncreases.first().counterpartyName} werd duurder"
                    } else {
                        "${priceIncreases.size} abonnementen werden duurder"
                    },
                    detail = "Samen ${Money(extraYearlyCents).toDisplayString()} per jaar meer — bekijk Vaste lasten.",
                ),
            )
        }

        // Same "not yet answered" filter SubscriptionsViewModel applies to its own twijfelgeval
        // list - a merchant the user already confirmed or dismissed there isn't a fresh tip here.
        val unanswered = SubscriptionDetector.detectUncertain(transactions)
            .filter { it.counterpartyName !in confirmedNames && it.counterpartyName !in dismissedNames }
        if (unanswered.isNotEmpty()) {
            add(
                SavingsTip(
                    kind = SavingsTipKind.UNCERTAIN_SUBSCRIPTION,
                    title = if (unanswered.size == 1) {
                        "Mogelijk abonnement: ${unanswered.first().counterpartyName}"
                    } else {
                        "${unanswered.size} mogelijke abonnementen nog onbevestigd"
                    },
                    detail = "Nog niet bevestigd of dit een terugkerende kost is — bekijk Vaste lasten.",
                ),
            )
        }

        // A category with no Budget row at all this month is "unlimited" - the same definition
        // BudgetsViewModel uses for its own unlimited-spend chips.
        val limitedCategoryIds = budgets.map { it.categoryId }.toSet()
        spends.filter { it.category.id !in limitedCategoryIds && it.spent.cents >= HIGH_SPEND_NO_LIMIT_CENTS }
            .maxByOrNull { it.spent.cents }
            ?.let { s ->
                add(
                    SavingsTip(
                        kind = SavingsTipKind.NO_BUDGET_LIMIT,
                        title = "Geen limiet voor ${s.category.name}",
                        detail = "${s.spent.toDisplayString()} deze maand zonder budget — een limiet helpt dit in de gaten te houden.",
                        categoryId = s.category.id,
                    ),
                )
            }
    }

    private fun overviewState(
        cats: List<Category>,
        anchor: YearMonth,
        spends: List<CategorySpend>,
        tips: List<SavingsTip>,
        previousExpenseTotal: Money,
        m: ChartMode,
    ): ChartsUiState {
        // A parent category's row also counts its subcategories (Boodschappen > Drogisterij); the grand total
        // below still sums the flat per-category figures, so nothing is counted twice.
        val spendIds = spends.map { it.category.id }.toSet()
        val childrenByParent = spends.filter { it.category.parentId != null && it.category.parentId in spendIds }.groupBy { it.category.parentId!! }
        val display = spends
            .filter { it.category.parentId == null || it.category.parentId !in spendIds }
            .map { parent ->
                val kids = childrenByParent[parent.category.id].orEmpty()
                if (kids.isEmpty()) parent else {
                    val group = listOf(parent) + kids
                    val spent = Money(group.sumOf { it.spent.cents })
                    val trailingParts = group.mapNotNull { it.trailingAverage }
                    val trailing = if (trailingParts.isEmpty()) null else Money(trailingParts.sumOf { it.cents })
                    val anomaly = m == ChartMode.MONTH_OVER_MONTH && trailing != null && trailing.cents > 0 &&
                        spent.cents > trailing.cents * SPIKE_RATIO_NUM / SPIKE_RATIO_DEN &&
                        spent.cents - trailing.cents >= SPIKE_MIN_EXTRA_CENTS
                    parent.copy(spent = spent, trailingAverage = trailing, isAnomaly = anomaly, childCount = kids.size)
                }
            }
        val nonZero = display.filter { it.spent.cents > 0 }.sortedByDescending { it.spent.cents }
        val income = display.firstOrNull { it.category.name.equals("Inkomsten", ignoreCase = true) }?.spent
        val expenseTotal = spends
            .filter { it.spent.cents > 0 }
            .filterNot { it.category.name.equals("Inkomsten", ignoreCase = true) }
            .sumOf { it.spent.cents }
        val incomeRatioLabel = income?.cents?.takeIf { it > 0 }?.let { incomeCents ->
            "${expenseTotal * 100 / incomeCents}% van je inkomen"
        }
        val isIncrease = previousExpenseTotal.cents > 0 && expenseTotal > previousExpenseTotal.cents
        val deltaLabel = previousExpenseTotal.cents.takeIf { it > 0 }?.let { previousCents ->
            val diff = Money(kotlin.math.abs(expenseTotal - previousCents))
            val previousPeriod = if (m == ChartMode.YEAR_OVER_YEAR) anchor.minusYears(1) else anchor.minusMonths(1)
            "${diff.toDisplayString()} t.o.v. ${previousPeriodLabel(previousPeriod, m)}"
        }
        return ChartsUiState(
            mode = m,
            incomeTotal = income ?: Money.ZERO,
            categories = cats,
            overviewSpends = nonZero,
            currentTotal = Money(expenseTotal),
            deltaLabel = deltaLabel,
            // A rising total is never good news for an overall spend figure - unlike a single
            // category, there's no "Inkomsten/Sparen going up is good" exception to make here.
            deltaIsGood = previousExpenseTotal.cents > 0 && !isIncrease,
            deltaIsIncrease = isIncrease,
            incomeRatioLabel = incomeRatioLabel,
            savingsTips = tips,
            referenceLabel = referenceLabelFor(anchor, m),
            canGoToNextPeriod = if (m == ChartMode.YEAR_OVER_YEAR) anchor.year < YearMonth.now().year else anchor.isBefore(YearMonth.now()),
        )
    }

    private fun seriesFor(cats: List<Category>, categoryId: Long, m: ChartMode, anchor: YearMonth, selectedPeriod: YearMonth?): Flow<ChartsUiState> {
        val periods = periodsFor(m, anchor)
        // selectedPeriod is only ever set to a value selectPeriod() copied straight out of this
        // exact periods list (see ChartsScreen's onBarClick), and every action that changes the
        // window/mode/category resets it to null first - so an index lookup here always either
        // finds an exact match or falls back to the rightmost bar, never silently mismatches.
        val selectedIndex = selectedPeriod?.let { periods.indexOf(it) }?.takeIf { it >= 0 } ?: periods.lastIndex
        // observeCategorySpent - the same "spent" number Budget's progress bars use, see that
        // method's doc comment for why a single unified calculation replaced the two this screen
        // and Budget each used to compute separately.
        return combine(periods.map { period -> spentFlow(categoryId, period) }) { it.toList() }
            .flatMapLatest { amounts ->
                combine(
                    budgetRepository.observeBudgets(anchor),
                    scopedSpendingTransactions(),
                    transactionRepository.observeAllSplits(),
                    appPreferences.confirmedMerchantAliases,
                    appPreferences.dismissedMerchantGroups,
                ) { budgets, transactions, splits, aliases, dismissedGroups ->
                    val partial = buildState(cats, categoryId, m, anchor, periods, amounts, selectedIndex)
                    val breakdown = breakdownFor(transactions, splits, categoryId, periods, m, amounts, aliases, selectedIndex)
                    partial.copy(
                        limit = budgets.firstOrNull { it.categoryId == categoryId }?.limit,
                        counterpartyBreakdown = breakdown.list,
                        spikeInsight = breakdown.insight,
                        whyHigher = whyHigherFor(transactions, splits, categoryId, periods, m, aliases, selectedIndex),
                        mergeSuggestion = mergeSuggestionFor(transactions, aliases, dismissedGroups, breakdown.rawCounterpartyNames),
                    )
                }
            }
    }

    /** "Ja, dit is dezelfde tegenpartij" — every name in [candidate]'s group resolves to its canonical name from now on, in every category's breakdown. */
    fun confirmMerchantGroup(candidate: MerchantGrouper.MerchantGroupCandidate) {
        appPreferences.confirmMerchantGroup(candidate.canonicalName, candidate.rawNames)
    }

    /** "Nee, dit zijn verschillende tegenpartijen" — stops suggesting this canonical name again. */
    fun dismissMerchantGroup(candidate: MerchantGrouper.MerchantGroupCandidate) {
        appPreferences.dismissMerchantGroup(candidate.canonicalName)
    }

    /**
     * A merchant-grouping suggestion worth surfacing right now: analyzed over *every* transaction
     * ever recorded (a branch visited only twice, months apart, still deserves to be found), but
     * only surfaced when it's actually relevant to what's on screen ([relevantRawNames] - the raw
     * counterparty names behind the current breakdown) and there's something new to decide (at
     * least one raw name in the group isn't already mapped to that canonical name).
     */
    private fun mergeSuggestionFor(
        transactions: List<Transaction>,
        aliases: Map<String, String>,
        dismissedGroups: Set<String>,
        relevantRawNames: Set<String>,
    ): MerchantGrouper.MerchantGroupCandidate? {
        if (relevantRawNames.isEmpty()) return null
        val counterpartyNames = transactions.map { it.counterpartyName }
        return (MerchantGrouper.candidateGroups(counterpartyNames) + MerchantGrouper.fuzzyCandidateGroups(counterpartyNames) + MerchantGrouper.cleanedCandidateGroups(counterpartyNames))
            .firstOrNull { candidate ->
                candidate.canonicalName !in dismissedGroups &&
                    candidate.rawNames.any { it in relevantRawNames } &&
                    candidate.rawNames.any { aliases[it] != candidate.canonicalName }
            }
    }

    private data class Breakdown(val list: List<CounterpartySpend>, val insight: String?, val rawCounterpartyNames: Set<String>)

    /** The selected period's spend by counterparty (merged by confirmed alias, see [mergeByAlias]), plus each one's own average over the other periods on screen - see [CounterpartySpend]. */
    private fun breakdownFor(
        transactions: List<Transaction>,
        splitsByTransaction: Map<Long, List<TransactionSplit>>,
        categoryId: Long,
        periods: List<YearMonth>,
        m: ChartMode,
        amounts: List<Money>,
        aliases: Map<String, String>,
        selectedIndex: Int,
    ): Breakdown {
        val otherPeriods = periods.filterIndexed { index, _ -> index != selectedIndex }
        val currentRaw = spendByCounterparty(transactions, splitsByTransaction, categoryId, periods[selectedIndex], m)
        val currentByCounterparty = mergeByAlias(currentRaw, aliases)
        val otherByCounterpartyPerPeriod = otherPeriods.map { p ->
            mergeByAlias(spendByCounterparty(transactions, splitsByTransaction, categoryId, p, m), aliases)
        }
        val currentTransactionsByCounterparty = mergeTransactionsByAlias(
            transactionsByCounterparty(transactions, splitsByTransaction, categoryId, periods[selectedIndex], m),
            aliases,
        )

        val list = currentByCounterparty.entries
            .map { (name, cents) ->
                val seenBefore = otherByCounterpartyPerPeriod.any { name in it }
                val previousAverage = if (otherPeriods.isEmpty() || !seenBefore) {
                    null
                } else {
                    Money(otherByCounterpartyPerPeriod.sumOf { it[name] ?: 0L } / otherPeriods.size)
                }
                CounterpartySpend(
                    counterpartyName = name,
                    amount = Money(cents),
                    previousAverage = previousAverage,
                    transactions = currentTransactionsByCounterparty[name].orEmpty().sortedByDescending { it.date },
                )
            }
            .sortedByDescending { it.amount.cents }

        return Breakdown(list, spikeInsightFor(list, amounts, m, selectedIndex), currentRaw.keys)
    }

    private fun spendByCounterparty(
        transactions: List<Transaction>,
        splitsByTransaction: Map<Long, List<TransactionSplit>>,
        categoryId: Long,
        period: YearMonth,
        m: ChartMode,
    ): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        transactions.forEach { t ->
            if (!matchesPeriod(t.date, period, m)) return@forEach
            val splits = splitsByTransaction[t.id]
            if (splits.isNullOrEmpty()) {
                if (t.categoryId == categoryId) result.merge(t.counterpartyName, abs(t.amount.cents), Long::plus)
            } else {
                splits.forEach { split -> if (split.categoryId == categoryId) result.merge(t.counterpartyName, abs(split.amount.cents), Long::plus) }
            }
        }
        return result
    }

    /** Resolves each raw counterparty name through [aliases] (falling back to itself when unconfirmed) before summing - the actual merge step a confirmed [MerchantGrouper] suggestion produces. */
    private fun mergeByAlias(raw: Map<String, Long>, aliases: Map<String, String>): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        raw.forEach { (name, cents) -> result.merge(aliases[name] ?: name, cents, Long::plus) }
        return result
    }

    /** Same match rule as [spendByCounterparty] (whole transaction or matching split), grouped by raw counterparty name - the actual transactions behind a [CounterpartySpend] row, for "waar komt dit vandaan?"'s tap-to-expand. A transaction with more than one split into [categoryId] still only appears once. */
    private fun transactionsByCounterparty(
        transactions: List<Transaction>,
        splitsByTransaction: Map<Long, List<TransactionSplit>>,
        categoryId: Long,
        period: YearMonth,
        m: ChartMode,
    ): Map<String, List<Transaction>> {
        val result = mutableMapOf<String, MutableList<Transaction>>()
        transactions.forEach { t ->
            if (!matchesPeriod(t.date, period, m)) return@forEach
            val splits = splitsByTransaction[t.id]
            val matches = if (splits.isNullOrEmpty()) t.categoryId == categoryId else splits.any { it.categoryId == categoryId }
            if (matches) result.getOrPut(t.counterpartyName) { mutableListOf() }.add(t)
        }
        return result
    }

    /** [mergeByAlias]'s counterpart for transaction lists rather than summed cents. */
    private fun mergeTransactionsByAlias(raw: Map<String, List<Transaction>>, aliases: Map<String, String>): Map<String, List<Transaction>> {
        val result = mutableMapOf<String, MutableList<Transaction>>()
        raw.forEach { (name, txns) -> result.getOrPut(aliases[name] ?: name) { mutableListOf() }.addAll(txns) }
        return result
    }

    /** Every counted purchase (whole transaction, or one matching split) in [categoryId] for [period], as absolute cents per raw counterparty name. */
    private fun entriesByCounterparty(
        transactions: List<Transaction>,
        splitsByTransaction: Map<Long, List<TransactionSplit>>,
        categoryId: Long,
        period: YearMonth,
        m: ChartMode,
    ): Map<String, List<Long>> {
        val result = mutableMapOf<String, MutableList<Long>>()
        transactions.forEach { t ->
            if (!matchesPeriod(t.date, period, m)) return@forEach
            val splits = splitsByTransaction[t.id]
            if (splits.isNullOrEmpty()) {
                if (t.categoryId == categoryId) result.getOrPut(t.counterpartyName) { mutableListOf() }.add(abs(t.amount.cents))
            } else {
                splits.forEach { split ->
                    if (split.categoryId == categoryId) result.getOrPut(t.counterpartyName) { mutableListOf() }.add(abs(split.amount.cents))
                }
            }
        }
        return result
    }

    private fun whyHigherFor(
        transactions: List<Transaction>,
        splitsByTransaction: Map<Long, List<TransactionSplit>>,
        categoryId: Long,
        periods: List<YearMonth>,
        m: ChartMode,
        aliases: Map<String, String>,
        selectedIndex: Int,
    ): WhyHigher? {
        if (selectedIndex < 1) return null
        fun merged(period: YearMonth): Map<String, List<Long>> {
            val result = mutableMapOf<String, MutableList<Long>>()
            entriesByCounterparty(transactions, splitsByTransaction, categoryId, period, m)
                .forEach { (name, list) -> result.getOrPut(aliases[name] ?: name) { mutableListOf() }.addAll(list) }
            return result
        }
        val before = merged(periods[selectedIndex - 1])
        val now = merged(periods[selectedIndex])
        val countBefore = before.values.sumOf { it.size }
        val countNow = now.values.sumOf { it.size }
        val sumBefore = before.values.sumOf { it.sum() }
        val sumNow = now.values.sumOf { it.sum() }
        if (countBefore == 0 && countNow == 0) return null
        val avgBefore = if (countBefore > 0) sumBefore / countBefore else 0L
        val avgNow = if (countNow > 0) sumNow / countNow else 0L
        val total = sumNow - sumBefore
        // Volume first (at last period's average), price is the remainder so the two always add up exactly.
        val volume = (countNow - countBefore).toLong() * avgBefore
        val price = total - volume
        val drivers = (before.keys + now.keys).map { name ->
            DriverDelta(
                counterpartyName = name,
                countBefore = before[name]?.size ?: 0,
                countNow = now[name]?.size ?: 0,
                centsBefore = before[name]?.sum() ?: 0L,
                centsNow = now[name]?.sum() ?: 0L,
            )
        }.filter { it.deltaCents != 0L }
            .sortedByDescending { abs(it.deltaCents) }
        return WhyHigher(
            previousLabel = previousPeriodLabel(periods[selectedIndex - 1], m),
            countBefore = countBefore,
            countNow = countNow,
            averageBeforeCents = avgBefore,
            averageNowCents = avgNow,
            volumeEffectCents = volume,
            priceEffectCents = price,
            totalDeltaCents = total,
            drivers = drivers,
        )
    }

    private fun matchesPeriod(date: LocalDate, period: YearMonth, m: ChartMode): Boolean = when (m) {
        ChartMode.MONTH_OVER_MONTH -> YearMonth.from(date) == period
        ChartMode.YEAR_OVER_YEAR -> date.year == period.year
    }

    /**
     * "Why is this period higher than normal" in one sentence, naming whichever counterparty
     * contributed most to the rise - null unless the period on screen actually clears the same
     * spike bar the overview's own badge uses (see [SPIKE_RATIO_NUM]/[SPIKE_MIN_EXTRA_CENTS]).
     * Compares against the average of every *other* bar the trend chart currently shows, which is
     * a wider window than the overview badge's fixed trailing 3 months - two different views, each
     * using whatever window it already has on hand, not a hard inconsistency.
     */
    private fun spikeInsightFor(breakdown: List<CounterpartySpend>, amounts: List<Money>, m: ChartMode, selectedIndex: Int): String? {
        if (amounts.size < 2) return null
        val current = amounts[selectedIndex].cents
        val otherAmounts = amounts.filterIndexed { index, _ -> index != selectedIndex }
        val otherAverage = otherAmounts.sumOf { it.cents } / otherAmounts.size
        if (otherAverage <= 0 || current <= otherAverage * SPIKE_RATIO_NUM / SPIKE_RATIO_DEN || current - otherAverage < SPIKE_MIN_EXTRA_CENTS) {
            return null
        }
        val topDriver = breakdown.maxByOrNull { it.amount.cents - (it.previousAverage?.cents ?: 0L) } ?: return null
        val periodWord = if (m == ChartMode.MONTH_OVER_MONTH) "gemiddelde maand" else "gemiddelde jaar"
        return if (topDriver.previousAverage == null) {
            "Vooral een nieuwe uitgave bij ${topDriver.counterpartyName}: ${topDriver.amount.toDisplayString()}."
        } else {
            val extra = Money(topDriver.amount.cents - topDriver.previousAverage.cents)
            "Vooral door ${topDriver.counterpartyName}: ${extra.toDisplayString()} meer dan je $periodWord bij hen (normaal ${topDriver.previousAverage.toDisplayString()})."
        }
    }

    private fun periodsFor(m: ChartMode, anchor: YearMonth): List<YearMonth> = when (m) {
        ChartMode.MONTH_OVER_MONTH -> (6 downTo 0).map { anchor.minusMonths(it.toLong()) }
        ChartMode.YEAR_OVER_YEAR -> (3 downTo 0).map { anchor.minusYears(it.toLong()) }
    }

    private fun buildState(
        cats: List<Category>,
        categoryId: Long,
        m: ChartMode,
        anchor: YearMonth,
        periods: List<YearMonth>,
        amounts: List<Money>,
        selectedIndex: Int,
    ): ChartsUiState {
        val points = periods.zip(amounts).mapIndexed { index, (period, amount) ->
            ChartPoint(label = labelFor(period, m), amount = amount, isSelected = index == selectedIndex, period = period)
        }
        val current = amounts.getOrNull(selectedIndex) ?: Money.ZERO
        val previous = amounts.getOrNull(selectedIndex - 1)
        val categoryName = cats.firstOrNull { it.id == categoryId }?.name
        val isPositiveDirection = categoryName != null && categoryName.lowercase() in positiveDirectionCategories
        val deltaLabel = previous?.let { prev ->
            val diff = Money(current.cents - prev.cents)
            "${diff.absoluteDisplayString()} t.o.v. ${previousPeriodLabel(periods[selectedIndex - 1], m)}"
        }
        val isIncrease = previous != null && current.cents > previous.cents
        return ChartsUiState(
            categories = cats,
            selectedCategoryId = categoryId,
            mode = m,
            points = points,
            currentTotal = current,
            deltaLabel = deltaLabel,
            deltaIsGood = previous != null && (isIncrease == isPositiveDirection),
            deltaIsIncrease = isIncrease,
            average = if (amounts.isNotEmpty()) Money(amounts.sumOf { it.cents } / amounts.size) else null,
            referenceLabel = referenceLabelFor(anchor, m),
            canGoToNextPeriod = anchor.isBefore(YearMonth.now()),
        )
    }

    private fun referenceLabelFor(anchor: YearMonth, m: ChartMode): String = when (m) {
        ChartMode.MONTH_OVER_MONTH ->
            "${anchor.month.getDisplayName(TextStyle.FULL, Locale("nl")).replaceFirstChar { it.uppercase() }} ${anchor.year}"
        ChartMode.YEAR_OVER_YEAR -> anchor.year.toString()
    }

    /** "augustus" / "2025" — the delta line names the specific previous period, not a generic "vorige maand", matching the redesign's hero text. */
    private fun previousPeriodLabel(period: YearMonth, m: ChartMode): String = when (m) {
        ChartMode.MONTH_OVER_MONTH -> period.month.getDisplayName(TextStyle.FULL, Locale("nl"))
        ChartMode.YEAR_OVER_YEAR -> period.year.toString()
    }

    private fun labelFor(period: YearMonth, m: ChartMode): String = when (m) {
        ChartMode.MONTH_OVER_MONTH -> period.month.getDisplayName(TextStyle.SHORT, Locale("nl")).replace(".", "")
        ChartMode.YEAR_OVER_YEAR -> period.year.toString()
    }
}

private fun Money.absoluteDisplayString(): String = Money(kotlin.math.abs(cents)).toDisplayString()
