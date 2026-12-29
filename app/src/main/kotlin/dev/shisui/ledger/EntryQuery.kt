package dev.shisui.ledger

import java.time.LocalDate

/** One query, one snapshot. Group headings, search count and sums refer to the same transactions. */
internal data class EntryQuery(
    val page: Page,
    val filter: Int = 0,
    val query: String = "",
    val spec: ReportSpec? = null,
    val income: Boolean = false,
    val category: String = "",
    val byChannel: Boolean = false,
    val account: String = "",
    val day: LocalDate? = null,
    val daily: Boolean = false
) {
    fun summary(totals: Totals): List<Pair<String, Long>> = with(totals) {
        when {
            filter == 3 -> listOf("退款合计" to refunds)
            filter == 2 || page == Page.CATEGORY && income -> listOf("收入合计" to received)
            filter == 1 && page == Page.SEARCH -> listOf("支出合计" to paid)
            filter == 1 || page == Page.CATEGORY -> buildList {
                if (refunds > 0L) add("其中退款" to refunds)
                add("净支出" to expense)
            }
            else -> listOf("净支出" to expense, "收入" to received)
        }
    }

    fun evaluate(book: Ledger, checkActive: () -> Unit = {}): EntrySections {
        val rows = when (page) {
            Page.PENDING -> book.pending
            Page.TRASH -> book.trash
            Page.CATEGORY -> {
                val span = checkNotNull(spec).interval.timestamps()
                book.timeline.inRange(span).filter { e ->
                    (e.kind == Kind.IN) == income &&
                        (if (byChannel) e.source else e.category) == category
                }
            }
            Page.BILLS, Page.SEARCH -> {
                val limited = page == Page.BILLS
                val base = if (limited) book.timelineFor(account).within(checkNotNull(day), daily) else book.posted
                if (filter == 0 && query.isEmpty()) base else base.filterIndexed { i, e ->
                    if (i % 128 == 0) checkActive()
                    // "净支出" includes refunds, "支出" in global search means outgoing transactions only.
                    val include = when (filter) {
                        1 -> e.kind == Kind.OUT || limited && e.kind == Kind.REFUND
                        2 -> e.kind == Kind.IN
                        3 -> e.kind == Kind.REFUND
                        else -> true
                    }
                    include && (query.isEmpty() || book.matchesReceipt(e, query))
                }
            }
            else -> error("该页面没有账单列表")
        }
        checkActive()
        return EntrySections(rows.groupByDay(), rows.totals())
    }
}

internal class EntrySections(val days: Map<LocalDate,List<Entry>>, val totals: Totals)
