package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Invented values only. The account label is a constraint, never a sender credential. */
class CompactBankRefundTest {
    private val at=1_800_000_000_000L
    private val prefix="您尾号0000的招行账户境外消费"
    private val body=prefix+"退款人民币0.37"
    private val n=Notice(CMB,CMB,body,at,"bank-slot")
    private val sms=Notice(SMS,"95555",body,at+300,"sms-slot")

    private fun refund(input:Notice,fen:Long=37L) {
        val row=checkNotNull(PaymentParser.parse(input))
        assertTrue(row.posted)
        assertEquals(Kind.REFUND,row.kind)
        assertEquals(fen,row.amount)
        assertEquals(input.posted,row.at)
    }

    @Test fun shortBankStatementsAreRecognizedAcrossCardLabelsAndCnyFormats() {
        for(label in listOf("您的尾号为****0000的招商银行信用卡","您账户0000","您尾号0000的招行账户",
                "您的尾号0000的银行卡","您储蓄卡(0000)","您尾号0000的一卡通")) {
            for(verb in listOf("境外消费退款","境内消费退款","跨境消费退款","消费退款","快捷支付退款","支付退款")) {
                for(price in listOf("人民币0.37","人民币 0.37 元","CNY0.37","RMB 0.37","￥０．３７","0.37元"))
                    refund(n.copy(body=label+verb+price))
            }
        }
        refund(n.copy(title=body,body=""))
        refund(n.copy(title="招商银行 交易提醒",body=body+"，点击查看账单"))
        refund(n.copy(body=body+"，原交易金额17.65元，可用余额179.47元"))
        refund(n.copy(body=body.replace("0.37","0.01")),1L)
        refund(sms.copy(body="【招商银行】$body"))
        refund(sms.copy(body="$body【招行】"))
        refund(Notice(BOCOM,"信用卡交易提醒","信用卡尾号0000消费退款人民币0.37",at))
        refund(Notice(SMS,"95559",body.replace("招行","交行"),at,limitSms=true))
    }

    @Test fun onlyATrustedAndConsistentOriginAndAFinalMovementMayBook() {
        for(input in listOf(n.copy(hidden=true),n.copy(ambiguous=true),n.copy(origin="unknown"),
                n.copy(source="其他"),n.copy(body=body.replace("招行","交行")),
                n.copy(body=body.replace("招行","冻结")),n.copy(body="【交通银行】$body"),
                n.copy(body="$body【交通银行】"),sms.copy(title="95559"),sms.copy(origin="unknown"),
                sms.copy(title="未知号码"),sms.copy(body="【交通银行】$body"),
                Notice(WECHAT,"微信支付",body,at),Notice(ALIPAY,ALIPAY,body,at),
                Notice("其他","交易提醒",body,at,origin="local.fixture"))) {
            assertNull(PaymentParser.parse(input))
            assertNull(Ledger().inspectBank(input)?.capture)
        }
        assertNull(PaymentParser.parse(n.copy(title="退款通知",body=prefix+"人民币0.37")))
        for(title in listOf("退款申请通知","退款进度","境外消费退款失败","退款提醒设置","预计退款","退款待确认","退款已受理","退款预告"))
            assertNull(title,PaymentParser.parse(n.copy(title=title)))
        for(suffix in listOf("申请已受理","待银行处理","处理中","预计明日到账","退款失败","已撤销",
                "请确认退款","验证码000000","已提交","待入账","未成功","退款进度","申请退款"))
            assertNull(suffix,PaymentParser.parse(n.copy(body="$body，$suffix")))
        for(price in listOf("0.37","USD0.37","日元37","美元0.37","人民币***","人民币0.00",
                "人民币0.371","人民币0. 37","人民币0.3 7","人民币0..37","人民币0.37至0.47元",
                "人民币，原交易金额29.33元","，余额人民币49.30","人民币***，手续费人民币4.00"))
            assertFalse(price,PaymentParser.parse(n.copy(body=prefix+"退款"+price))?.posted==true)
        for(short in listOf("境外消费退款人民币0.37","退款人民币0.37","您的招行账户境外消费退款人民币0.37"))
            assertNull(PaymentParser.parse(n.copy(body=short)))
    }

    @Test fun compactAndExpandedCopiesDoNotTurnOneRefundIntoTwo() {
        fun read(text:String,expanded:String)=checkNotNull(NotificationFields(title=CMB,text=text,expanded=expanded)
            .notice(CMB,n.origin,at,at,n.key,at-1000))
        val paid=prefix+"人民币9.80"
        for(word in listOf("尾号","账户","境外","消费","退款","人民币")) {
            val broken=body.replace(word,word.take(1)+"\n"+word.drop(1))
            refund(read(broken,body))
            refund(read(body,broken))
            refund(read(broken,""))
        }
        refund(read(body,"$paid\n$body"))
        refund(read(body,"$body\n$paid"))
        assertEquals(Kind.OUT,PaymentParser.parse(read(paid,"$paid\n$body"))?.kind)
        assertTrue(read("","$paid\n$body").ambiguous)
        assertNull(PaymentParser.parse(read(body,body.replace("0.37","0.38"))))
        assertNull(PaymentParser.parse(read(body,"$body\n退款处理中")))
        assertNull(PaymentParser.parse(read(body,"已隐藏敏感通知内容")))
    }

    @Test fun debitAndRefundNetOnlyOnceIncludingPreviewReopenAndSms() {
        val paid=n.copy(body=prefix+"人民币0.37")
        val start=checkNotNull(Ledger().capture(paid)).ledger
        assertEquals(37L,start.posted.totals().expense)
        val decision=checkNotNull(start.inspectBank(n))
        assertTrue(decision.finding.available)
        assertEquals(Kind.REFUND,decision.finding.delivery.kind)
        assertEquals(37L,decision.finding.amount)
        assertEquals(1,start.entries.size)
        val booked=checkNotNull(decision.capture).ledger
        val restored=Codec.decode(Codec.encode(booked)).checkValid()
        assertEquals(Totals(37,0,37,2),restored.posted.totals())
        assertEquals(0L,restored.balance)
        assertEquals(0,restored.planMerge(booked).added)
        assertEquals(ResultTag.REPEAT,restored.capture(n)!!.tag)
        assertNull(restored.inspectBank(n)!!.capture)
        assertNull(restored.inspectBank(sms)!!.capture)
        val paired=checkNotNull(restored.capture(sms))
        assertEquals(ResultTag.PAIRED,paired.tag)
        assertEquals(restored.posted.totals(),paired.ledger.posted.totals())
        val row=restored.posted.single { it.kind==Kind.REFUND }
        val removed=restored.change(row.copy(deleted=at+1500,modified=at+1500))
        assertNull(removed.inspectBank(n)?.capture)
        val manual=Entry(at=at+1000,kind=Kind.REFUND,amount=37L,category="其他")
        assertNull(Ledger(listOf(manual)).inspectBank(n)?.capture)
    }
}
