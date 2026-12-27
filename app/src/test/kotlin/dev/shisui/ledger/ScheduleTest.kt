package dev.shisui.ledger

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZonedDateTime

class ScheduleTest {
    @Test fun onlyDeliverOnceAndKeepDelayedReports() {
        val due=ZonedDateTime.parse("2026-12-27T21:30:00+08:00[Asia/Shanghai]")
        val stamp=due.toInstant().toEpochMilli()
        val tomorrow=due.plusDays(1).toInstant().toEpochMilli()
        val minute=21*60+30
        assertEquals(stamp,nextEvening(due.minusMinutes(2),minute,null,0))
        assertEquals(stamp,nextEvening(due.plusMinutes(25),minute,null,stamp))
        assertEquals(tomorrow,nextEvening(due.plusMinutes(25),minute,"2026-12-27",stamp))
        assertEquals(tomorrow,nextEvening(due.plusMinutes(1),minute,null,0))
        assertEquals(tomorrow,nextEvening(due.plusHours(5),minute,null,stamp))
        assertEquals(tomorrow,nextEvening(due.minusHours(1),minute,"2026-12-27",0))
        assertEquals(stamp+3600000,nextEvening(due.plusMinutes(5),minute+60,null,stamp))
    }
}
