package com.financio.app.ui.mortgage

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.core.model.Debt
import com.financio.core.model.Money
import com.financio.core.repository.DebtRepository
import com.financio.core.usecase.MortgageCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class MortgageUiState(
    val loaded: Boolean = false,
    val debt: Debt? = null,
    /** 0 when no rate was entered - treated as an interest-free loan, and said so on screen. */
    val rateBasisPoints: Int = 0,
    val hasRate: Boolean = false,
    /** What the projection uses: the entered monthly payment. Null when none is known yet. */
    val monthlyPayment: Money? = null,
    /** When no monthly payment is known but a target date is: the annuity payment that would hit it. */
    val suggestedPayment: Money? = null,
    val projection: MortgageCalculator.Projection? = null,
    val years: List<MortgageCalculator.Year> = emptyList(),
    val extraMonthly: Money = Money.ZERO,
    val extraEffect: MortgageCalculator.ExtraEffect? = null,
) {
    val firstMonth: MortgageCalculator.Month? get() = projection?.months?.firstOrNull()
}

@HiltViewModel
class MortgageViewModel @Inject constructor(
    private val debtRepository: DebtRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val debtId: Long = checkNotNull(savedStateHandle["debtId"])
    private val extraMonthly = MutableStateFlow(Money.ZERO)

    val uiState: StateFlow<MortgageUiState> = combine(debtRepository.observeDebts(), extraMonthly) { debts, extra ->
        val debt = debts.firstOrNull { it.id == debtId } ?: return@combine MortgageUiState(loaded = true)
        val rate = debt.interestRateBasisPoints ?: 0
        val thisMonth = YearMonth.now()
        val balance = debt.currentBalance
        val payment = debt.monthlyPayment
        val suggested = if (payment == null) {
            debt.targetPayoffDate?.let { target ->
                val months = ChronoUnit.MONTHS.between(thisMonth.atDay(1), target.withDayOfMonth(1)).toInt()
                if (months > 0) MortgageCalculator.annuityPayment(balance, rate, months) else null
            }
        } else null
        val used = payment ?: suggested
        val projection = used?.let { MortgageCalculator.project(balance, rate, it, thisMonth) }
        MortgageUiState(
            loaded = true,
            debt = debt,
            rateBasisPoints = rate,
            hasRate = debt.interestRateBasisPoints != null,
            monthlyPayment = payment,
            suggestedPayment = suggested,
            projection = projection,
            years = projection?.let { MortgageCalculator.yearly(it) }.orEmpty(),
            extraMonthly = extra,
            extraEffect = if (used != null && extra.cents > 0) MortgageCalculator.extraEffect(balance, rate, used, thisMonth, extra) else null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MortgageUiState())

    fun setExtra(amount: Money) {
        extraMonthly.value = amount
    }

    /** "Restschuld bijwerken": the lender's statement is the truth, so this just sets the balance. */
    fun setBalance(balance: Money) {
        viewModelScope.launch { debtRepository.setCurrentBalance(debtId, balance) }
    }

    /** Stores the suggested payment as the fixed monthly amount. */
    fun adoptSuggestedPayment() {
        val debt = uiState.value.debt ?: return
        val suggested = uiState.value.suggestedPayment ?: return
        viewModelScope.launch { debtRepository.setMortgage(debt.id, true, suggested) }
    }
}
