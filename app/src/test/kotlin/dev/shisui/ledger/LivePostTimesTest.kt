package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class LivePostTimesTest {
    private val t=1_800_000_000_000L
    private fun receipt(text:String="退款18.62元已到账",key:String="slot",delay:Long=0)=
        Notice("LocalCash","交易通知",text,t+delay,key,t-5+delay,"demo.local.cash")
    private fun submit(ledger:Ledger,posts:LivePostTimes,n:Notice,threaded:Boolean=false)=
        checkNotNull(ledger.capture(n,posts.previous(n,threaded)))

    @Test fun changingTheBuildTimeOfAnOtherwiseIdenticalLiveReceiptRequiresConfirmation() {
        for(body in listOf("退款18.62元已到账","收到转账18.62元已到账","已向小店支付18.62元")) {
            val posts=LivePostTimes()
            val original=receipt(body)
            val first=submit(Ledger(),posts,original)
            assertEquals(ResultTag.BOOKED,first.tag)
            val update=receipt(body,delay=624)
            val second=submit(first.ledger,posts,update)
            assertEquals(ResultTag.REVIEW,second.tag)
            assertEquals(first.ledger.posted,second.ledger.posted)
            assertEquals(1862L,second.ledger.pending.single().amount)
            assertNotEquals(first.receiptId,second.receiptId)
            val restored=Codec.decode(Codec.encode(second.ledger)).checkValid()
            assertEquals(restored,second.ledger)
            assertEquals(ResultTag.REPEAT,submit(restored,posts,update).tag)
            assertEquals(ResultTag.REPEAT,submit(restored,posts,original).tag)
            assertEquals(0,restored.planMerge(first.ledger).added)
            val extra=restored.pending.single()
            assertEquals(2,restored.change(extra.copy(review="")).posted.size)
            assertEquals(1,restored.change(extra.copy(review="",parent=first.receiptId)).posted.size)
        }
    }

    @Test fun onlyTheExactLiveSlotWithinTheShortWindowQualifies() {
        for(mode in 0..6) {
            val posts=LivePostTimes()
            val n=receipt()
            val first=submit(Ledger(),posts,n)
            if(mode==0)posts.removed(n.key)
            if(mode==1)posts.clear()
            val next=when(mode) {
                2 -> receipt(key="other",delay=4)
                3 -> receipt(delay=2_001)
                4 -> receipt(delay=4).copy(issued=t-50_000)
                5 -> receipt(delay=4).copy(origin="demo.other",source="OtherCash")
                else -> receipt(delay=4)
            }
            val second=submit(first.ledger,posts,next,threaded=mode==6)
            assertEquals(mode.toString(),ResultTag.BOOKED,second.tag)
            assertEquals(2,second.ledger.posted.size)
        }
        val slots=LivePostTimes()
        val initial=receipt()
        assertNull(slots.previous(initial))
        assertEquals(initial.issued,slots.previous(receipt(delay=2_000)))
        assertNull(slots.previous(receipt(delay=2_000)))
    }

    @Test fun matchingPricesNeverOverwriteDifferentMerchantsAmountsOrDirections() {
        val start=receipt("已向小店支付18.62元")
        for(next in listOf(receipt("已向茶馆支付18.62元",delay=400),receipt(delay=500),
            receipt("已向小店支付17.62元",delay=600),receipt("收到转账18.62元已到账",delay=700))) {
            val slots=LivePostTimes()
            val first=submit(Ledger(),slots,start)
            assertEquals(ResultTag.BOOKED,submit(first.ledger,slots,next).tag)
        }
    }

    @Test fun hashCollisionsAndUnsavedCallbacksCannotCreateAnAmbiguousReceipt() {
        assertEquals("Aa".hashCode(),"BB".hashCode())
        val slots=LivePostTimes()
        val first=submit(Ledger(),slots,receipt(key="Aa"))
        val next=receipt(key="BB",delay=15)
        assertEquals(ResultTag.BOOKED,submit(first.ledger,slots,next).tag)
        assertEquals(ResultTag.BOOKED,submit(Ledger(),slots,receipt(key="BB",delay=45)).tag)
        assertNull(slots.previous(next.copy(hidden=true)))
        assertNull(slots.previous(receipt(key="BB",delay=60)))
        assertNull(slots.previous(next.copy(ambiguous=true)))
        assertNull(slots.previous(next.copy(key="")))
    }

    @Test fun genuineOrderReferencesAndBankMessageTimesStillWin() {
        val posts=LivePostTimes()
        val a=Notice(WECHAT,"微信支付","支付成功，实付18.62元，交易单号：BOOKTEST810",t,"slot")
        val first=submit(Ledger(),posts,a)
        val resent=a.copy(posted=t+300,issued=t+297)
        assertEquals(ResultTag.REPEAT,submit(first.ledger,posts,resent).tag)
        val second=resent.copy(body=resent.body.replace("810","811"),posted=t+600,issued=t+599)
        assertEquals(ResultTag.BOOKED,submit(first.ledger,posts,second).tag)
        val sms=Notice(SMS,"95555","您账户0000于05月12日08:25在财付通快捷支付18.62元",t,"sms")
        val entry=submit(Ledger(),posts,sms)
        val another=sms.copy(issued=t+10,posted=t+15)
        assertEquals(ResultTag.BOOKED,submit(entry.ledger,posts,another).tag)
    }

    @Test fun anUpdateWithTheSameOriginalTimeIsStillAnExactRepeat() {
        val slots=LivePostTimes()
        val n=receipt()
        var ledger=submit(Ledger(),slots,n).ledger
        repeat(20) {
            val again=submit(ledger,slots,n.copy(posted=t+it*20))
            assertEquals(ResultTag.REPEAT,again.tag)
            ledger=again.ledger
        }
        assertEquals(1,ledger.posted.size)
        assertTrue(ledger.pending.isEmpty())
    }
}
