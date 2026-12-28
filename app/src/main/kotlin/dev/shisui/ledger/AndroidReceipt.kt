package dev.shisui.ledger

import android.app.Notification
import android.os.Build
import android.os.Bundle

// Notification.Builder can silently truncate individual fields at 1,024
// UTF-16 units. This also occurs on patched older releases, with no marker
// to distinguish a cut from an exact fit. Other builds allow longer fields.
private const val SYSTEM_CLIP_BOUNDARY=1024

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
    // A clipped field might lose a rejection/OTP suffix or half of a price.
    // Inspect length before conversion and fail closed instead of booking a prefix.
    var overLimit=false
    fun read(value:CharSequence?,limit:Int):String {
        if(value==null)return ""
        if(value.length>limit || value.length==SYSTEM_CLIP_BOUNDARY) {
            overLimit=true
            return ""
        }
        return value.toString()
    }
    fun part(field:String,limit:Int=2400)=read(data.getCharSequence(field),limit)
    @Suppress("DEPRECATION")
    val messages=data.getParcelableArray(Notification.EXTRA_MESSAGES)
    val message=if(messages.isNullOrEmpty())null else {
        val last=messages.last() as? Bundle ?: return skip(DeliveryStatus.UNREADABLE)
        if(Build.VERSION.SDK_INT>=30) {
            val item=Notification.MessagingStyle.Message.getMessagesFromBundleArray(arrayOf(last))
                .lastOrNull() ?: return skip(DeliveryStatus.UNREADABLE)
            LatestMessage(read(item.text,2400),
                read(item.senderPerson?.name,160),item.timestamp)
        } else {
            LatestMessage(read(last.getCharSequence("text"),2400),
                read(last.getCharSequence("sender"),160),last.getLong("time",0))
        }
    }
    if(overLimit)return skip(DeliveryStatus.TOO_LONG)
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
        lastLine=read(lines?.lastOrNull(),2400),
        lineCount=lines?.size ?: 0,
        message=message,
        fallback=part(Notification.EXTRA_SUB_TEXT)
    )
    if(overLimit)return skip(DeliveryStatus.TOO_LONG)
    return fields.notice(source,origin,posted,`when`,key,start,limitSms,expandedSmsSince)
}
