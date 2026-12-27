package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class WalletSafetyTest {
    private fun parsed(body:String,source:String=WECHAT,title:String="微信支付")=
        PaymentParser.parse(Notice(source,title,body,1_797_643_213_521L))

    @Test fun directionAndRedPackets() {
        val sent=listOf(
            "你向阿水发了一个红包，金额为 8.88 元",
            "你已发出一个微信红包 8.88元",
            "你发送了一个普通红包 ¥8.88",
            "你给小陈发红包8.88元",
            "你转给小陈 8.88元",
            "你已转给阿丽人民币8.88元",
            "你向小周转帐 8.88元",
            "你转了 8.88 元给小风",
            "你收到付款成功通知，实付8.88元",
            "支付成功，已付款8.88元，商户：收入便利店",
            "你付款成功，支付金额：￥８．８８，优惠券抵扣 ￥１．０１"
        )
        val received=listOf(
            "你已收下小张的红包8.88元","小程给你转账 8.88元，已到账","你领取了阿水的红包 ¥8.88",
            "小云向你付款 8.88 元","收款成功，付款人：周五，收款金额：8.88 元","小鱼转给了你 8.88元",
            "你收到来自小张的转账 8.88 元","你收到小明的付款 8.88元"
        )
        val returned=listOf(
            "你发出的红包无人领取，已原路退回8.88元",
            "红包未领取，已退回 8.88 元",
            "转账已退还 8.88元，原因：对方未领取",
            "退款成功，原支付金额人民币99元，实际退款金额为8.88元",
            "支付成功后发生退款，原价20元，退款到账8.88元"
        )
        for((kind,cases) in listOf(Kind.OUT to sent, Kind.IN to received,Kind.REFUND to returned)) {
            for(text in cases) {
                val row=parsed(text)
                assertEquals(text,kind,row?.kind)
                assertEquals(text,888L,row!!.amount)
                assertTrue(text,row.posted)
                if("红包" in text)assertEquals(text,"红包",row.category)
                if("转给" in text || "转了" in text || "转帐" in text)assertEquals(text,"转账",row.category)
            }
        }
    }
    @Test fun requestsAndAdvertisementsAreNotMoney() {
        for(text in listOf(
            "小鱼发了一个红包 8.88元，快来抢","阿张给你发了红包 8.88元","你收到小陈的红包 8.88元，点击拆开",
            "你发送的 8.88 元红包已被领取","小陈已领取你的红包 8.88元","对方领取了你发的红包 8.88元",
            "转账成功，对方已收款 8.88元","转账 8.88 元待对方收款","你发出的红包未领取 8.88元",
            "你转给朋友 8.88 元，交易已拒绝","正在向商家付款 8.88元","将向小七付款8.88元",
            "支付成功可获得8.88元红包","新客专享，红包到账 8.88元","本周消费报告，支出人民币8.88元",
            "消费提醒：您本月已消费 8.88元","账户发生 2 笔支出，共 8.88元",
            "交易成功，手续费 8.88 元，账户余额 200.00 元","本月支付总额8.88元",
            "预计实付金额8.88元","你的收款码可收款 8.88元","请转给小七8.88元",
            "支付成功，套餐价格仅需8.88元/月","你有一笔消费8.88元，请核实后付款",
            "已支付8.88美元，折合人民币64.32元","付款失败，未扣款8.88元","支出8.88元，动态密码：952701",
            "电子支付人民币8.88元，授权口令625412","账号支出 8.88元，短信码为987655",
            "账单金额 ¥8.88，您需在15日还款","您有可用红包8.88元即将过期"
        )) for((src,t) in listOf(WECHAT to "微信支付",ALIPAY to "支付宝",CMB to "账户通知","淘宝" to "订单通知")) {
            assertFalse("$src $text",parsed(text,src,t)?.posted==true)
        }
    }
    @Test fun preserveBalancesAndSignedAmounts() {
        for((text,kind) in listOf(
            "尾号2255借记卡支出(人民币)8.88元，可用余额1,225.01元" to Kind.OUT,
            "账户变动，交易金额：人民币−8.88，账户余额人民币4.00" to Kind.OUT,
            "动账通知，交易金额：+8.88元，余额人民币 50元" to Kind.IN,
            "变动金额：-8.88 元，余额人民币100元" to Kind.OUT,
            "收款到账8.88元，账户最新余额50.02元" to Kind.IN,
            "您尾号1234的卡通过支付宝收款8.88元，账户余额56元" to Kind.IN,
            "尾号7788账户存入8.88元，余额￥500.00" to Kind.IN,
            "您的账户通过财付通消费支出8.88元，余额0.00元" to Kind.OUT
        )) {
            val row=parsed(text,CMB,CMB)
            assertEquals(text,kind,row?.kind)
            assertEquals(text,888L,row!!.amount)
        }
    }
    @Test fun laterBankDetailsCanResolveAnEarlierPendingNotification() {
        val wallet=Notice(ALIPAY,"支付成功","实付 8.88 元",1_798_543_202_000L,"ref-1")
        val bank=Notice(CMB,"动账通知","消费人民币 8.88 元",wallet.posted+200L,"ref-2")
        for(first in listOf(true,false)) {
            val pair=if(first)listOf(wallet,bank) else listOf(bank,wallet)
            val start=Ledger().capture(pair[0])!!.ledger.capture(pair[1])!!.ledger
            assertEquals(1,start.pending.size)
            val expanded=wallet.copy(body="实付8.88元，付款方式：招商银行",posted=bank.posted+300)
            val end=start.capture(expanded)!!.ledger.checkValid()
            assertEquals(1,end.posted.size)
            assertEquals(1,end.evidence.values.flatten().size)
            assertTrue(end.pending.isEmpty())
            assertEquals(888L,end.posted.totals().expense)
        }
    }
}
