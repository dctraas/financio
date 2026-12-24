package com.financio.app.ui.forecast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.core.model.AccountGroup
import com.financio.core.model.Money
import com.financio.core.model.SavingsGoal
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.SavingsGoalRepository
import com.financio.core.usecase.PlannedItem
import com.financio.core.usecase.SavingsPlan
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID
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
    val plannedItems: List<PlannedItem> = emptyList(),
    /** Savings goals with a streefdatum that still ask for money, and what each asks per month. */
    val savingsLines: List<SavingsLine> = emptyList(),
    val includeSavings: Boolean = true,
)

data class SavingsLine(val name: String, val monthly: Money, val targetDate: LocalDate)

@HiltViewModel
class ForecastViewModel @Inject constructor(
    transactionRepository: TransactionRepository,
    accountRepository: AccountRepository,
    savingsGoalRepository: SavingsGoalRepository,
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

    /** Each open goal with what has been saved so far (category net + manual top-up) - the same progress the Spaardoelen screen shows. */
    private val goalProgress = savingsGoalRepository.observeGoals().flatMapLatest { goals ->
        val open = goals.filter { !it.archived && it.targetDate != null }
        if (open.isEmpty()) flowOf(emptyList())
        else combine(open.map { goal -> transactionRepository.observeCategoryNetAllTime(goal.categoryId).map { net -> goal to Money(net.cents + goal.manualAdjustment.cents) } }) { it.toList() }
    }

    private data class Extras(val planned: List<PlannedItem>, val includeSavings: Boolean, val goals: List<Pair<SavingsGoal, Money>>)

    private val extras = combine(appPreferences.plannedItems, appPreferences.forecastIncludesSavings, goalProgress) { planned, include, goals -> Extras(planned, include, goals) }

    val uiState: StateFlow<ForecastUiState> = combine(
        transactionRepository.observeAllTransactions(),
        accountRepository.observeAccounts(),
        inputs,
        horizonDays,
        extras,
    ) { allTransactions, accounts, input, days, extra ->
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

        val savingsLines = extra.goals.mapNotNull { (goal, saved) ->
            val date = goal.targetDate ?: return@mapNotNull null
            SavingsPlan.monthlyContribution(goal.targetAmount, saved, date, today)?.let { SavingsLine(goal.name, it, date) }
        }
        val result = start?.let {
            val fixedNames = subscriptions.map { s -> s.counterpartyName }.toSet() + manual.map { m -> m.counterpartyName }
            val daily = CashflowForecast.dailyVariableSpend(transactions, fixedNames, today)
            val recurring = CashflowForecast.recurringFrom(subscriptions, manual, incomes) +
                extra.planned.map { item -> item.toRecurring() } +
                if (extra.includeSavings) savingsLines.map { line -> SavingsPlan.asRecurring(line.name, line.monthly, line.targetDate, today) } else emptyList()
            CashflowForecast.project(it, today, days, recurring, daily)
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
            plannedItems = extra.planned,
            savingsLines = savingsLines,
            includeSavings = extra.includeSavings,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForecastUiState())

    fun setHorizon(days: Int) {
        horizonDays.value = days
    }

    fun addPlannedItem(label: String, amountCents: Long, date: LocalDate, everyMonths: Int) {
        appPreferences.addPlannedItem(PlannedItem(UUID.randomUUID().toString(), label.trim(), Money(amountCents), date, everyMonths))
    }

    fun removePlannedItem(id: String) = appPreferences.removePlannedItem(id)

    fun setIncludeSavings(include: Boolean) = appPreferences.setForecastIncludesSavings(include)

    fun dismissIncome(name: String) = appPreferences.dismissIncome(name)

    /** [cents] is the amount per payment; null goes back to the detected average. */
    fun setIncomeAmount(name: String, cents: Long?) = appPreferences.setFixedCostOverride(incomeKey(name), cents)

    private fun incomeKey(name: String) = "inkomen:$name"
}
