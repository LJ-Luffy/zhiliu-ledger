package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Exercise every positive example also as a declined/payment-in-progress
 * counterexample. All variants are synthetic, not additional observed formats. */
class ReceiptMutationTest {
    private val blocked=listOf(
        "交易已取消","扣款未成功","尚在处理中","验证码000000","交易未生效","系统演示",
        "操作失败","支付被拒","已撤单","等待审核","待人工审核","仅供演示",
        "支付已终止","交易待确认","待您操作","交易已驳回","交易已作废","交易已冲销",
        "未实际支付","暂不扣款","非真实交易","演示示例","实际以入账为准","不代表已到账",
        "交易未通过","交易已拦截","已拒绝付款","交易未完成","暂未付款","未能完成交易",
        "未能扣款","扣款未通过","交易状态未知","银行未处理","待核实","尚未处理",
        "暂未生效","取消支付","付款已撤回","付款状态不明","未实际发生","交易已被拦截",
        "付款未通过","本次交易不成功","交易未成功","未产生扣款","未发生扣款","未实际扣费",
        "暂时无法支付","无法完成支付","未能支付","收款结果不明","已经撤销","收款未成功",
        "未实际收款","原路退回中","已经关闭","尚未确认","交易被阻止","暂未扣费",
        "等待银行处理","等待支付结果","交易结果未知","已取消交易","交易尚未入账","已终止",
        "交易暂停","仅供参考非实际交易","支付遇到问题","待银行入账","余额不够","扣款不成功",
        "正在审核","交易撤回","交易冲销","待验证","验证未通过","动态口令",
        "短信验证","此为测试通知"
    )
    private val informational=listOf(
        "如有疑问请联系银行客服","交易后可用余额为人民币917.58元",
        "手续费：人民币1.22元","本次优惠金额2.17元"
    )

    @Test fun malformedPricesCannotExhaustTheParserOrLoseTheirFailureSuffix() {
        val n=Notice(WECHAT,"微信支付","已支付¥23.74",1_798_000_000_000L)
        for(token in listOf("¥"," ¥","0","人民币","金额","成功","支付","收款","交易金额:",
            "**",".",",","0,","78."," ","，","1,000","余额","＋","9,423","62123,","公告：")) {
            for(end in listOf("！","已撤销","已失败","****元")) {
                val body="已支付"+token.repeat(2300/token.length)+end
                assertFalse(token,PaymentParser.parse(n.copy(body=body))?.posted==true)
            }
        }
        val long=n.body+" ".repeat(2400)+"交易失败"
        assertNull(PaymentParser.parse(n.copy(body=long)))
        val fields=NotificationFields(title=n.title,text=n.body,expanded=long)
        assertNull(fields.notice(n.source,n.origin,n.posted,n.issued,"slot",n.posted-10))
    }

    @Test fun distinguishUnclaimedTransfersFromActualReturns() {
        fun parse(body:String)=PaymentParser.parse(Notice(WECHAT,"微信支付",body,1_798_000_000_000L))
        assertNull(parse("你已转给松果13.61元，对方未收款"))
        val returned=checkNotNull(parse("对方未收款，您的转账13.61元已退回零钱"))
        assertEquals(Kind.REFUND,returned.kind)
        assertEquals(1361L,returned.amount)
        assertTrue(returned.posted)
        val paid=checkNotNull(parse("支付成功29.96元，尚未确认收货"))
        assertEquals(Kind.OUT,paid.kind)
        assertEquals(2996L,paid.amount)
        assertTrue(paid.posted)
    }

    @Test fun changingTheStatusStopsPostingAndNeutralSuffixesDoNotChangeMoney() {
        val data=checkNotNull(javaClass.getResourceAsStream("/receipts.tsv"))
        val issues=mutableListOf<String>()
        var positives=0
        data.bufferedReader(Charsets.UTF_8).useLines { lines->
            for(line in lines) {
                if(line.isBlank() || line.startsWith('#'))continue
                val cells=line.split('\t')
                if(cells[5]=="SKIP" || cells[5]=="REVIEW")continue
                val expected=Kind.valueOf(cells[5])
                val fen=cells[6].toLong()
                val notice=Notice(cells[2],cells[3],cells[4].replace("\\n","\n"),1_798_000_000_000L)
                positives++
                fun parse(suffix:String)=PaymentParser.parse(notice.copy(body=notice.body+"，"+suffix))
                val cleanTitle=notice.title.normalized()
                val cleanBody=notice.body.normalized()
                val spellings=listOf(money(fen),money(fen,false)).flatMap { price->
                    listOf(price,price.trimEnd('0').removeSuffix("."))
                }.distinct()
                val amount=Regex("""(?<![\d.])(?:${spellings.joinToString("|") { Regex.escape(it) }})(?![\d.])""")
                for(mask in listOf("***","•••","已隐藏","****.**")) {
                    val title=amount.replace(cleanTitle,mask)
                    val body=amount.replace(cleanBody,mask)
                    assertTrue(cells[0],body!=cleanBody || title!=cleanTitle)
                    val hidden=notice.copy(title=title,body=body+"，当前可用余额为91.84元，手续费1.31元")
                    if(PaymentParser.parse(hidden)?.posted==true)issues+=cells[0]+" posted a side amount"
                }
                for(state in blocked) {
                    if(parse(state)?.posted==true)issues+=cells[0]+" unexpectedly posted with "+state
                }
                for(extra in informational) {
                    val row=parse(extra)
                    if(row==null || !row.posted || row.kind!=expected || row.amount!=fen)
                        issues+=cells[0]+" changed with "+extra
                }
            }
        }
        assertTrue(positives>=302)
        assertEquals(80,blocked.distinct().size)
        if(issues.isNotEmpty())fail(issues.take(20).joinToString("\n",prefix="Failures "+issues.size+"\n"))
    }
}
