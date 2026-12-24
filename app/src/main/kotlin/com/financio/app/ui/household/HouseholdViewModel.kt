package com.financio.app.ui.household

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.data.local.AppPreferences
import com.financio.core.model.AccountGroup
import com.financio.core.model.Category
import com.financio.core.model.Transaction
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.HouseholdSpending
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

data class HouseholdUiState(
    val loaded: Boolean = false,
    val month: YearMonth = YearMonth.now(),
    val isCurrentMonth: Boolean = true,
    val members: List<String> = emptyList(),
    val summary: HouseholdSpending.Summary? = null,
    val categoriesById: Map<Long, Category> = emptyMap(),
    /** This month's spending on shared accounts nobody has been named for yet, newest first - what the quick-assign list shows. */
    val unassigned: List<Transaction> = emptyList(),
    val hasSharedAccount: Boolean = false,
    val showCents: Boolean = true,
)

@HiltViewModel
class HouseholdViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    categoryRepository: CategoryRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    private val month = MutableStateFlow(YearMonth.now())

    init {
        // "Altijd Dennis voor Albert Heijn": name what arrived since the rule was made, once per visit.
        viewModelScope.launch {
            val rules = appPreferences.householdPersonRules.value
            val members = appPreferences.householdMembers.value.toSet()
            if (rules.isEmpty()) return@launch
            val sharedIds = accountRepository.observeAccounts().first().filter { it.group == AccountGroup.GEZAMENLIJK }.map { it.id }.toSet()
            transactionRepository.observeAllTransactions().first()
                .filter { it.accountId in sharedIds && !it.isTransfer && it.amount.cents < 0 && (it.person == null || it.person !in members) }
                .forEach { transaction ->
                    val person = rules[transaction.counterpartyName.trim().lowercase()]
                    if (person != null && person in members) transactionRepository.setPerson(transaction.id, person)
                }
        }
    }

    val uiState: StateFlow<HouseholdUiState> = combine(
        transactionRepository.observeAllTransactions(),
        accountRepository.observeAccounts(),
        categoryRepository.observeCategories(),
        appPreferences.householdMembers,
        combine(month, appPreferences.showCentsEnabled) { m, cents -> m to cents },
    ) { transactions, accounts, categories, members, (selectedMonth, showCents) ->
        val shared = accounts.filter { it.group == AccountGroup.GEZAMENLIJK }
        val summary = HouseholdSpending.summarize(transactions, accounts, members, selectedMonth)
        val sharedIds = shared.map { it.id }.toSet()
        val known = members.toSet()
        val unassigned = transactions
            .filter {
                it.accountId in sharedIds && !it.isTransfer && it.amount.cents < 0 &&
                    YearMonth.from(it.date) == selectedMonth && (it.person == null || it.person !in known)
            }
            .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.id })
        HouseholdUiState(
            loaded = true,
            month = selectedMonth,
            isCurrentMonth = selectedMonth == YearMonth.now(),
            members = members,
            summary = summary,
            categoriesById = categories.associateBy { it.id },
            unassigned = unassigned,
            hasSharedAccount = shared.isNotEmpty(),
            showCents = showCents,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HouseholdUiState())

    fun previousMonth() {
        month.value = month.value.minusMonths(1)
    }

    fun nextMonth() {
        val next = month.value.plusMonths(1)
        if (!next.isAfter(YearMonth.now())) month.value = next
    }

    fun addMember(name: String) = appPreferences.addHouseholdMember(name)

    fun removeMember(name: String) = appPreferences.removeHouseholdMember(name)

    fun assign(transactionId: Long, person: String?) {
        viewModelScope.launch { transactionRepository.setPerson(transactionId, person) }
    }

    /** Names everything still unassigned this month, for the common case that one person pays for most of it. */
    fun assignAll(person: String) {
        val ids = uiState.value.unassigned.map { it.id }
        viewModelScope.launch { ids.forEach { transactionRepository.setPerson(it, person) } }
    }
}
