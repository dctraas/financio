package com.financio.app.ui.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.core.model.Transaction
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.TransactionRepository
import com.financio.core.usecase.OwnAccountTransfers
import com.financio.core.usecase.PairConfidence
import com.financio.core.usecase.TransferPair
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PairRow(val pair: TransferPair, val fromName: String, val toName: String)
data class TransferTransactionRow(val transaction: Transaction, val accountName: String)

data class TransfersUiState(
    val loaded: Boolean = false,
    /** Transfers already marked, with their "af" and "bij" side joined. */
    val paired: List<PairRow> = emptyList(),
    /** Marked transfers that still have no counterpart on another account. */
    val unpaired: List<TransferTransactionRow> = emptyList(),
    /** Not marked yet, but an "af" and a "bij" line up - to confirm. */
    val suggestions: List<PairRow> = emptyList(),
    /** Not marked yet, but the bank itself names one of your own accounts as the counterparty. */
    val byIban: List<TransferTransactionRow> = emptyList(),
)

@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    val uiState: StateFlow<TransfersUiState> = combine(
        transactionRepository.observeAllTransactions(),
        accountRepository.observeAccounts(),
    ) { transactions, accounts ->
        val names = accounts.associate { it.id to it.name }
        fun name(id: Long) = names[id] ?: "Rekening"
        fun row(pair: TransferPair) = PairRow(pair, name(pair.outgoing.accountId), name(pair.incoming.accountId))

        val (pairs, unpaired) = OwnAccountTransfers.pairMarked(transactions.filter { it.isTransfer })
        val ibanTransactions = OwnAccountTransfers.findByIban(transactions, accounts)
        val ibanIds = ibanTransactions.map { it.id }.toSet()
        TransfersUiState(
            loaded = true,
            paired = pairs.sortedByDescending { it.outgoing.date }.map(::row),
            unpaired = unpaired.sortedByDescending { it.date }.map { TransferTransactionRow(it, name(it.accountId)) },
            // A suggestion where one side is already listed under "eigen IBAN" would be shown twice.
            suggestions = OwnAccountTransfers.suggestPairs(transactions, accounts)
                .filter { it.outgoing.id !in ibanIds && it.incoming.id !in ibanIds }
                .sortedByDescending { it.outgoing.date }.map(::row),
            byIban = ibanTransactions.sortedByDescending { it.date }.map { TransferTransactionRow(it, name(it.accountId)) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransfersUiState())

    /** Marks every transaction whose counterparty IBAN is one of your own other accounts. */
    fun markAllByIban() {
        val rows = uiState.value.byIban
        viewModelScope.launch { rows.forEach { transactionRepository.setTransfer(it.transaction.id, true) } }
    }

    fun markByIban(transactionId: Long) {
        viewModelScope.launch { transactionRepository.setTransfer(transactionId, true) }
    }

    fun confirm(pair: TransferPair) {
        viewModelScope.launch {
            transactionRepository.setTransfer(pair.outgoing.id, true)
            transactionRepository.setTransfer(pair.incoming.id, true)
        }
    }

    /** Confirms every suggestion where the bank itself named the other account. */
    fun confirmSure() {
        val sure = uiState.value.suggestions.filter { it.pair.confidence == PairConfidence.HIGH }
        viewModelScope.launch {
            sure.forEach {
                transactionRepository.setTransfer(it.pair.outgoing.id, true)
                transactionRepository.setTransfer(it.pair.incoming.id, true)
            }
        }
    }

    /** Back to ordinary transactions (uncategorized) - both halves of a pair. */
    fun unmark(pair: TransferPair) {
        viewModelScope.launch {
            transactionRepository.setTransfer(pair.outgoing.id, false)
            transactionRepository.setTransfer(pair.incoming.id, false)
        }
    }

    fun unmark(transactionId: Long) {
        viewModelScope.launch { transactionRepository.setTransfer(transactionId, false) }
    }
}
