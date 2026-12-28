package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Generated grammar coverage, not a claim about any institution's actual notification format. */
class BankNoticeVariationsTest {
    private val at=1_800_000_000_000L
    private val start=at-1000L
    private val head="您账户0000于05月12日08:25在"
    private fun parse(text:String,source:String=CMB)=PaymentParser.parse(Notice(source,source,text,at,"key"))
    private fun fields(short:String,expanded:String="")=NotificationFields(title=CMB,text=short,expanded=expanded)
        .notice(CMB,"cmb.pb",at,at,"one",start)!!

    @Test fun generatedBankFormsKeepTheOperationSeparateFromOriginalPriceAndBalance() {
        val accounts=listOf("您账户0000","您的卡尾号0000","您账户****","尾号0000的借记卡","您账户(尾号0000)")
        val times=listOf("5月2日8:03","05月12日08:25","2026年10月21日18:29:31","11/30 23:17")
        val prices=listOf("38.06元","人民币 38.06 元","￥３８．０６元")
        val tails=listOf("","。","，余额人民币9,003.47元","，原交易金额86.10元，可用余额60.70元。")
        val actions=mapOf("拼多多支付退款" to Kind.REFUND,"财付通快捷支付退款" to Kind.REFUND,
            "拼多多支付快捷支付" to Kind.OUT,"财付通快捷支付" to Kind.OUT)
        for(account in accounts)for(stamp in times)for(price in prices)for(extra in tails)for((action,kind) in actions) {
            val body=account+"于"+stamp+"在"+action+price+extra
            val e=checkNotNull(parse(body)){body}
            assertEquals(body,kind,e.kind)
            assertEquals(body,3806L,e.amount)
            assertTrue(body,e.posted)
            assertFalse(body,e.who.contains("0000"))
        }
    }

    @Test fun onlyAPostedMovementAllowsImplicitRefundAcrossEnabledBankPolicies() {
        val body=head+"拼多多支付退款52.30元"
        for(source in sources.filter { it.isBank }) {
            val e=parse(body,source.name)
            assertEquals(source.name,Kind.REFUND,e?.kind)
            assertEquals(source.name,5230L,e?.amount)
            assertNull(parse(body+"，退回处理中",source.name))
            assertNull(parse(body+"，1至3个工作日到账",source.name))
            assertNull(parse(body+"，已申请",source.name))
        }
        assertNull(parse(body.replace("05月","15月")))
        assertNull(parse(body.replace("08:25","25:34")))
        assertEquals(Kind.REFUND,parse("退款已到账52.30元，点此查看退款详情")?.kind)
    }

    @Test fun overlappingOldReceiptsAndStatusChangesDoNotHideTheLatestOne() {
        val debit=head+"财付通快捷支付33.00元"
        val refund=head+"拼多多支付退款4.20元"
        val inProgress=refund+"，预计一个工作日内到账"
        val list=listOf(debit,inProgress,refund)
        for(current in list) {
            val n=fields(current,list.joinToString("\n"))
            assertEquals(current,n.body)
            if(current==inProgress) {
                assertNull(Ledger().capture(n))
                assertEquals(DeliveryStatus.UNSETTLED,n.reasonForNoCapture())
            } else assertEquals(ResultTag.BOOKED,Ledger().capture(n)?.tag)
        }
        for(input in listOf(fields("",debit+refund),fields("两条消息",debit+"\n"+refund),
                fields(debit,refund),fields(debit,"$debit\n原交易支出33元"))) {
            assertTrue(input.ambiguous)
            assertNull(Ledger().capture(input))
            assertEquals(DeliveryStatus.AMBIGUOUS,input.reasonForNoCapture())
        }
        assertEquals(DeliveryStatus.HIDDEN,fields(debit,"$debit\n通知内容已隐藏").reasonForNoCapture())
        assertEquals(DeliveryStatus.UNREADABLE,fields("").reasonForNoCapture())
        assertEquals(DeliveryStatus.CHECK_BANK,fields(head+"拼多多支付退款4.20元，请核实后操作").reasonForNoCapture())
        assertEquals(DeliveryStatus.INCOMPLETE,Notice(WECHAT,"朋友",inProgress,at).reasonForNoCapture())
    }

    @Test fun duplicateCallbacksDoNotCollapseDistinctSameMinuteAmountsWithoutAnOrderNumber() {
        val text=head+"财付通快捷支付7.75元"
        var book=Ledger()
        repeat(30) { index->
            val n=Notice(CMB,CMB,text,at+index,"key",at+index)
            val captured=checkNotNull(book.capture(n))
            assertEquals(ResultTag.BOOKED,captured.tag)
            book=captured.ledger
            assertEquals(ResultTag.REPEAT,book.capture(n.copy(posted=at+100+index))?.tag)
        }
        assertEquals(30,book.posted.size)
        assertEquals(23250L,book.posted.totals().expense)
        assertEquals(0,book.planMerge(Codec.decode(Codec.encode(book))).added)
    }
}
