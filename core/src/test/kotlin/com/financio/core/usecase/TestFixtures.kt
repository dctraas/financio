package com.financio.core.usecase

import com.financio.core.model.Money
import com.financio.core.model.SourceFormat
import com.financio.core.model.Transaction
import java.time.LocalDate

internal fun tx(
    id: Long,
    accountId: Long = 1,
    date: LocalDate = LocalDate.of(2026, 12, 1),
    cents: Long,
    name: String = "X",
    description: String = "",
    categoryId: Long? = null,
    iban: String? = null,
    isTransfer: Boolean = false,
    person: String? = null,
) = Transaction(
    id = id, accountId = accountId, date = date, amount = Money(cents), counterpartyIban = iban,
    counterpartyName = name, description = description, categoryId = categoryId,
    sourceFormat = SourceFormat.CSV, dedupHash = "h$id", isTransfer = isTransfer, person = person,
)
