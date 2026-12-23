package com.financio.core.usecase

import com.financio.core.model.Money

/**
 * "Noodbuffer-meter": how many months of vaste lasten the money you have available would cover.
 * Deliberately only vaste lasten (what keeps coming whatever you do), not your whole spending.
 */
object EmergencyBuffer {
    enum class Level { UNKNOWN, LOW, BUILDING, GOOD }

    data class Status(
        val available: Money,
        val monthlyFixedCosts: Money,
        /** Whole and tenths of months covered, or null when there are no vaste lasten to compare with. */
        val monthsCovered: Double?,
        val targetMonths: Int,
        val level: Level,
        /** What is still missing to reach [targetMonths], zero once reached. */
        val shortfall: Money,
    ) {
        /** 0..1 of the way to the target, for the meter. */
        val progress: Float get() = if (monthsCovered == null || targetMonths <= 0) 0f else (monthsCovered / targetMonths).toFloat().coerceIn(0f, 1f)
    }

    /** What the detected recurring charges cost per month: yearly ones count a twelfth. */
    fun monthlyFixedCosts(subscriptions: List<DetectedSubscription>): Money =
        Money(
            subscriptions.sumOf { subscription ->
                val amount = kotlin.math.abs(subscription.averageAmount.cents)
                if (subscription.cadence == SubscriptionCadence.YEARLY) amount / 12 else amount
            },
        )

    fun status(available: Money, monthlyFixedCosts: Money, targetMonths: Int = 3): Status {
        if (monthlyFixedCosts.cents <= 0) {
            return Status(available, monthlyFixedCosts, null, targetMonths, Level.UNKNOWN, Money.ZERO)
        }
        val months = available.cents.coerceAtLeast(0).toDouble() / monthlyFixedCosts.cents
        val level = when {
            months >= targetMonths -> Level.GOOD
            months >= targetMonths / 2.0 -> Level.BUILDING
            else -> Level.LOW
        }
        val missing = (monthlyFixedCosts.cents * targetMonths - available.cents).coerceAtLeast(0)
        return Status(available, monthlyFixedCosts, kotlin.math.round(months * 10) / 10.0, targetMonths, level, Money(missing))
    }
}
