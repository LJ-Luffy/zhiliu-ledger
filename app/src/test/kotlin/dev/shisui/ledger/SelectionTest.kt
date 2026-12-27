package dev.shisui.ledger

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SelectionTest {
    private val first=LocalDate.of(2024,2,1)
    private val last=LocalDate.of(2024,3,18)
    @Test fun dateRangeWorksAcrossLeapDayAndYear() {
        val initial=DaySelection(first,last)
        val start=initial.select(first.plusDays(27))
        assertTrue(start.choosingEnd)
        val range=start.select(last.withDayOfMonth(1))
        assertEquals(3L,range.length)
        assertFalse(range.choosingEnd)
        assertEquals(47L,initial.length)
        assertEquals(2L,initial.select(LocalDate.of(2023,12,31)).select(LocalDate.of(2024,1,1)).length)
    }
    @Test fun reverseStartsOverWithoutInvalidPeriod() {
        val initial=DaySelection(first,last,true)
        val newFirst=initial.select(first.minusDays(1))
        assertEquals(1L,newFirst.length)
        assertTrue(newFirst.choosingEnd)
        assertEquals(2L,newFirst.select(first).length)
        assertEquals(1L,newFirst.select(newFirst.first).length)
    }
}
