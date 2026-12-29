package dev.shisui.ledger

import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class EntryTimelineTest {
    private fun entry(at: Long, i: Int = 0) = Entry(id = "sample-$i", at = at, kind = Kind.entries[i % 3],
        amount = 211L + i, category = if (i % 2 == 0) "其他" else "转账", source = "示例")

    @Test fun allTimeWindowsAgreeWithInclusiveScanIncludingTiesAndUnsortedInput() {
        val random = Random(193)
        val rows = List(400) { entry(random.nextLong(0, 27), it) }
        val ordered = rows.sortedByDescending { it.at }
        for (input in listOf(rows, ordered, emptyList())) {
            val index = EntryTimeline(input)
            for (a in -1L..28L) for (b in -1L..28L) {
                val expected = input.filter { it.at in a..b }.sortedByDescending { it.at }
                assertEquals(expected, index.inRange(a..b))
            }
            assertEquals(input.size, index.inRange(Long.MIN_VALUE..Long.MAX_VALUE).size)
        }
    }

    @Test fun rangeViewsDoNotLeakFutureEdits() {
        val row = entry(1768831)
        val before = Ledger(listOf(row))
        val period = before.timeline.inRange(0L..2000000L)
        val after = before.change(row.copy(amount = 300L))
        assertEquals(211L, period.single().amount)
        assertEquals(300L, after.timeline.inRange(0L..2000000L).single().amount)
        assertSame(before.timeline, before.timelineFor(""))
        assertNotSame(before.timeline, after.timeline)
    }

    @Test fun localMidnightsIncludeShortLongAndSkippedDays() {
        for ((region, day) in listOf(
                "America/New_York" to LocalDate.of(2024, 3, 10),
                "America/New_York" to LocalDate.of(2024, 11, 3),
                "Pacific/Apia" to LocalDate.of(2011, 12, 30),
                "Asia/Shanghai" to LocalDate.of(2024, 2, 29))) {
            val zone = ZoneId.of(region)
            val times = (day..day).timestamps(zone)
            val rows = listOf(times.last + 1, times.last, times.first, times.first - 1)
                .sortedDescending().mapIndexed { i, at -> entry(at, i) }
            assertEquals(rows.filter { it.at in times }, EntryTimeline(rows).within(day, true, zone))
            val month = (day.withDayOfMonth(1)..day.withDayOfMonth(day.lengthOfMonth())).timestamps(zone)
            assertEquals(rows.filter { it.at in month }, EntryTimeline(rows).within(day, false, zone))
        }
    }

    @Test fun warmRangeLookupAtCapacityUsesLogarithmicReads() {
        var reads = 0
        val rows = object : AbstractList<Entry>() {
            override val size = MAX_ENTRIES
            override fun get(index: Int): Entry {
                reads++
                return entry((size - index).toLong(), index)
            }
        }
        val timeline = EntryTimeline(rows)
        reads = 0
        assertEquals(10000, timeline.inRange(60001L..70000L).size)
        assertTrue("range used $reads reads", reads <= 36)
    }

    @Test fun countsAgreeWithDrillDownForMixedGroupsAndEveryChartMode() {
        val day = LocalDate.of(2024, 2, 29)
        val book = Ledger(List(401) { entry(day.stamp() + it, it) })
        val spec = ReportSpec(4, day, day)
        val report = MoneyReport(spec, book)
        for (source in listOf(true, false)) for (income in listOf(true, false)) {
            for (part in if (source) report.bySource else report.byCategory) {
                val totals = EntryQuery(Page.CATEGORY, spec = spec, income = income, category = part.label,
                    byChannel = source).evaluate(book).totals
                assertEquals(totals.count, part.count(income))
                assertEquals(if (income) totals.received else totals.expense, part.amount(income))
            }
        }
        for (series in Series.entries) for (point in report.buckets) {
            assertEquals(series.included(point.rows).size, point.count(series))
        }
    }
}
