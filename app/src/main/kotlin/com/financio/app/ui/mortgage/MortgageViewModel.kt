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
    /** The lender's rentevastperiode as entered; applied to the projection only when both it and [rateAfterBasisPoints] are known and still ahead. */
    val rateFixedUntil: LocalDate? = null,
    val rateAfterBasisPoints: Int? = null,
    val rateChange: MortgageCalculator.RateChange? = null,
    /** What the monthly payment becomes once the new rate applies, per the projection. */
    val paymentAfterRateChange: Money? = null,
    val oneOffAmount: Money = Money.ZERO,
    val oneOffInMonths: Int = 0,
    val oneOffEffect: MortgageCalculator.ExtraEffect? = null,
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
    private val oneOff = MutableStateFlow(Money.ZERO to 0)

    val uiState: StateFlow<MortgageUiState> = combine(debtRepository.observeDebts(), extraMonthly, oneOff) { debts, extra, (oneOffAmount, oneOffInMonths) ->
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
        // The new rate starts the month after the fixed period ends - only if that is still ahead of us.
        val rateChange = debt.rateFixedUntil?.let { until ->
            debt.rateAfterBasisPoints?.let { after ->
                YearMonth.from(until).plusMonths(1).takeIf { it.isAfter(thisMonth) }?.let { MortgageCalculator.RateChange(it, after) }
            }
        }
        val projection = used?.let { MortgageCalculator.project(balance, rate, it, thisMonth, rateChange = rateChange) }
        val oneOffPayment = if (oneOffAmount.cents > 0) MortgageCalculator.OneOffPayment(thisMonth.plusMonths(oneOffInMonths.toLong()), oneOffAmount) else null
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
            extraEffect = if (used != null && extra.cents > 0) MortgageCalculator.extraEffect(balance, rate, used, thisMonth, extra, rateChange) else null,
            rateFixedUntil = debt.rateFixedUntil,
            rateAfterBasisPoints = debt.rateAfterBasisPoints,
            rateChange = rateChange,
            paymentAfterRateChange = rateChange?.let { change -> projection?.months?.firstOrNull { it.month >= change.month }?.payment },
            oneOffAmount = oneOffAmount,
            oneOffInMonths = oneOffInMonths,
            oneOffEffect = if (used != null && oneOffPayment != null) MortgageCalculator.oneOffEffect(balance, rate, used, thisMonth, oneOffPayment, rateChange) else null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MortgageUiState())

    fun setExtra(amount: Money) {
        extraMonthly.value = amount
    }

    /** What-if: one extra repayment of [amount], [inMonths] months from now (0 = this month). */
    fun setOneOff(amount: Money, inMonths: Int) {
        oneOff.value = amount to inMonths
    }

    /** Stores the end of the rentevastperiode and the rate that follows; both null clears it. */
    fun setRatePeriod(fixedUntil: LocalDate?, rateAfterBasisPoints: Int?) {
        viewModelScope.launch { debtRepository.setMortgageRate(debtId, fixedUntil, rateAfterBasisPoints) }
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
