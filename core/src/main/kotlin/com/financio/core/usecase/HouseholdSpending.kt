package com.financio.core.usecase

import com.financio.core.model.Account
import com.financio.core.model.AccountGroup
import com.financio.core.model.Money
import com.financio.core.model.Transaction
import java.time.YearMonth
import kotlin.math.abs

/** "Huishouden": who paid what on the shared (gezamenlijke) accounts in a month. */
object HouseholdSpending {

    data class PersonTotal(
        /** A household member's name, or null for what nobody has been named for yet. */
        val person: String?,
        val spent: Money,
        val transactionCount: Int,
        /** Category id -> spent (id null = no category), biggest first. */
        val byCategory: List<Pair<Long?, Money>>,
    )

    data class Summary(val month: YearMonth, val people: List<PersonTotal>, val total: Money, val unassigned: PersonTotal?) {
        val hasData: Boolean get() = total.cents > 0
    }

    fun summarize(transactions: List<Transaction>, accounts: List<Account>, members: List<String>, month: YearMonth): Summary {
        val sharedIds = accounts.filter { it.group == AccountGroup.GEZAMENLIJK }.map { it.id }.toSet()
        val spending = transactions.filter {
            it.accountId in sharedIds && !it.isTransfer && it.amount.cents < 0 && YearMonth.from(it.date) == month
        }
        // A person who was removed from the list but still sits on transactions counts as unassigned.
        val known = members.toSet()
        fun total(person: String?, rows: List<Transaction>) = PersonTotal(
            person = person,
            spent = Money(rows.sumOf { abs(it.amount.cents) }),
            transactionCount = rows.size,
            byCategory = rows.groupBy { it.categoryId }
                .map { (category, items) -> category to Money(items.sumOf { abs(it.amount.cents) }) }
                .sortedByDescending { it.second.cents },
        )
        val people = members.map { name -> total(name, spending.filter { it.person == name }) }
        val unassignedRows = spending.filter { it.person == null || it.person !in known }
        val unassigned = if (unassignedRows.isEmpty()) null else total(null, unassignedRows)
        return Summary(month, people, Money(spending.sumOf { abs(it.amount.cents) }), unassigned)
    }
}
