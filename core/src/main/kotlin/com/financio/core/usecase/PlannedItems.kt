package com.financio.core.usecase

import com.financio.core.model.Money
import java.time.LocalDate

/**
 * "Geplande post": a bill or payment that no detector can know about because it does not come
 * on a neat monthly rhythm - the energy settlement, waterschap, a yearly tax, a bonus. The user
 * gives a date, an amount (negative = money out) and how often it repeats; [everyMonths] 0 = once.
 */
data class PlannedItem(
    val id: String,
    val label: String,
    val amount: Money,
    val firstDate: LocalDate,
    val everyMonths: Int,
) {
    val isIncome: Boolean get() = amount.cents > 0

    fun toRecurring() = CashflowForecast.Recurring(label, amount, firstDate, everyMonths)

    companion object {
        val REPEAT_OPTIONS = listOf(0 to "Eenmalig", 1 to "Maandelijks", 3 to "Elk kwartaal", 12 to "Jaarlijks")
        private const val SEPARATOR = '\u001F'

        /** Fields are joined with a separator that cannot be typed into a text field here; it is stripped from the label. */
        fun encode(item: PlannedItem): String =
            listOf(item.id, item.label.replace(SEPARATOR, ' '), item.amount.cents.toString(), item.firstDate.toString(), item.everyMonths.toString())
                .joinToString(SEPARATOR.toString())

        fun decode(encoded: String): PlannedItem? {
            val parts = encoded.split(SEPARATOR)
            if (parts.size != 5) return null
            val cents = parts[2].toLongOrNull() ?: return null
            val date = runCatching { LocalDate.parse(parts[3]) }.getOrNull() ?: return null
            val every = parts[4].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            return PlannedItem(parts[0], parts[1], Money(cents), date, every)
        }

        fun decodeAll(encoded: Set<String>): List<PlannedItem> = encoded.mapNotNull(::decode).sortedBy { it.firstDate }
    }

    /** The dates this item falls on after [after] up to and including [end]. */
    fun occurrences(after: LocalDate, end: LocalDate): List<CashflowForecast.Event> =
        CashflowForecast.occurrences(toRecurring(), after, end)
}
