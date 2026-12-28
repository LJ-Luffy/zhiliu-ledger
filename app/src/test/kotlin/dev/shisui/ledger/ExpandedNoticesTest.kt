package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Generated examples, not evidence of any provider's actual push template or availability. */
class ExpandedNoticesTest {
    private val date=1_798_235_485_000L
    private fun parse(source:String,title:String,body:String)=PaymentParser.parse(Notice(source,title,body,date))
    private fun expect(source:String,title:String,body:String,kind:Kind,fen:Long,via:String?=null):Entry {
        val entry=parse(source,title,body)
        val label="$source $title $body"
        assertNotNull(label,entry)
        assertEquals(label,kind,entry!!.kind)
        assertEquals(label,fen,entry.amount)
        assertTrue(label,entry.posted)
        if(via!=null)assertEquals(label,via,entry.via)
        entry.checkValid()
        return entry
    }

    @Test fun everyAppCanProcessAnExplicitReceiptAndRejectNonTransactions() {
        val bad=listOf("待付款，实付金额 8.90 元","订单已取消，支付金额 8.90 元","交易失败，付款 8.90 元",
            "验证码 123456，支付成功 8.90 元","支付成功立享优惠，限时 8.90 元","收到一张 8.90 元优惠券",
            "您已收款 8.90 元，累计收款 999.99 元","您已支付 8.90 美元","您已支付 8.90 元，退款申请已受理",
            "明天将自动扣费 8.90 元","账单已出，本期应还款 8.90 元","今日共 3 笔消费，支出 8.90 元",
            "您有一条新消息","已收到您反馈的订单问题 8.90元","本月累计支出 8.90 元")
        for(source in builtInSources.values) {
            val title=if(source==WECHAT)"微信支付" else source
            expect(source,title,"支付成功，实付 26.18 元",Kind.OUT,2618)
            expect(source,title,"收款成功，收款金额 32.65 元",Kind.IN,3265)
            expect(source,title,"退款成功，已退回人民币11.20元，原支付金额66.98元",Kind.REFUND,1120)
            for(body in bad)assertNull("$source $body",parse(source,title,body))
        }
    }

    @Test fun eachBankUsesItsOwnIdentityInSmsAndTheWallet() {
        for(app in sources.filter { it.group==SourceGroup.BANK }) {
            val body="您尾号6789的借记卡通过快捷支付支出人民币1,099.66元，余额123,456.78元"
            expect(app.name,"动账提醒",body,Kind.OUT,109966)
            expect(app.name,"账户变动通知","您账户存入 589.01 元，可用余额 8,999.60 元",Kind.IN,58901)
            expect(SMS,"信息","【${app.name}】$body",Kind.OUT,109966,app.institution)
            if(app.number.isNotEmpty()) {
                expect(SMS,app.number,body,Kind.OUT,109966,app.institution)
                expect(SMS,"+86${app.number}",body,Kind.OUT,109966,app.institution)
                expect(SMS,"${app.name}(${app.number})",body,Kind.OUT,109966,app.institution)
            }
            expect(ALIPAY,"支付成功","实付18.88元，付款方式：${app.name}储蓄卡(1234)",Kind.OUT,1888,app.institution)
        }
        assertNull(parse(SMS,"95588","【农业银行】支出人民币 13.55元"))
        assertNull(parse(SMS,"133123495588","【工商银行】消费人民币 13.55元"))
        assertNull(parse(SMS,"我的同事","【工商银行】已支付 13.55元"))
        assertNull(parse(SMS,"95588","卡余额 5970.31 元"))
        assertNull(parse(SMS,"95588","贷款额度 150,000.00元"))
        val msg=Notice(SMS,"95588","转账支出人民币 66.66元",date,limitSms=true)
        assertNull(PaymentParser.parse(msg))
        assertEquals(CMB,PaymentParser.parse(msg.copy(title="95555"))?.via)
    }

    @Test fun ordinaryOrdersAndChatMustNotBecomeReceipts() {
        val alerts=listOf("收到礼物 10元","购物车好物降价，实付10元","退款申请已提交 10.00 元",
            "订单已完成，实付 10 元","收到您的订单 10元","还差 10 元即可免运费","商品已发货，实付金额 10 元",
            "商品已签收，已支付10元","您有 10 元红包待领取","收到新消息，付款 10 元","司机已经接单，预计费用10元")
        for(source in orderSources) {
            for(body in alerts)assertNull("$source $body",parse(source,"订单通知",body))
            assertNull(parse(source,"支付成功","您有一条消息"))
        }
        expect("滴滴出行","扣款成功","本次行程扣款 18.90 元，付款方式 微信支付",Kind.OUT,1890,WECHAT)
        expect("美团外卖","支付成功","订单原价 80元，实付金额 45.90元，优惠金额 34.10元",Kind.OUT,4590)
        expect("网上国网","缴费成功","本次电费已缴费89.00元",Kind.OUT,8900)
        expect("闲鱼","款项已到账","货款已到账 158元",Kind.IN,15800)
        expect("淘宝","退款成功","退款金额 23.32元",Kind.REFUND,2332)
        assertNull(parse(WECHAT,"买菜群","已支付￥52.16"))
        assertNull(parse(QQ_PAY,"同学群","已向你转账 52.16元"))
        assertNull(parse(QQ_PAY,"QQ","小肖：付款成功，￥52.16"))
        expect(QQ_PAY,"QQ钱包","向商家付款成功，支付金额 52.16元",Kind.OUT,5216)
    }
}
