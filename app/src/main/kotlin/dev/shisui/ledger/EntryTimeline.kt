package dev.shisui.ledger

import java.time.LocalDate
import java.time.ZoneId

/**
 * Immutable ledgers from disk are already newest-first. Validate that invariant once per
 * snapshot and reuse the existing list. An unsorted input (e.g. a synthetic report) gets
 * its own stable ordering without touching the ledger. Each range then costs two binary
 * searches and a view of just the matching rows. Equal timestamps stay together.
 */
internal class EntryTimeline(entries: List<Entry>) {
    private val rows = if ((1 until entries.size).all { entries[it - 1].at >= entries[it].at }) entries
        else entries.sortedByDescending { it.at }

    private fun firstAtOrBefore(time: Long): Int {
        var low = 0
        var high = rows.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (rows[mid].at > time) low = mid + 1 else high = mid
        }
        return low
    }

    fun inRange(window: LongRange): List<Entry> {
        if (window.isEmpty() || rows.isEmpty()) return emptyList()
        val from = firstAtOrBefore(window.last)
        val to = if (window.first == Long.MIN_VALUE) rows.size else firstAtOrBefore(window.first - 1)
        return rows.subList(from, to)
    }

    fun within(date: LocalDate, daily: Boolean, zone: ZoneId = ZoneId.systemDefault()): List<Entry> {
        val start = if (daily) date else date.withDayOfMonth(1)
        val end = if (daily) date else date.withDayOfMonth(date.lengthOfMonth())
        return inRange((start..end).timestamps(zone))
    }
}

internal fun Ledger.timelineFor(filter: String) = if (filter.isEmpty()) timeline
    else balances.firstOrNull { it.name == filter }?.timeline ?: EntryTimeline(emptyList())
