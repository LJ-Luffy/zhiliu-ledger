package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class AmountDraftTest {
    private fun type(vararg keys: String) = keys.fold(AmountDraft("")) { state, key -> state.press(key)!! }
    @Test fun inputAndDisplayDoNotInventDecimals() {
        assertEquals("0.", type(".").text)
        assertEquals("0.07",type(".", "0", ".", "7").text)
        assertEquals("1.09",type("0","0","1",".","0","9").text)
        assertNull(type("1",".","2","3").press("4"))
        assertNull(AmountDraft("123456789").press("0"))
        assertEquals(1L,cents(type("0",".","0","1").text))
        assertEquals("0.",type(".","7","退格").text)
    }
    @Test fun aClearedValueCanBeBroughtBackOnlyUntilNewInput() {
        val cleared = type("8",".","清空")
        assertEquals("", cleared.text)
        assertEquals("8.", cleared.press("撤回")!!.text)
        assertNull(cleared.press("1")!!.cleared)
        assertEquals("1", cleared.press("1")!!.press("撤回")!!.text)
        assertEquals(AmountDraft(""), type("清空"))
    }
    @Test fun replacingPrefilledAmountLeavesDeletionPredictable() {
        val editing = AmountDraft("12.30", replace = true)
        assertEquals("9", editing.press("9")!!.text)
        assertEquals("12.3", editing.press("退格")!!.text)
        assertEquals("12.30", editing.press("清空")!!.press("撤回")!!.text)
        assertEquals("0.", editing.press(".")!!.text)
    }
}
