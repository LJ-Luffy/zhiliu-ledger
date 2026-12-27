package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class NotificationFieldsTest {
    private val received=1_798_543_201_300L
    private val start=received-20_000L
    private fun NotificationFields.parse(source:String=ALIPAY,whenTime:Long=received)=
        notice(source,bySourceName.getValue(source).id,received,whenTime,"isolated",start)?.let { PaymentParser.parse(it) }

    @Test fun aSystemPrivacyPlaceholderCannotBecomeAPaymentFromOtherFields() {
        val receipt="支付成功 29.60 元"
        for(mask in listOf("已隐藏敏感通知内容","已隱藏敏感通知內容","系統已隱藏含有私密資訊的通知內容",
            "Sensitive notification content hidden")) {
            val input=NotificationFields(title=receipt,text=receipt)
            for(item in listOf(input.copy(text=mask),input.copy(expanded=mask),input.copy(lastLine=mask),
                    input.copy(message=LatestMessage(mask,time=received)))) {
                val hidden=item.notice(ALIPAY,"com.eg.android.AlipayGphone",received,received,"key",start)!!
                assertTrue(hidden.hidden)
                assertTrue(hidden.body.isEmpty() && hidden.title.isEmpty() && hidden.key.isEmpty())
                assertNull(Ledger().capture(hidden))
                assertNull(PaymentParser.parse(hidden.copy(body=receipt)))
                assertNull(item.notice(ALIPAY,"com.eg.android.AlipayGphone",received,received,"key",received+1))
            }
        }
    }

    @Test fun samePriceReceiptsWithDifferentOrderNumbersSurviveBothDeliveryOrders() {
        val a=NotificationFields(title="支付成功",text="实付 29.60 元",
            expanded="商家：晨光餐厅，余额 308.50元，订单号 TEST-EXPAND-01")
        val b=NotificationFields(title="支付成功",text="实付29.60元，订单号 TEST-EXPAND-01")
        val c=NotificationFields(title="支付成功",text="实付 29.60 元，订单号 SECOND-1234567")
        for(notices in listOf(listOf(a,b,c,c),listOf(c,c,b,a),listOf(a,c,a,b))) {
            var ledger=Ledger()
            notices.forEachIndexed { index,fields ->
                val t=received+index*700
                val message=fields.notice("交易样例","dev.zhiliu.fixture",t,t,"key-$index",start)!!
                ledger=ledger.capture(message)!!.ledger
            }
            assertEquals(2,ledger.posted.size)
            assertEquals(5920L,ledger.posted.sumOf { it.amount })
            assertEquals(1,ledger.posted.count { it.who=="晨光餐厅" })
        }
    }

    @Test fun doNotLoseTheAmountWhenExpandedTextIsJustAMerchant() {
        val info=NotificationFields(title="支付成功",text="实付 29.60 元",expanded="商家：晨光餐厅，余额 308.50元")
        val payment=info.parse()!!
        assertEquals(2960L,payment.amount)
        assertEquals("晨光餐厅",payment.who)
        assertEquals("餐饮",payment.category)
        assertNull(info.copy(expanded="验证码为428615").parse())
        assertNull(info.copy(text="交易未成功").parse())
        assertNull(info.copy(groupConversation=true).parse())
        assertEquals(2960L,info.copy(text="请查看详情",expanded="支付成功，实付 29.60 元").parse()!!.amount)
        assertEquals(2960L,info.copy(text="",expanded="",lastLine="实付 29.60 元").parse()!!.amount)
        assertFalse(info.copy(text="支出 29.60 元",expanded="付款 45 元").parse()?.posted==true)
    }

    @Test fun neverBackfillOnGrantReEnableOrNotificationUpdate() {
        val data=NotificationFields(title="微信",text="微信支付：付款成功 1.00元",expanded="支付成功，实付 33.33 元",
            message=LatestMessage("付款成功 20.00元","微信支付",received-100))
        val current=data.parse(WECHAT)!!
        assertEquals(2000L,current.amount)
        assertEquals(received,current.at)
        assertNull(data.copy(message=data.message!!.copy(time=start-1)).parse(WECHAT))
        assertNull(data.copy(message=data.message.copy(text="")).parse(WECHAT))
        assertNull(data.copy(message=data.message.copy(sender="同学")).parse(WECHAT))
        assertNull(data.copy(title="同事群").parse(WECHAT))
        assertNull(data.parse(WECHAT,start-1))
        assertNull(data.notice(WECHAT,"com.tencent.mm",start-1,received,"",start))
        assertNull(data.notice(WECHAT,"com.tencent.mm",received,received,"",0L))
    }

    @Test fun bankMessageRequiresARecognizedSenderAndTheCorrectTimeWindow() {
        val data=NotificationFields(title="信息",message=LatestMessage("转账支出 19.90 元","95533",received-100))
        assertEquals("建设银行",data.parse(SMS)!!.via)
        assertNull(data.copy(message=data.message!!.copy(sender="13900000000")).parse(SMS))
        assertNull(data.copy(groupConversation=true).parse(SMS))
        val old=data.notice(SMS,SMS_ID,received,received,"",start,expandedSmsSince=received-50)!!
        assertTrue(old.limitSms)
        assertNull(PaymentParser.parse(old))
    }
}
