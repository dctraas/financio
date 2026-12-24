package com.financio.app.usecase

import com.financio.core.model.Money
import com.financio.core.model.Transaction
import com.financio.core.usecase.CashflowForecast
import com.financio.core.usecase.PlannedItem
import com.financio.core.usecase.RecurringIncomeDetector
import com.financio.core.usecase.SafeToSpendCalculator
import com.financio.core.usecase.SubscriptionDetector
import java.time.LocalDate

/** What the user told the app about their vaste lasten, inkomen and geplande posten - so "veilig te besteden" agrees with the other screens. */
data class SafeToSpendInputs(
    val dismissedSubscriptionNames: Set<String> = emptySet(),
    val dismissedIncomeNames: Set<String> = emptySet(),
    /** Corrected amounts: vaste lasten under their counterparty name, inkomen under "inkomen:name". */
    val overrides: Map<String, Long> = emptyMap(),
    val plannedItems: List<PlannedItem> = emptyList(),
)

/**
 * Shared by Transacties (account-filterable) and Vandaag (always "the" account) so the two
 * screens can never quietly disagree about what "veilig te besteden" means. `transactions` is
 * already ordered "date DESC, id DESC" by the DAO wherever this is called from, so the first row
 * carrying a balance is the most recent one.
 */
fun safeToSpendFor(
    allTransactions: List<Transaction>,
    accountCount: Int,
    singleAccountSelected: Boolean,
    inputs: SafeToSpendInputs = SafeToSpendInputs(),
): SafeToSpendCalculator.Result? {
    // Hidden while viewing "alle rekeningen" with more than one account: adding two accounts'
    // balances together isn't a number that means anything.
    if (!singleAccountSelected && accountCount > 1) return null
    // The balance comes from the newest row of any kind (a transfer moves the balance too); everything
    // else - income, commitments, daily spend - ignores transfers between own accounts.
    val currentBalance = allTransactions.firstNotNullOfOrNull { it.balanceAfter } ?: return null
    val transactions = allTransactions.filter { !it.isTransfer }
    val today = LocalDate.now()
    val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())

    var commitments = SubscriptionDetector.detect(transactions)
        .filter { it.counterpartyName !in inputs.dismissedSubscriptionNames && it.estimatedNextDate in today..endOfMonth }
        .sumOf { kotlin.math.abs(inputs.overrides[it.counterpartyName] ?: it.averageAmount.cents) }

    // Recurring income still to come this month (a payment expected today is left out: it is either booked or late).
    var expectedIncome = RecurringIncomeDetector.detect(transactions)
        .filter { it.counterpartyName !in inputs.dismissedIncomeNames && it.estimatedNextDate.isAfter(today) && !it.estimatedNextDate.isAfter(endOfMonth) }
        .sumOf { inputs.overrides["inkomen:${it.counterpartyName}"] ?: it.averageAmount.cents }

    // Geplande posten due before the month ends, today included.
    inputs.plannedItems.flatMap { it.occurrences(today.minusDays(1), endOfMonth) }.forEach { event ->
        if (event.amount.cents < 0) commitments += -event.amount.cents else expectedIncome += event.amount.cents
    }
    return SafeToSpendCalculator.calculate(currentBalance, Money(commitments), today, Money(expectedIncome))
}
