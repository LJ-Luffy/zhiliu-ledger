package dev.shisui.ledger

import java.time.LocalDate

/** Temporary range state. The report is updated only after explicit confirmation. */
data class DaySelection(val first:LocalDate,val last:LocalDate,val choosingEnd:Boolean=false) {
    init { require(last>=first) }
    val focus get()=if(choosingEnd) last else first
    val length get()=last.toEpochDay()-first.toEpochDay()+1
    fun select(day:LocalDate):DaySelection = when {
        !choosingEnd -> DaySelection(day,maxOf(day,last),true)
        day<first -> DaySelection(day,day,true)
        else -> DaySelection(first,day,false)
    }
}
