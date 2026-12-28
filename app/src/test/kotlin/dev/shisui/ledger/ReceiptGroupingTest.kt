package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class ReceiptGroupingTest {
    private val at=1_798_000_000_000L
    private fun NotificationFields.read(source:String)=notice(source,bySourceName.getValue(source).id,
        at,at,"single-slot",at-1000)

    @Test fun onlyTheCompactReceiptInBankGroupsCanBeBooked() {
        for((title,a,b) in listOf(
            Triple("95588","尾号0000卡01月05日09:07支出(消费财付通-松林书店)5.46元，余额80元。【工商银行】",
                "尾号0000卡01月05日09:08收入(退款财付通-松林书店)5.46元，余额85.46元。【工商银行】"),
            Triple("95599","【中国农业银行】您尾号0000账户01月05日09:07完成转支交易人民币-5.46，余额80.00。",
                "【中国农业银行】您尾号0000账户01月05日09:08完成转存交易人民币5.46，余额85.46。"),
            Triple("95533","您尾号0000的储蓄卡01月05日09时07分支出人民币5.46元,活期余额80元。[建设银行]",
                "您尾号0000的储蓄卡01月05日09时08分转入人民币5.46元,活期余额85.46元。[建设银行]"),
            Triple("95559","您尾号*0000的卡于01月05日09:07手机银行跨行汇款转出5.46元【交通银行】",
                "您尾号*0000的卡于01月05日09:08网络支付转入5.46元【交通银行】")
        )) {
            for(group in listOf(a+"\n"+b,b+"\r\n"+a)) {
                val all=NotificationFields(title=title,expanded=group)
                assertTrue(title,all.read(SMS)!!.ambiguous)
                var book=Ledger()
                for(s in listOf(a,b)) {
                    val current=all.copy(text=s).read(SMS)!!
                    assertEquals(title,s,current.body)
                    book=checkNotNull(book.capture(current)).ledger
                }
                assertEquals(title,2,book.posted.size)
                assertEquals(title,0L,book.balance)
                assertEquals(if(title=="95588")Kind.REFUND else Kind.IN,book.posted.single { it.kind!=Kind.OUT }.kind)
            }
            assertTrue(title,NotificationFields(title=title,text=a,expanded=b).read(SMS)!!.ambiguous)
            assertNull(Ledger().capture(NotificationFields(title=title,text=a,expanded=a+"\n交易失败").read(SMS)!!))
        }
    }

    @Test fun titleOrInboxSummaryAloneCannotOverrideTheLatestSender() {
        val a=NotificationFields(title="95555",message=LatestMessage("支出23.60元","95559",at))
        assertNull(a.read(SMS))
        assertNull(a.copy(message=LatestMessage("支付成功23.60元","同事",at)).read(SMS))
        assertNotNull(a.copy(message=LatestMessage("支出23.60元","招商银行",at)).read(SMS))
        val b=NotificationFields(title="微信支付",message=LatestMessage("已支付¥56.70","买菜群",at))
        assertNull(b.read(WECHAT))
        for(source in listOf(WECHAT,ALIPAY,CMB,SMS,"淘宝")) {
            val fields=NotificationFields(title=if(source==WECHAT)"微信支付" else source,
                text="收到2条新消息",lineCount=2,lastLine="已支付¥28.86")
            assertTrue(source,fields.read(source)!!.ambiguous)
        }
    }
}
