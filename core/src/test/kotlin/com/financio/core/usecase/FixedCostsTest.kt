package com.financio.core.usecase

import com.financio.core.model.Money
import java.time.LocalDate
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

class FixedCostsTest {

    private fun detected(name: String, cents: Long, cadence: SubscriptionCadence = SubscriptionCadence.MONTHLY) = DetectedSubscription(
        counterpartyName = name, averageAmount = Money(-cents), lastAmount = Money(-cents), occurrences = 3,
        lastDate = LocalDate.of(2026, 11, 1), estimatedNextDate = LocalDate.of(2026, 12, 1), cadence = cadence, priceChange = null,
    )

    private fun manual(name: String, cents: Long) = UncertainSubscription(
        counterpartyName = name, occurrences = 2, lastAmount = Money(-cents), lastDate = LocalDate.of(2026, 11, 1), reason = "handmatig toegevoegd",
    )

    @Test
    fun `override replaces the detected amount`() {
        val result = FixedCosts.applyOverrides(listOf(detected("Netflix", 1399), detected("Spotify", 1099)), mapOf("Netflix" to 1799L))
        assertEquals(Money(-1799), result[0].averageAmount)
        assertEquals(Money(-1799), result[0].lastAmount)
        assertEquals(Money(-1099), result[1].averageAmount)
    }

    @Test
    fun `dismissed costs are left out`() {
        val result = FixedCosts.visible(listOf(detected("Netflix", 1399), detected("Spotify", 1099)), setOf("Spotify"))
        assertEquals(listOf("Netflix"), result.map { it.counterpartyName })
    }

    @Test
    fun `monthly total counts a twelfth of a yearly cost and manual costs as monthly`() {
        val total = FixedCosts.monthlyTotal(
            detected = listOf(detected("Huur", 100_000), detected("Verzekering", 120_000, SubscriptionCadence.YEARLY)),
            manual = listOf(manual("Sportschool", 3_000)),
        )
        assertEquals(Money(113_000), total)
    }

    @Test
    fun `manual override changes the amount that is counted`() {
        val adjusted = FixedCosts.applyManualOverrides(listOf(manual("Sportschool", 3_000)), mapOf("Sportschool" to 4_500L))
        assertEquals(Money(4_500), FixedCosts.monthlyTotal(emptyList(), adjusted))
    }

    @Test
    fun `overrides survive encoding even with a colon in the name`() {
        val encoded = setOf(FixedCosts.encodeOverride("Ziggo: internet", 5_500), FixedCosts.encodeOverride("Netflix", 1_399))
        assertEquals(mapOf("Ziggo: internet" to 5_500L, "Netflix" to 1_399L), FixedCosts.decodeOverrides(encoded))
    }

    @Test
    fun `garbage entries are ignored`() {
        assertEquals(emptyMap<String, Long>(), FixedCosts.decodeOverrides(setOf("abc", ":x", "12")))
    }
}
