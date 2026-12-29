package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class BankPresentationTest {
    private val at=1_798_200_000_000L
    private val base="您账户0000于05月12日08:21在财付通快捷支付73.60元"
    private val credit=base.replace("快捷支付","快捷支付退款")
    private fun read(short:String,big:String="",source:String=CMB,lines:String="",count:Int=0):Notice {
        val name=if(source==SMS)"95555" else source
        return checkNotNull(NotificationFields(title=name,text=short,expanded=big,lastLine=lines,lineCount=count)
            .notice(source,bySourceName.getValue(source).id,at,at,"local-only",at-100))
    }

    @Test fun copiesOfOneMovementAreNotTwoDifferentBankPostings() {
        for(source in listOf(CMB,SMS,BOCOM))for(body in listOf(base,credit)) {
            val first=checkNotNull(Ledger().capture(read(body,source=source)))
            for (changed in listOf(body.replace("快捷","\n快捷"),body.replace("支付","支\r\n付"),
                body.replace("财付","财 付"),body.replace("日","日　"),body.replace("元"," 元"),
                body.replace("快捷","快\u2060捷"),body.replace("08:21","０８：２１"),
                body.replace("73.60","７３．６０"),body.replace("支付","支付\u200B"))) {
                for((short,big) in listOf(body to changed,changed to body)) {
                    val n=read(short,big,source)
                    assertFalse(n.ambiguous)
                    val stored=checkNotNull(Ledger().capture(n))
                    assertEquals(if(body==credit)Kind.REFUND else Kind.OUT,stored.ledger.posted.single().kind)
                    assertEquals(7360L,stored.ledger.posted.single().amount)
                    assertEquals(ResultTag.REPEAT,first.ledger.capture(n)?.tag)
                    assertEquals(ResultTag.REPEAT,stored.ledger.capture(read(body,source=source))?.tag)
                }
            }
        }
    }

    @Test fun changedValuesWarningsAndSplitDigitsMustNotBeSilentlyTreatedAsFormatting() {
        for(s in listOf(credit,base.replace("73.60","74.60"),base.replace("08:21","08:22"),
            base.replace("0000","1111"),base.replace("73.60","7 3.60"),
            base.replace("73.60","73. 60"),base.replace("73.60","73 .60"),
            base+"\n交易失败",base+"，验证码123456",base+"，尚未扣款",
            base+"\n"+credit+"\n本次交易已取消",base+"，此为测试通知")) {
            for(n in listOf(read(base,s),read(s,base)))assertNull(s,Ledger().capture(n))
        }
        for(warning in listOf("交易失败","验证码123456","请核实后操作","未实际支付")) {
            assertNull(Ledger().capture(read(base,base+"\n"+warning)))
            assertNull(Ledger().capture(read(base,"点击查看账单，"+warning)))
        }
    }

    @Test fun onlyAnEntireUnambiguousReceiptCanCarryABillLink() {
        for(s in listOf(base,credit)) {
            for(tail in listOf("点击查看账单","点击查看账单详情。","点此查看账单")) {
                val n=read(s,s+"，"+tail)
                val row=checkNotNull(Ledger().capture(n)).ledger.posted.single()
                assertEquals(if(s==credit) Kind.REFUND else Kind.OUT,row.kind)
                assertEquals(7360L,row.amount)
            }
        }
        for(s in listOf("今日共支出73.60元，点击查看账单","快捷支付73.60元，点击查看账单",
            base+"，请点击查看账单并确认支付",base+"，点击查看账单，交易已拒绝",
            credit+"，预计明日到账，点击查看账单")) assertNull(s,Ledger().capture(read(s)))
    }

    @Test fun onlyOneInboxLineWithAnExactBankLabelAndNoIndependentBodyCanBeUsed() {
        for(label in listOf("交易提醒","动账提醒","账户变动通知",CMB)) {
            val n=read(label,lines=base,count=1)
            assertEquals(7360L,Ledger().capture(n)?.ledger?.posted?.single()?.amount)
            assertNull(Ledger().capture(read(label,lines=base,count=2)))
            assertNull(Ledger().capture(read(label,lines=base+"，交易失败",count=1)))
        }
        for(header in listOf("点击打开查看","通知内容已隐藏","收支报告","交易失败","验证码")) {
            assertNull(Ledger().capture(read(header,lines=base,count=1)))
        }
    }
}
