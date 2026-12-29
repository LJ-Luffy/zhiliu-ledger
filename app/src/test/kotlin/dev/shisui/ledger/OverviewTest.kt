package dev.shisui.ledger

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class OverviewTest {
    private val day = LocalDate.of(2024, 3, 1)
    private fun row(n: Int, kind: Kind = Kind.OUT, date: LocalDate = day) = Entry(
        at = date.stamp(LocalTime.of(n % 24, n % 60)),
        kind = kind, amount = (n + 1L) * 103, category = "其他"
    )

    @Test fun previewClipsRowsButNeverTheirSubtotals() {
        val rows = List(15) { row(it) } + row(1, Kind.IN) + row(4, Kind.REFUND)
        val overview = LedgerOverview(rows)
        assertEquals(rows.take(10), overview.recent.getValue(day))
        assertEquals(rows.totals(), overview.day(day))
        assertEquals(rows.totals(), overview.totals)
        assertEquals(setOf(1), overview.recordedDays)
    }

    @Test fun daysOutsideThePreviewRemainOnTheCalendar() {
        val rows = (1..28).map { row(it, date = day.withDayOfMonth(it)) }.reversed()
        val overview = LedgerOverview(rows)
        assertEquals((1..28).toSet(), overview.recordedDays)
        assertEquals((19..28).reversed().toList(), overview.recent.keys.map { it.dayOfMonth })
        assertEquals(1, overview.day(day).count)
        assertTrue(LedgerOverview(emptyList()).recordedDays.isEmpty())
    }

    @Test fun eachPointContainsExactlyTheVisibleTransactions() {
        val posted = List(800) { row(it, Kind.entries[it % 3], day.minusDays(it.toLong() / 2)) }
        val ledger = Ledger(posted + row(5).copy(review = "待确认") + row(6).copy(deleted = 1L))
        for (period in 0..4) {
            val spec = reportRange(period, day, day.minusDays(399), day, day)
            val report = MoneyReport(spec, ledger)
            val all = report.buckets.flatMap { it.rows }
            assertEquals(report.rows.map { it.id }.sorted(), all.map { it.id }.sorted())
            for (point in report.buckets) {
                val expense = Series.EXPENSE.included(point.rows)
                val income = Series.INCOME.included(point.rows)
                assertEquals(point.rows.size, expense.size + income.size)
                assertEquals(point.sums.expense, expense.totals().expense)
                assertEquals(point.sums.received, income.totals().received)
                assertEquals(point.sums, Series.NET.included(point.rows).totals())
                assertEquals(point.sums, Series.BOTH.included(point.rows).totals())
            }
        }
    }

    @Test fun refundsRemainInExpenseSeriesAndHaveAZeroLine() {
        val points = listOf(TrendPoint("1","1", listOf(row(4, Kind.REFUND))),
            TrendPoint("2","2",listOf(row(0))))
        val range = SeriesRange(Series.EXPENSE, points)
        assertEquals(-515L, range.low)
        assertEquals(103L, range.high)
        assertTrue(range.y(0L) in .01f.. .99f)
        assertEquals(1f, range.y(-515L))
        assertEquals(0f, range.y(103L))
        assertEquals(0, range.initial)
        val only = SeriesRange(Series.EXPENSE, points.take(1))
        assertEquals(0f, only.y(0L))
        assertEquals(1f, only.y(-515L))
        assertEquals(.5f, SeriesRange(Series.INCOME,points).y(0L))
    }

    @Test fun largeIncomeDoesNotFlattenTheExpenseScale() {
        val data = listOf(row(1), row(2, Kind.IN).copy(amount = LIMIT_FEN))
        val points = listOf(TrendPoint("1","1",data))
        assertEquals(206L, SeriesRange(Series.EXPENSE,points).high)
        assertEquals(LIMIT_FEN, SeriesRange(Series.INCOME,points).high)
        assertEquals(LIMIT_FEN, SeriesRange(Series.BOTH,points).high)
        assertEquals(LIMIT_FEN - 206L, SeriesRange(Series.NET,points).high)
    }
}
