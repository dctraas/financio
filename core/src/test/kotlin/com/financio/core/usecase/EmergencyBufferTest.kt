package com.financio.core.usecase

import com.financio.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EmergencyBufferTest {
    @Test
    fun `months covered and level`() {
        val good = EmergencyBuffer.status(Money(900_000), Money(200_000), targetMonths = 3)
        assertEquals(4.5, good.monthsCovered)
        assertEquals(EmergencyBuffer.Level.GOOD, good.level)
        assertEquals(Money.ZERO, good.shortfall)
        assertEquals(1f, good.progress)

        val building = EmergencyBuffer.status(Money(400_000), Money(200_000), targetMonths = 3)
        assertEquals(2.0, building.monthsCovered)
        assertEquals(EmergencyBuffer.Level.BUILDING, building.level)
        assertEquals(Money(200_000), building.shortfall)

        val low = EmergencyBuffer.status(Money(100_000), Money(200_000), targetMonths = 3)
        assertEquals(EmergencyBuffer.Level.LOW, low.level)
    }

    @Test
    fun `no fixed costs means unknown`() {
        val s = EmergencyBuffer.status(Money(100_000), Money.ZERO)
        assertNull(s.monthsCovered)
        assertEquals(EmergencyBuffer.Level.UNKNOWN, s.level)
    }

    @Test
    fun `negative balance counts as zero months`() {
        val s = EmergencyBuffer.status(Money(-5_000), Money(100_000))
        assertEquals(0.0, s.monthsCovered)
        assertEquals(EmergencyBuffer.Level.LOW, s.level)
    }

    @Test
    fun `monthly fixed costs count a twelfth of a yearly charge`() {
        fun sub(cents: Long, cadence: SubscriptionCadence) = DetectedSubscription(
            counterpartyName = "X", averageAmount = Money(-cents), lastAmount = Money(-cents), occurrences = 3,
            lastDate = java.time.LocalDate.of(2026, 11, 1), estimatedNextDate = java.time.LocalDate.of(2026, 12, 1),
            cadence = cadence, priceChange = null,
        )
        val total = EmergencyBuffer.monthlyFixedCosts(listOf(sub(100_000, SubscriptionCadence.MONTHLY), sub(120_000, SubscriptionCadence.YEARLY)))
        assertEquals(Money(110_000), total)
    }
}
