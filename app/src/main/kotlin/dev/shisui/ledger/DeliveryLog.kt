package dev.shisui.ledger

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// Only closed-set results can be displayed. Never keep notification content, amounts,
// account numbers, Android notification keys or merchant names in the diagnostic log.
internal enum class DeliveryStatus(val label:String, val check:Boolean=false) {
    BOOKED("已记账"), PAIRED("已合并"), REVIEW("待确认",true), REPEAT("重复通知"),
    HIDDEN("内容已隐藏，无法判断是否为交易",true), UNREADABLE("没有可读正文",true),
    TOO_LONG("通知过长，无法核对完整内容",true),
    INCOMPLETE("未找到明确的交易信息"), UNSETTLED("退款未确认到账"),
    NO_DETAIL("只收到消息提示，没有交易明细",true),
    CANDIDATE("尚未记入"), RECOVERED("已从通知栏补记"), KNOWN("已在账本中"),
    SIMILAR("已有相近记录，请核对",true), REMOVED("已在回收站，未重复记入"),
    CHECK_BANK("未确认收支，请核对银行账单",true),
    SUMMARY("分组摘要，单条通知另行处理"), AMBIGUOUS("多条消息无法区分，请核对",true),
    BEFORE_START("早于启用时间，已跳过"), FAILED("写入失败，请核对账单",true)
}

// A notification update isn't necessarily a visible popup, let alone a
// payment. Never present unrelated chat callbacks as failed transactions.
internal fun Notice.isOrdinaryMessage():Boolean {
    if(source!=WECHAT && source!=QQ_PAY)return false
    return !hidden && !PaymentParser.eligibleSender(source,title.normalized(),body.normalized())
}

private val messageOnly=Regex("""(?:您|你)?(?:有|收到|收到(?:了))?\s*(?:[一两二三四五六七八九十0-9]+条)?(?:新的?|未读)?(?:消息|通知|信息)(?:[,。! ]*请查看)?[。!]?""")
internal fun Notice.reasonForNoCapture():DeliveryStatus {
    if(hidden)return DeliveryStatus.HIDDEN
    if(ambiguous)return DeliveryStatus.AMBIGUOUS
    if(body.isBlank() && title.none { it.isDigit() })return DeliveryStatus.UNREADABLE
    val text=BankReceipts.joinWrappedWords(body.normalized())
    val bank=bySourceId[origin]?.isBank==true ||
        (source==SMS && Institutions.smsBank(title.normalized(),text)!=null)
    if(bank) {
        if(BankReceipts.isUnsettled(text))return DeliveryStatus.UNSETTLED
        if(messageOnly.matches(text))return DeliveryStatus.NO_DETAIL
        if(BankReceipts.looksLikePosting(text))return DeliveryStatus.CHECK_BANK
    }
    return DeliveryStatus.INCOMPLETE
}

internal data class Delivery(
    val id:String, val source:String, val time:Long, val status:DeliveryStatus,
    val receiptId:String="", val kind:Kind?=null
) {
    val outcome get()=if(kind==null)status.label else kind.label+" · "+status.label

    // A pending receipt may have been paired or split since it arrived.
    fun target(ledger:Ledger):Entry? {
        if(receiptId.isBlank())return null
        val e=ledger.byId[receiptId]?.takeIf { it.active } ?: return null
        return if(e.parent.isBlank()) e else ledger.byId[e.parent]?.takeIf { it.active }
    }
}

internal fun Capture.delivery(n:Notice):Delivery {
    val status=when(tag) {
        ResultTag.BOOKED -> DeliveryStatus.BOOKED
        ResultTag.REPEAT -> DeliveryStatus.REPEAT
        ResultTag.PAIRED -> DeliveryStatus.PAIRED
        ResultTag.REVIEW -> DeliveryStatus.REVIEW
    }
    return Delivery(n.origin,n.source,n.posted,status,receiptId,ledger.byId[receiptId]?.kind)
}

/** Notifications are delivered on the main thread and written on the repository dispatcher.
 * A late write can finish after reconnection. Its status must not enter a later session. */
internal class DeliveryLog(private val onResult:(Delivery)->Unit={}) {
    private val records=MutableStateFlow<List<Delivery>>(emptyList())
    val recent=records.asStateFlow()
    @Volatile var session=0L
        private set

    @Synchronized fun clear() {
        session++
        records.value=emptyList()
    }
    @Synchronized fun add(expectedSession:Long,delivery:Delivery) {
        if(expectedSession!=session)return
        onResult(delivery)
        records.value=(listOf(delivery)+records.value).sortedByDescending { it.time }.take(8)
    }
}
