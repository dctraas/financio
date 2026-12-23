package com.financio.core.usecase

import com.financio.core.model.Money
import kotlin.math.abs

/**
 * "Vaste lasten handmatig aanpassen": one place that turns the detected subscriptions plus what
 * the user said about them (removed, added by hand, a corrected amount) into the list and the
 * monthly total that Vaste lasten, Vandaag and the noodbuffer all share.
 *
 * An override is the amount charged per billing (so for a yearly cost the whole year's charge),
 * stored positive; it replaces the detected average and the last charge.
 */
object FixedCosts {

    fun applyOverrides(subscriptions: List<DetectedSubscription>, overridesCents: Map<String, Long>): List<DetectedSubscription> =
        subscriptions.map { subscription ->
            val cents = overridesCents[subscription.counterpartyName] ?: return@map subscription
            subscription.copy(averageAmount = Money(-abs(cents)), lastAmount = Money(-abs(cents)))
        }

    fun applyManualOverrides(manual: List<UncertainSubscription>, overridesCents: Map<String, Long>): List<UncertainSubscription> =
        manual.map { item ->
            val cents = overridesCents[item.counterpartyName] ?: return@map item
            item.copy(lastAmount = Money(-abs(cents)))
        }

    /** Detected costs, minus the ones the user removed. */
    fun visible(subscriptions: List<DetectedSubscription>, dismissedNames: Set<String>): List<DetectedSubscription> =
        subscriptions.filter { it.counterpartyName !in dismissedNames }

    /**
     * What all of this costs per month. A yearly cost counts a twelfth. A manually added cost has no
     * known rhythm, so it is taken as monthly - correct its amount if it is not.
     */
    fun monthlyTotal(detected: List<DetectedSubscription>, manual: List<UncertainSubscription>): Money {
        val fromDetected = detected.sumOf { subscription ->
            val amount = abs(subscription.averageAmount.cents)
            if (subscription.cadence == SubscriptionCadence.YEARLY) amount / 12 else amount
        }
        val fromManual = manual.sumOf { abs(it.lastAmount.cents) }
        return Money(fromDetected + fromManual)
    }

    /** "cents:name" - the name may contain any character, the cents never contain a colon. */
    fun encodeOverride(name: String, cents: Long): String = "$cents:$name"

    fun decodeOverrides(encoded: Set<String>): Map<String, Long> =
        encoded.mapNotNull { entry ->
            val split = entry.indexOf(':')
            if (split <= 0) return@mapNotNull null
            val cents = entry.substring(0, split).toLongOrNull() ?: return@mapNotNull null
            entry.substring(split + 1) to cents
        }.toMap()
}
