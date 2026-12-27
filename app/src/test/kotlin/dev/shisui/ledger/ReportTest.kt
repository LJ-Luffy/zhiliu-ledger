package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ReportTest {
    private val day=LocalDate.of(2024,2,29)
    private fun row(d: LocalDate,cents: Long,kind: Kind=Kind.OUT,time: LocalTime=LocalTime.NOON)=
        Entry(at=d.stamp(time),kind=kind,amount=cents,category="转账")
    @Test fun endpointsAndLeapDay() {
        val a=day.minusDays(3)
        val list=Ledger(listOf(row(a.minusDays(1),9900),row(a,1,time=LocalTime.MIN),row(day,199,time=LocalTime.of(23,59,59,999000000)),
            row(day,50,Kind.REFUND),row(day,700,Kind.IN),row(day.plusDays(1),1200),row(day,55).copy(review="待确认"),row(day,58).copy(deleted=now())))
        val r=MoneyReport(ReportSpec(4,a,day),list)
        assertEquals(4L,r.spec.days)
        assertEquals(150L,r.totals.expense)
        assertEquals(550L,r.totals.net)
        assertEquals(38L,r.mean)
        assertEquals(1,r.pending)
        assertEquals(9900L,r.previous.expense)
        assertEquals(4,r.buckets.size)
        assertEquals(29L,reportRange(2,day,day,day,day.plusDays(4)).days)
        assertEquals(366L,reportRange(3,day,day,day,day.plusYears(1)).days)
        assertThrows(IllegalArgumentException::class.java) { ReportSpec(4,day,a) }
    }
    @Test fun weeklyYearBoundary() {
        val fri=LocalDate.of(2027,1,1)
        val window=reportRange(1,fri,day,day,fri.plusDays(4))
        assertEquals("2026-12-28",window.start.toString())
        assertEquals("2027-01-03",window.end.toString())
        assertEquals(7L,window.days)
        assertEquals(5L,reportRange(1,fri,day,day,fri).days)
        assertEquals("2026-12-27",window.previous.endInclusive.toString())
    }
    @Test fun allBucketTotalsMatch() {
        val rows=Ledger((0L..888L).map { row(day.minusDays(it),it+1,Kind.entries[(it%3).toInt()]) })
        for (period in 0..4) for (k in listOf(0L,1L,7L,30L,400L,888L)) {
            val r=MoneyReport(reportRange(period,day.minusDays(k),day.minusDays(k),day,day),rows)
            assertEquals(r.totals.count,r.buckets.sumOf { it.sums.count })
            assertEquals(r.totals.expense,r.buckets.sumOf { it.sums.expense })
            assertEquals(r.totals.received,r.buckets.sumOf { it.sums.received })
            assertEquals(r.totals.net,r.byCategory.sumOf { it.sums.net })
            assertEquals(r.totals.net,r.bySource.sumOf { it.sums.net })
        }
    }
}
