package com.financio.app.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.app.data.local.TransactionDensity
import com.financio.app.notifications.BudgetThresholdNotifier
import com.financio.app.notifications.SavingsGoalAchievedNotifier
import com.financio.app.usecase.safeToSpendFor
import com.financio.core.categorize.CounterpartyConflict
import com.financio.core.categorize.LearnedRule
import com.financio.core.model.Account
import com.financio.core.model.Category
import com.financio.core.model.SavedTransactionFilter
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.SafeToSpendCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Mirrors the filter chips competing budgeting apps (bunq, YNAB, Buddy) put on their transaction list. */
sealed interface CategoryFilter {
    data object All : CategoryFilter
    data object Uncategorized : CategoryFilter
    data class Specific(val categoryId: Long) : CategoryFilter
}

enum class TransactionSort(val label: String) {
    DATE_DESC("Datum (nieuw → oud)"),
    DATE_ASC("Datum (oud → nieuw)"),
    AMOUNT_DESC("Bedrag (hoog → laag)"),
    AMOUNT_ASC("Bedrag (laag → hoog)"),
    // Groups by rekeninghouder and ranks the biggest groups first - meant for "Niet
    // gecategoriseerd", so the counterparty with the most uncategorized transactions (one rule
    // fixes all of them at once) surfaces before one-off transactions. Counts are scoped to
    // whatever category filter is active (see filteredByCategory in the ViewModel), not the whole
    // account, so switching to this while already on "Niet gecategoriseerd" ranks by *uncategorized*
    // frequency rather than overall frequency.
    COUNTERPARTY_FREQUENCY_DESC("Rekeninghouder (vaakst eerst)"),
}

data class TransactionsUiState(
    val transactions: List<Transaction> = emptyList(),
    val categories: List<Category> = emptyList(),
    val categoriesById: Map<Long, Category> = emptyMap(),
    val searchQuery: String = "",
    val categoryFilter: CategoryFilter = CategoryFilter.All,
    val sort: TransactionSort = TransactionSort.DATE_DESC,
    /** True when the account has transactions at all but the current filter/search hides all of them. */
    val hasUnfilteredTransactions: Boolean = false,
    val safeToSpend: SafeToSpendCalculator.Result? = null,
    /** Ids of transactions that are currently split — see [splitsByTransaction] for the actual parts. */
    val splitTransactionIds: Set<Long> = emptySet(),
    /** A split transaction's actual parts, keyed by its id — shown inline instead of just "Gesplitst". */
    val splitsByTransaction: Map<Long, List<TransactionSplit>> = emptyMap(),
    /** Every account that exists — the account filter row is only shown once there's more than one. */
    val accounts: List<Account> = emptyList(),
    /** null = alle rekeningen. */
    val selectedAccountId: Long? = null,
    /**
     * Counts shown on each filter chip. Computed against the search-matched list but *before*
     * the category filter itself is applied, so picking "Boodschappen" doesn't zero out every
     * other chip's count — the whole point is seeing how many transactions each option has.
     */
    val totalCount: Int = 0,
    val uncategorizedCount: Int = 0,
    val categoryCounts: Map<Long, Int> = emptyMap(),
    /** Non-null while the "meerdere soorten transacties bij deze rekeninghouder?" dialog is open — see [CategorizationConflict]. */
    val categorizationConflict: CategorizationConflict? = null,
    /** Non-null right after a categorize() actually persists - the screen turns this into its "ook toepassen op de rest?" follow-up, then clears it via [TransactionsViewModel.consumeAppliedCategorization]. */
    val appliedCategorization: AppliedCategorization? = null,
    val transactionDensity: TransactionDensity = TransactionDensity.COMFORTABLE,
    val showCentsEnabled: Boolean = true,
    /** Magnitude in cents (never signed) - "meer dan €50", matching how the amount filter fields read. */
    val minAmountCents: Long? = null,
    val maxAmountCents: Long? = null,
    val dateFrom: LocalDate? = null,
    val dateTo: LocalDate? = null,
    val savedFilters: List<SavedTransactionFilter> = emptyList(),
    /** True while the multi-select "bulk bewerken" mode is active - rows show a checkbox instead of opening detail/quick-categorize on tap. */
    val bulkModeEnabled: Boolean = false,
    val selectedTransactionIds: Set<Long> = emptySet(),
)

@HiltViewModel
class TransactionsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetThresholdNotifier: BudgetThresholdNotifier,
    private val savingsGoalAchievedNotifier: SavingsGoalAchievedNotifier,
    accountRepository: AccountRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val categoryFilter = MutableStateFlow<CategoryFilter>(CategoryFilter.All)
    private val sort = MutableStateFlow(TransactionSort.DATE_DESC)
    private val minAmountCents = MutableStateFlow<Long?>(null)
    private val maxAmountCents = MutableStateFlow<Long?>(null)
    private val dateFrom = MutableStateFlow<LocalDate?>(null)
    private val dateTo = MutableStateFlow<LocalDate?>(null)

    private val bulkModeEnabled = MutableStateFlow(false)
    private val selectedTransactionIds = MutableStateFlow<Set<Long>>(emptySet())

    /** null = alle rekeningen — the default, and the only state a single-account install ever sees. */
    private val selectedAccountId = MutableStateFlow<Long?>(null)

    private val categorizationConflict = MutableStateFlow<CategorizationConflict?>(null)
    private val appliedCategorization = MutableStateFlow<AppliedCategorization?>(null)

    private val accounts = accountRepository.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val transactionsForSelection = selectedAccountId.flatMapLatest { accountId ->
        if (accountId == null) {
            // All accounts: honour the Privé / Gezamenlijk / Zakelijk chips. A single chosen account is always shown as it is.
            combine(transactionRepository.observeAllTransactions(), accounts, appPreferences.accountGroupFilter) { all, accountList, group ->
                com.financio.core.usecase.AccountGroupFilter.apply(all, accountList, group)
            }
        } else {
            transactionRepository.observeTransactions(accountId)
        }
    }

    private data class AmountDateFilter(
        val minAmountCents: Long? = null,
        val maxAmountCents: Long? = null,
        val dateFrom: LocalDate? = null,
        val dateTo: LocalDate? = null,
    )

    // Grouped for the same reason as SettingsViewModel's own "extras" flows: a 6th+ input to
    // combine() needs its much less readable Array<T> vararg overload.
    private val amountDateFilter: Flow<AmountDateFilter> = combine(
        minAmountCents, maxAmountCents, dateFrom, dateTo,
    ) { min, max, from, to -> AmountDateFilter(min, max, from, to) }

    private data class BaseSnapshot(
        val transactions: List<Transaction>,
        val categories: List<Category>,
        val query: String,
        val filter: CategoryFilter,
        val sortOrder: TransactionSort,
    )

    private val baseSnapshot: Flow<BaseSnapshot> = combine(
        transactionsForSelection,
        categoryRepository.observeCategories(),
        searchQuery,
        categoryFilter,
        sort,
    ) { transactions, categories, query, filter, sortOrder -> BaseSnapshot(transactions, categories, query, filter, sortOrder) }

    private val filteredSnapshot: Flow<TransactionsUiState> = baseSnapshot.combine(amountDateFilter) { base, amountDate ->
        val searchMatched = base.transactions.filter { matchesSearch(it, base.query, base.categories.associate { c -> c.id to c.name }) && matchesAmountDate(it, amountDate) }
        val filteredByCategory = searchMatched.filter { matchesCategoryFilter(it, base.filter) }
        val filtered = if (base.sortOrder == TransactionSort.COUNTERPARTY_FREQUENCY_DESC) {
            // Counts within filteredByCategory, not searchMatched or all transactions: picking
            // this sort while filtered to "Niet gecategoriseerd" must rank by how many
            // *uncategorized* transactions share a counterparty, not how many exist overall.
            val countsByCounterparty = filteredByCategory.groupingBy { it.counterpartyName }.eachCount()
            filteredByCategory.sortedWith(
                compareByDescending<Transaction> { countsByCounterparty.getValue(it.counterpartyName) }
                    .thenBy { it.counterpartyName }
                    .thenByDescending { it.date }
                    .thenByDescending { it.id },
            )
        } else {
            filteredByCategory.sortedWith(comparatorFor(base.sortOrder))
        }

        TransactionsUiState(
            transactions = filtered,
            categories = base.categories,
            categoriesById = base.categories.associateBy { it.id },
            searchQuery = base.query,
            categoryFilter = base.filter,
            sort = base.sortOrder,
            hasUnfilteredTransactions = base.transactions.isNotEmpty(),
            safeToSpend = safeToSpendFor(
                base.transactions, accounts.value.size, singleAccountSelected = selectedAccountId.value != null,
                inputs = com.financio.app.usecase.SafeToSpendInputs(
                    appPreferences.dismissedSubscriptionNames.value,
                    appPreferences.dismissedIncomeNames.value,
                    appPreferences.fixedCostOverrides.value,
                    appPreferences.plannedItems.value,
                ),
            ),
            selectedAccountId = selectedAccountId.value,
            totalCount = searchMatched.size,
            uncategorizedCount = searchMatched.count { it.categoryId == null && !it.isTransfer },
            categoryCounts = searchMatched.mapNotNull { it.categoryId }.groupingBy { it }.eachCount(),
            minAmountCents = amountDate.minAmountCents,
            maxAmountCents = amountDate.maxAmountCents,
            dateFrom = amountDate.dateFrom,
            dateTo = amountDate.dateTo,
        )
    }

    val uiState: StateFlow<TransactionsUiState> = combine(
        filteredSnapshot,
        transactionRepository.observeSplitTransactionIds(),
        accounts,
        transactionRepository.observeAllSplits(),
        combine(categorizationConflict, appliedCategorization) { conflict, applied -> conflict to applied },
    ) { snapshot, splitIds, accountList, splitsByTransaction, conflictAndApplied ->
        val (conflict, applied) = conflictAndApplied
        snapshot.copy(
            splitTransactionIds = splitIds,
            accounts = accountList,
            splitsByTransaction = splitsByTransaction,
            categorizationConflict = conflict,
            appliedCategorization = applied,
        )
    }.combine(appPreferences.transactionDensity) { state, density -> state.copy(transactionDensity = density) }
        .combine(appPreferences.showCentsEnabled) { state, showCents -> state.copy(showCentsEnabled = showCents) }
        .combine(appPreferences.savedTransactionFilters) { state, filters -> state.copy(savedFilters = filters) }
        .combine(combine(bulkModeEnabled, selectedTransactionIds) { enabled, ids -> enabled to ids }) { state, (enabled, ids) ->
            state.copy(bulkModeEnabled = enabled, selectedTransactionIds = ids)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState())

    fun selectAccount(accountId: Long?) {
        selectedAccountId.value = accountId
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setCategoryFilter(filter: CategoryFilter) {
        categoryFilter.value = filter
    }

    fun setSort(newSort: TransactionSort) {
        sort.value = newSort
    }

    fun setMinAmountCents(cents: Long?) {
        minAmountCents.value = cents
    }

    fun setMaxAmountCents(cents: Long?) {
        maxAmountCents.value = cents
    }

    fun setDateFrom(date: LocalDate?) {
        dateFrom.value = date
    }

    fun setDateTo(date: LocalDate?) {
        dateTo.value = date
    }

    fun clearFilters() {
        searchQuery.value = ""
        categoryFilter.value = CategoryFilter.All
        minAmountCents.value = null
        maxAmountCents.value = null
        dateFrom.value = null
        dateTo.value = null
    }

    /** "Filter opslaan" — captures the current search/category/amount/date controls under [name]. */
    fun saveCurrentFilterAsNew(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        appPreferences.saveTransactionFilter(
            SavedTransactionFilter(
                id = System.currentTimeMillis(),
                name = trimmed,
                searchQuery = searchQuery.value,
                categoryId = (categoryFilter.value as? CategoryFilter.Specific)?.categoryId,
                uncategorizedOnly = categoryFilter.value == CategoryFilter.Uncategorized,
                minAmountCents = minAmountCents.value,
                maxAmountCents = maxAmountCents.value,
                dateFrom = dateFrom.value?.toString(),
                dateTo = dateTo.value?.toString(),
            ),
        )
    }

    /** Applies a saved filter's controls to the live search/category/amount/date state. */
    fun applySavedFilter(filter: SavedTransactionFilter) {
        searchQuery.value = filter.searchQuery
        // Local val, not filter.categoryId directly in the when-branch: a public val declared in
        // a different module (:core) can't be smart-cast, same cross-module restriction noted in
        // SavingsGoalsViewModel.buildRow's own goal.targetDate comment.
        val categoryId = filter.categoryId
        categoryFilter.value = when {
            filter.uncategorizedOnly -> CategoryFilter.Uncategorized
            categoryId != null -> CategoryFilter.Specific(categoryId)
            else -> CategoryFilter.All
        }
        minAmountCents.value = filter.minAmountCents
        maxAmountCents.value = filter.maxAmountCents
        dateFrom.value = filter.dateFrom?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        dateTo.value = filter.dateTo?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    /** Vandaag's pinned-chip deep link only carries the filter's id (see FinancioNavHost's `filterId` nav arg) — read straight from AppPreferences rather than [uiState], which may not have started collecting yet on a fresh navigation. */
    fun applySavedFilterById(id: Long) {
        appPreferences.savedTransactionFilters.value.firstOrNull { it.id == id }?.let { applySavedFilter(it) }
    }

    fun deleteSavedFilter(id: Long) {
        appPreferences.deleteTransactionFilter(id)
    }

    fun setSavedFilterPinned(id: Long, pinned: Boolean) {
        appPreferences.setTransactionFilterPinned(id, pinned)
    }

    /** "Selecteren" — the bulk-edit mode toggle; leaving it clears any in-progress selection. */
    fun toggleBulkMode() {
        val enabling = !bulkModeEnabled.value
        bulkModeEnabled.value = enabling
        if (!enabling) selectedTransactionIds.value = emptySet()
    }

    /** Selects (or, when everything shown is already selected, clears) every transaction the current filter and search show. */
    fun selectAllVisible() {
        val visible = uiState.value.transactions.map { it.id }.toSet()
        selectedTransactionIds.value = if (selectedTransactionIds.value.containsAll(visible)) emptySet() else visible
    }

    /** Adds every shown transaction from the same counterparties as the ones already selected - "alle Jumbo's". */
    fun selectSameCounterparties() {
        val shown = uiState.value.transactions
        val names = shown.filter { it.id in selectedTransactionIds.value }.map { it.counterpartyName }.toSet()
        if (names.isEmpty()) return
        selectedTransactionIds.value = selectedTransactionIds.value + shown.filter { it.counterpartyName in names }.map { it.id }
    }

    /** Marks every selected transaction as a transfer between own accounts (or back to normal). */
    fun bulkSetTransfer(isTransfer: Boolean) {
        val ids = selectedTransactionIds.value
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { transactionRepository.setTransfer(it, isTransfer) }
            selectedTransactionIds.value = emptySet()
            bulkModeEnabled.value = false
        }
    }

    fun toggleTransactionSelected(transactionId: Long) {
        val current = selectedTransactionIds.value
        selectedTransactionIds.value = if (transactionId in current) current - transactionId else current + transactionId
    }

    /**
     * Bulk "Categorie toewijzen" — applies [categoryId] directly to every selected transaction,
     * without [categorize]'s counterparty-conflict pause or auto-learned rule: selecting several
     * transactions by hand is already a deliberate, explicit choice, not a "remember this
     * merchant for next time" signal the way tapping one row is.
     */
    fun bulkCategorize(categoryId: Long) {
        val ids = selectedTransactionIds.value
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
            val previousCategoryNet = savingsGoalAchievedNotifier.currentCategoryNet(categoryId)
            ids.forEach { transactionRepository.updateCategory(it, categoryId) }
            budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
            savingsGoalAchievedNotifier.checkAndNotify(categoryId, previousCategoryNet)
            selectedTransactionIds.value = emptySet()
            bulkModeEnabled.value = false
        }
    }

    /**
     * Same "remember the choice as a rule" behavior as the import screen's manual categorization —
     * unless [transaction]'s counterparty already has transactions in a *different* category
     * elsewhere, in which case this pauses and opens [CategorizationConflict] instead of blindly
     * learning a whole-counterparty rule that would wrongly capture that other, differently
     * categorized series too (the Belastingdienst can mean both motorrijtuigenbelasting and
     * kinderopvangtoeslag).
     */
    fun categorize(transaction: Transaction, categoryId: Long) {
        viewModelScope.launch {
            val allTransactions = transactionRepository.observeAllTransactions().first()
            val existingCategoryId = CounterpartyConflict.existingDifferentCategory(allTransactions, transaction.counterpartyName, categoryId)
            if (existingCategoryId != null) {
                val existingCategoryName = categoryRepository.observeCategories().first().firstOrNull { it.id == existingCategoryId }?.name
                categorizationConflict.value = CategorizationConflict(transaction, categoryId, existingCategoryName, allTransactions)
                return@launch
            }
            applyCategorize(transaction, categoryId)
        }
    }

    private suspend fun applyCategorize(transaction: Transaction, categoryId: Long) {
        val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
        val previousCategoryNet = savingsGoalAchievedNotifier.currentCategoryNet(categoryId)
        transactionRepository.updateCategory(transaction.id, categoryId)
        categoryRepository.addRule(LearnedRule.from(categoryId, transaction.counterpartyName))
        budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
        savingsGoalAchievedNotifier.checkAndNotify(categoryId, previousCategoryNet)
        appliedCategorization.value = AppliedCategorization(transaction, categoryId)
    }

    /** "Voor alle transacties van deze rekeninghouder" - the conflict dialog's blanket option, same effect [categorize] always had before this conflict check existed. */
    fun resolveConflictForAll() {
        val conflict = categorizationConflict.value ?: return
        viewModelScope.launch {
            applyCategorize(conflict.transaction, conflict.categoryId)
            categorizationConflict.value = null
        }
    }

    /** "Alleen transacties met dit woord" - scopes the learned rule to [keyword] instead of the bare counterparty name, so it doesn't also capture the counterparty's other, differently-categorized transactions. Never sets [appliedCategorization]: bulk-applying to every same-counterparty transaction afterward would defeat the whole point of scoping this down. */
    fun resolveConflictWithKeyword(keyword: String) {
        val conflict = categorizationConflict.value ?: return
        val trimmed = keyword.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(conflict.categoryId)
            transactionRepository.updateCategory(conflict.transaction.id, conflict.categoryId)
            categoryRepository.addRule(LearnedRule.from(conflict.categoryId, trimmed))
            budgetThresholdNotifier.checkAndNotify(conflict.categoryId, previousSpent)
            categorizationConflict.value = null
        }
    }

    fun cancelConflict() {
        categorizationConflict.value = null
    }

    fun consumeAppliedCategorization() {
        appliedCategorization.value = null
    }

    /** Live "how many would this word actually catch" count for the conflict dialog's keyword field - see [CounterpartyConflict.matchingKeywordCount]. */
    fun previewConflictKeywordCount(keyword: String): Int {
        val conflict = categorizationConflict.value ?: return 0
        return CounterpartyConflict.matchingKeywordCount(conflict.allTransactionsSnapshot, conflict.transaction.counterpartyName, keyword)
    }

    /**
     * Applies [categoryId] to every other already-persisted transaction from [counterpartyName] on
     * [accountId] too — the follow-up prompt after [categorize] offers this so fixing one Albert
     * Heijn line doesn't mean fixing all of them one at a time. No separate rule needed:
     * [categorize] already added one, which is what made this category the "one" in the first
     * place. Scoped to the transaction's own account (not "all accounts"): the same counterparty
     * name on a different account is a coincidence, not necessarily the same real-world merchant
     * relationship — a shared rule (added by [categorize]) already covers that case anyway.
     */
    fun applyCategoryToCounterparty(accountId: Long, counterpartyName: String, categoryId: Long) {
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
            transactionRepository.updateCategoryForCounterparty(accountId, counterpartyName, categoryId)
            budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
        }
    }

    /** The splits currently stored for one transaction — empty for a transaction that isn't split. */
    fun observeSplits(transactionId: Long): Flow<List<TransactionSplit>> =
        transactionRepository.observeSplits(transactionId)

    /**
     * Replaces a transaction's splits entirely; an empty [splits] un-splits it back to
     * [fallbackCategoryId]. [SplitValidation] is enforced by the caller (the dialog disables
     * saving until valid) — this just persists whatever it's handed.
     */
    fun saveSplits(transactionId: Long, splits: List<TransactionSplit>, fallbackCategoryId: Long?) {
        viewModelScope.launch {
            transactionRepository.setSplits(transactionId, splits, fallbackCategoryId)
        }
    }

    /**
     * Searches counterparty, description, tag, note, category name and amount. An amount is typed
     * the Dutch way ("12,50", "€ 12.5", "-12,50") and matches by magnitude: with a decimal
     * separator it matches amounts that start with what was typed, without one it matches the whole
     * euros ("50" finds 50,00 and 50,95, not 150,00).
     */
    private fun matchesSearch(transaction: Transaction, query: String, categoryNames: Map<Long, String>): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (transaction.counterpartyName.contains(q, ignoreCase = true) ||
            transaction.description.contains(q, ignoreCase = true) ||
            (transaction.tag?.contains(q, ignoreCase = true) ?: false) ||
            (transaction.note?.contains(q, ignoreCase = true) ?: false) ||
            (transaction.categoryId?.let { categoryNames[it] }?.contains(q, ignoreCase = true) ?: false)
        ) return true
        return matchesAmount(transaction, q)
    }

    private fun matchesAmount(transaction: Transaction, query: String): Boolean {
        val typed = query.removePrefix("€").removePrefix("-").replace(" ", "").replace("€", "")
        if (typed.isEmpty() || !typed.all { it.isDigit() || it == ',' || it == '.' }) return false
        val cents = kotlin.math.abs(transaction.amount.cents)
        val euros = (cents / 100).toString()
        val centsPart = (cents % 100).toString().padStart(2, '0')
        val normalized = typed.replace('.', ',')
        if (normalized.count { it == ',' } > 1) return false
        return if (',' in normalized) "$euros,$centsPart".startsWith(normalized) else euros == normalized
    }

    private fun matchesCategoryFilter(transaction: Transaction, filter: CategoryFilter): Boolean = when (filter) {
        CategoryFilter.All -> true
        CategoryFilter.Uncategorized -> transaction.categoryId == null && !transaction.isTransfer
        is CategoryFilter.Specific -> transaction.categoryId == filter.categoryId
    }

    /** Amounts compare by magnitude ("meer dan €50" reads the same for income and expenses); dates compare inclusively on both ends. */
    private fun matchesAmountDate(transaction: Transaction, filter: AmountDateFilter): Boolean {
        val magnitude = kotlin.math.abs(transaction.amount.cents)
        if (filter.minAmountCents != null && magnitude < filter.minAmountCents) return false
        if (filter.maxAmountCents != null && magnitude > filter.maxAmountCents) return false
        if (filter.dateFrom != null && transaction.date.isBefore(filter.dateFrom)) return false
        if (filter.dateTo != null && transaction.date.isAfter(filter.dateTo)) return false
        return true
    }

    private fun comparatorFor(sortOrder: TransactionSort): Comparator<Transaction> = when (sortOrder) {
        // date then id as a tiebreaker, matching TransactionDao's own "date DESC, id DESC" order.
        TransactionSort.DATE_DESC -> compareByDescending<Transaction> { it.date }.thenByDescending { it.id }
        TransactionSort.DATE_ASC -> compareBy<Transaction> { it.date }.thenBy { it.id }
        TransactionSort.AMOUNT_DESC -> compareByDescending { it.amount.cents }
        TransactionSort.AMOUNT_ASC -> compareBy { it.amount.cents }
        // Never actually reached: filteredSnapshot branches around this sort order before calling
        // comparatorFor, since ranking by counterparty frequency needs counts computed over the
        // filtered list itself, not a comparator that only ever sees two transactions at a time.
        TransactionSort.COUNTERPARTY_FREQUENCY_DESC -> error("COUNTERPARTY_FREQUENCY_DESC is handled directly in filteredSnapshot")
    }
}
