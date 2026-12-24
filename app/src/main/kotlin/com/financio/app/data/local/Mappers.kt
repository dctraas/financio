package com.financio.app.data.local

import com.financio.core.model.Account
import com.financio.core.model.Budget
import com.financio.core.model.Category
import com.financio.core.model.CategoryRule
import com.financio.core.model.Debt
import com.financio.core.model.ImportBatch
import com.financio.core.model.DebtDirection
import com.financio.core.model.MatchType
import com.financio.core.model.Money
import com.financio.core.model.SavingsGoal
import com.financio.core.model.SourceFormat
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import java.time.LocalDate
import java.time.YearMonth

fun TransactionEntity.toDomain() = Transaction(
    id = id,
    accountId = accountId,
    date = LocalDate.parse(date),
    amount = Money(amountCents),
    counterpartyIban = counterpartyIban,
    counterpartyName = counterpartyName,
    description = description,
    categoryId = categoryId,
    sourceFormat = SourceFormat.valueOf(sourceFormat),
    dedupHash = dedupHash,
    balanceAfter = balanceCents?.let { Money(it) },
    tag = tag,
    note = note,
    isTransfer = isTransfer,
    importBatchId = importBatchId,
    person = person,
)

fun Transaction.toEntity() = TransactionEntity(
    id = id,
    accountId = accountId,
    date = date.toString(),
    amountCents = amount.cents,
    counterpartyIban = counterpartyIban,
    counterpartyName = counterpartyName,
    description = description,
    categoryId = categoryId,
    sourceFormat = sourceFormat.name,
    dedupHash = dedupHash,
    balanceCents = balanceAfter?.cents,
    tag = tag,
    note = note,
    isTransfer = isTransfer,
    importBatchId = importBatchId,
    person = person,
)

fun AccountEntity.toDomain() = Account(
    id = id,
    name = name,
    ibanMasked = ibanMasked,
    hidden = hidden,
    excludedFromTotal = excludedFromTotal,
    manualBalance = manualBalanceCents?.let { Money(it) },
    importIdentifier = importIdentifier,
    group = com.financio.core.model.AccountGroup.entries.getOrElse(groupCode) { com.financio.core.model.AccountGroup.PRIVE },
)

fun TransactionSplitEntity.toDomain() = TransactionSplit(
    id = id,
    transactionId = transactionId,
    categoryId = categoryId,
    amount = Money(amountCents),
)

fun TransactionSplit.toEntity() = TransactionSplitEntity(
    id = id,
    transactionId = transactionId,
    categoryId = categoryId,
    amountCents = amount.cents,
)

fun SavingsGoalEntity.toDomain() = SavingsGoal(
    id = id,
    name = name,
    targetAmount = Money(targetAmountCents),
    categoryId = categoryId,
    linkedAccountId = linkedAccountId,
    targetDate = targetDate?.let { LocalDate.parse(it) },
    archived = archived,
    manualAdjustment = Money(manualAdjustmentCents),
)

fun CategoryEntity.toDomain() = Category(id = id, name = name, colorHex = colorHex, parentId = parentId, hidden = hidden, icon = icon, colorCustom = colorCustom)

fun ImportBatchEntity.toDomain() = ImportBatch(id, accountId, importedAt, transactionCount, periodStart, periodEnd)

fun CategoryRuleEntity.toDomain() = CategoryRule(
    id = id,
    categoryId = categoryId,
    matchType = MatchType.valueOf(matchType),
    pattern = pattern,
    priority = priority,
    minAmountCents = minAmountCents,
    maxAmountCents = maxAmountCents,
)

fun BudgetEntity.toDomain() = Budget(
    id = id,
    categoryId = categoryId,
    yearMonth = YearMonth.parse(yearMonth),
    limit = Money(limitCents),
    rollover = rollover,
)

fun Budget.toEntity() = BudgetEntity(
    id = id,
    categoryId = categoryId,
    yearMonth = yearMonth.toString(),
    limitCents = limit.cents,
    rollover = rollover,
)

fun DebtEntity.toDomain() = Debt(
    id = id,
    name = name,
    direction = DebtDirection.valueOf(direction),
    counterpartyName = counterpartyName,
    principal = Money(principalCents),
    currentBalance = Money(currentBalanceCents),
    interestRateBasisPoints = interestRateBasisPoints,
    startDate = LocalDate.parse(startDate),
    targetPayoffDate = targetPayoffDate?.let { LocalDate.parse(it) },
    notes = notes,
    archived = archived,
    monthlyPayment = monthlyPaymentCents?.let { Money(it) },
    isMortgage = isMortgage,
    rateFixedUntil = rateFixedUntil?.let(java.time.LocalDate::parse),
    rateAfterBasisPoints = rateAfterBasisPoints,
)
