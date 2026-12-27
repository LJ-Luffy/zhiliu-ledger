package dev.shisui.ledger

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

@Composable fun CalendarPage() {
    val n=nav
    val b=book
    val month=n.month
    val selected=n.selectedDay
    val entries=remember(b,n.accountFilter){ b.accountEntries(n.accountFilter) }
    val dayRows=remember(entries,selected){entries.within(selected,true)}
    var picker by remember{mutableStateOf(false)}
    var quick by remember{mutableStateOf<Entry?>(null)}
    val haptic=LocalHapticFeedback.current
    val first=YearMonth.of(1971,1)
    val last=YearMonth.from(n.today)
    fun change(m:YearMonth) {
        if(m in first..last && m!=n.month){
            n.setPeriod(m)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Top(if(n.accountFilter.isEmpty())"收支日历" else n.accountFilter+" · 日历",false) {
            if(selected!=n.today)TextButton(onClick={n.setDate(n.today)}) {
                Glyph(R.drawable.g_undo_2,16,ink.primary);Space(5)
                Txt("今天",14,ink.primary,FontWeight.Medium)
            }
        }
        LazyColumn(Modifier.fillMaxSize(),state=tabListState(Page.CALENDAR),contentPadding=PaddingValues(16.dp,5.dp,16.dp,22.dp)) {
            item("calendar") {
                BoxCard(padding=10) {
                    PeriodSelector("${month.year}年${month.monthValue}月",month>first,month<last,
                        previous={change(month.minusMonths(1))},next={change(month.plusMonths(1))}){picker=true}
                    Row(Modifier.fillMaxWidth()) {
                        "一二三四五六日".forEach {FitLabel(it.toString(),13,Modifier.weight(1f),ink.faint)}
                    }
                    Gap(8)
                    Box(Modifier.fillMaxWidth().pointerInput(month) {
                        var dx=0f
                        detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={
                            if(abs(dx)>45.dp.toPx())change(month.plusMonths(if(dx>0)-1L else 1L))
                        }) { change,shift->change.consume();dx+=shift }
                    }) {
                        AnimatedContent(month,transitionSpec={
                            val sign=if(targetState>initialState)1 else -1
                            (slideInHorizontally(tween(205)){sign*it/4}+fadeIn(tween(165,40))) togetherWith
                                (slideOutHorizontally(tween(150)){-sign*it/4}+fadeOut(tween(120)))
                        },label="切换月份"){m->MonthGrid(m,entries)}
                    }
                    Gap(11)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,
                        verticalAlignment=Alignment.CenterVertically) {
                        ColorKey("净支出",ink.expense);Space(19);ColorKey("收入",ink.gain)
                    }
                    Gap(8)
                }
                Gap(14)
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(horizontal=3.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Heading(selected.heading(n.today)+" · "+selected.weekday(),17,Modifier.weight(1f),lines=2)
                    TextButton(onClick={n.editor(d=selected)},contentPadding=PaddingValues(horizontal=3.dp)) {
                        Glyph(R.drawable.g_plus,16,ink.primary);Space(3)
                        Txt("补记",14,ink.primary,FontWeight.Medium)
                    }
                }
                if(dayRows.isEmpty())BoxCard { EmptyState("当天没有收支","",R.drawable.g_calendar_days,true) }
                else {
                    val sum=remember(dayRows){dayRows.totals()}
                    Txt("净支出 ${n.yuan(sum.expense)}　收入 ${n.yuan(sum.received)}",13,ink.faint,
                        modifier=Modifier.padding(start=3.dp),lines=3)
                    Gap(12)
                }
            }
            itemsIndexed(dayRows,key={_,e->e.id}){i,e->
                val t=if(i==0)19.dp else 0.dp
                val u=if(i==dayRows.lastIndex)19.dp else 0.dp
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(t,t,u,u)).background(ink.paper)) {
                    TimelineEntry(e,i==0,i==dayRows.lastIndex){quick=e}
                }
            }
        }
    }
    quick?.let {QuickActions(it){quick=null}}
    if(picker)MonthPicker(month,{picker=false}){change(it);picker=false}
}

@Composable private fun MonthGrid(month:YearMonth,entries:List<Entry>) {
    val n=nav
    val sums=remember(month,entries){entries.within(month.atDay(1),false).groupBy{it.day}.mapValues{it.value.totals()}}
    val haptic=LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val dots=n.masked || maxWidth.value/LocalDensity.current.fontScale<279f
        val height=if(dots)50.dp else 59.dp
        val daySize=if(maxWidth.value/LocalDensity.current.fontScale<177f)12 else 15
        Column {
            val offset=month.atDay(1).dayOfWeek.value-1
            repeat((offset+month.lengthOfMonth()+6)/7) { r->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { i->
                        val day=r*7+i-offset+1
                        if(day !in 1..month.lengthOfMonth())Spacer(Modifier.weight(1f))
                        else {
                            val date=month.atDay(day)
                            val sum=sums[date]
                            val active=date==n.selectedDay
                            val enabled=date<=n.today
                            val desc=buildString {
                                append(date.toString())
                                if(sum!=null){
                                    append("，${sum.count}笔")
                                    if(!n.masked)append("，净支出${n.yuan(sum.expense)}，收入${n.yuan(sum.received)}")
                                }
                            }
                            val tile=RoundedCornerShape(14.dp)
                            Column(Modifier.weight(1f).padding(1.dp).clip(tile)
                                .background(if(active)ink.primary else if(date==n.today)ink.soft else Color.Transparent)
                                .selectable(active,enabled=enabled){
                                    if(!active){
                                        n.selectedDay=date
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }.semantics(mergeDescendants=true){contentDescription=desc}
                                .heightIn(min=height).padding(horizontal=1.dp,vertical=5.dp),
                                horizontalAlignment=Alignment.CenterHorizontally) {
                                AmountText(day.toString(),daySize,when{
                                    active->ink.onPrimary
                                    !enabled->ink.faint.copy(alpha=.46f)
                                    else->ink.text
                                },weight=if(active || date==n.today)FontWeight.Bold else FontWeight.Medium)
                                Gap(if(dots)6 else 3)
                                if(sum!=null){
                                    if(dots){
                                        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                            if(sum.paid!=0L || sum.refunds!=0L)Box(Modifier.size(5.dp).clip(CircleShape)
                                                .background(if(active)ink.onPrimary else ink.expense))
                                            if(sum.received!=0L)Box(Modifier.size(5.dp).clip(CircleShape)
                                                .background(if(active)ink.onPrimary else ink.gain))
                                        }
                                    } else {
                                        if(sum.expense!=0L) AmountText(shortMoney(sum.expense),10,
                                            if(active)ink.onPrimary else ink.expense,weight=FontWeight.SemiBold,minSize=7)
                                        if(sum.received>0L) AmountText(shortMoney(sum.received),10,
                                            if(active)ink.onPrimary else ink.gain,weight=FontWeight.SemiBold,minSize=7)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
