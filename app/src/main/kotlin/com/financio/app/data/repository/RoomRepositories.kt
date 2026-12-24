package com.financio.app.data.repository

import com.financio.app.data.local.AccountDao
import com.financio.app.data.local.BudgetDao
import com.financio.app.data.local.CategoryDao
import com.financio.app.data.local.CategoryRuleDao
import com.financio.app.data.local.DebtDao
import com.financio.app.data.local.DebtEntity
import com.financio.app.data.local.SavingsGoalDao
import com.financio.app.data.local.SavingsGoalEntity
import com.financio.app.data.local.TransactionDao
import com.financio.app.data.local.toDomain
import com.financio.app.data.local.toEntity
import com.financio.core.model.Account
import com.financio.core.model.Budget
import com.financio.core.model.Category
import com.financio.core.model.CategoryRule
import com.financio.core.model.Debt
import com.financio.core.model.DebtDirection
import com.financio.core.model.MatchType
import com.financio.core.model.Money
import com.financio.core.model.SavingsGoal
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import com.financio.core.repository.AccountRepository
import com.financio.core.repository.BudgetRepository
import com.financio.core.repository.CategoryRepository
import com.financio.core.repository.DebtRepository
import com.financio.core.repository.SavingsGoalRepository
import com.financio.core.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/**
 * The Room-backed half of the seam the architecture diagram draws: everything above
 * [TransactionRepository] et al. (use cases, ViewModels, UI) never imports Room directly, so a
 * fase-3 aggregator adapter could implement these same interfaces instead without touching them.
 */
class RoomTransactionRepository @Inject constructor(
    private val dao: TransactionDao,
) : TransactionRepository {

    override fun observeTransactions(accountId: Long): Flow<List<Transaction>> =
        dao.observeByAccount(accountId).map { entities -> entities.map { it.toDomain() } }

    override fun observeAllTransactions(): Flow<List<Transaction>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeSpendingTransactions(): Flow<List<Transaction>> =
        dao.observeSpending().map { entities -> entities.map { it.toDomain() } }

    override suspend fun setTransfer(transactionId: Long, isTransfer: Boolean) {
        if (isTransfer) dao.deleteSplitsFor(transactionId)
        dao.setTransferColumn(transactionId, isTransfer)
    }

    override suspend fun setTransferForCounterparty(counterpartyName: String, isTransfer: Boolean): Int {
        if (isTransfer) dao.deleteSplitsForCounterparty(counterpartyName)
        return dao.setTransferForCounterparty(counterpartyName, isTransfer)
    }

    override suspend fun createImportBatch(batch: com.financio.core.model.ImportBatch): Long =
        dao.insertBatch(
            com.financio.app.data.local.ImportBatchEntity(
                accountId = batch.accountId,
                importedAt = batch.importedAt,
                transactionCount = batch.transactionCount,
                periodStart = batch.periodStart,
                periodEnd = batch.periodEnd,
            ),
        )

    override fun observeImportBatches(): Flow<List<com.financio.core.model.ImportBatch>> =
        dao.observeBatches().map { entities -> entities.map { it.toDomain() } }

    override suspend fun undoImportBatch(batchId: Long): Int {
        val removed = dao.deleteTransactionsOfBatch(batchId)
        dao.deleteBatch(batchId)
        return removed
    }

    override suspend fun existingDedupHashes(accountId: Long): Set<String> =
        dao.existingDedupHashes(accountId).toSet()

    override suspend fun insertAll(transactions: List<Transaction>) {
        dao.insertAll(transactions.map { it.toEntity() })
    }

    override fun observeCategorySpent(categoryId: Long, yearMonth: YearMonth): Flow<Money> =
        dao.observeCategorySpent(categoryId, yearMonth.toString()).map { Money(it) }

    override fun observeCategorySpentForAccounts(categoryId: Long, yearMonth: YearMonth, accountIds: Set<Long>): Flow<Money> =
        dao.observeCategorySpentForAccounts(categoryId, yearMonth.toString(), accountIds.toList()).map { Money(it) }

    override fun observeCategoryNetAllTime(categoryId: Long): Flow<Money> =
        dao.observeCategoryNetAllTime(categoryId).map { Money(it) }

    override suspend fun updateCategory(transactionId: Long, categoryId: Long) {
        dao.updateCategory(transactionId, categoryId)
    }

    override suspend fun clearCategory(transactionId: Long) {
        dao.setCategoryColumn(transactionId, null)
    }

    override suspend fun updateCategoryForCounterparty(accountId: Long, counterpartyName: String, categoryId: Long): Int =
        dao.updateCategoryForCounterparty(accountId, counterpartyName, categoryId)

    override fun observeSplits(transactionId: Long): Flow<List<TransactionSplit>> =
        dao.observeSplits(transactionId).map { entities -> entities.map { it.toDomain() } }

    override suspend fun setSplits(transactionId: Long, splits: List<TransactionSplit>, fallbackCategoryId: Long?) {
        dao.setSplits(transactionId, splits.map { it.toEntity() }, fallbackCategoryId)
    }

    override fun observeSplitTransactionIds(): Flow<Set<Long>> =
        dao.observeSplitTransactionIds().map { it.toSet() }

    override fun observeAllSplits(): Flow<Map<Long, List<TransactionSplit>>> =
        dao.observeAllSplits().map { entities -> entities.map { it.toDomain() }.groupBy { it.transactionId } }

    override suspend fun setNote(transactionId: Long, note: String?) {
        dao.setNote(transactionId, note)
    }

    override suspend fun setPerson(transactionId: Long, person: String?) {
        dao.setPerson(transactionId, person)
    }

    override suspend fun reassignCategory(oldCategoryId: Long, newCategoryId: Long?) {
        dao.reassignCategory(oldCategoryId, newCategoryId)
    }

    override suspend fun deleteTransaction(transactionId: Long) {
        dao.delete(transactionId)
    }
}

class RoomCategoryRepository @Inject constructor(
    private val categoryDao: CategoryDao,
    private val ruleDao: CategoryRuleDao,
) : CategoryRepository {

    override fun observeCategories(): Flow<List<Category>> =
        categoryDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeRules(): Flow<List<CategoryRule>> =
        ruleDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    /**
     * A no-op when an equivalent rule already exists (same pattern case/whitespace-insensitively,
     * same matchType, same categoryId) - every "learn a rule from this categorization" call site
     * (Transacties, transactiedetail, import) hits this on every manual categorize, so without the
     * check the same real payee accumulates a near-duplicate row per casing variant a bank export
     * happens to use. Keyed on categoryId too since the *same* pattern legitimately routing to
     * *different* categories is not a duplicate - see [com.financio.core.categorize.CounterpartyConflict].
     */
    override suspend fun addRule(rule: CategoryRule) {
        val normalizedPattern = rule.pattern.trim().lowercase()
        // A rule with an amount window is its own rule ("Albert Heijn tussen € 40 en € 60"), never a duplicate of the plain one.
        if (!rule.hasAmountWindow && ruleDao.findEquivalent(normalizedPattern, rule.matchType.name, rule.categoryId) != null) return
        ruleDao.insert(rule.toRuleEntity())
    }

    override suspend fun addRules(rules: List<CategoryRule>) {
        ruleDao.insertAll(rules.map { it.toRuleEntity() })
    }

    override suspend fun updateRule(ruleId: Long, categoryId: Long, matchType: MatchType, pattern: String, minAmountCents: Long?, maxAmountCents: Long?) {
        ruleDao.update(ruleId, categoryId, matchType.name, pattern, minAmountCents, maxAmountCents)
    }

    override suspend fun addCategory(name: String, colorHex: String): Long =
        categoryDao.insert(com.financio.app.data.local.CategoryEntity(name = name, colorHex = colorHex))

    override suspend fun setCategoryHidden(categoryId: Long, hidden: Boolean) {
        categoryDao.setHidden(categoryId, hidden)
    }

    override suspend fun renameCategory(categoryId: Long, name: String) {
        categoryDao.rename(categoryId, name)
    }

    override suspend fun setCategoryColor(categoryId: Long, colorHex: String?) {
        if (colorHex == null) categoryDao.resetColor(categoryId) else categoryDao.setColor(categoryId, colorHex)
    }

    override suspend fun setCategoryIcon(categoryId: Long, icon: String?) {
        categoryDao.setIcon(categoryId, icon)
    }

    override suspend fun setCategoryParent(categoryId: Long, parentId: Long?) {
        categoryDao.setParent(categoryId, parentId)
    }

    override suspend fun deleteCategory(categoryId: Long) {
        categoryDao.clearParent(categoryId) // its subcategories become top-level instead of pointing at nothing
        categoryDao.delete(categoryId)
    }

    override suspend fun deleteRule(ruleId: Long) {
        ruleDao.delete(ruleId)
    }

    override suspend fun reorderRules(orderedRuleIds: List<Long>) {
        orderedRuleIds.forEachIndexed { index, ruleId -> ruleDao.setPriority(ruleId, index + 1) }
    }

    private fun CategoryRule.toRuleEntity() = com.financio.app.data.local.CategoryRuleEntity(
        id = id,
        categoryId = categoryId,
        matchType = matchType.name,
        pattern = pattern,
        priority = priority,
        minAmountCents = minAmountCents,
        maxAmountCents = maxAmountCents,
    )
}

class RoomBudgetRepository @Inject constructor(
    private val dao: BudgetDao,
) : BudgetRepository {

    override fun observeBudgets(yearMonth: YearMonth): Flow<List<Budget>> =
        dao.observeForMonth(yearMonth.toString()).map { entities -> entities.map { it.toDomain() } }

    override fun observeAllBudgets(): Flow<List<Budget>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun setLimit(categoryId: Long, yearMonth: YearMonth, limit: Money) {
        // Reuse the existing row's id (if any) so REPLACE actually replaces it in place, instead
        // of always inserting id=0 - which, with no unique constraint on categoryId+yearMonth,
        // just created a brand-new row every time and left the same category listed twice.
        val existing = dao.find(categoryId, yearMonth.toString())
        val budget = Budget(
            id = existing?.id ?: 0,
            categoryId = categoryId,
            yearMonth = yearMonth,
            limit = limit,
            rollover = existing?.rollover ?: false,
        )
        dao.upsert(budget.toEntity())
    }

    override suspend fun setRollover(categoryId: Long, yearMonth: YearMonth, rollover: Boolean) {
        val existing = dao.find(categoryId, yearMonth.toString())
        val budget = Budget(
            id = existing?.id ?: 0,
            categoryId = categoryId,
            yearMonth = yearMonth,
            limit = existing?.let { Money(it.limitCents) } ?: Money.ZERO,
            rollover = rollover,
        )
        dao.upsert(budget.toEntity())
    }

    override suspend fun countBudgetsForCategory(categoryId: Long): Int = dao.countForCategory(categoryId)
}

class RoomAccountRepository @Inject constructor(
    private val dao: AccountDao,
) : AccountRepository {

    override fun observeAccounts(): Flow<List<Account>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun addAccount(name: String, ibanMasked: String, importIdentifier: String?): Long =
        dao.insert(com.financio.app.data.local.AccountEntity(name = name, ibanMasked = ibanMasked, importIdentifier = importIdentifier))

    override suspend fun setImportIdentifier(accountId: Long, identifier: String) {
        dao.setImportIdentifier(accountId, identifier)
    }

    override suspend fun renameAccount(accountId: Long, name: String) {
        dao.rename(accountId, name)
    }

    override suspend fun setAccountHidden(accountId: Long, hidden: Boolean) {
        dao.setHidden(accountId, hidden)
    }

    override suspend fun setAccountExcludedFromTotal(accountId: Long, excluded: Boolean) {
        dao.setExcludedFromTotal(accountId, excluded)
    }

    override suspend fun setManualBalance(accountId: Long, balance: Money?) {
        dao.setManualBalance(accountId, balance?.cents)
    }

    override suspend fun setAccountGroup(accountId: Long, group: com.financio.core.model.AccountGroup) {
        dao.setGroup(accountId, group.ordinal)
    }
}

class RoomSavingsGoalRepository @Inject constructor(
    private val dao: SavingsGoalDao,
) : SavingsGoalRepository {

    override fun observeGoals(): Flow<List<SavingsGoal>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun addGoal(name: String, targetAmount: Money, categoryId: Long, linkedAccountId: Long?, targetDate: LocalDate?): Long =
        dao.insert(
            SavingsGoalEntity(
                name = name,
                targetAmountCents = targetAmount.cents,
                categoryId = categoryId,
                linkedAccountId = linkedAccountId,
                targetDate = targetDate?.toString(),
            ),
        )

    override suspend fun deleteGoal(goalId: Long) {
        dao.delete(goalId)
    }

    override suspend fun updateGoal(goalId: Long, name: String, targetAmount: Money, categoryId: Long, linkedAccountId: Long?, targetDate: LocalDate?) {
        dao.update(goalId, name, targetAmount.cents, categoryId, linkedAccountId, targetDate?.toString())
    }

    override suspend fun setArchived(goalId: Long, archived: Boolean) {
        dao.setArchived(goalId, archived)
    }

    override suspend fun addManualAdjustment(goalId: Long, delta: Money) {
        dao.addManualAdjustment(goalId, delta.cents)
    }
}

class RoomDebtRepository @Inject constructor(
    private val dao: DebtDao,
) : DebtRepository {

    override fun observeDebts(): Flow<List<Debt>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun addDebt(
        name: String,
        direction: DebtDirection,
        counterpartyName: String,
        principal: Money,
        interestRateBasisPoints: Int?,
        startDate: LocalDate,
        targetPayoffDate: LocalDate?,
        notes: String?,
    ): Long = dao.insert(
        DebtEntity(
            name = name,
            direction = direction.name,
            counterpartyName = counterpartyName,
            principalCents = principal.cents,
            currentBalanceCents = principal.cents,
            interestRateBasisPoints = interestRateBasisPoints,
            startDate = startDate.toString(),
            targetPayoffDate = targetPayoffDate?.toString(),
            notes = notes,
        ),
    )

    override suspend fun updateDebt(
        debtId: Long,
        name: String,
        counterpartyName: String,
        principal: Money,
        interestRateBasisPoints: Int?,
        targetPayoffDate: LocalDate?,
        notes: String?,
    ) {
        dao.update(debtId, name, counterpartyName, principal.cents, interestRateBasisPoints, targetPayoffDate?.toString(), notes)
    }

    override suspend fun recordPayment(debtId: Long, amount: Money) {
        dao.recordPayment(debtId, amount.cents)
    }

    override suspend fun setArchived(debtId: Long, archived: Boolean) {
        dao.setArchived(debtId, archived)
    }

    override suspend fun deleteDebt(debtId: Long) {
        dao.delete(debtId)
    }

    override suspend fun setMortgageRate(debtId: Long, fixedUntil: java.time.LocalDate?, rateAfterBasisPoints: Int?) {
        dao.setMortgageRate(debtId, fixedUntil?.toString(), rateAfterBasisPoints)
    }

    override suspend fun setMortgage(debtId: Long, isMortgage: Boolean, monthlyPayment: Money?) {
        dao.setMortgage(debtId, isMortgage, monthlyPayment?.cents)
    }

    override suspend fun setCurrentBalance(debtId: Long, balance: Money) {
        dao.setCurrentBalance(debtId, balance.cents)
    }
}
