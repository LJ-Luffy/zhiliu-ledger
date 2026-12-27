package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class LinkedNoticeTest {
    private val instant=1798235485890L
    private val wx=Entry(kind=Kind.OUT,at=instant,modified=instant,amount=3280,category="餐饮",source=WECHAT,event=digest("wallet"))
    private val card=wx.copy(id=UUID.randomUUID().toString(),source=CMB,event=digest("card"),via=WECHAT)
    private val text=wx.copy(id=UUID.randomUUID().toString(),source=SMS,event=digest("text"),via=CMB)

    @Test fun threeReceiptsInAnyOrder() {
        val receipts=listOf(wx,card,text)
        for(first in receipts) for(second in receipts-first) {
            val third=(receipts-first-second).single()
            val group=Ledger().record(first).ledger.record(second).ledger.record(third).ledger.checkValid()
            assertEquals(3,group.entries.size)
            assertEquals(first.id,group.posted.single().id)
            assertEquals(2,group.evidence.getValue(first.id).size)
            assertTrue(group.pending.isEmpty())
            assertEquals(CMB,group.balances.single().name)
            assertEquals(3280L,group.entries.totals().expense)
            assertEquals(group.byId,Codec.decode(Codec.encode(group)).byId)
        }
    }

    @Test fun noCollapseBetweenDifferentBanksWalletsOrSeparateReceipts() {
        val group=Ledger().record(wx).ledger.record(card).ledger
        val other=text.copy(via=BOCOM)
        assertEquals(2,group.record(other).ledger.posted.size)
        assertEquals(2,group.record(wx.copy(source=ALIPAY,id=UUID.randomUUID().toString(),event=digest("other"))).ledger.posted.size)
        val manual=wx.copy(who="商户",category="交通",modified=instant+1000,account="家庭")
        val linked=Ledger(listOf(manual)).record(card).ledger
        assertEquals(manual,linked.posted.single())
        assertEquals("家庭",linked.balances.single().name)
        val two=Ledger(listOf(wx,wx.copy(id=UUID.randomUUID().toString(),event=digest("second"))))
        assertEquals(ResultTag.REVIEW,two.record(card).tag)
    }

    @Test fun expandedNoticeWithSameKeyAndWhenIsOnePayment() {
        val original=Notice(ALIPAY,"支付成功","实付32.80元",instant,"app-key",instant)
        val expanded=original.copy(posted=instant+500,body="实付32.80元，原价35.00元")
        val first=Ledger().record(PaymentParser.parse(original)!!).ledger
        assertEquals(ResultTag.REPEAT,first.record(PaymentParser.parse(expanded)!!).tag)
        assertEquals(ResultTag.BOOKED,first.record(PaymentParser.parse(expanded.copy(issued=instant+1000))!!).tag)
    }
    @Test fun notificationUpdateCanSupplyAPriceAndPairWithBank() {
        val initial=Notice(WECHAT,"微信支付","支付成功，请打开应用查看详情",instant,"key-1",instant)
        val first=Ledger().capture(initial)!!.ledger
        val id=first.pending.single().id
        val paid=initial.copy(posted=instant+1000,body="实付32.80元，商户：风铃咖啡，订单号：AB34901234")
        val completed=first.capture(paid)!!.ledger
        assertTrue(completed.pending.isEmpty())
        assertEquals(id,completed.posted.single().id)
        assertEquals("风铃咖啡",completed.posted.single().who)
        assertEquals(3280L,completed.posted.totals().expense)
        assertEquals(1,completed.capture(paid.copy(key="key-2"))!!.ledger.entries.size)
        val bankFirst=first.record(card).ledger.capture(paid)!!.ledger
        assertEquals(card.id,bankFirst.posted.single().id)
        assertTrue(bankFirst.pending.isEmpty())
        assertEquals(id,bankFirst.evidence.getValue(card.id).single().id)
        assertEquals(3280L,bankFirst.entries.totals().expense)
    }
    @Test fun noticeEnrichmentProtectsEditsAndOtherReceipts() {
        val original=Notice(ALIPAY,"支付成功","实付32.80元",instant,"key-1",instant)
        val extended=original.copy(body="实付32.80元，商户：风铃咖啡",posted=instant+2000)
        val first=Ledger().capture(original)!!.ledger
        val improved=first.capture(extended)!!.ledger
        assertEquals("餐饮",improved.posted.single().category)
        assertEquals("风铃咖啡",improved.posted.single().who)
        assertEquals(1,improved.capture(original.copy(posted=instant+3000))!!.ledger.entries.size)
        val numbered=extended.copy(body=extended.body+"，订单号：ZX98765555")
        val related=first.capture(numbered)!!.ledger.capture(numbered.copy(key="another-key"))!!.ledger
        assertEquals(1,related.posted.size)
        val changed=first.change(first.posted.single().copy(modified=instant+1,category="人情"))
        assertEquals(changed,changed.capture(extended)!!.ledger)
        val deleted=first.change(first.posted.single().copy(deleted=instant+1))
        assertEquals(deleted,deleted.capture(extended)!!.ledger)
        assertEquals(2,first.capture(extended.copy(key="unrelated"))!!.ledger.posted.size)
        assertEquals(2,first.capture(extended.copy(issued=instant+10))!!.ledger.posted.size)
        assertEquals(2,first.capture(extended.copy(posted=instant+120001))!!.ledger.posted.size)
    }
}
