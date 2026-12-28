package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Each call models a new delivery, including the order Android chose to deliver it in. */
class ReceiptSequenceTest {
    private val time=1_798_000_000_000L
    private fun row(source:String,body:String,title:String=if(source==WECHAT)"微信支付" else source)=
        Notice(source,title,body,time,"slot-$source",time)

    private fun play(list:List<Notice>,start:Ledger=Ledger()):Ledger {
        var book=start
        for((index,n) in list.withIndex()) {
            val sent=n.copy(posted=n.posted+index)
            val cap=checkNotNull(book.capture(sent)) { "Dropped $index from ${n.source}" }
            book=Codec.decode(Codec.encode(cap.ledger.checkValid()))
        }
        return book
    }

    private fun allOrders(parts:List<Notice>,check:(Ledger)->Unit) {
        fun visit(chosen:List<Notice>,left:List<Notice>) {
            if(left.isEmpty()) {
                val book=play(chosen)
                check(book)
                val again=play(chosen.reversed(),book)
                assertEquals(chosen.map { it.source }.joinToString(),book,again)
                return
            }
            for(n in left)visit(chosen+n,left-n)
        }
        visit(emptyList(),parts)
    }

    @Test fun shopWalletBankAndTextWithSeparateRefundEachCountOnce() {
        for(refund in listOf(false,true)) {
            val price="16.75元"
            val status=if(refund)"退款成功" else "支付成功"
            val clause=if(refund)"退款金额" else "实付"
            val action=if(refund)"退款" else "扣款"
            val op=if(refund)"收入(退款" else "支出(消费"
            val shop=row("拼多多","$status,$clause$price,付款方式:支付宝")
            val ali=row(ALIPAY,"$status,$clause$price,商户:松林书店,付款方式:工商银行")
            val bank=row("工商银行","您尾号0000卡01月05日09:07"+op+"支付宝-松林书店)$price,余额13.82元")
            val sms=row(SMS,"您尾号0000卡01月05日09:07"+op+"支付宝-松林书店)$price,余额13.82元","95588")
            allOrders(listOf(shop,ali,bank,sms)) { book->
                assertEquals(action,1,book.posted.size)
                assertEquals(action,3,book.evidence.values.flatten().size)
                assertEquals(action,0,book.pending.size)
                assertEquals(if(refund)1675L else -1675L,book.balance)
                assertEquals("工商银行",book.balances.single().name)
                assertEquals("松林书店",book.posted.single().who)
            }
        }
    }

    @Test fun theBankAndThePaymentChannelOnASingleSmsCanBothMatter() {
        val sms=row(SMS,"【招商银行】您账户0000于01月05日09:07在【财付通-微信支付】发生快捷支付扣款，人民币17.42","95555")
        val pay=row(WECHAT,"已支付¥17.42")
        val other=row(ALIPAY,"支付成功，实付17.42元")
        allOrders(listOf(sms,pay,other)) {
            assertEquals(2,it.posted.size)
            assertEquals(-3484L,it.balance)
            assertEquals(0,it.pending.size)
            assertEquals(setOf(CMB,ALIPAY),it.balances.map { b->b.name }.toSet())
        }
    }

    @Test fun expandedThenShortenedWithAnOrderNumberIsOneReceiptInBothDirections() {
        val base=row(ALIPAY,"实付17.42元","付款成功")
        val rich=base.copy(body=base.body+"，商户：松林书店，订单号：BOOKTEST801")
        allOrders(listOf(base,rich)) {
            assertEquals(1,it.posted.size)
            assertEquals(-1742L,it.balance)
            assertEquals("松林书店",it.posted.single().who)
        }
    }

    @Test fun exactSharedOrderCanBridgeDifferentPlatformAndStoreNames() {
        val a=row("淘宝","支付成功，实付39.68元，商户：松林书店，商户订单号：BOOKTEST802")
        val b=row(ALIPAY,"支付成功，实付39.68元，商户：松林文化公司，商户订单号：BOOKTEST802")
        allOrders(listOf(a,b)) {
            assertEquals(1,it.posted.size)
            assertEquals(1,it.evidence.values.flatten().size)
            assertEquals(-3968L,it.balance)
        }
        val second=b.copy(body=b.body.replace("BOOKTEST802","BOOKTEST803"))
        assertEquals(2,play(listOf(a,second)).posted.size)
    }

    @Test fun richReceiptWithoutOrderAndItsShortVersionStayTogether() {
        val bare=row(WECHAT,"已支付¥17.42")
        val rich=bare.copy(body=bare.body+"，商户：松林书店")
        allOrders(listOf(bare,rich)) {
            assertEquals(-1742L,it.balance)
            assertEquals("松林书店",it.posted.single().who)
            assertTrue(it.pending.isEmpty())
        }
    }

    @Test fun wechatCountUpdatesDoNotReplayHistoryOrMultiplyByCount() {
        val first=row(WECHAT,"已支付¥7.21")
        val second=first.copy(title="微信",body="[2条]微信支付: 已支付¥6.84")
        val third=second.copy(body="[6条]微信支付: 已支付¥5.38")
        val again=third.copy(body="[7条]微信支付: 已支付¥5.38")
        val next=third.copy(issued=time+1)
        val observed=play(listOf(first,second,second,third,again,third,next))
        // No price/ID/time change in the last count-only update. An independent
        // next posting with a new precise timestamp does survive at the same price.
        assertEquals(4,observed.posted.size)
        assertEquals(-2481L,observed.balance)
        assertTrue(observed.pending.isEmpty())
    }

    @Test fun conflictingAmountsForExactlyTheSameTradeNeedReview() {
        val a=row(WECHAT,"支付成功，实付39.68元，交易单号：BOOKTEST805")
        val b=a.copy(body=a.body.replace("39.68","38.68"),issued=time+4000,key="second")
        val book=play(listOf(a,b,b,a))
        assertEquals(1,book.posted.size)
        assertEquals(-3968L,book.balance)
        assertEquals(3868L,book.pending.single().amount)
        assertEquals(2,book.entries.size)
    }

    @Test fun sameExplicitMerchantOrderWithConflictingAmountsDoesNotDoubleCount() {
        val a=row("淘宝","支付成功，实付39.68元，商户订单号：BOOKTEST823")
        val b=row(ALIPAY,"支付成功，实付31.68元，商户订单号：BOOKTEST823")
        allOrders(listOf(a,b)) { book->
            assertEquals(1,book.posted.size)
            assertEquals(1,book.pending.size)
            assertEquals(setOf(3968L,3168L),book.entries.map { it.amount }.toSet())
        }
        val fromShop=play(listOf(a))
        val fromWallet=play(listOf(b.copy(posted=time+360_000)))
        val merged=fromShop.planMerge(fromWallet)
        assertEquals(1,merged.toReview)
        assertEquals(-3968L,merged.result.balance)
        assertEquals(1,merged.result.pending.size)
        assertEquals(0,merged.result.planMerge(fromWallet).added)
    }

    @Test fun aSharedOrderCanIdentifyOneOfTwoSamePricePurchases() {
        val bare=row("淘宝","支付成功，实付39.68元")
        val a=bare.copy(body=bare.body+"，商户订单号：BOOKTEST824")
        val b=row(ALIPAY,"支付成功，实付39.68元，商户订单号：BOOKTEST824")
        val other=bare.copy(key="independent-order",issued=time+50)
        for(list in listOf(listOf(a,other,b),listOf(other,a,b))) {
            val book=play(list)
            assertEquals(2,book.posted.size)
            assertEquals(0,book.pending.size)
            assertEquals(1,book.evidence.size)
            val linked=book.posted.single { it.orderKey.isNotBlank() }
            assertEquals(ALIPAY,book.evidence.getValue(linked.id).single().source)
        }
    }

    @Test fun bareRepostOfTwoNumberedPaymentsCannotCreateAThirdDebit() {
        val bare=row(WECHAT,"支付成功，实付39.68元")
        val a=bare.copy(body=bare.body+"，交易单号：TESTORDER901")
        val b=bare.copy(body=bare.body+"，交易单号：TESTORDER902")
        for(list in listOf(listOf(a,b),listOf(b,a))) {
            val book=play(list+listOf(bare,bare,a,b))
            assertEquals(2,book.posted.size)
            assertEquals(-7936L,book.balance)
            assertEquals(3968L,book.pending.single().amount)
            assertEquals(3,book.entries.size)
        }
    }

    @Test fun newMerchantExtractionDoesNotDuplicateAnOlderBankEvent() {
        val body="您账户0000于01月05日09:07在【支付宝-松林书店】发生快捷支付，人民币28.37"
        for(source in listOf(CMB,SMS)) {
            val n=row(source,body,if(source==SMS)"95555" else CMB)
            val current=PaymentParser.parse(n)!!
            assertEquals("松林书店",current.who)
            val old=current.copy(who="",trade=n.postedReference(""),
                event=digest(listOf(source,n.key,time,"OUT",2837,"",n.title+" "+body.normalized()).joinToString("|")))
            val prior=Ledger(listOf(old))
            assertEquals(prior,play(listOf(n.copy(posted=time+360_000)),prior))
            assertEquals(2,play(listOf(n.copy(issued=time+1)),prior).posted.size)
        }
    }

    @Test fun samePriceWithIndependentOrderNumbersOrDifferentBanksSurvives() {
        val a=row(WECHAT,"支付成功，实付39.68元，交易单号：BOOKTEST810")
        val b=a.copy(body=a.body.replace("BOOKTEST810","BOOKTEST811"))
        val c=row(SMS,"您账户0000支出人民币36.10元","95555")
        val d=c.copy(title="95559")
        val book=play(listOf(a,b,c,d,a,b,c,d))
        assertEquals(4,book.posted.size)
        assertEquals(-15156L,book.balance)
        assertEquals(0,book.pending.size)
    }

    @Test fun changingSmsGroupKeyIsNotAnotherPaymentEvenAfterAnUpgrade() {
        val original="0|com.android.messaging|0|com.android.messaging:sms:|90000"
        val child=original.replace("sms:","sms::7")
        val first=row(SMS,"您账户0000于01月05日09:07在拼多多支付退款7.81元","95555").copy(key=original)
        val other=row(SMS,"您尾号0000账户01月05日09:12完成转支交易人民币-14.82，余额65.31。","95599")
        val grouped=first.copy(key=child,posted=time+280_000)
        val book=play(listOf(first,other,grouped))
        assertEquals(2,book.posted.size)
        assertEquals(-701L,book.balance)
        val shifted=grouped.copy(issued=time+1,posted=time+280_100)
        assertEquals(3,play(listOf(shifted),book).posted.size)
        // A new message with the same price, stamp and Android slot can use a different card.
        val differentCard=grouped.copy(body=grouped.body.replace("0000","0001"))
        assertEquals(3,play(listOf(grouped,differentCard),book).posted.size)
        val old=book.posted.single { it.kind==Kind.REFUND }.copy(
            event=digest(listOf(SMS,original,time,"REFUND",781,"拼多多",first.title+" "+first.body).joinToString("|")),
            trade=first.postedReference("拼多多|bank-time|01月05日09:07"))
        val prior=Codec.decode(Codec.encode(Ledger(listOf(old))))
        assertEquals(prior,play(listOf(grouped),prior))
        assertFalse(Codec.entry(old).contains(first.body))
    }

    @Test fun distinctBankTimesAndSameReusableAndroidSlot() {
        val first=row("农业银行","您尾号0000账户01月05日09:07完成转支交易人民币-14.82，余额65.31。")
        val second=first.copy(body=first.body.replace("09:07","09:08").replace("65.31","50.49"))
        val book=play(listOf(first,second,first,second))
        assertEquals(2,book.posted.size)
        assertEquals(-2964L,book.balance)
    }

    @Test fun shortPartialRefundAndItsOriginalPaymentDoNotCancelAnotherPartialRefund() {
        val debit=row(ALIPAY,"支付成功，实付77.26元，订单号：BOOKTEST815")
        val first=debit.copy(body="退款已到账，原交易单号：BOOKTEST815，退款金额27.26元，退款单号：REFUNDTEST816")
        val second=first.copy(body=first.body.replace("816","817"))
        allOrders(listOf(debit,first,second)) {
            assertEquals(3,it.posted.size)
            assertEquals(2274L,it.posted.totals().expense)
            assertEquals(0L,it.posted.totals().received)
            assertEquals(0,it.planMerge(Codec.decode(Codec.encode(it))).added)
        }
    }

    @Test fun namedUnionPayCardAlertsCanCorroborateWalletAndBankInAnyOrder() {
        val mirror=row(UNION,"您尾号为0000的工商银行卡于05日09时07分消费28.81元","动账通知")
        val wallet=row(WECHAT,"已支付¥28.81，付款方式：工商银行")
        val bank=row("工商银行","您尾号0000卡01月05日09:07快捷支付支出(消费财付通-松林书店)28.81元")
        val sms=bank.copy(source=SMS,title="95588",origin=SMS_ID,key="sms")
        allOrders(listOf(mirror,wallet,bank,sms)) {
            assertEquals(1,it.posted.size)
            assertEquals("工商银行",it.balances.single().name)
            assertTrue(it.pending.isEmpty())
            assertEquals(-2881L,it.balance)
        }
        val unknown=mirror.copy(body=mirror.body.replace("工商",""))
        allOrders(listOf(unknown,wallet)) {
            assertEquals(1,it.posted.size)
            assertEquals(1,it.pending.size)
        }
        val separate=row(UNION,"已支付28.81元","支付助手：付款成功")
        assertEquals(2,play(listOf(separate,wallet)).posted.size)
    }

    @Test fun merchantAndDestinationAreNotFundingAccounts() {
        val sent=row(UNION,"您向小舟的工商银行卡0000 **** **** 0000转账73.60元，已于01月05日成功到账！","支付助手：转账成功")
        val shop=row(ALIPAY,"付款成功，实付7.69元，商户：工商银行大厦便利店")
        for(n in listOf(sent,shop)) {
            val e=PaymentParser.parse(n)!!
            assertEquals(Kind.OUT,e.kind)
            assertEquals("",e.via)
            assertEquals(CMB,PaymentParser.parse(n.copy(body=n.body+"，付款方式：招商银行"))?.via)
        }
    }

    @Test fun matchingPriceAloneNeverConfirmsTwoUnrelatedSources() {
        val bank=row(CMB,"您账户0000消费人民币45.73元")
        val wallet=row(WECHAT,"已支付¥45.73")
        allOrders(listOf(bank,wallet)) {
            assertEquals(1,it.posted.size)
            assertEquals(1,it.pending.size)
            assertTrue(it.evidence.isEmpty())
        }
        val a=row(CMB,"您账户0000消费人民币45.73元，付款方式：支付宝")
        val b=row(WECHAT,"已支付¥45.73")
        assertEquals(2,play(listOf(a,b)).posted.size)
    }
}
