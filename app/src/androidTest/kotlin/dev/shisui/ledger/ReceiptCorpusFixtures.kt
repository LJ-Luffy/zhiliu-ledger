package dev.shisui.ledger

import android.app.Notification
import android.content.Context
import android.os.Parcel

/** Verifies ICU regex behaviour and parcelled extras on Android, without
 * creating a live payment, sending a notification or loading a user ledger. */
internal fun verifyReceiptCorpus(app:Context,test:Context):Int {
    val issued=1_798_000_000_000L
    val problems=mutableListOf<String>()
    var count=0
    test.assets.open("receipts.tsv").bufferedReader().useLines { lines->
        for(line in lines) {
            if(line.isBlank() || line.startsWith('#'))continue
            val fields=line.split('\t')
            val id=fields[0]
            val source=bySourceName.getValue(fields[2])
            val text=fields[4].replace("\\n","\n")
            val builder=Notification.Builder(app,"offline")
                .setWhen(issued).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(fields[3]).setContentText(text)
            if(count%2==0)builder.setStyle(Notification.BigTextStyle().bigText(text))
            val parcel=Parcel.obtain()
            val notice=try {
                builder.build().writeToParcel(parcel,0)
                parcel.setDataPosition(0)
                val received=Notification.CREATOR.createFromParcel(parcel)
                received.toReceipt(source.name,source.id,issued,"slot",issued-1000)
            } finally { parcel.recycle() }
            val capture=notice?.let { Ledger().capture(it) }
            val row=capture?.ledger?.byId?.get(capture.receiptId)
            val verdict=when {
                row==null -> "SKIP"
                row.posted -> row.kind.name
                else -> "REVIEW"
            }
            if(verdict!=fields[5] || (row?.amount ?: 0L)!=fields[6].toLong() ||
                fields.getOrNull(7)?.let { it!="*" && it!=row?.who }==true ||
                fields.getOrNull(8)?.let { it!="*" && it!=row?.via }==true)problems+=id
            if(capture!=null)check(capture.ledger.capture(notice!!.copy(posted=issued+100))?.tag==ResultTag.REPEAT) { id }
            count++
        }
    }
    check(count>=472)
    check(problems.isEmpty()) { "Receipt cases: "+problems.joinToString(",") }
    return count
}
