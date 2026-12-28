package dev.shisui.ledger

import android.app.Notification
import android.os.Build
import android.os.Bundle

/** The listener and on-device fixtures share the same Android extras reader.
 * Work only on this callback. No active notification lookup or message history. */
internal fun Notification.toReceipt(source:String,origin:String,posted:Long,key:String,start:Long,
                                    limitSms:Boolean=false,expandedSmsSince:Long=0L,
                                    skipped:(DeliveryStatus)->Unit={}):Notice? {
    fun skip(status:DeliveryStatus):Notice? { skipped(status); return null }
    if(start<=0L || posted<start || flags and Notification.FLAG_ONGOING_EVENT!=0)return null
    // Android normally delivers individual child callbacks. Never count the summary again.
    if(flags and Notification.FLAG_GROUP_SUMMARY!=0)return skip(DeliveryStatus.SUMMARY)
    if(`when` in 1 until start)return skip(DeliveryStatus.BEFORE_START)
    val data=extras ?: return skip(DeliveryStatus.UNREADABLE)
    if(Build.VERSION.SDK_INT>=28 && data.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION))return null
    fun part(field:String,limit:Int=1200)=data.getCharSequence(field)?.take(limit)?.toString().orEmpty()
    @Suppress("DEPRECATION")
    val messages=data.getParcelableArray(Notification.EXTRA_MESSAGES)
    val message=if(messages.isNullOrEmpty())null else {
        val last=messages.last() as? Bundle ?: return skip(DeliveryStatus.UNREADABLE)
        if(Build.VERSION.SDK_INT>=30) {
            val item=Notification.MessagingStyle.Message.getMessagesFromBundleArray(arrayOf(last))
                .lastOrNull() ?: return skip(DeliveryStatus.UNREADABLE)
            LatestMessage(item.text?.take(1600)?.toString().orEmpty(),
                item.senderPerson?.name?.take(160)?.toString().orEmpty(),item.timestamp)
        } else {
            LatestMessage(last.getCharSequence("text")?.take(1600)?.toString().orEmpty(),
                last.getCharSequence("sender")?.take(160)?.toString().orEmpty(),last.getLong("time",0))
        }
    }
    if(message!=null) {
        if(message.time in 1 until start)return skip(DeliveryStatus.BEFORE_START)
        if(message.text.isBlank())return skip(DeliveryStatus.UNREADABLE)
    }
    val lines=data.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
    val fields=NotificationFields(
        title=part(Notification.EXTRA_TITLE,160),
        expandedTitle=part(Notification.EXTRA_TITLE_BIG,160),
        text=part(Notification.EXTRA_TEXT),
        expanded=part(Notification.EXTRA_BIG_TEXT),
        lastLine=lines?.lastOrNull()?.take(1600)?.toString().orEmpty(),
        lineCount=lines?.size ?: 0,
        message=message,
        fallback=part(Notification.EXTRA_SUB_TEXT)
    )
    return fields.notice(source,origin,posted,`when`,key,start,limitSms,expandedSmsSince)
}
