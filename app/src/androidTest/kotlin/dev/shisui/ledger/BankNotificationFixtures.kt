package dev.shisui.ledger

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Parcel

/** Local test objects only. No broadcast, system notification or payment app is involved. */
@Suppress("DEPRECATION")
internal fun verifyBankNotifications(context:Context) {
    val start=1_800_000_000_000L
    val issued=start+1_000
    val sourceId=bySourceName.getValue(CMB).id
    val debit="您账户0000于05月12日08:21在财付通快捷支付73.60元"
    val purchase="您账户0000于05月12日08:25在拼多多支付快捷支付18.50元"
    val refund="您账户0000于05月12日08:25在拼多多支付退款18.50元"
    fun builder()=Notification.Builder(context,"fixture")
        .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(CMB).setWhen(issued)
    // Force the same Android parcel boundary as an incoming notification.
    fun Notification.Builder.read(posted:Long=issued,onSkip:(DeliveryStatus)->Unit={}):Notice? {
        val parcel=Parcel.obtain()
        return try {
            build().writeToParcel(parcel,0)
            parcel.setDataPosition(0)
            Notification.CREATOR.createFromParcel(parcel).toReceipt(CMB,sourceId,posted,
                "one-reused-key",start,skipped=onSkip)
        } finally { parcel.recycle() }
    }
    val vault=Vault(context)
    var ledger=vault.create(Ledger())
    val lines=mutableListOf<String>()
    for((i,item) in listOf(debit,purchase,refund).withIndex()) {
        lines+=item
        val notification=builder().setGroup("sample").setContentText(item)
            .setStyle(Notification.BigTextStyle().bigText(lines.joinToString("\n")))
        val notice=checkNotNull(notification.read(issued+i))
        check(notice.body==item)
        val result=checkNotNull(ledger.capture(notice))
        check(result.tag==ResultTag.BOOKED && result.ledger.pending.isEmpty())
        vault.save(ledger,result.ledger)
        ledger=vault.open()
        check(ledger==result.ledger)
        check(ledger.capture(checkNotNull(notification.read(issued+i+40)))?.tag==ResultTag.REPEAT)
    }
    check(ledger.posted.totals()==Totals(9_210L,0L,1_850L,3))
    check(ledger.balance==-7_360L)
    check(ledger.posted.all { it.source==CMB && it.automatic })
    val wrapped=debit.replace("快捷支付","\n快捷支付")
    for((short,long) in listOf(debit to wrapped,wrapped to debit,debit to (debit+"，点击查看账单"))) {
        val input=checkNotNull(builder().setContentText(short)
            .setStyle(Notification.BigTextStyle().bigText(long)).read())
        val check=checkNotNull(Ledger().inspectBank(input))
        check(check.finding.available && check.finding.amount==7360L)
        check(ledger.inspectBank(input)?.finding?.available==false)
    }
    check(builder().setContentText("动账提醒")
        .setStyle(Notification.InboxStyle().addLine(debit)).read()?.body==debit)
    val rejected=checkNotNull(builder().setContentText(debit)
        .setStyle(Notification.BigTextStyle().bigText(debit+"，交易失败")).read())
    check(Ledger().inspectBank(rejected)?.capture==null)
    val reasons=mutableListOf<DeliveryStatus>()
    check(builder().setGroup("sample").setGroupSummary(true)
        .setContentText(refund).read { reasons+=it }==null)
    check(builder().setWhen(start-1).setContentText(debit).read { reasons+=it }==null)
    check(reasons==listOf(DeliveryStatus.SUMMARY,DeliveryStatus.BEFORE_START))
    // Some Android versions cut this before the app receives the failure suffix.
    // Include an exact fit to exercise that path even on older, unpatched images.
    val edge=debit.padEnd(1024,'。')
    check(builder().setContentText(edge.dropLast(1)).read()?.body==edge.dropLast(1))
    fun Notification.Builder.checkTooLong() {
        val skipped=mutableListOf<DeliveryStatus>()
        check(read { skipped+=it }==null)
        check(skipped==listOf(DeliveryStatus.TOO_LONG))
    }
    for(longBody in listOf(edge,edge.padEnd(2446,'。')+"交易失败")) {
        builder().setContentText(longBody).checkTooLong()
        builder().setContentText(debit)
            .setStyle(Notification.BigTextStyle().bigText(longBody)).checkTooLong()
        builder().setStyle(Notification.InboxStyle().addLine(longBody)).checkTooLong()
        val thread=Notification.MessagingStyle("本机").addMessage(longBody,issued,CMB)
        if(Build.VERSION.SDK_INT>=28)thread.isGroupConversation=false
        builder().setStyle(thread).checkTooLong()
    }
    val blocked=builder().setContentText("通知内容已隐藏")
        .setStyle(Notification.BigTextStyle().bigText(purchase)).read()
    check(blocked?.hidden==true && blocked.body.isEmpty())
    val summary=builder().setContentText("2条新消息")
        .setStyle(Notification.InboxStyle().addLine(purchase).addLine(refund)).read()
    check(summary?.ambiguous==true && summary.body.isEmpty())
    val messaging=Notification.MessagingStyle("本机")
        .addMessage(purchase,start-1,CMB).addMessage(refund,issued,CMB)
    if(Build.VERSION.SDK_INT>=28) messaging.isGroupConversation=false
    val latest=checkNotNull(builder().setStyle(messaging).read())
    check(latest.body==refund && PaymentParser.parse(latest)?.kind==Kind.REFUND)
    ledger=vault.open().also { check(it==ledger) }

    // Independently rebuilt notifications can get a new "when" even if the
    // bank text and Android slot are identical. Persist the ambiguity once.
    val slots=LivePostTimes()
    val repeated=refund.replace("18.50","11.04").replace("08:25","10:03")
    val before=ledger.posted.size
    fun accept(delay:Long,tag:ResultTag) {
        val time=issued+900_000+delay
        val n=checkNotNull(builder().setWhen(time).setContentText(repeated).read(time+8))
        val row=checkNotNull(ledger.capture(n,slots.previous(n)))
        check(row.tag==tag) { "Unexpected tag for live refund update" }
        if(ledger!=row.ledger)vault.save(ledger,row.ledger)
        ledger=vault.open()
        check(ledger==row.ledger)
    }
    accept(0,ResultTag.BOOKED)
    accept(650,ResultTag.REVIEW)
    accept(650,ResultTag.REPEAT)
    check(ledger.posted.size==before+1 && ledger.pending.any { it.amount==1104L && it.kind==Kind.REFUND })
    slots.removed("one-reused-key")
    accept(950,ResultTag.BOOKED)
    check(ledger.posted.size==before+2)

    // A short account posting need not contain a timestamp, a trailing 元 or
    // a completion word. Read actual parcel fields, then preview, save and reopen.
    val brief="您尾号0000的招行账户境外消费退款人民币0.37"
    val at=issued+1_800_000
    val plain=builder().setWhen(at).setContentText(brief)
    val wrappedRefund=builder().setWhen(at).setContentText(brief)
        .setStyle(Notification.BigTextStyle().bigText(brief.replace("人民币","人\n民币")))
    val inbox=builder().setWhen(at).setContentText("交易提醒")
        .setStyle(Notification.InboxStyle().addLine(brief))
    val grouped=builder().setWhen(at).setContentText(brief)
        .setStyle(Notification.BigTextStyle().bigText("$debit\n$brief"))
    val variants=listOf(plain,wrappedRefund,inbox,grouped).map { checkNotNull(it.read(at)) }
    val totals=ledger.posted.totals()
    val decision=checkNotNull(ledger.inspectBank(variants.first()))
    check(decision.finding.available && decision.finding.amount==37L)
    val candidate=checkNotNull(decision.capture).ledger
    vault.save(ledger,candidate)
    ledger=vault.open()
    check(ledger==candidate && ledger.posted.totals()==totals.copy(refunds=totals.refunds+37,count=totals.count+1))
    for(variant in variants) {
        check(PaymentParser.parse(variant)?.kind==Kind.REFUND)
        check(ledger.capture(variant)?.tag==ResultTag.REPEAT)
        check(ledger.inspectBank(variant)?.capture==null)
    }
    val pending=checkNotNull(builder().setWhen(at).setContentText(brief)
        .setStyle(Notification.BigTextStyle().bigText("$brief，银行处理中")).read(at))
    check(PaymentParser.parse(pending)==null)
}
