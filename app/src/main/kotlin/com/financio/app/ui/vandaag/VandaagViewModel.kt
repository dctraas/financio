package com.financio.app.ui.vandaag

import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.app.data.local.WeekStartDay
import com.financio.app.usecase.SafeToSpendInputs
import com.financio.app.usecase.safeToSpendFor
import com.financio.app.ui.common.observeRolledUpSpent
import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.model.SavedTransactionFilter
import com.financio.core.model.Transaction
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.BudgetRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.BalanceForecastCalculator
import com.financio.core.usecase.DetectedSubscription
import com.financio.core.usecase.RecurringIncomeDetector
import com.financio.core.usecase.SafeToSpendCalculator
import com.financio.core.usecase.FixedCosts
import com.financio.core.usecase.OwnAccountTransfers
import com.financio.core.usecase.PairConfidence
import com.financio.core.usecase.SubscriptionDetector
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/** Een budget dat aandacht vraagt (>= 80% gebruikt) - Vandaag's "Let op"-lijst. */
data class BudgetAttention(val categoryName: String, val spentCents: Long, val limitCents: Long) {
    val percent: Int get() = if (limitCents > 0) (spentCents * 100 / limitCents).toInt() else 0
}

/** [timesAverage] is how many times the counterparty's usual (average) charge this one is. */
/** A [com.financio.core.usecase.ChargeAlerts] hit for the Vandaag card. */
data class ChargeAlertItem(val alert: com.financio.core.usecase.ChargeAlerts.Alert)

data class UnusualItem(val transaction: Transaction, val averageCents: Long, val timesAverage: Double)

data class VandaagUiState(
    val loaded: Boolean = false,
    val safeToSpend: SafeToSpendCalculator.Result? = null,
    /** Null when there's no balance to project from (no data yet, or more than one account — see [safeToSpendFor]'s own reasoning). */
    val forecast: BalanceForecastCalculator.Result? = null,
    val uncategorizedCount: Int = 0,
    /** Distinct counterparties among the uncategorized transactions — the redesign's task card shows this as "9 groepen", matching how the categorize flow itself groups them. */
    val uncategorizedGroupCount: Int = 0,
    val subscriptionCount: Int = 0,
    val subscriptionMonthlyTotal: Money = Money.ZERO,
    val nextSubscription: DetectedSubscription? = null,
    val thisWeekTransactions: List<Transaction> = emptyList(),
    val categoriesById: Map<Long, Category> = emptyMap(),
    val mostRecentTransactionDate: LocalDate? = null,
    /** True once the most recent transaction is over a week old — Vandaag turns the freshness caption into a tappable import reminder then. */
    val dataIsStale: Boolean = false,
    /** "Centen tonen" - see [AppPreferences.showCentsEnabled]. */
    val showCentsEnabled: Boolean = true,
    /** Transacties' saved filters pinned here — see [AppPreferences.savedTransactionFilters]'s own `pinnedOnVandaag` field. */
    val pinnedFilters: List<SavedTransactionFilter> = emptyList(),
    /** Laatst bekende saldo (None bij meerdere rekeningen of zonder saldokolom). */
    val balance: Money? = null,
    /** Bestedingen per dag van de huidige week (index 0 = eerste dag van de week), in centen. */
    val weekDailySpend: List<Long> = emptyList(),
    val weekTotalCents: Long = 0,
    val previousWeekTotalCents: Long = 0,
    val upcomingSubscriptions: List<DetectedSubscription> = emptyList(),
    val attentionBudgets: List<BudgetAttention> = emptyList(),
    /** Categories clearly above their usual level this month, each with the reason Inzicht shows (see [SpendingSpikeAnalyzer]). */
    /** Recent debits far above what that counterparty normally charges - shown at the very top until dismissed with "Klopt". */
    val unusualTransactions: List<UnusualItem> = emptyList(),
    val chargeAlerts: List<ChargeAlertItem> = emptyList(),
    val categorySpikes: List<com.financio.core.usecase.CategorySpike> = emptyList(),
    /** Money on the user's own accounts that could cover vaste lasten (privé/gezamenlijk, counted in Samen); null when no balance is known. */
    val bufferAvailable: Money? = null,
    val fixedCostsPerMonth: Money = Money.ZERO,
    val emergencyBuffer: com.financio.core.usecase.EmergencyBuffer.Status? = null,
    /** After an import: transfers between your own accounts waiting for a tap - null when there are none. */
    val transferSuggestions: TransferSuggestionSummary? = null,
)

/** [sureCount] = the bank names your own account or both halves match on IBAN; [unsureCount] = a plausible but unconfirmed pair, for the Overboekingen screen. */
data class TransferSuggestionSummary(
    val sureCount: Int,
    val unsureCount: Int,
    val sureTransactionIds: List<Long>,
    val allTransactionIds: List<Long>,
)

/**
 * "The answer, not the data" — every number here is derived from data another screen already
 * computes from (SafeToSpendCalculator, SubscriptionDetector, BalanceForecastCalculator), just
 * rearranged around "how am I doing" instead of around a table.
 */
@HiltViewModel
class VandaagViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    accountRepository: AccountRepository,
    categoryRepository: CategoryRepository,
    budgetRepository: BudgetRepository,
    private val appPreferences: AppPreferences,
    private val autoBackupManager: com.financio.app.backup.AutoBackupManager,
) : ViewModel() {

    private val _restoreOffer = MutableStateFlow<java.time.LocalDate?>(null)
    /** Date of a back-up snapshot that can be restored; only set on an install without data. */
    val restoreOffer: StateFlow<java.time.LocalDate?> = _restoreOffer.asStateFlow()
    private val _restoreResult = MutableStateFlow<com.financio.app.backup.ImportResult?>(null)
    val restoreResult: StateFlow<com.financio.app.backup.ImportResult?> = _restoreResult.asStateFlow()

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val date = autoBackupManager.snapshotDate()
            if (date != null && !autoBackupManager.hasOwnData()) _restoreOffer.value = date
        }
    }

    fun restoreSnapshot() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _restoreResult.value = autoBackupManager.restoreSnapshot()
            _restoreOffer.value = null
        }
    }

    fun dismissRestoreResult() { _restoreResult.value = null }

    private val attentionBudgets: Flow<List<BudgetAttention>> = combine(
        categoryRepository.observeCategories(),
        budgetRepository.observeBudgets(YearMonth.now()),
    ) { categories, budgets -> categories to budgets }.flatMapLatest { (categories, budgets) ->
        if (budgets.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(
                budgets.map { budget ->
                    transactionRepository.observeRolledUpSpent(budget.categoryId, YearMonth.now(), categories).map { spent ->
                        BudgetAttention(
                            categoryName = categories.firstOrNull { it.id == budget.categoryId }?.name ?: "Onbekend",
                            spentCents = kotlin.math.abs(spent.cents),
                            limitCents = kotlin.math.abs(budget.limit.cents),
                        )
                    }
                },
            ) { items -> items.filter { it.limitCents > 0 && it.percent >= 80 }.sortedByDescending { it.percent }.take(2) }
        }
    }

    /** Everything from preferences that buildState needs, so a change there (a removed vaste last, a new amount) recomputes Vandaag too. */
    private data class VandaagPrefs(
        val weekStartDay: WeekStartDay,
        val showCents: Boolean,
        val confirmedSubscriptions: Set<String>,
        val dismissedSubscriptions: Set<String>,
        val fixedCostOverrides: Map<String, Long>,
        val dismissedTransferSuggestions: Set<Long>,
        val accountGroup: com.financio.core.model.AccountGroup?,
        val dismissedIncome: Set<String>,
        val plannedItems: List<com.financio.core.usecase.PlannedItem>,
    )

    private val vandaagPrefs: Flow<VandaagPrefs> = combine(
        appPreferences.weekStartDay,
        appPreferences.showCentsEnabled,
        appPreferences.confirmedSubscriptionNames,
        appPreferences.dismissedSubscriptionNames,
        combine(
            appPreferences.fixedCostOverrides,
            appPreferences.dismissedTransferSuggestionIds,
            appPreferences.accountGroupFilter,
            appPreferences.dismissedIncomeNames,
            appPreferences.plannedItems,
        ) { overrides, dismissedTransfers, group, dismissedIncome, planned ->
            listOf(overrides, dismissedTransfers, group, dismissedIncome, planned)
        },
    ) { weekStartDay, showCents, confirmed, dismissed, extra ->
        @Suppress("UNCHECKED_CAST")
        VandaagPrefs(
            weekStartDay, showCents, confirmed, dismissed,
            fixedCostOverrides = extra[0] as Map<String, Long>,
            dismissedTransferSuggestions = extra[1] as Set<Long>,
            accountGroup = extra[2] as com.financio.core.model.AccountGroup?,
            dismissedIncome = extra[3] as Set<String>,
            plannedItems = extra[4] as List<com.financio.core.usecase.PlannedItem>,
        )
    }

    val uiState: StateFlow<VandaagUiState> = combine(
        transactionRepository.observeAllTransactions(),
        accountRepository.observeAccounts(),
        transactionRepository.observeSplitTransactionIds(),
        categoryRepository.observeCategories(),
        vandaagPrefs,
    ) { transactions, accounts, splitIds, categories, prefs ->
        buildState(transactions, accounts.size, splitIds, categories, prefs.weekStartDay, prefs.showCents, accounts, prefs)
    }.combine(appPreferences.bufferTargetMonths) { state, targetMonths ->
        val available = state.bufferAvailable
        state.copy(
            emergencyBuffer = if (available == null || state.fixedCostsPerMonth.cents <= 0) null
            else com.financio.core.usecase.EmergencyBuffer.status(available, state.fixedCostsPerMonth, targetMonths),
        )
    }.combine(appPreferences.savedTransactionFilters) { state, filters ->
        state.copy(pinnedFilters = filters.filter { it.pinnedOnVandaag })
    }.combine(appPreferences.dismissedUnusualIds) { state, dismissed ->
        state.copy(
            unusualTransactions = state.unusualTransactions.filter { it.transaction.id !in dismissed },
            chargeAlerts = state.chargeAlerts.filter { it.alert.transaction.id !in dismissed },
        )
    }.combine(attentionBudgets) { state, attention ->
        state.copy(attentionBudgets = attention)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VandaagUiState())

    private fun buildState(
        allTransactions: List<Transaction>,
        accountCount: Int,
        splitIds: Set<Long>,
        categories: List<Category>,
        weekStartDay: WeekStartDay,
        showCentsEnabled: Boolean,
        accounts: List<com.financio.core.model.Account>,
        prefs: VandaagPrefs,
    ): VandaagUiState {
        val today = LocalDate.now()
        // Transfers between own accounts are neither spending nor income; only the balance looks at all rows.
        // The Privé / Gezamenlijk / Zakelijk chips narrow what Vandaag *spends*; balance, safe-to-spend and the buffer keep looking at everything.
        val transactions = com.financio.core.usecase.AccountGroupFilter.apply(allTransactions.filter { !it.isTransfer }, accounts, prefs.accountGroup)
        // The same view of vaste lasten as the Vaste lasten screen: removed ones gone, corrected amounts applied, hand-added ones included.
        val uncertainByName = SubscriptionDetector.detectUncertain(transactions).associateBy { it.counterpartyName }
        val manualFixed = FixedCosts.applyManualOverrides(
            prefs.confirmedSubscriptions
                .filter { it !in prefs.dismissedSubscriptions }
                .mapNotNull { name -> uncertainByName[name] ?: SubscriptionDetector.manualSummary(name, transactions) },
            prefs.fixedCostOverrides,
        )
        val subscriptions = FixedCosts.visible(
            FixedCosts.applyOverrides(SubscriptionDetector.detect(transactions), prefs.fixedCostOverrides),
            prefs.dismissedSubscriptions,
        )
        val ownAccountHits = OwnAccountTransfers.findByIban(allTransactions, accounts)
        val ownAccountHitIds = ownAccountHits.map { it.id }.toSet()
        val pairSuggestions = OwnAccountTransfers.suggestPairs(allTransactions, accounts)
            .filter { it.outgoing.id !in ownAccountHitIds && it.incoming.id !in ownAccountHitIds }
        val openPairs = pairSuggestions.filter { it.outgoing.id !in prefs.dismissedTransferSuggestions && it.incoming.id !in prefs.dismissedTransferSuggestions }
        val openHits = ownAccountHits.filter { it.id !in prefs.dismissedTransferSuggestions }
        val transferSuggestions = TransferSuggestionSummary(
            sureCount = openHits.size + openPairs.count { it.confidence == PairConfidence.HIGH },
            unsureCount = openPairs.count { it.confidence != PairConfidence.HIGH },
            sureTransactionIds = (openHits.map { it.id } + openPairs.filter { it.confidence == PairConfidence.HIGH }.flatMap { listOf(it.outgoing.id, it.incoming.id) }).distinct(),
            allTransactionIds = (openHits.map { it.id } + openPairs.flatMap { listOf(it.outgoing.id, it.incoming.id) }).distinct(),
        ).takeIf { it.sureCount + it.unsureCount > 0 }

        // Uncategorized excludes split transactions - a split transaction's own categoryId is
        // null by design (see TransactionDao.setSplits), but it's not "needs a category", it
        // already has several.
        val uncategorizedTransactions = transactions.filter { it.categoryId == null && it.id !in splitIds }
        val uncategorizedCount = uncategorizedTransactions.size
        val uncategorizedGroupCount = uncategorizedTransactions.map { it.counterpartyName }.distinct().size

        // A real calendar week (Maandag/Zondag per Instellingen), not a rolling 7 days - so "deze
        // week" resets at the same boundary the user picked, instead of always meaning "the last 6 days".
        val weekStart = today.with(TemporalAdjusters.previousOrSame(weekStartDay.isoDayOfWeek))
        val thisWeek = transactions
            .filter { it.date in weekStart..today }
            .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.id })
            .take(5)

        val mostRecentDate = transactions.maxOfOrNull { it.date }

        // Scoped to what's actually due before month-end, not every confirmed subscription's own
        // average - since SubscriptionDetector now also confirms yearly ones, blindly summing
        // every averageAmount here would count a whole year's charge as if it hit "this month".
        val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())
        val dueThisMonth = subscriptions.filter { it.estimatedNextDate >= today && !it.estimatedNextDate.isAfter(endOfMonth) }

        // Noodbuffer: what is on the accounts that count (not hidden, not left out of Samen, not zakelijk) against what vaste lasten cost per month.
        val bufferAccounts = accounts.filter { !it.hidden && !it.excludedFromTotal && it.group != com.financio.core.model.AccountGroup.ZAKELIJK }
        val bufferBalances = bufferAccounts.mapNotNull { (com.financio.core.usecase.AccountBalanceResolver.resolve(it, allTransactions) as? com.financio.core.usecase.AccountBalance.Known)?.amount }
        val bufferAvailable = if (bufferBalances.isEmpty()) null else Money(bufferBalances.sumOf { it.cents })

        return VandaagUiState(
            loaded = true,
            bufferAvailable = bufferAvailable,
            fixedCostsPerMonth = FixedCosts.monthlyTotal(subscriptions, manualFixed),
            transferSuggestions = transferSuggestions,
            safeToSpend = safeToSpendFor(
                allTransactions, accountCount, singleAccountSelected = false,
                inputs = SafeToSpendInputs(prefs.dismissedSubscriptions, prefs.dismissedIncome, prefs.fixedCostOverrides, prefs.plannedItems),
            ),
            forecast = forecastFor(allTransactions, transactions, accountCount, today, subscriptions),
            uncategorizedCount = uncategorizedCount,
            uncategorizedGroupCount = uncategorizedGroupCount,
            subscriptionCount = dueThisMonth.size,
            subscriptionMonthlyTotal = Money(dueThisMonth.sumOf { kotlin.math.abs(it.averageAmount.cents) }),
            nextSubscription = subscriptions.filter { it.estimatedNextDate >= today }.minByOrNull { it.estimatedNextDate },
            thisWeekTransactions = thisWeek,
            categoriesById = categories.associateBy { it.id },
            mostRecentTransactionDate = mostRecentDate,
            dataIsStale = mostRecentDate != null && mostRecentDate.isBefore(today.minusDays((appPreferences.importReminderDays.value.takeIf { it > 0 } ?: 7).toLong())),
            showCentsEnabled = showCentsEnabled,
            balance = if (accountCount > 1) null else allTransactions.firstNotNullOfOrNull { it.balanceAfter },
            weekDailySpend = (0..6).map { offset ->
                val day = weekStart.plusDays(offset.toLong())
                transactions.filter { it.date == day && it.amount.cents < 0 }.sumOf { kotlin.math.abs(it.amount.cents) }
            },
            weekTotalCents = transactions.filter { it.date in weekStart..today && it.amount.cents < 0 }.sumOf { kotlin.math.abs(it.amount.cents) },
            previousWeekTotalCents = transactions
                .filter { it.date in weekStart.minusDays(7)..weekStart.minusDays(1) && it.amount.cents < 0 }
                .sumOf { kotlin.math.abs(it.amount.cents) },
            unusualTransactions = unusualRecent(transactions, today),
            chargeAlerts = com.financio.core.usecase.ChargeAlerts.find(transactions, today).take(4).map { ChargeAlertItem(it) },
            categorySpikes = com.financio.core.usecase.SpendingSpikeAnalyzer.find(transactions, categories, java.time.YearMonth.now()),
            upcomingSubscriptions = subscriptions.filter { it.estimatedNextDate >= today }.sortedBy { it.estimatedNextDate }.take(3),
        )
    }

    /** Debits of the last 14 days that [UnusualTransactionDetector] flags against everything before them, newest first, at most two. */
    private fun unusualRecent(transactions: List<Transaction>, today: LocalDate): List<UnusualItem> {
        val cutoff = today.minusDays(14)
        val (recent, older) = transactions.partition { it.date >= cutoff }
        val flagged = com.financio.core.usecase.UnusualTransactionDetector.findUnusual(
            candidates = recent.sortedWith(compareBy<Transaction> { it.date }.thenBy { it.id }),
            history = older,
        )
        return flagged.sortedByDescending { it.date }.take(2).map { t ->
            val sameCounterparty = (older + recent.filter { it.date < t.date }).filter { it.counterpartyName == t.counterpartyName && it.amount.cents < 0 }
            val average = sameCounterparty.map { kotlin.math.abs(it.amount.cents) }.average().takeIf { !it.isNaN() } ?: 0.0
            UnusualItem(t, average.toLong(), if (average > 0) kotlin.math.abs(t.amount.cents) / average else 0.0)
        }
    }

    /** One tap: marks everything the bank itself identifies as an own-account transfer. */
    fun confirmSureTransfers() {
        val ids = uiState.value.transferSuggestions?.sureTransactionIds.orEmpty()
        viewModelScope.launch { ids.forEach { transactionRepository.setTransfer(it, true) } }
    }

    /** "Niet nu" - hides what is currently suggested; new suggestions after a later import still show. */
    fun dismissTransferSuggestions() {
        val ids = uiState.value.transferSuggestions?.allTransactionIds.orEmpty()
        appPreferences.dismissTransferSuggestions(ids)
    }

    fun setBufferTargetMonths(months: Int) = appPreferences.setBufferTargetMonths(months)

    fun dismissUnusual(transactionId: Long) = appPreferences.dismissUnusual(transactionId)

    /** Same "more than one account has no single meaningful balance" guard as [safeToSpendFor]. */
    private fun forecastFor(
        allTransactions: List<Transaction>,
        transactions: List<Transaction>,
        accountCount: Int,
        today: LocalDate,
        subscriptions: List<DetectedSubscription>,
    ): BalanceForecastCalculator.Result? {
        if (accountCount > 1) return null
        val currentBalance = allTransactions.firstNotNullOfOrNull { it.balanceAfter } ?: return null
        val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())
        val upcoming = subscriptions
            .filter { it.estimatedNextDate.isAfter(today) && !it.estimatedNextDate.isAfter(endOfMonth) }
            .map { it.estimatedNextDate to Money(kotlin.math.abs(it.averageAmount.cents)) }
        val upcomingIncome = RecurringIncomeDetector.detect(transactions)
            .filter { it.estimatedNextDate.isAfter(today) && !it.estimatedNextDate.isAfter(endOfMonth) }
            .map { it.estimatedNextDate to it.averageAmount }
        return BalanceForecastCalculator.forecast(
            currentBalance,
            today,
            averageDailySpend(transactions, subscriptions, today),
            upcoming,
            upcomingIncome,
        )
    }

    /**
     * A flat "what a typical day costs" over the last 30 days, subscription charges excluded
     * (those are already layered on separately in [forecastFor], by exact date - counting them
     * here too would double them up).
     */
    private fun averageDailySpend(transactions: List<Transaction>, subscriptions: List<DetectedSubscription>, today: LocalDate): Money {
        val subscriptionCounterparties = subscriptions.map { it.counterpartyName }.toSet()
        val windowStart = today.minusDays(29)
        val totalCents = transactions
            .filter { it.date in windowStart..today && it.amount.cents < 0 && it.counterpartyName !in subscriptionCounterparties }
            .sumOf { kotlin.math.abs(it.amount.cents) }
        return Money(totalCents / 30)
    }
}
