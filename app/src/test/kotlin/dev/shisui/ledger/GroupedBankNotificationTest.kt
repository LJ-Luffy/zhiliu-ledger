package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class GroupedBankNotificationTest {
    private val start=1_800_000_000_000L
    private val old="您账户0000于05月12日08:19在财付通快捷支付91.23元"
    private val debit="您账户0000于05月12日08:21在财付通快捷支付73.60元"
    private val pay="您账户0000于05月12日08:25在拼多多支付快捷支付18.50元"
    private val refund="您账户0000于05月12日08:25在拼多多支付退款18.50元"
    private fun NotificationFields.toNotice(source:String=CMB,posted:Long=start+1000L):Notice =
        copy(title=if(source==SMS)"95555" else source).notice(source,bySourceName.getValue(source).id,
            posted,posted,"test-key",start)!!

    @Test fun shortTextSelectsOnlyItsOwnBankReceiptEvenIfHistoryIsReversed() {
        for (source in listOf(CMB,SMS)) for(newestFirst in listOf(false,true)) {
            val lines=mutableListOf(old)
            var book=Ledger()
            for((index,body) in listOf(debit,pay,refund).withIndex()) {
                if(newestFirst)lines.add(0,body) else lines.add(body)
                val n=NotificationFields(text=body,expanded=lines.joinToString("\n")).toNotice(source,start+1000L*index)
                assertEquals(body,n.body)
                val result=book.capture(n)!!
                assertEquals(ResultTag.BOOKED,result.tag)
                assertEquals(ResultTag.REPEAT,result.ledger.capture(n.copy(posted=n.posted+200))!!.tag)
                book=result.ledger.checkValid()
                assertEquals(index+1,book.posted.size)
                assertTrue(book.pending.isEmpty())
            }
            assertEquals(Totals(9210,0,1850,3),book.posted.totals())
            assertEquals(-7360L,book.balance)
        }
    }

    @Test fun allDeliveryOrdersAreStableWithAndWithoutAnExpandedGroupTitleOrReusedKey() {
        val inputs=listOf(debit,pay,refund)
        var cases=0
        for(first in inputs)for(second in inputs-first) {
            val sequence=listOf(first,second,(inputs-first-second).single())
            for(title in listOf(CMB,""))for(mode in 0..3)for(reused in listOf(true,false)) {
                val group=mutableListOf<String>()
                var ledger=Ledger()
                for((index,item) in sequence.withIndex()) {
                    group.add(if(mode==2)0 else group.size,item)
                    val expanded=when(mode) {
                        0 -> ""
                        3 -> item
                        else -> group.joinToString("\n")
                    }
                    val time=start+if(item==debit)1_000L else 241_000L
                    val key=if(reused)"same" else "distinct-$index"
                    val fields=NotificationFields(title=title,text=item,expanded=expanded)
                    for(attempt in 0..1) {
                        val n=fields.notice(CMB,"cmb.pb",time+attempt,time,key,start)!!
                        val capture=checkNotNull(ledger.capture(n))
                        assertEquals(if(attempt==0)ResultTag.BOOKED else ResultTag.REPEAT,capture.tag)
                        ledger=capture.ledger.checkValid()
                    }
                }
                assertEquals(Totals(9210,0,1850,3),ledger.posted.totals())
                assertTrue(ledger.pending.isEmpty())
                assertEquals(-7360L,ledger.balance)
                cases++
            }
        }
        assertEquals(96,cases)
    }

    @Test fun samePriceStillHasTwoDifferentDirectionsAndPartialRefunds() {
        val partial=refund.replace("18.50","4.18")
        for (texts in listOf(listOf(pay,partial),listOf(partial,pay))) {
            val group=texts.joinToString("\r\n")
            val ledger=texts.fold(Ledger()) { b,s->b.capture(NotificationFields(text=s,expanded=group).toNotice())!!.ledger }
            assertEquals(2,ledger.posted.size)
            assertEquals(1432L,ledger.posted.totals().expense)
            assertEquals(418L,ledger.posted.totals().refunds)
        }
    }

    @Test fun doNotReadOlderReceiptsOrTurnPrivacyAndSecurityNoticesIntoMoney() {
        for(fields in listOf(
            NotificationFields(expanded="$debit\n$pay"),
            NotificationFields(text="收到2条新消息",expanded="$pay\n$refund"),
            NotificationFields(text="2条新消息",lastLine=old,lineCount=2))) {
            val receipt=fields.toNotice()
            assertTrue(receipt.ambiguous)
            assertTrue(receipt.body.isEmpty())
            assertNull(Ledger().capture(receipt))
        }
        for(fields in listOf(
            NotificationFields(text=debit,expanded=debit+"\n验证码 123456"),
            NotificationFields(text=refund,expanded=refund+"\n预计明日到账"),
            NotificationFields(text="通知内容已隐藏",expanded=debit),
            NotificationFields(text="敏感通知内容已隐藏",expanded=pay,lastLine=refund),
            NotificationFields(text="验证码123456",lastLine=debit),
            NotificationFields(text=debit,message=LatestMessage("一般消息",time=start+50))
        )) assertNull(Ledger().capture(fields.toNotice()))
        val first=NotificationFields(text=debit,expanded="$old\n$debit")
        assertNull(first.notice(CMB,"cmb.pb",start-1,start-1,"x",start))
        assertNull(first.notice(CMB,"cmb.pb",start+1,start-1,"x",start))
        assertNull(first.copy(groupConversation=true).notice(CMB,"cmb.pb",start+1,start+1,"x",start))
    }

    @Test fun oneLineInboxAndNewMessagingStyleItemWinWithoutParsingChatHistory() {
        assertEquals(7360L,PaymentParser.parse(NotificationFields(text="1条新消息",lastLine=debit).toNotice())?.amount)
        val latest=NotificationFields(text=old,expanded="$old\n$pay",message=LatestMessage(refund,time=start+1))
        assertEquals(Kind.REFUND,PaymentParser.parse(latest.toNotice())?.kind)
        assertNull(latest.copy(message=LatestMessage(refund,time=start-1)).notice(CMB,"cmb.pb",start+1,start+1,"x",start))
        assertNull(PaymentParser.parse(NotificationFields(text="1条新消息",lastLine=debit).toNotice(WECHAT)))
    }

    @Test fun traceLinksFollowMergesSplitsAndDeletionsAndExpireOnDisconnect() {
        val trace=DeliveryLog()
        val session=trace.session
        val notice=NotificationFields(text=debit).toNotice()
        val wallet=Notice(WECHAT,"微信支付","支付成功，商户：测试商户，实付73.60元",start+10,"test-wallet")
        val first=Ledger().capture(wallet)!!
        val second=first.ledger.capture(notice)!!
        val item=second.delivery(notice)
        assertEquals(DeliveryStatus.PAIRED,item.status)
        assertEquals(Kind.OUT,item.kind)
        assertEquals(first.receiptId,item.target(second.ledger)?.id)
        assertFalse(item.toString().contains("73.60"))
        assertFalse(item.toString().contains("0000于"))
        val split=second.ledger.change(second.ledger.byId.getValue(second.receiptId).copy(parent=""))
        assertEquals(second.receiptId,item.target(split)?.id)
        val deleted=second.ledger.change(second.ledger.byId.getValue(first.receiptId).copy(deleted=start+4000))
        assertNull(item.target(deleted))
        for(i in 1..12)trace.add(session,item.copy(time=start+i))
        trace.add(session,item.copy(time=start-1))
        assertEquals((12 downTo 5).map { start+it },trace.recent.value.map { it.time })
        trace.clear()
        trace.add(session,item)
        assertTrue(trace.recent.value.isEmpty())
    }
}
