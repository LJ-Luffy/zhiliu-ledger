package dev.shisui.ledger

import java.time.LocalTime
import java.time.ZonedDateTime

/** An already scheduled report can be delivered late on its own day, never the next morning. */
fun nextEvening(now: ZonedDateTime,minute: Int,sentDay: String?,previouslyQueued: Long): Long {
    val today=now.toLocalDate()
    val time=LocalTime.ofSecondOfDay(minute.coerceIn(0,1439)*60L)
    val due=today.atTime(time).atZone(now.zone).toInstant().toEpochMilli()
    val pending=due>=now.toInstant().toEpochMilli() || due==previouslyQueued
    return if(sentDay!=today.toString() && pending) due
        else today.plusDays(1).atTime(time).atZone(now.zone).toInstant().toEpochMilli()
}
