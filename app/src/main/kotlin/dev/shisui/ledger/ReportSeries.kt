package dev.shisui.ledger

import kotlin.math.abs

/** A point owns the same rows that made its total. Never reconstruct periods from display labels. */
class TrendPoint(val tick: String, val label: String, val rows: List<Entry>) {
    val sums = rows.totals()
    val incomeCount = rows.count { it.kind == Kind.IN }
    internal fun count(series: Series) = when (series) {
        Series.INCOME -> incomeCount
        Series.EXPENSE -> sums.count - incomeCount
        else -> sums.count
    }
}

internal enum class Series(val title: String) {
    EXPENSE("净支出"), INCOME("收入"), NET("结余"), BOTH("收支对比");

    fun amount(totals: Totals): Long = when (this) {
        EXPENSE -> totals.expense
        INCOME -> totals.received
        NET -> totals.net
        BOTH -> error("收支对比使用两组金额")
    }

    fun included(rows: List<Entry>): List<Entry> = when (this) {
        INCOME -> rows.filter { it.kind == Kind.IN }
        EXPENSE -> rows.filter { it.kind != Kind.IN }
        else -> rows
    }
}

/** The zero line is always within the graph, also for refund-only intervals. */
internal class SeriesRange(series: Series, points: List<TrendPoint>) {
    private val values = points.flatMap { point ->
        val t = point.sums
        if (series == Series.BOTH) listOf(t.expense, t.received) else listOf(series.amount(t))
    }
    val high = values.max().coerceAtLeast(0L)
    val low = values.min().coerceAtMost(0L)
    private val span = (high - low).coerceAtLeast(1L)
    fun y(value: Long): Float = if (high == low) .5f else (high - value).toFloat() / span
    val initial = points.indices.maxBy { i ->
        val sums = points[i].sums
        if (series == Series.BOTH) abs(sums.expense) + sums.received else abs(series.amount(sums))
    }
}
