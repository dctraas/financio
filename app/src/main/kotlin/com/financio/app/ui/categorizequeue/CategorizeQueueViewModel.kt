package com.financio.app.ui.categorizequeue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.notifications.BudgetThresholdNotifier
import com.financio.core.categorize.CategorySuggester
import com.financio.core.categorize.CategorySuggestion
import com.financio.core.categorize.CounterpartyConflict
import com.financio.core.categorize.LearnedRule
import com.financio.core.model.Category
import com.financio.core.model.Transaction
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.UncategorizedGroup
import com.financio.core.usecase.groupForReview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The last choice, so "Ongedaan maken" can reverse exactly that one and nothing else. */
sealed interface QueueAction {
    /** [ruleIds] are the learned rules this choice added, if any - removed again on undo. */
    data class Assigned(val transactionIds: List<Long>, val categoryId: Long, val ruleIds: List<Long>) : QueueAction
    data class Skipped(val counterpartyName: String) : QueueAction
}

/**
 * [allGroups]/[categorizedTransactionsSnapshot] are frozen once at [CategorizeQueueViewModel]
 * construction, same as [com.financio.app.ui.importing.ImportUiState.Ready] freezes its own
 * `preview` for the duration of one categorize session - a queue that kept reshuffling live as
 * transactions changed underneath the player would undermine the whole "groep X van Y, net zolang
 * tot je klaar bent" framing this screen exists for.
 *
 * A group can be resolved in several steps (some transactions to Kind, the rest to Overig), so
 * progress is tracked per transaction ([assignedIds]) and per skipped counterparty.
 */
data class CategorizeQueueUiState(
    val loaded: Boolean = false,
    val allGroups: List<UncategorizedGroup> = emptyList(),
    val categorizedTransactionsSnapshot: List<Transaction> = emptyList(),
    val categories: List<Category> = emptyList(),
    val assignedIds: Set<Long> = emptySet(),
    val skippedNames: Set<String> = emptySet(),
    val lastAction: QueueAction? = null,
) {
    val totalGroups: Int get() = allGroups.size

    /** Groups still to do, each cut down to its transactions that have no category yet this session. */
    val remainingGroups: List<UncategorizedGroup>
        get() = allGroups.mapNotNull { group ->
            if (group.counterpartyName in skippedNames) return@mapNotNull null
            val pending = group.transactions.filter { it.id !in assignedIds }
            if (pending.isEmpty()) null else UncategorizedGroup(group.counterpartyName, pending)
        }
    val doneCount: Int get() = totalGroups - remainingGroups.size
    val skippedCount: Int get() = skippedNames.size
    val categorizedCount: Int get() = (doneCount - skippedCount).coerceAtLeast(0)
}

/**
 * The "spelletje" version of categorizing the already-imported backlog (Transacties' "Zonder
 * categorie" filter, or Vandaag's "Nu doen" tile) — the same one-group-at-a-time swipe/suggest/
 * confirm mechanic as the import flow's own categorize screen (see
 * [com.financio.app.ui.common.CategorizeCard]), but acting directly on already-persisted
 * transactions instead of staging choices for one big confirm() at the end, since these
 * transactions already exist in the database.
 */
@HiltViewModel
class CategorizeQueueViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetThresholdNotifier: BudgetThresholdNotifier,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CategorizeQueueUiState())
    val uiState: StateFlow<CategorizeQueueUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val transactions = transactionRepository.observeSpendingTransactions().first()
            val categories = categoryRepository.observeCategories().first()
            _uiState.value = CategorizeQueueUiState(
                loaded = true,
                allGroups = transactions.filter { it.categoryId == null }.groupForReview(),
                categorizedTransactionsSnapshot = transactions.filter { it.categoryId != null },
                categories = categories,
            )
        }
    }

    /** Live "waar hoort dit bij" ranking for [counterpartyName] - pure computation over the frozen snapshot, called straight from Compose per card. */
    fun suggestCategories(counterpartyName: String): List<CategorySuggestion> =
        CategorySuggester.rank(_uiState.value.categorizedTransactionsSnapshot, counterpartyName, _uiState.value.categories)

    /**
     * Persists [categoryId] to every transaction in [group] - always, since the player explicitly
     * reviewed exactly this batch. A whole-counterparty rule is only learned when [learnRule] is
     * on AND this counterparty doesn't already mean something else elsewhere (see
     * [CounterpartyConflict]) - unlike Transacties' own [com.financio.app.ui.transactions.TransactionsViewModel.categorize],
     * a conflict here doesn't pause the game with a dialog, it just quietly skips learning a rule
     * that would wrongly capture the other, differently-categorized series too; the categorization
     * the player chose for this reviewed batch still goes through either way.
     */
    fun assign(group: UncategorizedGroup, categoryId: Long, learnRule: Boolean) = assignGroups(listOf(group), categoryId, learnRule)

    /** Merged cards: several counterparties get the same category in one step, undone together. */
    fun assignGroups(groups: List<UncategorizedGroup>, categoryId: Long, learnRule: Boolean) {
        viewModelScope.launch {
            val allTransactions = transactionRepository.observeAllTransactions().first()
            val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
            val ruleIds = mutableListOf<Long>()
            for (group in groups) {
                val conflict = CounterpartyConflict.existingDifferentCategory(allTransactions, group.counterpartyName, categoryId)
                group.transactions.forEach { transaction -> transactionRepository.updateCategory(transaction.id, categoryId) }
                if (learnRule && conflict == null) {
                    val before = categoryRepository.observeRules().first().map { it.id }.toSet()
                    categoryRepository.addRule(LearnedRule.from(categoryId, group.counterpartyName))
                    categoryRepository.observeRules().first().firstOrNull { it.id !in before }?.let { ruleIds += it.id }
                }
            }
            budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
            val ids = groups.flatMap { g -> g.transactions.map { it.id } }
            val current = _uiState.value
            _uiState.value = current.copy(
                assignedIds = current.assignedIds + ids,
                lastAction = QueueAction.Assigned(ids, categoryId, ruleIds),
            )
        }
    }

    /** One single transaction gets its own category - never a counterparty rule, since the same counterparty goes elsewhere too. */
    fun assignTransaction(transaction: Transaction, categoryId: Long) {
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
            transactionRepository.updateCategory(transaction.id, categoryId)
            budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
            val current = _uiState.value
            _uiState.value = current.copy(
                assignedIds = current.assignedIds + transaction.id,
                lastAction = QueueAction.Assigned(listOf(transaction.id), categoryId, emptyList()),
            )
        }
    }

    /** Creates (or reuses, on a case-insensitive name match) a category mid-game and hands back its id. */
    fun createCategory(name: String, colorHex: String, onCreated: (Long) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val existing = _uiState.value.categories.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            if (existing != null) {
                onCreated(existing.id)
                return@launch
            }
            val id = categoryRepository.addCategory(trimmed, colorHex)
            val created = categoryRepository.observeCategories().first().firstOrNull { it.id == id }
            if (created != null) _uiState.value = _uiState.value.copy(categories = _uiState.value.categories + created)
            onCreated(id)
        }
    }

    /** Moves the queue past this group without categorizing it - it stays uncategorized and will show up again next time the queue is opened, same as the import flow's own skip. */
    fun skip(group: UncategorizedGroup) {
        val current = _uiState.value
        _uiState.value = current.copy(
            skippedNames = current.skippedNames + group.counterpartyName,
            lastAction = QueueAction.Skipped(group.counterpartyName),
        )
    }

    /** Reverses just the last choice; the counterparty it was about comes back as the next card. */
    fun undoLast() {
        val action = _uiState.value.lastAction ?: return
        viewModelScope.launch {
            when (action) {
                is QueueAction.Assigned -> {
                    action.transactionIds.forEach { transactionRepository.clearCategory(it) }
                    action.ruleIds.forEach { categoryRepository.deleteRule(it) }
                    val current = _uiState.value
                    _uiState.value = current.copy(assignedIds = current.assignedIds - action.transactionIds.toSet(), lastAction = null)
                }
                is QueueAction.Skipped -> {
                    val current = _uiState.value
                    _uiState.value = current.copy(skippedNames = current.skippedNames - action.counterpartyName, lastAction = null)
                }
            }
        }
    }
}
