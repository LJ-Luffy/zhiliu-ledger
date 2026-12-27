package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

class LedgerTest {
    val a=Entry(at=1_760_000_000_000,amount=1305,kind=Kind.OUT,category="餐饮",who="小饭馆",memo="早餐,带走\n热豆浆",source=WECHAT,event=digest("a"))
    val b=Entry(at=a.at+3000,amount=1305,kind=Kind.OUT,category="其他",source=CMB,via=WECHAT,event=digest("b"))
    val c=Entry(at=a.at-1,amount=123456,kind=Kind.IN,category="工资",who="=1+1")
    val profile=Profile(120000,mapOf("2026-02" to 250000),mapOf("OUT|小饭馆" to "餐饮"),listOf("跑步"),listOf("比赛"))
    val book=Ledger(listOf(b.copy(parent=a.id),a,c),profile)
    @Test fun receiptsWithHiddenMerchantAreStillRecognisable() {
        assertEquals("招商银行支出",b.name)
        assertEquals("微信收款",b.copy(source=WECHAT,kind=Kind.IN).name)
        val refund=b.copy(source=ALIPAY,kind=Kind.REFUND)
        assertEquals("支付宝退款",refund.name)
        assertEquals("已抵扣支出",refund.timelineNote)
        assertEquals("",refund.who)
        assertEquals("小饭馆",a.name)
        assertEquals("餐饮",a.timelineNote)
        assertEquals("聚餐",b.copy(memo="聚餐").name)
        assertEquals("手动记账",c.sourceLabel)
        assertTrue(refund.matches("支付宝退款","信用卡"))
        assertTrue(refund.matches("信用卡","信用卡"))
        assertTrue(c.matches("1,234.56",MANUAL))
        assertTrue(a.matches("带走",MANUAL))
        assertFalse(a.matches("收入",MANUAL))
    }
    @Test fun mergeNamesAllChangesWithoutExposingHiddenFields() {
        val edited=a.copy(category="日用",memo="文具购买",account="日常用卡",modified=now())
        val conflict=Ledger(listOf(edited)).planMerge(Ledger(listOf(a))).conflicts.single()
        assertEquals(listOf("分类","备注","记入账户"),conflict.first.differences(conflict.second))
        assertEquals(listOf("删除状态"),a.differences(a.copy(deleted=now())))
        assertTrue(a.differences(a.copy(modified=a.modified+1)).isEmpty())
        assertTrue(Ledger(listOf(edited)).planMerge(Ledger(listOf(edited.copy(modified=0)))).conflicts.isEmpty())
    }
    @Test fun preciseAmounts() {
        assertEquals(1L,cents("0.01"))
        assertEquals("13.05",money(1305))
        assertEquals("1,234.56",money(123456))
        listOf("-50","1.001","1e+4","0","0.00","伪造","1000000000.00").forEach { assertNull(cents(it)) }
        assertEquals(Totals(1305,123456,0,2),book.entries.totals())
        assertEquals(123_456L,(book.entries+Entry(kind=Kind.REFUND, amount=1305,category="餐饮")).totals().net)
    }
    @Test fun noDoubleCountAndRealRepeats() {
        val first=Ledger().record(a).ledger
        assertEquals(first,first.record(a.copy(id=UUID.randomUUID().toString())).ledger)
        val paired=first.record(b)
        assertEquals(ResultTag.PAIRED,paired.tag)
        assertEquals(1,paired.ledger.posted.size)
        assertEquals(2,paired.ledger.entries.size)
        val separate=paired.ledger.record(a.copy(id=UUID.randomUUID().toString(),at=a.at+9000,event=digest("c"))).ledger
        assertEquals(2,separate.posted.size)
        assertEquals(2610L,separate.posted.totals().expense)
        val possible=first.record(b.copy(via="")).ledger
        assertEquals(1,possible.pending.size)
        assertEquals(1305L,possible.entries.totals().expense)
        assertEquals(1,Ledger().record(b).ledger.record(a).ledger.posted.size)
    }
    @Test fun sameIdDifferentData() {
        val old = book.change(a.copy(memo="不能覆盖"), c.copy(deleted=now()))
        val plan = old.planMerge(book)
        assertEquals(2,plan.conflicts.size)
        assertEquals(old,plan.result)
        assertEquals(1,plan.result.trash.size)
        assertEquals("不能覆盖",plan.result.byId[a.id]!!.memo)
    }
    @Test fun sameFileReplays() {
        val merge = Ledger().planMerge(book)
        assertEquals(book,merge.result)
        assertEquals(2,merge.added)
        val next=merge.result.planMerge(book)
        assertEquals(0,next.added)
        assertEquals(3,next.ignored)
        assertEquals(book,next.result)
        assertThrows(IllegalArgumentException::class.java) { Ledger().planMerge(Ledger(listOf(a,a))) }
        val second = a.copy(id=UUID.randomUUID().toString(),event=digest("different"),at=a.at+3000)
        val check=book.planMerge(Ledger(listOf(second)))
        assertEquals(1,check.toReview)
        assertEquals(1,check.result.pending.size)
        assertEquals(2,check.result.posted.size)
        assertEquals(0,check.result.planMerge(Ledger(listOf(second))).added)
    }
    @Test fun archiveRoundtripOrAbort() {
        val pass="小麻雀爱吃稻谷-2026".toCharArray()
        val file=Portable.pack(book,pass)
        assertFalse(String(file).contains("小饭馆"))
        assertEquals(book,Portable.unpack(file,pass))
        assertThrows(Exception::class.java){ Portable.unpack(file,"another-password".toCharArray()) }
        assertThrows(Exception::class.java){ Portable.unpack(file.copyOf(file.size-5),pass) }
        file[60]=(file[60].toInt() xor 1).toByte()
        assertThrows(Exception::class.java){ Portable.unpack(file,pass) }
    }
    @Test fun keyAndRowMustMatch() {
        val k = SecretKeySpec(Encryption.random(32),"AES")
        val bytes=Encryption.seal(k,Codec.entry(a).toByteArray(),a.id)
        assertThrows(Exception::class.java){ Encryption.open(k,bytes,b.id) }
        assertEquals(a,Codec.parseEntry(String(Encryption.open(k,bytes,a.id))))
        assertThrows(Exception::class.java){ byteArrayOf(1,2,3).inputStream().readBounded(2) }
    }
    @Test fun verifyExportByReadingBackActualBytes() {
        val pass="长密码不应保存987".toCharArray()
        val bytes=Portable.pack(book,pass) { it.copyOf() }
        assertEquals(book,Portable.unpack(bytes,pass))
        assertThrows(DataWarning::class.java) { Portable.pack(book,pass) { it.copyOf(it.size-1) } }
        assertThrows(DataWarning::class.java) { Portable.pack(book,pass) { null } }
    }
    @Test fun spreadsheetIsSafe() {
        val out=ByteArrayOutputStream()
        exportTable(book,out)
        val csv=out.toString("UTF-8")
        assertTrue(csv.contains("'=1+1"))
        assertTrue(csv.contains("早餐,带走 热豆浆"))
        assertTrue(csv.contains("记入账户"))
        assertTrue(csv.contains("招商银行"))
        assertEquals(3,csv.lines().filter { it.isNotBlank() }.size)
    }
}
