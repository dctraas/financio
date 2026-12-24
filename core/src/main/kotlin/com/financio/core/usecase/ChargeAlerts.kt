package com.financio.core.usecase

import com.financio.core.model.Money
import com.financio.core.model.Transaction
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Two things worth a second look in recent debits: the same charge twice in a row, and a monthly
 * charge that suddenly costs more.
 */
object ChargeAlerts {
    sealed interface Alert { val transaction: Transaction }

    /** [transaction] looks like a second booking of [earlier]: same account, counterparty and amount within a few days. */
    data class Duplicate(override val transaction: Transaction, val earlier: Transaction) : Alert

    /** A monthly charge that went from [previous] to [transaction]'s amount. */
    data class PriceIncrease(override val transaction: Transaction, val previous: Money) : Alert

    private const val MIN_DUPLICATE_CENTS = 500L
    private const val MAX_GAP_DAYS = 3L

    fun find(transactions: List<Transaction>, today: LocalDate, lookbackDays: Long = 14): List<Alert> {
        val debits = transactions.filter { it.amount.cents < 0 && !it.isTransfer }
        val recent = debits.filter { !it.date.isBefore(today.minusDays(lookbackDays)) && !it.date.isAfter(today) }
        val alerts = mutableListOf<Alert>()
        for (t in recent) {
            duplicateOf(t, debits)?.let { alerts += Duplicate(t, it); continue }
            priceBefore(t, debits)?.let { alerts += PriceIncrease(t, it) }
        }
        return alerts.sortedWith(compareByDescending<Alert> { it.transaction.date }.thenByDescending { it.transaction.id })
    }

    private fun sameCounterparty(a: Transaction, b: Transaction) =
        a.accountId == b.accountId && a.counterpartyName.trim().equals(b.counterpartyName.trim(), ignoreCase = true)

    private fun isBefore(a: Transaction, b: Transaction) = a.date < b.date || (a.date == b.date && a.id < b.id)

    private fun duplicateOf(t: Transaction, debits: List<Transaction>): Transaction? {
        if (abs(t.amount.cents) < MIN_DUPLICATE_CENTS) return null
        val same = debits.filter { it.id != t.id && sameCounterparty(it, t) && it.amount.cents == t.amount.cents }
        // A charge that simply happens often (a daily commute, a weekly shop) is not a double booking.
        if (same.count { abs(ChronoUnit.DAYS.between(it.date, t.date)) in 0..30 } >= 3) return null
        return same.filter { isBefore(it, t) && ChronoUnit.DAYS.between(it.date, t.date) <= MAX_GAP_DAYS }
            .maxWithOrNull(compareBy<Transaction> { it.date }.thenBy { it.id })
    }

    private fun priceBefore(t: Transaction, debits: List<Transaction>): Money? {
        val prior = debits.filter { sameCounterparty(it, t) && isBefore(it, t) && ChronoUnit.DAYS.between(it.date, t.date) <= 400 }
            .sortedWith(compareBy<Transaction> { it.date }.thenBy { it.id })
        if (prior.size < 3) return null
        val last3 = prior.takeLast(3)
        val amounts = last3.map { abs(it.amount.cents) }
        if (amounts.max() - amounts.min() > amounts.max() / 50) return null
        val gaps = (last3 + t).zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date) }
        if (gaps.any { it !in 25..35 }) return null
        val previous = amounts.last()
        val now = abs(t.amount.cents)
        return if (now - previous >= 100 && now * 100 >= previous * 105) Money(previous) else null
    }
}
