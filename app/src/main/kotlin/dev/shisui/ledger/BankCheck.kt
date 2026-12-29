package dev.shisui.ledger

import kotlin.math.abs

// No access to notification history. Even a manual check is limited to
// current, recent notifications from bank sources the user already selected.
internal const val BANK_WINDOW=24*60*60*1000L

internal fun bankStart(enabledAt:Long, now:Long, autoSince:Long?):Long {
    if(enabledAt<=0 || (autoSince!=null && autoSince<=0))return Long.MAX_VALUE
    return maxOf(enabledAt,now-BANK_WINDOW,autoSince ?: 0L)
}

internal fun Notice.bankForCheck():String? {
    if(origin==SMS_ID && source==SMS) {
        if(hidden || ambiguous)return null
        val name=Institutions.smsBank(title.normalized(),body.normalized()) ?: return null
        if(limitSms && name!=CMB && name!=BOCOM)return null
        return name
    }
    return bySourceId[origin]?.takeIf { it.isBank && it.name==source }?.name
}

// Preview rows never hold a Notice, Android object, raw bank text, key or
// card number. A receipt digest only identifies the candidate in this UI.
internal data class BankFinding(
    val delivery:Delivery,
    val bank:String,
    val amount:Long=0,
    val fingerprint:String=""
) {
    val available get()=delivery.status==DeliveryStatus.CANDIDATE && fingerprint.isNotEmpty()
    val label get()=if(delivery.source==SMS && bank!=SMS)"$bank · 短信" else bank
}

internal data class BankDecision(val finding:BankFinding,val capture:Capture?=null)

// Only a brand new, unambiguous movement may change the book. Never let
// checking the shade restore trash, modify an existing row, auto-confirm
// something pending or create a second entry following manual correction.
internal fun Ledger.inspectBank(n:Notice):BankDecision? {
    val bank=n.bankForCheck() ?: return null
    fun skip(status:DeliveryStatus) = BankDecision(BankFinding(
        Delivery(n.origin,n.source,n.posted,status),bank))
    val result=capture(n) ?: return when(val status=n.reasonForNoCapture()) {
        DeliveryStatus.INCOMPLETE -> if(n.origin==SMS_ID)null else skip(status)
        else -> skip(status)
    }
    val row=result.ledger.byId.getValue(result.receiptId)
    fun found(status:DeliveryStatus,target:Entry?=null,new:Boolean=false):BankDecision {
        val d=Delivery(n.origin,n.source,n.posted,status,target?.id.orEmpty(),row.kind)
        val key=if(new)row.event else ""
        return BankDecision(BankFinding(d,bank,row.amount,key),if(new)result else null)
    }
    val previous=byId[row.id] ?: byId[row.parent]
    if(previous!=null) {
        val owner=byId[previous.parent] ?: previous
        return when {
            !previous.active || !owner.active -> found(DeliveryStatus.REMOVED)
            !owner.posted -> found(DeliveryStatus.REVIEW,owner)
            result.tag==ResultTag.REPEAT -> found(DeliveryStatus.KNOWN,owner)
            else -> found(DeliveryStatus.SIMILAR,owner)
        }
    }
    if(row.amount<=0L || !row.automatic || row.event.isBlank())return skip(DeliveryStatus.CHECK_BANK)
    // A receipt may have been corrected manually hours after the missed post,
    // or reissued with a new notification key. Never discard an unrelated
    // transaction as a duplicate: show the nearby row and let the user compare.
    val near=entries.firstOrNull {
        it.kind==row.kind && it.amount==row.amount && abs(it.at-row.at)<=BANK_WINDOW &&
            (!it.automatic || !it.active || it.modified!=it.at || abs(it.at-row.at)<=600_000L ||
                (it.source==row.source && it.via==row.via && it.who==row.who && row.orderKey.isEmpty()))
    }
    if(near!=null)return found(DeliveryStatus.SIMILAR,near)
    if(result.tag!=ResultTag.BOOKED || !row.posted)return found(DeliveryStatus.CHECK_BANK)
    return found(DeliveryStatus.CANDIDATE,new=true)
}
