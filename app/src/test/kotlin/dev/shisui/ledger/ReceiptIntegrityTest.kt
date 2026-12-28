package dev.shisui.ledger

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ReceiptIntegrityTest {
    private val at=1_800_000_000_000L
    private val payment="您账户0000于05月12日08:21在财付通快捷支付73.60元"
    private val refund="您账户0000于05月12日08:25在拼多多支付退款18.50元"
    private val amount=1850L
    private fun bank(body:String=payment)=Notice(CMB,CMB,body,at,"same",at)
    private val wallet=Notice(WECHAT,"微信支付","支付成功，商户：测试商户，实付73.60元",at+10,"test-wallet")

    @Test fun linkedBankSourcesAndPaymentRailsAreSearchableWithoutDoubleCounting() {
        for (seq in listOf(listOf(wallet,bank()),listOf(bank(),wallet))) {
            val book=seq.fold(Ledger()) { b,n->b.capture(n)!!.ledger }.checkValid()
            for(query in listOf("财付通",CMB,WECHAT,"测试商户","73.60","支出")) {
                val found=book.posted.filter { book.matchesReceipt(it,query) }
                assertEquals(query,1,found.size)
                assertEquals(query,7360L,found.totals().expense)
            }
            assertFalse(book.matchesReceipt(book.posted.single(),"另一个商户"))
        }
    }

    @Test fun aRefundDraftKeepsTheAccountWithoutModifyingThePaymentOrCopyingItsId() {
        val book=Ledger().capture(wallet)!!.ledger.capture(bank())!!.ledger
        val expense=book.posted.single()
        val draft=EntryDraft(null,LocalDate.of(2027,9,3))
        draft.fillRefund(expense,book.accountFor(expense))
        assertEquals(Kind.REFUND,draft.kind.value)
        assertEquals("73.60",draft.digits.value)
        assertTrue(draft.resetAmount.value)
        assertEquals(expense.category,draft.category.value)
        assertEquals(expense.who,draft.who.value)
        assertEquals(CMB,draft.account.value.ifBlank { draft.source.value })
        assertEquals(LocalDate.of(2027,9,3),draft.day.value)
        assertEquals("",draft.memo.value)
        assertEquals(7360L,book.posted.totals().expense)
        assertEquals(Kind.OUT,book.posted.single().kind)
    }

    @Test fun anAutomaticRefundWarnsAgainstManualDoubleEntryAndViceVersa() {
        val posted=PaymentParser.parse(bank(refund))!!
        val manual=Entry(at=at+3_600_000,kind=Kind.REFUND,amount=amount,category="购物",who="拼多多",source=CMB)
        for(existing in listOf(posted,posted.copy(review="请核对"))) {
            assertEquals(existing,Ledger(listOf(existing)).similarRefund(manual))
        }
        for(existing in listOf(posted.copy(at=at-86_400_000),posted.copy(deleted=at+10),
                posted.copy(amount=111L),posted.copy(who="其他商城"),posted.copy(kind=Kind.OUT),
                posted.copy(account=BOCOM))) assertNull(Ledger(listOf(existing)).similarRefund(manual))
        val incoming=Ledger(listOf(manual)).capture(bank(refund))!!
        assertEquals(ResultTag.REVIEW,incoming.tag)
        assertEquals(amount,incoming.ledger.posted.totals().refunds)
        assertEquals(1,incoming.ledger.pending.size)
    }

    @Test fun sameOrderAndRefundAmountCanHaveDifferentRefundNumbers() {
        for(source in listOf(CMB,ALIPAY,"拼多多")) {
            val content="退款已到账，原订单号 ORDER-00000001，退款金额18.50元，退款单号 RF-00000001"
            val first=Notice(source,source,content,at,"one",at)
            val next=first.copy(body=content.replace("RF-00000001","RF-00000002"),posted=at+1)
            val repeat=first.copy(key="more",posted=at+2,issued=at+2)
            val ledger=listOf(first,next,repeat).fold(Ledger()) { b,n->b.capture(n)!!.ledger }
            assertEquals(source,2,ledger.posted.size)
            assertEquals(source,3700L,ledger.posted.totals().refunds)
        }
    }

    @Test fun theSameOSKeyCannotSilentlyDiscardTwoDifferentBankPostings() {
        val first=bank()
        val second=bank(payment.replace("08:21","08:22")).copy(posted=at+800)
        val initial=Ledger().capture(first)!!.ledger
        val result=initial.capture(second)!!
        assertEquals(ResultTag.BOOKED,result.tag)
        assertEquals(14720L,result.ledger.posted.totals().expense)
        assertEquals(ResultTag.REPEAT,result.ledger.capture(second.copy(posted=at+1100))!!.tag)
        val update=first.copy(posted=at+1200,body=payment+"，可用余额612.70元")
        assertEquals(ResultTag.REPEAT,result.ledger.capture(update)!!.tag)
    }

    @Test fun legacyShortcutChannelIsStillTheSameReceiptAfterAnUpdate() {
        val old=PaymentParser.parse(bank())!!.copy(who="财付通快捷",trade=bank().postedReference("财付通快捷"),
            event=digest("v1.2.0 test receipt"))
        val book=Ledger(listOf(old))
        val after=book.capture(bank().copy(posted=at+30))!!
        assertEquals(ResultTag.REPEAT,after.tag)
        assertEquals(book,after.ledger)
    }

    @Test fun aFullBankPostingMustNeverBecomeAnAmountFragmentOrSecurityCode() {
        for(text in listOf(payment.replace("73.60","7 3.60"),payment.replace("73.60","73. 60"),
                payment.replace("73.60","7 3. 60"),payment.replace("73.60","73 .60"))) {
            assertFalse(PaymentParser.parse(bank(text))?.posted==true)
        }
        val unsafe=listOf("验证码 123456，本次消费88元","退款正在处理中，退款18.50元",
            "原交易支出73.60元，实际到账金额以银行为准")
        for(tail in unsafe) {
            val n=NotificationFields(title=CMB,text=refund,expanded=refund+"\n"+tail).notice(
                CMB,"cmb.pb",at,at,"key",at-1)!!
            assertNull(tail,Ledger().capture(n))
        }
    }
}
