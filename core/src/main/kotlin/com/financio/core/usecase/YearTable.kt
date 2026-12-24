package com.financio.core.usecase

import com.financio.core.model.Category
import com.financio.core.model.Transaction
import com.financio.core.model.TransactionSplit
import kotlin.math.abs

/** Spending per category per month for one calendar year, with last year's total next to it - the table behind Jaaroverzicht's export. */
object YearTable {
    const val UNCATEGORIZED = "Zonder categorie"

    data class Row(val name: String, val months: List<Long>, val total: Long, val previousTotal: Long)

    data class Result(
        val year: Int,
        /** Biggest total first. */
        val rows: List<Row>,
        val spentPerMonth: List<Long>,
        val incomePerMonth: List<Long>,
    ) {
        val spentTotal: Long get() = spentPerMonth.sum()
        val incomeTotal: Long get() = incomePerMonth.sum()
    }

    /** [transactions] are the non-transfer ones; debits are counted gross (splits folded in), like the rest of Jaaroverzicht. */
    fun build(year: Int, transactions: List<Transaction>, splitsByTransaction: Map<Long, List<TransactionSplit>>, categories: List<Category>): Result {
        val names = categories.associate { it.id to it.name }
        fun nameOf(id: Long?) = id?.let { names[it] } ?: UNCATEGORIZED

        /** (category name, month index 0..11, cents) for every debit part in [y]. */
        fun parts(y: Int): List<Triple<String, Int, Long>> = transactions
            .filter { it.date.year == y && it.amount.cents < 0 }
            .flatMap { t ->
                val splits = splitsByTransaction[t.id]
                if (splits.isNullOrEmpty()) listOf(Triple(nameOf(t.categoryId), t.date.monthValue - 1, abs(t.amount.cents)))
                else splits.map { Triple(nameOf(it.categoryId), t.date.monthValue - 1, abs(it.amount.cents)) }
            }

        val thisYear = parts(year)
        val previousTotals = parts(year - 1).groupBy { it.first }.mapValues { (_, list) -> list.sumOf { it.third } }
        val rows = thisYear.groupBy { it.first }.map { (name, list) ->
            val months = LongArray(12)
            list.forEach { months[it.second] += it.third }
            Row(name, months.toList(), months.sum(), previousTotals[name] ?: 0L)
        }.sortedByDescending { it.total }

        val spent = LongArray(12)
        val income = LongArray(12)
        transactions.filter { it.date.year == year }.forEach { t ->
            val m = t.date.monthValue - 1
            if (t.amount.cents < 0) spent[m] += -t.amount.cents else income[m] += t.amount.cents
        }
        return Result(year, rows, spent.toList(), income.toList())
    }

    private val MONTHS = listOf("jan", "feb", "mrt", "apr", "mei", "jun", "jul", "aug", "sep", "okt", "nov", "dec")

    /** Semicolon-separated with decimal commas, which is what Dutch Excel opens without fuss. */
    fun toCsv(result: Result): String {
        fun euro(cents: Long) = "${cents / 100},${(cents % 100).toString().padStart(2, '0')}"
        fun field(text: String) = if (text.any { it == ';' || it == '"' || it == '\n' }) "\"" + text.replace("\"", "\"\"") + "\"" else text
        return buildString {
            appendLine((listOf("Categorie") + MONTHS + listOf("Totaal ${result.year}", "Totaal ${result.year - 1}")).joinToString(";"))
            result.rows.forEach { row ->
                appendLine((listOf(field(com.financio.core.backup.CsvSafety.neutralize(row.name))) + row.months.map(::euro) + listOf(euro(row.total), euro(row.previousTotal))).joinToString(";"))
            }
            appendLine((listOf("Uitgaven totaal") + result.spentPerMonth.map(::euro) + listOf(euro(result.spentTotal), "")).joinToString(";"))
            appendLine((listOf("Inkomen totaal") + result.incomePerMonth.map(::euro) + listOf(euro(result.incomeTotal), "")).joinToString(";"))
        }
    }
}
