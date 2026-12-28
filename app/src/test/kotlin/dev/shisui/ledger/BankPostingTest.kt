package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Synthetic postings. Never add a user's card suffix, time, reference or screenshot here. */
class BankPostingTest {
    private val at=1_800_000_000_000L
    private val prefix="您账户0000于05月12日08:25在"
    private val debit=prefix+"财付通快捷支付73.60元"
    private val order=prefix+"拼多多支付快捷支付18.50元"
    private val refund=prefix+"拼多多支付退款18.50元"
    private fun notice(body:String, source:String=CMB, title:String=source)=
        Notice(source,title,body,at,"same-key",at)
    private fun parse(body:String)=PaymentParser.parse(notice(body))

    @Test fun sameIdTimeAndAmountStillGiveAPaymentAndARefundInEitherOrder() {
        for (sequence in listOf(listOf(debit,order,refund,refund,order), listOf(refund,order,debit,order,refund))) {
            var ledger=Ledger()
            for((i,text) in sequence.withIndex()) {
                val capture=ledger.capture(notice(text).copy(posted=at+i)) ?: error("Dropped receipt $i")
                assertEquals(if(i<3)ResultTag.BOOKED else ResultTag.REPEAT,capture.tag)
                ledger=capture.ledger.checkValid()
            }
            assertEquals(3,ledger.posted.size)
            assertTrue(ledger.pending.isEmpty())
            assertEquals(Totals(9210L,0L,1850L,3),ledger.posted.totals())
            assertEquals(7360L,ledger.posted.totals().expense)
            assertEquals(-7360L,ledger.balance)
            assertEquals(CMB,ledger.balances.single().name)
            assertEquals(2,ledger.posted.count {it.who=="拼多多" && it.category=="购物"})
            assertEquals(Kind.REFUND,ledger.posted.single {it.kind==Kind.REFUND}.kind)
            assertEquals(ledger.posted,Codec.decode(Codec.encode(ledger)).posted)
        }
    }

    @Test fun channelIsNotASecondMerchantAndTheRealShopWins() {
        val bank=notice(debit)
        val wallet=Notice(WECHAT,"微信支付","付款成功，商户：小川面馆，支付金额73.60元",at+1,"wx")
        val payment=parse(debit)!!
        assertEquals(WECHAT,payment.via)
        assertEquals(7360L,payment.amount)
        assertFalse(payment.who.contains("快捷"))
        for(sequence in listOf(listOf(bank,wallet),listOf(wallet,bank))) {
            val ledger=sequence.fold(Ledger()) { book,n -> book.capture(n)!!.ledger }.checkValid()
            assertEquals("小川面馆",ledger.posted.single().who)
            assertEquals(1,ledger.evidence.values.flatten().size)
            assertEquals(CMB,ledger.balances.single().name)
            assertEquals(7360L,ledger.posted.totals().expense)
        }
    }

    @Test fun spacingFullWidthAndBalanceDoNotChangeTheTransaction() {
        for(s in listOf(debit, debit.replace("快捷支付","快\n捷 支 付"),
                debit.replace("付通","付\u200b通").replace("73.60元","７３．６０ 元，余额人民币1,254.66元"))) {
            assertEquals(Kind.OUT,parse(s)?.kind)
            assertEquals(7360L,parse(s)?.amount)
        }
        for(s in listOf(refund,refund+"，可用余额 630.70 元。",refund.replace("支付退款","支 付 退\n款"),
                refund.replace("账户0000","的尾号0000的借记卡").replace("18.50元","人民币18.50元"),
                refund.replace("账户0000","账户(尾号0000)").replace("18.50","￥１８．５０"))) {
            val row=parse(s)
            assertEquals(s,Kind.REFUND,row?.kind)
            assertEquals(s,1850L,row?.amount)
            assertEquals("拼多多",row?.who)
        }
        assertEquals(350L,parse(prefix+"财付通快捷支付退款3.50元，原支付金额18.50元")?.amount)
        assertEquals(Kind.REFUND,PaymentParser.parse(notice(refund,SMS,"95555"))?.kind)
    }

    @Test fun doNotInferCreditsFromARequestOfferOrderOrDifferentCurrency() {
        val invalid=listOf(
            refund+"，预计一个工作日内到账", refund+"，预计3天后到账",refund+"，资金将在稍后到账",
            refund+"，退款处理中",refund+"，退款失败",refund+"，待银行确认",refund+"，已提交申请",
            refund+"，验证码123456",refund+"，未入账",refund+"，已撤销",refund+"，审核通过",
            refund+"，待收款",refund+"，交易已拒绝",refund+"，申请已提交",refund+"，仅为示例",
            prefix+"拼多多申请支付退款18.50元",prefix+"拼多多支付退款申请18.50元",
            prefix+"拼多多支付退款18.50美元",prefix+"拼多多支付退款0.00元",
            prefix+"拼多多支付退款18.501元",prefix+"拼多多支付退款，余额18.50元",
            "拼多多支付退款进度提醒18.50元","您可在拼多多支付退款18.50元",
            "这是一条提醒，退款18.50元","您的退款申请已受理，预计明日到账18.50元",
            "退款成功后预计3个工作日到账18.50元", "您申请的退款18.50元将在3个工作日到账"
        )
        for(body in invalid)assertFalse(body,parse(body)?.posted==true)
        for(source in listOf(WECHAT,"拼多多",ALIPAY,"新增应用")) {
            val n=notice(refund,source,if(source==WECHAT)"微信支付" else source)
            assertNull(source,PaymentParser.parse(n))
        }
        assertNull(PaymentParser.parse(notice(refund,SMS,"陌生号码")))
        assertNull(PaymentParser.parse(notice(refund).copy(hidden=true)))
    }
}
