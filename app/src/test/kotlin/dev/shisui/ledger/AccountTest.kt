package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class AccountTest {
    private val wx=Entry(kind=Kind.OUT,amount=3800,category="餐饮",source=WECHAT,event=digest("wallet"))
    private val card=wx.copy(id=java.util.UUID.randomUUID().toString(),source=CMB,event=digest("bank"),via=WECHAT)
    @Test fun oneBillOneBalance() {
        for(pair in listOf(wx to card,card to wx)) {
            val linked=Ledger().record(pair.first).ledger.record(pair.second).ledger
            assertEquals(1,linked.balances.size)
            assertEquals(CMB,linked.balances.single().name)
            assertEquals(-3800L,linked.balance)
            val cash=linked.change(linked.posted.first().copy(account="零钱包"))
            assertEquals("零钱包",cash.balances.single().name)
            val trash=cash.change(cash.posted.first().copy(deleted=now()))
            assertEquals(0L,trash.balance)
        }
    }
    @Test fun oldFormatAndNewAccounts() {
        val plain=Ledger(listOf(wx)).checkValid()
        assertEquals(plain,Codec.decode(Codec.encode(plain)))
        val next=plain.change(wx.copy(account="钱包")).copy(profile=Profile(opening=mapOf("钱包" to 28341, "信用卡" to -20000)))
        val restored=Codec.decode(Codec.encode(next))
        assertEquals(next,restored)
        assertEquals(4541L,restored.balance)
        assertEquals(-3800L,restored.posted.totals().net)
        val existing=Ledger(profile=Profile(opening=mapOf("钱包" to 2000)))
        val merged=existing.planMerge(restored).result
        assertEquals(-21800L,merged.balance)
        assertEquals(merged,merged.planMerge(restored).result)
        assertThrows(IllegalArgumentException::class.java) { Profile(opening=mapOf("  " to 1L)).checkValid() }
    }
}
