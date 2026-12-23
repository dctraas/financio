package com.financio.app.ui.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.core.model.Money
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.DetectedSubscription
import com.financio.core.usecase.FixedCosts
import com.financio.core.usecase.SubscriptionDetector
import com.financio.core.usecase.UncertainSubscription
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class SubscriptionsUiState(
    /** True once the underlying transaction list has loaded at all, even if nothing was detected. */
    val loaded: Boolean = false,
    /** Confirmed subscriptions whose next charge falls on or before the end of this month, chronological. */
    val dueThisMonth: List<DetectedSubscription> = emptyList(),
    val dueThisMonthTotal: Money = Money.ZERO,
    /** Confirmed subscriptions whose most recent actual charge already fell in the current calendar month - "4 van 7 afschrijvingen zijn al geweest" pairs this with [dueThisMonth]'s own size for the total. */
    val alreadyBilledThisMonthCount: Int = 0,
    /** Confirmed subscriptions whose next charge is further out - a yearly one due in November, say - chronological, shown on their real billing month. */
    val upcomingLater: List<DetectedSubscription> = emptyList(),
    /** Plausible-but-unconfirmed merchants, excluding ones already answered via [SubscriptionsViewModel.confirm]/[SubscriptionsViewModel.dismiss]. */
    val uncertain: List<UncertainSubscription> = emptyList(),
    /** Twijfelgevallen the user said "ja" to, plus anything added straight from [addableNames] - shown as one simple list, since there's no estimated next date or cadence to show for something [SubscriptionDetector] itself never confirmed. */
    val manuallyConfirmed: List<UncertainSubscription> = emptyList(),
    /** Every debit counterparty not already shown above (confirmed, twijfelgeval, or manually added) or dismissed - the "vaste last toevoegen" picker's candidate list. */
    val addableNames: List<String> = emptyList(),
    /** Names whose amount the user corrected by hand - the edit dialog offers "terug naar automatisch" for these. */
    val overriddenNames: Set<String> = emptySet(),
    /** What all vaste lasten together cost per month - the figure the noodbuffer uses. */
    val monthlyTotal: Money = Money.ZERO,
)

/**
 * All of this screen's actual detection logic lives in [SubscriptionDetector] (`:core`, fully
 * unit-tested) — this ViewModel is just wiring it to the live transaction list, splitting the
 * result into "due this month" vs "later" (R6), and layering the user's own twijfelgeval
 * yes/no answers ([AppPreferences]) over [SubscriptionDetector.detectUncertain]'s output. Uses
 * [TransactionRepository.observeAllTransactions] rather than one account's, so this already
 * covers every account once multiple accounts reach the UI.
 */
@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    transactionRepository: TransactionRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    val uiState: StateFlow<SubscriptionsUiState> = combine(
        transactionRepository.observeSpendingTransactions(),
        appPreferences.confirmedSubscriptionNames,
        appPreferences.dismissedSubscriptionNames,
        appPreferences.fixedCostOverrides,
    ) { transactions, confirmedNames, dismissedNames, overrides ->
        val today = LocalDate.now()
        val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())

        // A dismissed name must stay hidden even though SubscriptionDetector.detect() re-detects
        // it on every recompute - dismissedSubscriptionNames used to only ever get checked against
        // the uncertain (twijfelgeval) list, never the auto-detected one, so "verwijderen" on an
        // already-confirmed subscription had no effect at all.
        val confirmed = FixedCosts.applyOverrides(SubscriptionDetector.detect(transactions), overrides)
            .filter { it.counterpartyName !in dismissedNames }
            .sortedBy { it.estimatedNextDate }
        val (due, later) = confirmed.partition { !it.estimatedNextDate.isAfter(endOfMonth) }
        val alreadyBilledThisMonthCount = confirmed.count { YearMonth.from(it.lastDate) == YearMonth.from(today) }

        val uncertainByName = SubscriptionDetector.detectUncertain(transactions).associateBy { it.counterpartyName }
        val uncertain = uncertainByName.values.filter { it.counterpartyName !in confirmedNames && it.counterpartyName !in dismissedNames }
        // uncertainByName[name] is null for a name confirmed straight from addableNames rather
        // than from a twijfelgeval suggestion - manualSummary() covers that case from the raw
        // transactions instead, so a fully manual addition doesn't just silently vanish.
        val manuallyConfirmed = FixedCosts.applyManualOverrides(
            confirmedNames.mapNotNull { name -> uncertainByName[name] ?: SubscriptionDetector.manualSummary(name, transactions) },
            overrides,
        )

        val shownNames = (confirmed.map { it.counterpartyName } + uncertain.map { it.counterpartyName } + manuallyConfirmed.map { it.counterpartyName }).toSet()
        val addableNames = transactions.filter { it.amount.cents < 0 }.map { it.counterpartyName }.distinct().filter { it !in shownNames }.sorted()

        SubscriptionsUiState(
            loaded = true,
            dueThisMonth = due,
            dueThisMonthTotal = Money(due.sumOf { kotlin.math.abs(it.averageAmount.cents) }),
            alreadyBilledThisMonthCount = alreadyBilledThisMonthCount,
            upcomingLater = later,
            uncertain = uncertain,
            manuallyConfirmed = manuallyConfirmed,
            addableNames = addableNames,
            overriddenNames = overrides.keys,
            monthlyTotal = FixedCosts.monthlyTotal(confirmed, manuallyConfirmed),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionsUiState())

    fun confirm(counterpartyName: String) {
        appPreferences.confirmSubscription(counterpartyName)
    }

    /** Corrects what [counterpartyName] costs per billing; null goes back to the detected amount. */
    fun setAmount(counterpartyName: String, cents: Long?) {
        appPreferences.setFixedCostOverride(counterpartyName, cents)
    }

    fun dismiss(counterpartyName: String) {
        appPreferences.dismissSubscription(counterpartyName)
    }
}
