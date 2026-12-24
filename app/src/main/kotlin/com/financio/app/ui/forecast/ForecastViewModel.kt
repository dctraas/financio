package com.financio.app.ui.forecast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.core.model.AccountGroup
import com.financio.core.model.Money
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.AccountBalance
import com.financio.core.usecase.AccountBalanceResolver
import com.financio.core.usecase.CashflowForecast
import com.financio.core.usecase.FixedCosts
import com.financio.core.usecase.RecurringIncome
import com.financio.core.usecase.RecurringIncomeDetector
import com.financio.core.usecase.SubscriptionDetector
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class ForecastUiState(
    val loaded: Boolean = false,
    /** Null when none of the counted accounts has a known balance - there is nothing to project from. */
    val startBalance: Money? = null,
    val result: CashflowForecast.Result? = null,
    val horizonDays: Int = 90,
    /** Recurring income as the forecast uses it (corrected amounts applied, removed ones gone). */
    val incomes: List<RecurringIncome> = emptyList(),
    val overriddenIncomeNames: Set<String> = emptySet(),
    val fixedCostsPerMonth: Money = Money.ZERO,
    val showCents: Boolean = true,
)

@HiltViewModel
class ForecastViewModel @Inject constructor(
    transactionRepository: TransactionRepository,
    accountRepository: AccountRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    private val horizonDays = MutableStateFlow(90)

    private data class Inputs(
        val confirmed: Set<String>,
        val dismissed: Set<String>,
        val overrides: Map<String, Long>,
        val dismissedIncome: Set<String>,
        val showCents: Boolean,
    )

    private val inputs = combine(
        appPreferences.confirmedSubscriptionNames,
        appPreferences.dismissedSubscriptionNames,
        appPreferences.fixedCostOverrides,
        appPreferences.dismissedIncomeNames,
        appPreferences.showCentsEnabled,
    ) { confirmed, dismissed, overrides, dismissedIncome, showCents -> Inputs(confirmed, dismissed, overrides, dismissedIncome, showCents) }

    val uiState: StateFlow<ForecastUiState> = combine(
        transactionRepository.observeAllTransactions(),
        accountRepository.observeAccounts(),
        inputs,
        horizonDays,
    ) { allTransactions, accounts, input, days ->
        val today = LocalDate.now()
        val transactions = allTransactions.filter { !it.isTransfer }

        // Same view of vaste lasten as the Vaste lasten screen and Vandaag.
        val uncertainByName = SubscriptionDetector.detectUncertain(transactions).associateBy { it.counterpartyName }
        val manual = FixedCosts.applyManualOverrides(
            input.confirmed.filter { it !in input.dismissed }.mapNotNull { name -> uncertainByName[name] ?: SubscriptionDetector.manualSummary(name, transactions) },
            input.overrides,
        )
        val subscriptions = FixedCosts.visible(FixedCosts.applyOverrides(SubscriptionDetector.detect(transactions), input.overrides), input.dismissed)

        val incomes = RecurringIncomeDetector.detect(transactions)
            .filter { it.counterpartyName !in input.dismissedIncome }
            .map { income -> input.overrides[incomeKey(income.counterpartyName)]?.let { income.copy(averageAmount = Money(it)) } ?: income }
            .sortedBy { it.estimatedNextDate }

        val counted = accounts.filter { !it.hidden && !it.excludedFromTotal && it.group != AccountGroup.ZAKELIJK }
        val balances = counted.mapNotNull { (AccountBalanceResolver.resolve(it, allTransactions) as? AccountBalance.Known)?.amount }
        val start = if (balances.isEmpty()) null else Money(balances.sumOf { it.cents })

        val result = start?.let {
            val fixedNames = subscriptions.map { s -> s.counterpartyName }.toSet() + manual.map { m -> m.counterpartyName }
            val daily = CashflowForecast.dailyVariableSpend(transactions, fixedNames, today)
            CashflowForecast.project(it, today, days, CashflowForecast.recurringFrom(subscriptions, manual, incomes), daily)
        }
        ForecastUiState(
            loaded = true,
            startBalance = start,
            result = result,
            horizonDays = days,
            incomes = incomes,
            overriddenIncomeNames = incomes.map { it.counterpartyName }.filter { incomeKey(it) in input.overrides }.toSet(),
            fixedCostsPerMonth = FixedCosts.monthlyTotal(subscriptions, manual),
            showCents = input.showCents,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForecastUiState())

    fun setHorizon(days: Int) {
        horizonDays.value = days
    }

    fun dismissIncome(name: String) = appPreferences.dismissIncome(name)

    /** [cents] is the amount per payment; null goes back to the detected average. */
    fun setIncomeAmount(name: String, cents: Long?) = appPreferences.setFixedCostOverride(incomeKey(name), cents)

    private fun incomeKey(name: String) = "inkomen:$name"
}
