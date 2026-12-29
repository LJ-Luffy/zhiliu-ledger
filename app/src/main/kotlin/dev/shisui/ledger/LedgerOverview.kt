package dev.shisui.ledger

import java.time.LocalDate
import java.time.ZoneId

/** The home feed is a preview. Daily subtotals and the calendar use the full selection. */
internal class LedgerOverview(rows: List<Entry>, zone: ZoneId = ZoneId.systemDefault()) {
    val totals = rows.totals()
    private val days = rows.groupByDay(zone)
    val recordedDays = days.keys.mapTo(linkedSetOf()) { it.dayOfMonth }
    val recent = rows.take(10).groupByDay(zone)
    fun day(date: LocalDate) = days.getValue(date).totals()
}
