package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class BankCheckTest {
    private val at=1_800_000_000_000L
    private val p="您账户0000于05月12日08:25在财付通快捷支付32.85元"
    private val n=Notice(CMB,CMB,p,at,"slot")
    private val refund=n.copy(body=p.replace("快捷支付","快捷支付退款"))
    private val sms=Notice(SMS,"95555",p,at+400,"SMS-slot")

    @Test fun anUnconnectedOrDisabledSourceCannotBeCheckedAndOnlyRecentAlertsCount() {
        assertEquals(Long.MAX_VALUE,bankStart(0,at,null))
        assertEquals(Long.MAX_VALUE,bankStart(at-8000,at,0))
        assertEquals(at-8000,bankStart(at-8000,at,null))
        assertEquals(at-100,bankStart(at-8000,at,at-100))
        assertEquals(at-50,bankStart(at-50,at,at-8000))
        assertEquals(at-BANK_WINDOW,bankStart(1,at,null))
        assertEquals(at-BANK_WINDOW,bankStart(1,at,2))
        assertEquals(Long.MAX_VALUE,bankStart(Long.MAX_VALUE,at,null))
    }

    @Test fun previewsDoNotMutateOrContainNotificationContent() {
        val start=Ledger()
        for(input in listOf(n,sms,refund)) {
            val decision=checkNotNull(start.inspectBank(input))
            val preview=decision.finding
            assertEquals(CMB,preview.bank)
            assertTrue(preview.available)
            assertEquals(3285L,preview.amount)
            assertEquals(input==refund,preview.delivery.kind==Kind.REFUND)
            assertFalse(preview.toString().contains("0000于"))
            assertFalse(preview.toString().contains("slot"))
            assertTrue(start.entries.isEmpty())
            assertEquals(preview,start.inspectBank(input)!!.finding)
            val saved=Codec.decode(Codec.encode(checkNotNull(decision.capture).ledger)).checkValid()
            assertEquals(1,saved.posted.size)
            val again=checkNotNull(saved.inspectBank(input))
            assertNull(again.capture)
            assertEquals(DeliveryStatus.KNOWN,again.finding.delivery.status)
            assertEquals(saved.posted.single(),again.finding.delivery.target(saved))
        }
        assertNotEquals(start.inspectBank(n)!!.finding,start.inspectBank(n.copy(body=p.replace("32.85","32.80")))!!.finding)
    }

    @Test fun recheckingCannotDuplicateOrResurrectCorrectedMoney() {
        val start=checkNotNull(Ledger().capture(n)).ledger
        val e=start.posted.single()
        val removed=start.change(e.copy(deleted=at+1000,modified=at+1000))
        assertNull(removed.inspectBank(n)!!.capture)
        assertEquals(DeliveryStatus.REMOVED,removed.inspectBank(n)!!.finding.delivery.status)
        val edited=start.change(e.copy(amount=4567,modified=at+1))
        assertNull(edited.inspectBank(n)!!.capture)
        val manual=Entry(at=at+3_600_000,kind=Kind.OUT,amount=3285L,category="其他")
        assertNull(Ledger(listOf(manual)).inspectBank(n)!!.capture)
        assertNull(start.inspectBank(n.copy(posted=at+50,issued=at+50,key="other"))!!.capture)
        assertNull(start.inspectBank(sms)!!.capture)
        val wallet=Notice(WECHAT,"微信支付","付款成功 32.85元",at-100,"wallet")
        val viaWallet=Ledger().capture(wallet)!!.ledger
        assertNull(viaWallet.inspectBank(n)!!.capture)
        assertEquals(viaWallet.posted.single(),viaWallet.inspectBank(n)!!.finding.delivery.target(viaWallet))
        val both=checkNotNull(start.inspectBank(refund)?.capture).ledger
        assertEquals(2,both.posted.size)
        assertEquals(0L,both.posted.totals().expense)
        assertNull(both.inspectBank(refund)!!.capture)
    }

    @Test fun noRecoveryOfChatSmsFromUnverifiedSendersOrAmbiguousAndUnsafeContent() {
        val unknown=Notice(SMS,"未知号码",p,at)
        for(input in listOf(unknown,sms.copy(title="13900000000"),sms.copy(title="95533",limitSms=true),
                Notice(WECHAT,"微信支付","已支付32.85元",at),n.copy(origin="unknown"),
                n.copy(source="其他来源"),n.copy(hidden=true),n.copy(ambiguous=true),
                n.copy(body=p+"，交易失败"),n.copy(body=p+"，验证码123456"),
                refund.copy(body=refund.body+"，预计明天到账"),n.copy(body="您有一条新消息"),
                n.copy(body="支付成功，金额已隐藏"))) {
            assertNull(Ledger().inspectBank(input)?.capture)
        }
        assertEquals(DeliveryStatus.NO_DETAIL,n.copy(body="您有一条新消息").reasonForNoCapture())
    }

    @Test fun ordinaryChatNotificationsAreNotFailedTransactions() {
        for(plain in listOf(Notice(WECHAT,"普通联系人","你好",at),Notice(WECHAT,"微信","您有一条新消息",at),
            Notice(WECHAT,"微信","",at),Notice(QQ_PAY,"普通联系人","支付成功 32.85 元",at))) {
            assertTrue(plain.isOrdinaryMessage())
            assertNull(Ledger().capture(plain))
        }
        for(money in listOf(n,sms,Notice(WECHAT,"微信支付","已支付32.85元",at),
            Notice(WECHAT,"微信","微信支付：付款成功 32.85 元",at),
            Notice(WECHAT,"微信收款助手","收款32.85元",at),Notice(QQ_PAY,"QQ钱包","支付成功 32.85 元",at))) {
            assertFalse(money.isOrdinaryMessage())
            assertNotNull(Ledger().capture(money))
        }
        val reported=mutableListOf<Delivery>()
        val log=DeliveryLog { reported+=it }
        val old=log.session
        log.clear()
        val d=Delivery(n.origin,n.source,at,DeliveryStatus.BOOKED)
        log.add(old,d)
        assertTrue(reported.isEmpty())
        log.add(log.session,d)
        assertEquals(listOf(d),reported)
    }
}
