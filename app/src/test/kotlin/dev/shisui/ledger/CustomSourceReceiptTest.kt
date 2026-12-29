package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class CustomSourceReceiptTest {
    private val time=1_800_000_000_000L
    private fun notice(text:String,title:String="交易通知",id:Int=1)=
        Notice("LocalCash",title,text,time+id,"demo-$id",origin="demo.local.cash")

    @Test fun customPaymentRefundAndRepeatCallbacks() {
        val messages=listOf("已向湖边书屋支付23.74元","退款23.74元已到账",
            "支付失败，未扣款101.99元","付款成功，支付金额7.29元","收到转账12.40元，已到账")
        var b=Ledger()
        for((i,body) in messages.withIndex()) {
            val n=notice(body,id=i)
            if(i==2) {
                assertNull(b.capture(n))
                continue
            }
            val result=checkNotNull(b.capture(n)) { body }
            assertEquals(ResultTag.BOOKED,result.tag)
            b=result.ledger
            assertEquals(ResultTag.REPEAT,b.capture(n)?.tag)
        }
        val copy=Codec.decode(Codec.encode(b)).checkValid()
        assertEquals(4,copy.posted.size)
        assertEquals(729L,copy.posted.filter { it.kind==Kind.OUT }.sumOf { it.amount }-
            copy.posted.filter { it.kind==Kind.REFUND }.sumOf { it.amount })
        assertEquals(1240L,copy.posted.single { it.kind==Kind.IN }.amount)
        assertEquals("湖边书屋",copy.posted.single { it.kind==Kind.OUT && it.amount==2374L }.who)
    }

    @Test fun customReceiptAndCardAlertCountOnceInEitherOrderWithoutGuessing() {
        for((body,action) in listOf("已向湖边书屋支付23.74元" to "快捷支付",
            "退款23.74元已到账" to "快捷支付退款")) {
            val app=notice(body)
            val bank=Notice(CMB,CMB,"您账户0000于05月12日08:25在财付通"+action+"23.74元",time+1_000,"bank")
            for((first,second) in listOf(app to bank,bank to app)) {
                val one=checkNotNull(Ledger().capture(first)) { first.body }
                assertEquals(ResultTag.BOOKED,one.tag)
                val two=checkNotNull(one.ledger.capture(second)) { second.body }
                assertEquals(second.body,ResultTag.REVIEW,two.tag)
                assertEquals(1,two.ledger.posted.size)
                assertEquals(1,two.ledger.pending.size)
                assertEquals(ResultTag.REPEAT,two.ledger.capture(second)?.tag)
                assertEquals(ResultTag.REPEAT,two.ledger.capture(first)?.tag)
                assertEquals(ResultTag.BOOKED,one.ledger.capture(second.copy(posted=time+150_000,key="later"))?.tag)
            }
        }
    }

    @Test fun strictNotificationHeadingsAndFullRmbValues() {
        for((title,body,kind) in listOf(
            Triple("支付提醒","您已向幸福茶室付款人民币32.85元",Kind.OUT),
            Triple("交易通知","已向湖边书屋支付 32.85 元",Kind.OUT),
            Triple("交易提醒","已向湖边书屋支付￥32.85",Kind.OUT),
            Triple("退款通知","退款 32.85 元已到账。",Kind.REFUND),
            Triple("交易通知","退款人民币32.85元，已到账",Kind.REFUND),
            Triple("收款提醒","您收到转账32.85元，已到账",Kind.IN),
            Triple("转账提醒","已收到转账 32.85元已到账",Kind.IN)
        )) {
            val e=checkNotNull(PaymentParser.parse(notice(body,title))) { body }
            assertEquals(kind,e.kind)
            assertEquals(3285L,e.amount)
            assertTrue(e.posted)
        }
    }

    @Test fun noForwardedTextOrPartialPendingAndRewardClaims() {
        for(body in listOf("已向湖边书屋支付23.74元","退款23.74元已到账","收到转账12.40元，已到账")) {
            for(title in listOf("朋友","系统消息","营销通知","快递提醒","")) {
                assertNull(title,PaymentParser.parse(notice(body,title)))
            }
            assertNull(PaymentParser.parse(notice(body).copy(origin="")))
            assertNull(PaymentParser.parse(notice(body).copy(source=WECHAT,origin="com.tencent.mm")))
            assertNull(PaymentParser.parse(notice(body).copy(source=SMS,origin=SMS_ID)))
            for(bad in listOf("原消息：$body","$body，验证码123456","$body 可获赠礼品",
                "$body 后领取奖励","$body，实际未到账","$body，另有一笔99元","$body，交易失败")) {
                assertNull(bad,PaymentParser.parse(notice(bad)))
            }
        }
        for(body in listOf("退款23.74元预计到账","退款处理中23.74元","退款23.74元已到账吗",
            "收到转账12.40元，待到账","收到转账12.40元，请确认","已向您支付42.11元","已向你付款9元",
            "已向湖边书屋支付3.141元","已向湖边书屋支付3 2.85元","退款23元到账可领奖",
            "已向书屋支付20元可获赠","已向书屋支付2元另向小店支付7元","请向某商家付款21元","退款优惠券23.74元已到账",
            "退款23.74美元已到账","已向书屋支付99,55元","已向书屋支付12.34万","已向湖边书屋支付0元")) {
            assertNull(body,PaymentParser.parse(notice(body)))
        }
    }
}
