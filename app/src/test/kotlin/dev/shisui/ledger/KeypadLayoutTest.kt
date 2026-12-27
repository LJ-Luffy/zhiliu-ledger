package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class KeypadLayoutTest {
    @Test fun shortScreensKeepRoomForTheForm() {
        for(height in 418..910) {
            val layout=KeypadLayout(height.toFloat(),1f,false)
            assertTrue(layout.keyDp>=48f)
            assertTrue(height-layout.padDp>=180f)
            assertEquals(24f+layout.keyDp*4+layout.gapDp*3,layout.padDp,.001f)
        }
    }

    @Test fun showASecondRowWhenTheUserCanReachIt() {
        val small=KeypadLayout(470f,2f,false)
        val medium=KeypadLayout(626f,1.3f,false)
        val tall=KeypadLayout(790f,1f,false)
        assertTrue(small.singleRow && small.compact)
        assertTrue(!medium.singleRow && medium.compact)
        assertTrue(!tall.singleRow && !tall.compact)
    }

    @Test fun sidewaysPadFitsWithoutConsumingTheHeightOfTheForm() {
        for(height in 190..449) {
            val layout=KeypadLayout(height.toFloat(),1f,true)
            assertTrue(layout.padDp<=height)
        }
        assertTrue(KeypadLayout(290f,1.2f,true).singleRow)
        assertFalse(KeypadLayout(365f,1.2f,true).singleRow)
    }
}
