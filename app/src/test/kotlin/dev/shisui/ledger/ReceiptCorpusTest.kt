package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Offline, invented data only. See docs/通知回放.md for provenance and scope. */
class ReceiptCorpusTest {
    private val at=1_798_000_000_000L

    @Test fun parseBookRepostAndReopenEveryCase() {
        val data=checkNotNull(javaClass.getResourceAsStream("/receipts.tsv"))
        val seen=mutableSetOf<String>()
        val errors=mutableListOf<String>()
        data.bufferedReader(Charsets.UTF_8).useLines { lines->
            for(line in lines) {
                if(line.isBlank() || line.startsWith('#')) continue
                val cells=line.split('\t')
                require(cells.size in 7..9)
                val (id,ref,source,title,body)=cells
                require(seen.add(id)) { "Duplicate fixture ID $id" }
                require(ref.isNotBlank())
                val app=bySourceName.getValue(source)
                val fields=NotificationFields(title=title,text=body.replace("\\n","\n"))
                fun notice(time:Long)=fields.notice(source,app.id,time,at,"same-key",at-1000)
                val cap=notice(at)?.let { Ledger().capture(it) }
                val book=cap?.ledger?.checkValid() ?: Ledger()
                val entry=cap?.let { book.byId.getValue(it.receiptId) }
                val actual=when {
                    entry==null -> "SKIP"
                    !entry.posted -> "REVIEW"
                    else -> entry.kind.name
                }
                val expected=cells[5]
                val fen=cells[6].toLong()
                val who=cells.getOrNull(7)?.takeUnless { it=="*" }
                val via=cells.getOrNull(8)?.takeUnless { it=="*" }
                require(expected in setOf("SKIP","REVIEW","OUT","IN","REFUND"))
                require(when(expected) {
                    "SKIP" -> fen==0L
                    "REVIEW" -> fen>=0L
                    else -> fen>0L
                })
                if(actual!=expected || (entry?.amount ?: 0L)!=fen ||
                    (who!=null && entry?.who!=who) || (via!=null && entry?.via!=via)) {
                    errors+="$id ($ref): expected $expected $fen; got $actual "+(entry?.amount ?: 0L)+
                        (if(who!=null && entry?.who!=who)" [merchant]" else "")+
                        (if(via!=null && entry?.via!=via)" [channel]" else "")
                    continue
                }
                if(entry==null)continue
                assertEquals(id,if(expected=="REVIEW")1 else 0,book.pending.size)
                assertEquals(id,when(expected) {
                    "OUT" -> -fen
                    "REVIEW" -> 0L
                    else -> fen
                },book.balance)
                val reopened=Codec.decode(Codec.encode(book))
                val again=checkNotNull(reopened.capture(checkNotNull(notice(at+450L)))) { id }
                assertEquals(id,ResultTag.REPEAT,again.tag)
                assertEquals(id,reopened,again.ledger)
                assertEquals(id,0,reopened.planMerge(book).added)
            }
        }
        assertTrue("Corpus was truncated",seen.size>=490)
        if(errors.isNotEmpty()) fail(errors.joinToString("\n",prefix="Failures "+errors.size+"\n"))
    }
}
