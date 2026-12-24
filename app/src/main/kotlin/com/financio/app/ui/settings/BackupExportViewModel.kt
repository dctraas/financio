package com.financio.app.ui.settings

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.financio.core.backup.BackupDecryptionException
import com.financio.core.backup.BackupEncryption
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.financio.app.backup.BackupRestoreUseCase
import com.financio.app.backup.ImportResult
import com.financio.core.model.Account
import com.financio.core.model.Budget
import com.financio.core.model.Category
import com.financio.core.model.CategoryRule
import com.financio.core.model.Debt
import com.financio.core.model.SavingsGoal
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.BudgetRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.DebtRepository
import com.financio.core.repository.SavingsGoalRepository
import com.financio.core.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BackupExportUiState(
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val rules: List<CategoryRule> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val splitsByTransactionId: Map<Long, List<TransactionSplit>> = emptyMap(),
    val budgets: List<Budget> = emptyList(),
    val savingsGoals: List<SavingsGoal> = emptyList(),
    val debts: List<Debt> = emptyList(),
)

/**
 * Backs the "Back-up & export" section nested inside Meer. Covers the full "volledige back-up"
 * (accounts, categories, rules, transactions incl. categorization/splits/tag/note, budgets,
 * spaardoelen, schulden) plus the narrower categories/regels-only exports and the transactions
 * CSV export that existed before. The actual import logic lives in [BackupRestoreUseCase], shared
 * with [com.financio.app.backup.AutoBackupManager]'s automatic restore.
 */
@HiltViewModel
class BackupExportViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val budgetRepository: BudgetRepository,
    private val savingsGoalRepository: SavingsGoalRepository,
    private val debtRepository: DebtRepository,
    private val backupRestoreUseCase: BackupRestoreUseCase,
    private val appPreferences: com.financio.app.data.local.AppPreferences,
) : ViewModel() {

    fun settingsExport() = appPreferences.toSettingsExport()

    val uiState: StateFlow<BackupExportUiState> = combine(
        accountRepository.observeAccounts(),
        categoryRepository.observeCategories(),
        categoryRepository.observeRules(),
        transactionRepository.observeAllTransactions(),
        transactionRepository.observeAllSplits(),
    ) { accounts, categories, rules, transactions, splits ->
        BackupExportUiState(
            accounts = accounts,
            categories = categories,
            rules = rules,
            transactions = transactions,
            splitsByTransactionId = splits,
        )
    }.combine(budgetRepository.observeAllBudgets()) { state, budgets -> state.copy(budgets = budgets) }
        .combine(savingsGoalRepository.observeGoals()) { state, goals -> state.copy(savingsGoals = goals) }
        .combine(debtRepository.observeDebts()) { state, debts -> state.copy(debts = debts) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupExportUiState())

    private val _importResult = MutableStateFlow<ImportResult?>(null)
    val importResult: StateFlow<ImportResult?> = _importResult.asStateFlow()

    /** Set while an encrypted back-up waits for its password. */
    private var pendingEncrypted: String? = null
    private val _passwordNeeded = MutableStateFlow(false)
    val passwordNeeded: StateFlow<Boolean> = _passwordNeeded.asStateFlow()
    private val _passwordError = MutableStateFlow<String?>(null)
    val passwordError: StateFlow<String?> = _passwordError.asStateFlow()

    fun importBackup(content: String) {
        if (BackupEncryption.isEncrypted(content)) {
            pendingEncrypted = content
            _passwordError.value = null
            _passwordNeeded.value = true
            return
        }
        viewModelScope.launch { _importResult.value = backupRestoreUseCase.restore(content) }
    }

    fun importTooLarge() {
        _importResult.value = ImportResult.Failed("Dit bestand is te groot om te importeren (max. 25 MB).")
    }

    fun submitPassword(password: String) {
        val content = pendingEncrypted ?: return
        viewModelScope.launch {
            val plain = try {
                withContext(Dispatchers.Default) { BackupEncryption.decrypt(content, password) }
            } catch (e: BackupDecryptionException) {
                _passwordError.value = e.message
                return@launch
            }
            pendingEncrypted = null
            _passwordNeeded.value = false
            _importResult.value = backupRestoreUseCase.restore(plain)
        }
    }

    fun cancelPassword() {
        pendingEncrypted = null
        _passwordNeeded.value = false
        _passwordError.value = null
    }

    /** Key derivation is deliberately slow (about a second), so it runs off the main thread. */
    suspend fun encryptBackup(plain: String, password: String): String =
        withContext(Dispatchers.Default) { BackupEncryption.encrypt(plain, password) }

    fun clearImportResult() {
        _importResult.value = null
    }
}
