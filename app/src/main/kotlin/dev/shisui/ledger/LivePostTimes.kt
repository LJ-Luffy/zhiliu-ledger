package dev.shisui.ledger

import kotlin.math.abs

/**
 * Only a hint from consecutive callbacks of a live listener. The int slot
 * hash is never evidence on its own. Reconciliation also has to match a
 * saved event using the full original key, time and normalized receipt.
 * No strings, notification objects or payment data are kept here.
 */
internal class LivePostTimes {
    private data class Stamp(val posted:Long,val issued:Long)
    private val times=object:LinkedHashMap<Int,Stamp>() {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Int,Stamp>)=size>32
    }

    fun clear()=times.clear()
    fun removed(key:String) { times.remove(key.hashCode()) }

    fun previous(n:Notice,threaded:Boolean=false):Long? {
        if(n.key.isEmpty())return null
        val slot=n.key.hashCode()
        val old=times.remove(slot)
        // Individual message timestamps, especially in a shared SMS
        // notification, can represent independent incoming messages.
        if(threaded || n.source==SMS || n.hidden || n.ambiguous || n.issued<=0L)return null
        times[slot]=Stamp(n.posted,n.issued)
        return old?.takeIf {
            n.posted-it.posted in 0..2_000L && abs(n.issued-it.issued) in 1..2_000L
        }?.issued
    }
}
