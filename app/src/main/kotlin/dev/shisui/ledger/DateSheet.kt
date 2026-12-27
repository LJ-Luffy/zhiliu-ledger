package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch
import kotlin.math.abs

sealed interface PickerRequest
class DatePicker(val date:LocalDate,val period:Int,val select:(LocalDate)->Unit):PickerRequest
class RangePicker(val a:LocalDate,val b:LocalDate,val end:Boolean,val select:(LocalDate,LocalDate)->Unit):PickerRequest
class ClockPicker(val value:LocalTime,val evening:Boolean,val select:(LocalTime)->Unit):PickerRequest

fun pickDate(c:MainActivity,date:LocalDate,period:Int=0,select:(LocalDate)->Unit) {
    c.picker=DatePicker(date,period,select)
}
fun pickTime(c:MainActivity,time:LocalTime,evening:Boolean=false,select:(LocalTime)->Unit) {
    c.picker=ClockPicker(time,evening,select)
}
@Composable fun PickerSheet(request:PickerRequest,close:()->Unit) {
    val today=nav.today
    when(request) {
        is ClockPicker -> ClockSheet(request,close)
        is RangePicker -> CalendarSheet(DaySelection(request.a,request.b,request.end),true,false,close){ days->
            request.select(days.first,days.last)
        }
        is DatePicker -> {
            val date=request.date.coerceIn(LocalDate.of(1971,1,1),today)
            fun finish(day:LocalDate) { close();request.select(day.coerceAtMost(today)) }
            when(request.period) {
                3 -> Sheet("选择年份",close) {
                    MonthGrid(YearMonth.from(date),true) { finish(it.atDay(1)) }
                    Gap(14);Secondary("回到今年"){ finish(today) }
                }
                2 -> MonthPicker(YearMonth.from(date),close) { finish(it.atDay(1)) }
                else->CalendarSheet(DaySelection(date,date),false,request.period==1,close){request.select(it.first)}
            }
        }
    }
}

private val firstMonth=YearMonth.of(1971,1)
private fun pageOf(m:YearMonth)=ChronoUnit.MONTHS.between(firstMonth,m).toInt()

@Composable private fun CalendarSheet(initial:DaySelection,range:Boolean,week:Boolean,close:()->Unit,done:(DaySelection)->Unit) {
    val today=nav.today
    var days by remember { mutableStateOf(initial) }
    val last=pageOf(YearMonth.from(today))
    val pager=rememberPagerState(initialPage=pageOf(YearMonth.from(initial.focus)).coerceIn(0,last)) { last+1 }
    val month=firstMonth.plusMonths(pager.currentPage.toLong())
    val scope=rememberCoroutineScope()
    var months by remember { mutableStateOf(false) }
    fun go(m:YearMonth) {
        months=false
        val index=pageOf(m).coerceIn(0,last)
        scope.launch {
            if(abs(index-pager.currentPage)<=1)pager.animateScrollToPage(index)
            else pager.scrollToPage(index)
        }
    }
    val selected=if(week) timeWindow(1,days.first) else days.first..days.last
    val title=when { range->"选择日期范围"; week->"选择一周"; else->"选择日期" }
    val large=LocalDensity.current.fontScale>1.35f
    Sheet(title,close,footer={
        if(!months) {
            Hairline(); Gap(11)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                TextButton(close) { Txt("取消",15,ink.faint) }
                TextButton(onClick={
                    days=if(range)days.select(today) else DaySelection(today,today)
                    go(YearMonth.from(today))
                }) { Txt(if(week)"本周" else "今天",15,ink.primary) }
                Space(6)
                Primary(if(range && !large)"确定 · 共 ${days.length} 天" else "确定",Modifier.weight(1f)) { close(); done(days) }
            }
        }
    }) {
        if(range) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                listOf(days.first,days.last).forEachIndexed { i,value->
                    val active=days.choosingEnd==(i==1)
                    val shape=RoundedCornerShape(14.dp)
                    Column(Modifier.weight(1f).clip(shape).background(if(active)ink.soft else ink.pale)
                        .border(1.dp,if(active)ink.primary else Color.Transparent,shape)
                        .clickable { days=days.copy(choosingEnd=i==1); go(YearMonth.from(value)) }
                        .padding(horizontal=13.dp,vertical=9.dp)) {
                        Txt(if(i==0)"开始日期" else "结束日期",12,if(active)ink.primary else ink.faint)
                        Gap(1)
                        AmountText(value.toString(),16,ink.text,Modifier.fillMaxWidth())
                    }
                }
            }
            if(large) { Gap(4); Txt("已选 ${days.length} 天",13,ink.faint) }
            Gap(9)
        } else if(week) {
            Txt("${selected.start}  至  ${minOf(selected.endInclusive,today)}",15,ink.primary,FontWeight.Medium,lines=2)
        }
        if(months) {
            MonthGrid(month,false,::go)
            Gap(10)
            Secondary("返回日历") { months=false }
        } else {
            PeriodBar("${month.year} 年 ${month.monthValue} 月",month>firstMonth,pager.currentPage<last,
                {go(month.minusMonths(1))},{go(month.plusMonths(1))}) {months=true}
            Row(Modifier.fillMaxWidth().padding(vertical=7.dp)) {
                "一二三四五六日".forEach { Txt(it.toString(),12,ink.faint,modifier=Modifier.weight(1f),center=true) }
            }
            HorizontalPager(pager,Modifier.fillMaxWidth()) { page->
                DayGrid(firstMonth.plusMonths(page.toLong()),selected,today) { day->
                    days=if(range) days.select(day) else DaySelection(day,day)
                }
            }
        }
    }
}
@Composable private fun DayGrid(month:YearMonth,selected:ClosedRange<LocalDate>,today:LocalDate,pick:(LocalDate)->Unit) {
    val first=month.atDay(1)
    val offset=first.dayOfWeek.value-1
    Column(Modifier.fillMaxWidth()) {
        repeat(6) { r ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { c->
                    val index=r*7+c-offset+1
                    if(index !in 1..month.lengthOfMonth()) {
                        Spacer(Modifier.weight(1f).height(43.dp))
                    } else {
                        val day=month.atDay(index)
                        val enabled=day<=today
                        val on=day in selected && enabled
                        val left=day==selected.start
                        val right=day==minOf(today,selected.endInclusive)
                        val edge=on && (left || right)
                        val mark=when { edge->ink.onPrimary;!enabled->ink.faint.copy(alpha=0.32f)
                            day==today->ink.primary;else->ink.text }
                        Box(Modifier.weight(1f).height(43.dp).semantics(mergeDescendants=true) {
                            contentDescription="${day.year}年${day.monthValue}月${day.dayOfMonth}日 ${day.weekday()}"
                            this.selected=on
                        }.clickable(enabled=enabled){pick(day)},contentAlignment=Alignment.Center) {
                            if(on && (!left || !right)) {
                                Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(
                                    topStart=if(left)18.dp else if(c==0 || index==1)8.dp else 0.dp,
                                    bottomStart=if(left)18.dp else if(c==0 || index==1)8.dp else 0.dp,
                                    topEnd=if(right)18.dp else if(c==6 || index==month.lengthOfMonth())8.dp else 0.dp,
                                    bottomEnd=if(right)18.dp else if(c==6 || index==month.lengthOfMonth())8.dp else 0.dp)).background(ink.soft))
                            }
                            Box(Modifier.size(36.dp).clip(CircleShape).background(if(edge)ink.primary else Color.Transparent)
                                .then(if(day==today && !edge)Modifier.border(1.dp,ink.primary,CircleShape) else Modifier),
                                contentAlignment=Alignment.Center) {
                                AmountText(index.toString(),if(LocalDensity.current.fontScale>1.5f)12 else 15,mark,
                                    Modifier.padding(horizontal=3.dp),weight=if(edge)FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun PeriodBar(title:String,canGoBack:Boolean,canAdvance:Boolean,previous:()->Unit,next:()->Unit,expand:(()->Unit)?=null) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        RoundAction(R.drawable.g_chevron_left,"上一个",if(canGoBack)ink.text else ink.line,enabled=canGoBack,click=previous)
        Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
            .then(if(expand==null)Modifier else Modifier.clickable(onClick=expand))
            .heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            FitLabel(title,17,Modifier.weight(1f,false),weight=FontWeight.Bold)
            if(expand!=null){Space(6);Glyph(R.drawable.g_chevron_down,16,ink.primary)}
        }
        RoundAction(R.drawable.g_chevron_right,"下一个",if(canAdvance)ink.text else ink.line,enabled=canAdvance,click=next)
    }
}

@Composable fun MonthPicker(month:YearMonth,close:()->Unit,choose:(YearMonth)->Unit) {
    Sheet("选择月份",close) {
        MonthGrid(month,false,choose)
        Gap(12)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Secondary("取消",Modifier.weight(1f),click=close)
            Primary("回到本月",Modifier.weight(1f)){choose(YearMonth.now())}
        }
    }
}

@Composable private fun MonthGrid(value:YearMonth,yearsOnly:Boolean,choose:(YearMonth)->Unit) {
    val last=YearMonth.from(nav.today)
    var years by remember { mutableStateOf(yearsOnly) }
    var year by remember { mutableIntStateOf(value.year) }
    var start by remember { mutableIntStateOf(maxOf(1971, minOf(value.year-5,last.year-11))) }
    if(years) PeriodBar("$start – ${start+11}",start>1971,start+11<last.year,
        { start=maxOf(start-12,1971) },{ start=minOf(start+12,last.year-11) })
    else PeriodBar("$year 年",year>1971,year<last.year,{ year-- },{ year++ }) {
        start=maxOf(1971,minOf(year-5,last.year-11))
        years=true
    }
    Gap(6)
    repeat(4) { r->
        Row(Modifier.fillMaxWidth()) {
            repeat(3) { col->
                val i=r*3+col
                val m=if(years)YearMonth.of(start+i,1) else YearMonth.of(year,i+1)
                val active=if(years) m.year==value.year else m==value
                val available=m in firstMonth..last
                Box(Modifier.weight(1f).padding(3.dp).clip(RoundedCornerShape(14.dp))
                    .background(if(active)ink.soft else ink.pale.copy(alpha=0.48f))
                    .clickable(enabled=available) {
                        if(years && !yearsOnly) { year=m.year;years=false } else choose(m)
                    }.heightIn(min=52.dp),contentAlignment=Alignment.Center) {
                    Txt(if(years)"${m.year}" else "${m.monthValue} 月",16,when {
                        !available->ink.faint.copy(alpha=0.27f); active->ink.primary;else->ink.text
                    },if(active)FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable private fun ClockSheet(clock:ClockPicker,close:()->Unit) {
    val hours=rememberLazyListState(initialFirstVisibleItemIndex=clock.value.hour)
    val minutes=rememberLazyListState(initialFirstVisibleItemIndex=clock.value.minute)
    val scope=rememberCoroutineScope()
    fun set(time:LocalTime) {
        scope.launch { hours.scrollToItem(time.hour) }
        scope.launch { minutes.scrollToItem(time.minute) }
    }
    Sheet(if(clock.evening)"晚报时间" else "记账时间",close) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ink.background.copy(alpha=0.46f)),
            contentAlignment=Alignment.Center) {
            Box(Modifier.fillMaxWidth().padding(horizontal=12.dp).height(46.dp).clip(RoundedCornerShape(13.dp)).background(ink.soft))
            Row(Modifier.fillMaxWidth(0.86f),verticalAlignment=Alignment.CenterVertically) {
                ClockColumn(hours,24,"时",Modifier.weight(1f))
                Txt(":",24,ink.primary,FontWeight.Bold)
                ClockColumn(minutes,60,"分",Modifier.weight(1f))
            }
        }
        Gap(13)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
            if(clock.evening) {
                listOf(20*60,21*60+30,23*60).forEach { total->
                    Pill(timeLabel(total),total==hours.firstVisibleItemIndex*60+minutes.firstVisibleItemIndex) {
                        set(LocalTime.ofSecondOfDay(total*60L))
                    }
                    Space(6)
                }
            } else TextButton(onClick={ set(LocalTime.now()) }) {Txt("回到当前时间",14,ink.primary)}
        }
        Gap(11)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Secondary("取消",Modifier.weight(1f),click=close)
            Primary("确定",Modifier.weight(1f),enabled=!hours.isScrollInProgress && !minutes.isScrollInProgress) {
                close();clock.select(LocalTime.of(hours.firstVisibleItemIndex,minutes.firstVisibleItemIndex))
            }
        }
    }
}

@Composable private fun ClockColumn(state:LazyListState,count:Int,unit:String,modifier:Modifier) {
    val scope=rememberCoroutineScope()
    val current by remember(state) { derivedStateOf {
        state.layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset) }?.index ?: state.firstVisibleItemIndex
    } }
    LazyColumn(modifier.height(230.dp).semantics { contentDescription=if(unit=="时")"小时" else "分钟" },
        state=state,contentPadding=PaddingValues(vertical=92.dp),flingBehavior=rememberSnapFlingBehavior(state)) {
        items(count) { i->
            val off=abs(i-current)
            Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(13.dp))
                .clickable { scope.launch {state.animateScrollToItem(i)} },
                contentAlignment=Alignment.Center) {
                Txt(i.toString().padStart(2,'0'),if(off==0)25 else 20,when(off){
                    0->ink.primary; 1->ink.faint;else->ink.faint.copy(alpha=0.50f)
                },if(off==0)FontWeight.Bold else FontWeight.Medium,modifier=Modifier.semantics {
                    contentDescription="$i$unit";selected=off==0
                })
            }
        }
    }
}
