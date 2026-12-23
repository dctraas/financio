package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class SubscriptionScheduleTest {
    private val today = LocalDate.of(2026, 12, 20)

    private fun sub(next: LocalDate, cadence: SubscriptionCadence) = DetectedSubscription(
        counterpartyName = "X", averageAmount = Money(-1000), lastAmount = Money(-1000), occurrences = 4,
        lastDate = next.minusMonths(1), estimatedNextDate = next, cadence = cadence, priceChange = null,
    )

    @Test
    fun `monthly repeats on the same day in later months`() {
        val s = sub(LocalDate.of(2026, 12, 28), SubscriptionCadence.MONTHLY)
        assertEquals(LocalDate.of(2026, 12, 28), SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2026, 12), today))
        assertEquals(LocalDate.of(2027, 3, 28), SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2027, 3), today))
    }

    @Test
    fun `day 31 falls on the last day of a shorter month`() {
        val s = sub(LocalDate.of(2026, 12, 31), SubscriptionCadence.MONTHLY)
        assertEquals(LocalDate.of(2027, 2, 28), SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2027, 2), today))
    }

    @Test
    fun `yearly only shows in its own month`() {
        val s = sub(LocalDate.of(2027, 3, 5), SubscriptionCadence.YEARLY)
        assertNull(SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2027, 2), today))
        assertEquals(LocalDate.of(2027, 3, 5), SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2027, 3), today))
        assertEquals(LocalDate.of(2028, 3, 5), SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2028, 3), today))
    }

    @Test
    fun `months before today are not projected`() {
        val s = sub(LocalDate.of(2026, 12, 28), SubscriptionCadence.MONTHLY)
        assertNull(SubscriptionSchedule.chargeDateIn(s, YearMonth.of(2026, 11), today))
    }
}
