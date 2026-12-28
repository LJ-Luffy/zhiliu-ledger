package dev.shisui.ledger

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// Only closed-set results can be displayed. Never keep notification content, amounts,
// account numbers, Android notification keys or merchant names in the diagnostic log.
internal enum class DeliveryStatus(val label:String, val check:Boolean=false) {
    BOOKED("已记账"), PAIRED("已合并"), REVIEW("待确认",true), REPEAT("重复通知"),
    HIDDEN("内容已隐藏，请核对账单",true), UNREADABLE("没有可读正文",true),
    TOO_LONG("通知过长，无法核对完整内容",true),
    INCOMPLETE("未识别为完成的交易"), UNSETTLED("退款未确认到账"),
    CHECK_BANK("未确认收支，请核对银行账单",true),
    SUMMARY("分组摘要，单条通知另行处理"), AMBIGUOUS("多条消息无法区分，请核对",true),
    BEFORE_START("早于启用时间，已跳过"), FAILED("写入失败，请核对账单",true)
}

internal fun Notice.reasonForNoCapture():DeliveryStatus {
    if(hidden)return DeliveryStatus.HIDDEN
    if(ambiguous)return DeliveryStatus.AMBIGUOUS
    if(body.isBlank() && title.none { it.isDigit() })return DeliveryStatus.UNREADABLE
    val text=BankReceipts.joinWrappedWords(body.normalized())
    val bank=bySourceId[origin]?.isBank==true ||
        (source==SMS && Institutions.smsBank(title.normalized(),text)!=null)
    if(bank) {
        if(BankReceipts.isUnsettled(text))return DeliveryStatus.UNSETTLED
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
internal class DeliveryLog {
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
        records.value=(listOf(delivery)+records.value).sortedByDescending { it.time }.take(8)
    }
}
