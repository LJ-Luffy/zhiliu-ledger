package dev.shisui.ledger

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PeriodCardsTest {
    private fun entry(at:Long, amount:Long=1L, kind:Kind=Kind.OUT) =
        Entry(at=at,kind=kind,amount=amount,category="转账")

    @Test fun keyboardGroupsIntegersWithoutInventingCents() {
        assertEquals("0.00",typedMoney(""))
        assertEquals("0.",typedMoney("0."))
        assertEquals("12,345.",typedMoney("12345."))
        assertEquals("34,567.8",typedMoney("34567.8"))
        assertEquals("999,999,999.99",typedMoney("999999999.99"))
        assertEquals("−999,999,999.99",money(-LIMIT_FEN))
    }

    @Test fun periodEndsJustBeforeMidnight() {
        val day=LocalDate.of(2024,2,29)
        val first=day.withDayOfMonth(1).stamp()
        val start=day.stamp()
        val end=day.plusDays(1).stamp()
        val rows=EntryTimeline(listOf(end,end-1,start,start-1,first,first-1).map {entry(it)})
        assertEquals(listOf(end-1,start),rows.within(day,true).map {it.at})
        assertEquals(listOf(end-1,start,start-1,first),rows.within(day,false).map {it.at})
        assertEquals(listOf(end),rows.within(day.plusDays(1),false).map {it.at})
    }

    @Test fun monthAndDayCardsAgreeWithYearBoundaryAndRefunds() {
        val day=LocalDate.of(2026,12,31)
        val rows=EntryTimeline(listOf(entry(day.plusDays(1).stamp(),8000),
            entry(day.stamp()+30,500,Kind.REFUND), entry(day.stamp(),1200),
            entry(day.minusDays(1).stamp(),10000,Kind.IN)))
        val daily=rows.within(day,true).totals()
        assertEquals(700L,daily.expense)
        assertEquals(-700L,daily.net)
        val monthly=rows.within(day,false).totals()
        assertEquals(9300L,monthly.net)
        assertEquals(3,monthly.count)
        assertEquals(8000L,rows.within(day.plusDays(1),false).totals().expense)
    }
}
