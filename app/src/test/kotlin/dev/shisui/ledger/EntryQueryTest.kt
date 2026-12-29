package dev.shisui.ledger

import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class EntryQueryTest {
    private val today = LocalDate.of(2024, 3, 31)
    private val purchase = Entry(at = today.stamp(LocalTime.NOON), kind = Kind.OUT, amount = 4200L,
        category = "购物", who = "山风商店", source = "移动支付", account = "测试账户")
    private fun row(kind: Kind, amount: Long, day: LocalDate = today) = Entry(
        at = day.stamp(LocalTime.of(8, 5)), kind = kind, amount = amount,
        category = "购物", source = "移动支付", account = "测试账户")
    private val refund = row(Kind.REFUND, 2200L)
    private val income = row(Kind.IN, 1200L)
    private val earlier = row(Kind.OUT, 100L, today.minusDays(1))
    private val lastMonth = row(Kind.OUT, 400L, today.minusMonths(1))
    private val otherAccount = row(Kind.IN, 3100L).copy(account = "另一张卡", source = "银行转账")
    private val linked = row(Kind.OUT, 4200L).copy(parent = purchase.id, memo = "织物手作")
    private val pending = row(Kind.OUT, 800L).copy(review = "不确定")
    private val deleted = row(Kind.IN, 900L).copy(deleted = 1L)
    private val book = Ledger(listOf(purchase, linked, pending, deleted, refund, income, otherAccount, earlier, lastMonth))
    private val bills = EntryQuery(Page.BILLS, account = "测试账户", day = today)
    private val search = EntryQuery(Page.SEARCH)

    @Test fun periodAndAccountLimitsApplyTogether() {
        assertEquals(Totals(4300L, 1200L, 2200L, 4), bills.evaluate(book).totals)
        assertEquals(Totals(4200L, 1200L, 2200L, 3), bills.copy(daily = true).evaluate(book).totals)
        assertEquals(4300L, bills.copy(account = "").evaluate(book).totals.received)
        assertEquals(0, bills.copy(account = "未使用").evaluate(book).totals.count)
        assertEquals(6, search.evaluate(book).totals.count)
    }

    @Test fun periodNetExpenseAndSearchPaymentsDifferIntentionally() {
        assertEquals(Totals(4300L, 0L, 2200L, 3), bills.copy(filter = 1).evaluate(book).totals)
        assertEquals(Totals(4700L, 0L, 0L, 3), search.copy(filter = 1).evaluate(book).totals)
        assertEquals(Totals(0L, 4300L, 0L, 2), search.copy(filter = 2).evaluate(book).totals)
        assertEquals(Totals(0L, 0L, 2200L, 1), search.copy(filter = 3).evaluate(book).totals)
    }

    @Test fun evidenceResolvesToItsPostedEntryOnlyOnce() {
        for (query in listOf("织物", "山风", "42.00")) {
            val matches = search.copy(query = query).evaluate(book)
            assertEquals(listOf(purchase), matches.days.getValue(today))
            assertEquals(1, matches.totals.count)
        }
        assertEquals(listOf(pending), EntryQuery(Page.PENDING).evaluate(book).days.getValue(today))
        assertEquals(listOf(deleted), EntryQuery(Page.TRASH).evaluate(book).days.getValue(today))
    }

    @Test fun reportDrillDownUsesSourceOrCategoryAndExactInclusiveBounds() {
        val detail = EntryQuery(Page.CATEGORY, spec = ReportSpec(4, today, today), category = "购物")
        assertEquals(listOf(purchase, refund), detail.evaluate(book).days.getValue(today))
        assertEquals(4300L, detail.copy(income = true).evaluate(book).totals.received)
        assertEquals(1200L, detail.copy(category = "移动支付", byChannel = true, income = true)
            .evaluate(book).totals.received)
    }

    @Test fun headingSummarisesOnlyTheSelectedKinds() {
        fun totals(request: EntryQuery) = request.summary(request.evaluate(book).totals)
        assertEquals(listOf("退款合计" to 2200L), totals(bills.copy(filter = 3)))
        assertEquals(listOf("收入合计" to 4300L), totals(search.copy(filter = 2)))
        assertEquals(listOf("支出合计" to 4700L), totals(search.copy(filter = 1)))
        assertEquals(listOf("其中退款" to 2200L, "净支出" to 2100L), totals(bills.copy(filter = 1)))
        assertEquals(listOf("净支出" to 2100L, "收入" to 1200L), totals(bills))
    }

    @Test fun obsoleteQueriesStopBeforeScanningTheWholeLedger() {
        var checks = 0
        assertThrows(CancellationException::class.java) {
            search.copy(query = "不存在").evaluate(Ledger(List(1500) { purchase })) {
                if (++checks == 2) throw CancellationException()
            }
        }
        assertEquals(2, checks)
    }
}
