package com.financio.core.usecase

import com.financio.core.model.Money
import com.financio.core.model.Transaction
import java.time.LocalDate
import kotlin.math.abs

/**
 * "Cashflow-prognose": the balance day by day for the coming weeks, built from what is already
 * known - the money on your accounts now, the vaste lasten and recurring income at their expected
 * dates, and a flat daily amount for everything else. Honest about its limits: a one-off bill or a
 * month without salary is not in here, so treat the lowest point as an indication, not a promise.
 */
object CashflowForecast {

    data class Event(val date: LocalDate, val label: String, /** Negative for money going out. */ val amount: Money)

    data class Point(val date: LocalDate, val balance: Money)

    data class Result(
        val points: List<Point>,
        val events: List<Event>,
        val lowest: Point,
        /** First day the balance is below zero, or null when it never gets there. */
        val firstNegative: LocalDate?,
        val dailyVariableSpend: Money,
    ) {
        val endBalance: Money get() = points.last().balance
    }

    /** One recurring item to place on the calendar: [firstDate] is its next expected date, [everyMonths] 0 means once. */
    data class Recurring(val label: String, val amount: Money, val firstDate: LocalDate, val everyMonths: Int, /** Last date it can still happen, e.g. a savings goal's streefdatum. */ val lastDate: LocalDate? = null)

    fun recurringFrom(
        subscriptions: List<DetectedSubscription>,
        manual: List<UncertainSubscription>,
        incomes: List<RecurringIncome>,
    ): List<Recurring> =
        subscriptions.map { Recurring(it.counterpartyName, Money(-abs(it.averageAmount.cents)), it.estimatedNextDate, if (it.cadence == SubscriptionCadence.YEARLY) 12 else 1) } +
            manual.map { Recurring(it.counterpartyName, Money(-abs(it.lastAmount.cents)), it.lastDate.plusMonths(1), 1) } +
            incomes.map { Recurring(it.counterpartyName, Money(abs(it.averageAmount.cents)), it.estimatedNextDate, 1) }

    /**
     * What a normal day costs apart from the recurring items: debits (never transfers) of the last
     * [windowDays] days whose counterparty is not one of [excludedCounterparties], averaged per day.
     */
    fun dailyVariableSpend(transactions: List<Transaction>, excludedCounterparties: Set<String>, today: LocalDate, windowDays: Int = 60): Money {
        val start = today.minusDays(windowDays - 1L)
        val total = transactions
            .filter { !it.isTransfer && it.amount.cents < 0 && it.date in start..today && it.counterpartyName !in excludedCounterparties }
            .sumOf { abs(it.amount.cents) }
        return Money(total / windowDays)
    }

    fun project(startBalance: Money, today: LocalDate, days: Int, recurring: List<Recurring>, dailyVariableSpend: Money): Result {
        val end = today.plusDays(days.toLong())
        val events = recurring.flatMap { item -> occurrences(item, today, end) }.sortedBy { it.date }
        val byDate = events.groupBy { it.date }
        var balance = startBalance.cents
        val points = mutableListOf(Point(today, startBalance))
        var date = today.plusDays(1)
        while (!date.isAfter(end)) {
            balance += byDate[date].orEmpty().sumOf { it.amount.cents } - dailyVariableSpend.cents
            points += Point(date, Money(balance))
            date = date.plusDays(1)
        }
        return Result(
            points = points,
            events = events,
            lowest = points.minBy { it.balance.cents },
            firstNegative = points.firstOrNull { it.balance.cents < 0 }?.date,
            dailyVariableSpend = dailyVariableSpend,
        )
    }

    /** Dates after [today] up to and including [end]; always computed from the first date, so a 31st does not drift to the 28th for good. */
    fun occurrences(item: Recurring, today: LocalDate, horizonEnd: LocalDate): List<Event> {
        if (item.amount.cents == 0L) return emptyList()
        val end = item.lastDate?.let { minOf(it, horizonEnd) } ?: horizonEnd
        if (item.everyMonths <= 0) {
            return if (item.firstDate.isAfter(today) && !item.firstDate.isAfter(end)) listOf(Event(item.firstDate, item.label, item.amount)) else emptyList()
        }
        val result = mutableListOf<Event>()
        var k = 0L
        while (k < 600) {
            val date = item.firstDate.plusMonths(k * item.everyMonths)
            if (date.isAfter(end)) break
            if (date.isAfter(today)) result += Event(date, item.label, item.amount)
            k++
        }
        return result
    }
}
