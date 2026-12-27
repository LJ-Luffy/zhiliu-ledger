package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class CrossSourceTest {
    private val instant=1_798_235_086_000L
    private val order=Notice("淘宝","支付成功","实付 32.80 元，支付宝付款",instant,"order-id")
    private val wallet=Notice(ALIPAY,"支付成功","实付 32.80 元，付款方式 工行储蓄卡(0001)",instant,"wallet-id")
    private val bank=Notice("工商银行","交易提醒","尾号0001的卡通过支付宝快捷支付 32.80 元",instant,"bank-id")
    private val sms=Notice(SMS,"95588","您尾号0001的银行卡消费人民币 32.80 元",instant,"sms-id")

    private fun record(notices:List<Notice>,price:String="32.80"):Ledger {
        var result=Ledger()
        notices.forEachIndexed { i,n->
            val trade=n.copy(body=n.body.replace("32.80",price),posted=instant+1000L*i)
            val next=result.capture(trade)
            assertNotNull(trade.source,next)
            result=next!!.ledger.checkValid()
        }
        return result
    }

    @Test fun orderWalletBankAndSmsArriveInAnyOrder() {
        val all=listOf(order,wallet,bank,sms)
        for(a in all)for(b in all-a)for(c in all-a-b) {
            val list=listOf(a,b,c,(all-a-b-c).single())
            val result=record(list)
            val label=list.joinToString {it.source}
            assertEquals(label,4,result.entries.size)
            assertEquals(label,1,result.posted.size)
            assertEquals(label,0,result.pending.size)
            assertEquals(label,3,result.evidence[result.posted.single().id]?.size)
            assertEquals(label,3280L,result.posted.totals().expense)
            assertEquals(label,"工商银行",result.balances.single().name)
        }
    }

    @Test fun twoImmediatePaymentsToTheSameMerchantAreTwoSeparatePayments() {
        val first=wallet.copy(body="实付32.80元，商家：南山书店，订单号 AAAAA00001")
        val second=first.copy(body=first.body.replace("00001","00002"),key="wallet-id2",issued=instant+1000L)
        val ledger=record(listOf(first,second,bank))
        assertEquals(2,ledger.posted.size)
        assertEquals(1,ledger.pending.size)
        assertEquals(6560L,ledger.posted.totals().expense)
    }

    @Test fun twoDifferentBankAccountsDoNotMerge() {
        val another=bank.copy(source="农业银行",origin="com.android.bankabc",key="abc")
        val result=record(listOf(bank,another))
        assertEquals(2,result.posted.size)
        assertEquals(0,result.pending.size)
        assertEquals(2,result.balances.size)
    }

    @Test fun pendingReceiptsFromSameSenderStayPending() {
        val second=sms.copy(key="sms-id2",issued=instant+200)
        val result=record(listOf(order,sms,second,wallet))
        assertEquals(1,result.posted.size)
        assertEquals(2,result.pending.size)
    }

    @Test fun creditCardAndBankSmsReferToTheSameBank() {
        val credit=Notice("动卡空间","消费提醒","尾号1234信用卡消费 32.80元",instant,"cc")
        val result=record(listOf(credit,sms.copy(title="95558")))
        assertEquals(2,result.entries.size)
        assertEquals(1,result.posted.size)
        assertEquals(0,result.pending.size)
    }

    @Test fun institutionInTheMerchantFieldMustNotCreateTwoExpenses() {
        val payment=Notice(WECHAT,"微信支付","向南山书店付款 32.80 元",instant,"pay")
        val receipt=bank.copy(body="尾号0001卡消费 32.80 元，商户：财付通")
        val result=record(listOf(payment,receipt))
        assertEquals(1,result.posted.size)
        assertEquals(0,result.pending.size)
        assertEquals("南山书店",result.posted.first().who)
    }
}
