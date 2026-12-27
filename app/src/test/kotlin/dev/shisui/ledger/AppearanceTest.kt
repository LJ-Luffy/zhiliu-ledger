package dev.shisui.ledger

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    private fun luminance(c:Color):Double {
        fun linear(value:Float):Double=if(value<=.04045f) value/12.92 else ((value+.055)/1.055).pow(2.4)
        return .2126*linear(c.red)+.7152*linear(c.green)+.0722*linear(c.blue)
    }
    private fun check(f:Folio,role:String,fg:Color,bg:Color,min:Double=4.5) {
        val a=luminance(fg)
        val b=luminance(bg)
        val ratio=(maxOf(a,b)+.05)/(minOf(a,b)+.05)
        assertTrue("${f.title} $role $ratio", ratio>=min)
    }
    @Test fun storedPreferencesRemainStable() {
        for(dark in listOf(false,true)){
            assertEquals(if(dark)Folio.TIDE else Folio.CLOUD,Folio.resolve(0,dark))
            assertEquals(Folio.CLOUD,Folio.resolve(1,dark))
            assertEquals(Folio.TIDE,Folio.resolve(2,dark))
            assertEquals(Folio.resolve(0,dark),Folio.resolve(Int.MAX_VALUE,dark))
            Folio.entries.forEach { assertEquals(it,Folio.resolve(it.id,dark)) }
        }
        assertEquals(Folio.entries.size,Folio.entries.map{it.title}.distinct().size)
        assertEquals(Folio.entries.size,Folio.entries.map{it.illustration}.distinct().size)
        assertEquals(Folio.entries.count {it.dark},Folio.entries.count {!it.dark})
    }
    @Test fun readableForegroundsOnEveryPalette() {
        for(f in Folio.entries)with(Ink(f)) {
            check(f,"amount",title,art,7.0)
            check(f,"label",caption,art)
            check(f,"primary button",onPrimary,primary)
            check(f,"selected",primary,soft)
            check(f,"keyboard",text,pale)
            for(bg in listOf(paper,background)) {
                check(f,"heading",text,bg,7.0)
                check(f,"hint",faint,bg)
                check(f,"action",primary,bg)
                check(f,"budget",gold,bg)
                for(kind in Kind.entries)check(f,kind.label,color(kind),bg)
            }
        }
    }
}
