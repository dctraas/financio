package com.financio.app.ui.transactions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.notifications.BudgetThresholdNotifier
import com.financio.core.categorize.CounterpartyConflict
import com.financio.core.categorize.LearnedRule
import com.financio.core.categorize.RuleMatcher
import com.financio.core.model.Category
import com.financio.core.model.CategoryRule
import com.financio.core.model.Money
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.RuleTester
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The other half of a transfer between own accounts ("af" here, "bij" there) - see [com.financio.core.usecase.OwnAccountTransfers.pairMarked]. */
data class TransferPartner(val transactionId: Long, val accountName: String, val date: java.time.LocalDate, val amount: com.financio.core.model.Money)

data class TransactionDetailUiState(
    val loaded: Boolean = false,
    /** Null only while [loaded] is still false, or if the transaction was deleted from under this screen. */
    val transaction: Transaction? = null,
    val accountName: String? = null,
    val transferPartner: TransferPartner? = null,
    val categoryName: String? = null,
    val categories: List<Category> = emptyList(),
    val splits: List<Pair<Category?, Money>> = emptyList(),
    /** Same splits as [splits], unresolved - what [SplitDialog] needs to seed its editable rows. */
    val rawSplits: List<TransactionSplit> = emptyList(),
    val matchingRule: CategoryRule? = null,
    /** How many transactions [matchingRule] actually wins for (the first rule, by priority, that matches each one) - "Geldt voor 47 transacties" on the detail screen's rule card. */
    val matchingRuleTransactionCount: Int = 0,
    /** Other transactions sharing this one's account + counterparty — same "ook toepassen op de rest?" trigger count Transacties uses, so the follow-up prompt fires here too, not just from a long-press in the list. */
    val otherTransactionsWithSameCounterparty: Int = 0,
    /** The transaction right after this one in Transacties' own default order (date desc, id desc) - "Volgende transactie" walks the ledger the same way the list does, so it's predictable. Null once this is the last one. */
    val nextTransactionId: Long? = null,
    /** Non-null while the "meerdere soorten transacties bij deze rekeninghouder?" dialog is open — see [CategorizationConflict]. */
    val categorizationConflict: CategorizationConflict? = null,
    /** Non-null right after setCategory() actually persists - the screen turns this into its "ook toepassen op de rest?" follow-up, then clears it via [TransactionDetailViewModel.consumeAppliedCategorization]. */
    val appliedCategorization: AppliedCategorization? = null,
    /** The people on the shared accounts - empty until the user adds some under Huishouden. */
    val householdMembers: List<String> = emptyList(),
    /** True for a debit on a gezamenlijke rekening - the only place "Betaald door" makes sense. */
    val canAssignPerson: Boolean = false,
    /** Who is set to always pay for this counterparty ("Altijd Dennis voor Albert Heijn"), if anyone. */
    val personRule: String? = null,
)

/**
 * Backs the new transaction detail screen (R3): everything a tap on a transaction row now opens,
 * instead of the category picker (that moved to a long-press — see TransactionsScreen).
 */
@HiltViewModel
class TransactionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetThresholdNotifier: BudgetThresholdNotifier,
    private val accountRepository: AccountRepository,
    private val appPreferences: com.financio.app.data.local.AppPreferences,
) : ViewModel() {

    private val transactionId: Long = checkNotNull(savedStateHandle["transactionId"])

    private val categorizationConflict = MutableStateFlow<CategorizationConflict?>(null)
    private val appliedCategorization = MutableStateFlow<AppliedCategorization?>(null)

    val uiState: StateFlow<TransactionDetailUiState> = combine(
        transactionRepository.observeAllTransactions(),
        categoryRepository.observeCategories(),
        categoryRepository.observeRules(),
        accountRepository.observeAccounts(),
        combine(
            transactionRepository.observeSplits(transactionId),
            categorizationConflict,
            appliedCategorization,
            appPreferences.householdMembers,
            appPreferences.householdPersonRules,
        ) { splits, conflict, applied, members, personRules ->
            DetailExtras(splits, conflict, applied, members, personRules)
        },
    ) { transactions, categories, rules, accounts, extra ->
        val (splits, conflict, applied, members, personRules) = extra
        val transaction = transactions.firstOrNull { it.id == transactionId }
        val categoriesById = categories.associateBy { it.id }
        val otherWithSameCounterparty = transaction?.let { t ->
            transactions.count { it.accountId == t.accountId && it.counterpartyName == t.counterpartyName && it.id != t.id }
        } ?: 0
        // observeAllTransactions() is already ordered date DESC, id DESC (see TransactionDao) -
        // the same order Transacties' own default sort shows, so "Volgende transactie" walks the
        // ledger exactly the way the list the user came from does.
        val nextTransactionId = transactions.indexOfFirst { it.id == transactionId }
            .takeIf { it in 0 until transactions.lastIndex }
            ?.let { index -> transactions[index + 1].id }
        val matchingRule = transaction?.let { RuleMatcher(rules).matchingRule(it) }
        val matchingRuleTransactionCount = matchingRule?.let { rule ->
            val matcher = RuleMatcher(rules)
            transactions.count { matcher.matchingRule(it)?.id == rule.id }
        } ?: 0
        val transferPartner = if (transaction?.isTransfer == true) {
            val (pairs, _) = com.financio.core.usecase.OwnAccountTransfers.pairMarked(transactions.filter { it.isTransfer })
            pairs.firstOrNull { it.outgoing.id == transaction.id || it.incoming.id == transaction.id }?.let { pair ->
                val other = if (pair.outgoing.id == transaction.id) pair.incoming else pair.outgoing
                TransferPartner(other.id, accounts.firstOrNull { it.id == other.accountId }?.name ?: "andere rekening", other.date, other.amount)
            }
        } else null
        TransactionDetailUiState(
            loaded = true,
            transaction = transaction,
            accountName = transaction?.let { t -> accounts.firstOrNull { it.id == t.accountId }?.name },
            transferPartner = transferPartner,
            categoryName = transaction?.categoryId?.let { categoriesById[it]?.name },
            categories = categories,
            splits = splits.map { split -> categoriesById[split.categoryId] to split.amount },
            rawSplits = splits,
            categorizationConflict = conflict,
            appliedCategorization = applied,
            matchingRule = matchingRule,
            matchingRuleTransactionCount = matchingRuleTransactionCount,
            otherTransactionsWithSameCounterparty = otherWithSameCounterparty,
            nextTransactionId = nextTransactionId,
            householdMembers = members,
            canAssignPerson = transaction != null && !transaction.isTransfer && transaction.amount.cents < 0 &&
                accounts.firstOrNull { it.id == transaction.accountId }?.group == com.financio.core.model.AccountGroup.GEZAMENLIJK,
            personRule = transaction?.let { personRules[it.counterpartyName.trim().lowercase()] },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionDetailUiState())

    private data class DetailExtras(
        val splits: List<TransactionSplit>,
        val conflict: CategorizationConflict?,
        val applied: AppliedCategorization?,
        val members: List<String>,
        val personRules: Map<String, String>,
    )

    /** "Betaald door" on a shared account. */
    fun setPerson(person: String) {
        viewModelScope.launch { transactionRepository.setPerson(transactionId, person) }
    }

    /**
     * "Altijd [person] voor deze tegenpartij": remembers it for future transactions (applied when Huishouden
     * opens) and names every other not-yet-assigned debit of this counterparty on the shared accounts now.
     */
    fun alwaysPersonForCounterparty(person: String) {
        val transaction = uiState.value.transaction ?: return
        viewModelScope.launch {
            appPreferences.setHouseholdPersonRule(transaction.counterpartyName, person)
            val sharedIds = accountRepository.observeAccounts().first()
                .filter { it.group == com.financio.core.model.AccountGroup.GEZAMENLIJK }.map { it.id }.toSet()
            transactionRepository.observeAllTransactions().first()
                .filter { it.accountId in sharedIds && !it.isTransfer && it.person == null && it.counterpartyName.trim().equals(transaction.counterpartyName.trim(), ignoreCase = true) }
                .forEach { transactionRepository.setPerson(it.id, person) }
            transactionRepository.setPerson(transaction.id, person)
        }
    }

    fun clearPersonRule() {
        val transaction = uiState.value.transaction ?: return
        appPreferences.setHouseholdPersonRule(transaction.counterpartyName, null)
    }

    /**
     * Same "remember the choice as a rule" behavior as Transacties' own categorize() - this
     * screen's quick category dropdown shouldn't behave differently just because it's reached via
     * a tap instead of a long-press. Also shares that same conflict check: a counterparty with
     * transactions already in a *different* category elsewhere pauses on [CategorizationConflict]
     * instead of blindly learning a whole-counterparty rule.
     */
    fun setCategory(categoryId: Long) {
        val transaction = uiState.value.transaction ?: return
        viewModelScope.launch {
            val allTransactions = transactionRepository.observeAllTransactions().first()
            val existingCategoryId = CounterpartyConflict.existingDifferentCategory(allTransactions, transaction.counterpartyName, categoryId)
            if (existingCategoryId != null) {
                val existingCategoryName = categoryRepository.observeCategories().first().firstOrNull { it.id == existingCategoryId }?.name
                categorizationConflict.value = CategorizationConflict(transaction, categoryId, existingCategoryName, allTransactions)
                return@launch
            }
            applySetCategory(transaction, categoryId)
        }
    }

    private suspend fun applySetCategory(transaction: Transaction, categoryId: Long) {
        val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
        transactionRepository.updateCategory(transactionId, categoryId)
        val learned = LearnedRule.from(categoryId, transaction.counterpartyName)
        categoryRepository.addRule(learned)
        budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
        // "Regel testen op historie" for the rule just learned: which other transactions it would really move.
        val preview = RuleTester.test(
            draft = learned,
            existingRules = categoryRepository.observeRules().first(),
            transactions = transactionRepository.observeAllTransactions().first().filter { it.id != transaction.id && !it.isTransfer },
            splitTransactionIds = transactionRepository.observeSplitTransactionIds().first(),
        )
        appliedCategorization.value = AppliedCategorization(transaction, categoryId, preview)
    }

    /** Applies the learned rule to exactly the transactions the preview listed - and nothing else. */
    fun applyRuleChanges(transactionIds: List<Long>, categoryId: Long) {
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
            transactionIds.forEach { transactionRepository.updateCategory(it, categoryId) }
            budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
        }
    }

    fun resolveConflictForAll() {
        val conflict = categorizationConflict.value ?: return
        viewModelScope.launch {
            applySetCategory(conflict.transaction, conflict.categoryId)
            categorizationConflict.value = null
        }
    }

    /** Scopes the learned rule to [keyword] instead of the bare counterparty name - see TransactionsViewModel's identical method for the full rationale. */
    fun resolveConflictWithKeyword(keyword: String) {
        val conflict = categorizationConflict.value ?: return
        val trimmed = keyword.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(conflict.categoryId)
            transactionRepository.updateCategory(transactionId, conflict.categoryId)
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

    fun previewConflictKeywordCount(keyword: String): Int {
        val conflict = categorizationConflict.value ?: return 0
        return CounterpartyConflict.matchingKeywordCount(conflict.allTransactionsSnapshot, conflict.transaction.counterpartyName, keyword)
    }

    /** The "ook toepassen op de rest?" follow-up's confirm action — see [otherTransactionsWithSameCounterparty]. */
    fun applyCategoryToCounterparty(categoryId: Long) {
        val transaction = uiState.value.transaction ?: return
        viewModelScope.launch {
            val previousSpent = budgetThresholdNotifier.currentSpent(categoryId)
            transactionRepository.updateCategoryForCounterparty(transaction.accountId, transaction.counterpartyName, categoryId)
            budgetThresholdNotifier.checkAndNotify(categoryId, previousSpent)
        }
    }

    /** "Dit is een overboeking" for this one transaction - it loses its category and no longer counts as spending or income. */
    fun setTransfer(isTransfer: Boolean) {
        viewModelScope.launch { transactionRepository.setTransfer(transactionId, isTransfer) }
    }

    /** The same for every transaction of this counterparty, now and (via [com.financio.app.data.local.AppPreferences.transferCounterparties]) in future imports. */
    fun setTransferForCounterparty(isTransfer: Boolean) {
        val name = uiState.value.transaction?.counterpartyName ?: return
        viewModelScope.launch {
            transactionRepository.setTransferForCounterparty(name, isTransfer)
            appPreferences.setCounterpartyIsTransfer(name, isTransfer)
        }
    }

    fun setNote(note: String?) {
        viewModelScope.launch { transactionRepository.setNote(transactionId, note?.ifBlank { null }) }
    }

    /** Fire-and-forget, same as every other mutation here — the screen navigates back immediately rather than awaiting completion. */
    fun deleteTransaction() {
        viewModelScope.launch { transactionRepository.deleteTransaction(transactionId) }
    }

    /** Replaces this transaction's splits entirely; an empty [splits] un-splits it back to [fallbackCategoryId]. */
    fun saveSplits(splits: List<TransactionSplit>, fallbackCategoryId: Long?) {
        viewModelScope.launch { transactionRepository.setSplits(transactionId, splits, fallbackCategoryId) }
    }
}
