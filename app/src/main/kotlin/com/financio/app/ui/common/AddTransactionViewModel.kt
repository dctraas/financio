package com.financio.app.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.core.categorize.RuleMatcher
import com.financio.core.model.Account
import com.financio.core.model.Category
import com.financio.core.model.Money
import com.financio.core.model.SourceFormat
import com.financio.core.model.Transaction
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.AccountBalance
import com.financio.core.usecase.AccountBalanceResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

data class AddTransactionUiState(val accounts: List<Account> = emptyList(), val categories: List<Category> = emptyList())

/** Adds one transaction by hand - cash, or a payment that is not in a bank file yet. */
@HiltViewModel
class AddTransactionViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
) : ViewModel() {

    val uiState: StateFlow<AddTransactionUiState> = combine(
        accountRepository.observeAccounts(),
        categoryRepository.observeCategories(),
    ) { accounts, categories -> AddTransactionUiState(accounts.filter { !it.hidden }, categories.filter { !it.hidden }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddTransactionUiState())

    /**
     * [amountCents] is signed (negative = uitgave). [accountId] null creates the "Contant" account first.
     * Without a chosen category the existing rules get a go at the counterparty name.
     */
    fun save(accountId: Long?, date: LocalDate, amountCents: Long, counterparty: String, categoryId: Long?, onDone: () -> Unit) {
        viewModelScope.launch {
            val targetId = accountId ?: ensureCashAccount()
            val allTransactions = transactionRepository.observeAllTransactions().first()
            val account = accountRepository.observeAccounts().first().first { it.id == targetId }
            val currentBalance = (AccountBalanceResolver.resolve(account, allTransactions) as? AccountBalance.Known)?.amount
            val draft = Transaction(
                accountId = targetId,
                date = date,
                amount = Money(amountCents),
                counterpartyIban = null,
                counterpartyName = counterparty.trim(),
                description = "Handmatig toegevoegd",
                categoryId = categoryId,
                sourceFormat = SourceFormat.MANUAL,
                dedupHash = "manual:" + UUID.randomUUID(),
                // The balance after this entry, so the account total and the saldo trend move with it.
                balanceAfter = currentBalance?.let { Money(it.cents + amountCents) },
            )
            val categorized = if (categoryId != null) draft else {
                val rule = RuleMatcher(categoryRepository.observeRules().first()).matchingRule(draft)
                draft.copy(categoryId = rule?.categoryId)
            }
            transactionRepository.insertAll(listOf(categorized))
            onDone()
        }
    }

    private suspend fun ensureCashAccount(): Long {
        val existing = accountRepository.observeAccounts().first().firstOrNull { it.ibanMasked == CASH_IBAN }
        if (existing != null) return existing.id
        val id = accountRepository.addAccount("Contant", CASH_IBAN, null)
        accountRepository.setManualBalance(id, Money.ZERO)
        return id
    }

    companion object {
        const val CASH_IBAN = "CONTANT"
    }
}
