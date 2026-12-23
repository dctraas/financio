package com.financio.core.usecase

import com.financio.core.model.Category
import com.financio.core.model.Transaction
import java.time.YearMonth
import kotlin.math.abs

/** The counterparty that moved a category's spending most versus the previous month. */
data class SpikeDriver(
    val counterpartyName: String,
    val centsBefore: Long,
    val centsNow: Long,
    val countBefore: Int,
    val countNow: Int,
) {
    val deltaCents: Long get() = centsNow - centsBefore
    val isNew: Boolean get() = countBefore == 0 && countNow > 0
}

/**
 * One category that is clearly higher than usual this month, with the same "why" split Inzicht's
 * "Waarom hoger?" card uses: [volumeEffectCents] is the effect of more (or fewer) purchases at last
 * month's average price, [priceEffectCents] the remainder - the two add up to [monthDeltaCents].
 */
data class CategorySpike(
    val categoryId: Long,
    val categoryName: String,
    val spentCents: Long,
    /** Average of the three previous months. */
    val trailingAverageCents: Long,
    val previousMonthCents: Long,
    val countBefore: Int,
    val countNow: Int,
    val averageBeforeCents: Long,
    val averageNowCents: Long,
    val volumeEffectCents: Long,
    val priceEffectCents: Long,
    val topDriver: SpikeDriver?,
) {
    val extraCents: Long get() = spentCents - trailingAverageCents
    val monthDeltaCents: Long get() = spentCents - previousMonthCents
}

/**
 * Finds categories whose spending this month is clearly above their own normal level, using the
 * same bar as Inzicht's "opvallend hoog" badge: at least 30% above the trailing 3-month average and
 * at least EUR 15 extra. Transfers between own accounts never count; split transactions (no
 * category of their own) are not looked at here.
 */
object SpendingSpikeAnalyzer {
    private const val RATIO_NUM = 13L
    private const val RATIO_DEN = 10L
    private const val MIN_EXTRA_CENTS = 1_500L
    private val IGNORED_CATEGORIES = setOf("inkomsten", "sparen & beleggen", "overig")

    fun find(transactions: List<Transaction>, categories: List<Category>, month: YearMonth, limit: Int = 2): List<CategorySpike> {
        val spendingByCategory = transactions
            .filter { !it.isTransfer && it.categoryId != null }
            .groupBy { it.categoryId!! }
        return categories
            .filter { it.name.lowercase() !in IGNORED_CATEGORIES }
            .mapNotNull { category -> spikeFor(category, spendingByCategory[category.id].orEmpty(), month) }
            .sortedByDescending { it.extraCents }
            .take(limit)
    }

    private fun spikeFor(category: Category, transactions: List<Transaction>, month: YearMonth): CategorySpike? {
        if (transactions.isEmpty()) return null
        fun inMonth(m: YearMonth) = transactions.filter { YearMonth.from(it.date) == m }
        fun net(list: List<Transaction>) = -list.sumOf { it.amount.cents }

        val nowList = inMonth(month)
        val beforeList = inMonth(month.minusMonths(1))
        val spent = net(nowList)
        val trailing = (1..3).map { net(inMonth(month.minusMonths(it.toLong()))) }
        val trailingAverage = trailing.sum() / trailing.size
        if (trailingAverage <= 0 || spent <= trailingAverage * RATIO_NUM / RATIO_DEN || spent - trailingAverage < MIN_EXTRA_CENTS) return null

        // Purchases only (debits) for the volume/price split, like Inzicht's per-counterparty view.
        val nowDebits = nowList.filter { it.amount.cents < 0 }
        val beforeDebits = beforeList.filter { it.amount.cents < 0 }
        val sumNow = nowDebits.sumOf { -it.amount.cents }
        val sumBefore = beforeDebits.sumOf { -it.amount.cents }
        val avgNow = if (nowDebits.isNotEmpty()) sumNow / nowDebits.size else 0L
        val avgBefore = if (beforeDebits.isNotEmpty()) sumBefore / beforeDebits.size else 0L
        val volume = (nowDebits.size - beforeDebits.size).toLong() * avgBefore
        val price = (sumNow - sumBefore) - volume

        val drivers = (nowDebits.map { it.counterpartyName } + beforeDebits.map { it.counterpartyName }).distinct().map { name ->
            val n = nowDebits.filter { it.counterpartyName == name }
            val b = beforeDebits.filter { it.counterpartyName == name }
            SpikeDriver(name, b.sumOf { -it.amount.cents }, n.sumOf { -it.amount.cents }, b.size, n.size)
        }
        val topDriver = drivers.filter { it.deltaCents > 0 }.maxByOrNull { it.deltaCents }

        return CategorySpike(
            categoryId = category.id,
            categoryName = category.name,
            spentCents = spent,
            trailingAverageCents = trailingAverage,
            previousMonthCents = net(beforeList),
            countBefore = beforeDebits.size,
            countNow = nowDebits.size,
            averageBeforeCents = avgBefore,
            averageNowCents = avgNow,
            volumeEffectCents = volume,
            priceEffectCents = price,
            topDriver = topDriver,
        )
    }

    /** Which of the two effects explains more of the rise: "VOLUME" (more purchases) or "PRICE" (a higher price per purchase). */
    fun mainEffect(spike: CategorySpike): String =
        if (abs(spike.volumeEffectCents) >= abs(spike.priceEffectCents)) "VOLUME" else "PRICE"
}
