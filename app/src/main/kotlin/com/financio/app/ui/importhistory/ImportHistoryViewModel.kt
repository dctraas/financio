package com.financio.app.ui.importhistory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.core.model.ImportBatch
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ImportHistoryRow(val batch: ImportBatch, val accountName: String)

data class ImportHistoryUiState(
    val loaded: Boolean = false,
    val rows: List<ImportHistoryRow> = emptyList(),
)

/** "Importgeschiedenis": every confirmed import, newest first, each one undoable as a whole. */
@HiltViewModel
class ImportHistoryViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    val uiState: StateFlow<ImportHistoryUiState> = combine(
        transactionRepository.observeImportBatches(),
        accountRepository.observeAccounts(),
    ) { batches, accounts ->
        val names = accounts.associate { it.id to it.name }
        ImportHistoryUiState(loaded = true, rows = batches.map { ImportHistoryRow(it, names[it.accountId] ?: "Rekening") })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportHistoryUiState())

    /** Removes the import's transactions (with their categories and splits). Learned rules stay. */
    fun undo(batchId: Long) {
        viewModelScope.launch { transactionRepository.undoImportBatch(batchId) }
    }
}
