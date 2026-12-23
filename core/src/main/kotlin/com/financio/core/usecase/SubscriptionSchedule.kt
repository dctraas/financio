package com.financio.core.usecase

import java.time.LocalDate
import java.time.YearMonth

/** Projects a detected subscription onto future calendar months - the calendar view's "wanneer schrijft wat af". */
object SubscriptionSchedule {
    /**
     * The date [subscription] is expected to be charged in [month], or null when it isn't. A monthly
     * subscription repeats on the same day each month from its next expected charge on (a day that
     * doesn't exist, like the 31st, falls on the month's last day); a yearly one only in the month
     * of its next expected charge and every twelfth month after. Months before [today]'s are never projected.
     */
    fun chargeDateIn(subscription: DetectedSubscription, month: YearMonth, today: LocalDate): LocalDate? {
        val next = subscription.estimatedNextDate
        val first = maxOf(YearMonth.from(next), YearMonth.from(today))
        if (month < first) return null
        val day = minOf(next.dayOfMonth, month.lengthOfMonth())
        return when (subscription.cadence) {
            SubscriptionCadence.MONTHLY -> month.atDay(day)
            SubscriptionCadence.YEARLY -> if (month.monthValue == next.monthValue && month >= YearMonth.from(next)) month.atDay(day) else null
        }
    }
}
