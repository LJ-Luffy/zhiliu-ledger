package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

@Composable fun LargeAmount(value:Long,tint:Color=ink.text,illustrated:Boolean=false,showPlus:Boolean=false) {
    val n=nav
    val digits=if(n.masked)"••••••" else money(abs(value))
    val number=digits.substringBefore('.')
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale=LocalDensity.current.fontScale
        val s=when { maxWidth<270.dp->38;maxWidth<315.dp->44;else->49 }
        val display=remember(digits,value<0,showPlus) {
            buildAnnotatedString {
                withStyle(SpanStyle(fontSize=.43.em,letterSpacing=0.em)) {
                    append(when{n.masked->"¥ ";value<0->"−¥ ";showPlus->"+¥ ";else->"¥ "})
                }
                withStyle(SpanStyle(fontSize=1.em,letterSpacing=(-.038).em)) {append(number)}
                if(!n.masked)withStyle(SpanStyle(fontSize=.60.em,letterSpacing=(-.022).em)) {
                    append("."+digits.substringAfter('.'))
                }
            }
        }
        val min=minOf(12f,14f/fontScale)
        val portion=if(illustrated && digits.length<=9).647f else 1f
        BasicText(display,Modifier.fillMaxWidth(portion).clearAndSetSemantics { contentDescription=if(n.masked)"金额已隐藏" else currency(value) },
            style=TextStyle(color=tint,fontFamily=figures,fontWeight=FontWeight(650),fontSize=s.sp),
            maxLines=1,softWrap=false,autoSize=TextAutoSize.StepBased(min.sp,s.sp,0.5.sp))
    }
}

@Composable fun SummaryCell(label:String,value:Long,modifier:Modifier,color:Color=ink.text,
                            caption:Color=ink.faint,click:(()->Unit)?=null) {
    val n=nav
    val min=with(LocalDensity.current){ (11/fontScale).toInt().coerceIn(6,11) }
    Column(modifier.clip(RoundedCornerShape(8.dp)).then(if(click!=null)Modifier.clickable(onClick=click) else Modifier)
        .heightIn(min=50.dp),verticalArrangement=Arrangement.Center) {
        Txt(label,13,caption,FontWeight.Medium)
        Gap(4)
        AmountText(n.yuan(value),19,color,Modifier.fillMaxWidth(),FontWeight.SemiBold,minSize=min,tracking=-.48)
    }
}

@Composable fun SummaryCard(totals:Totals,label:String,preview:Boolean=false) {
    val n=nav
    val palette=ink
    val longest=maxOf(money(totals.received).length,money(totals.net).length)
    val extended=!n.masked && (money(totals.expense).length>9 || longest>13)
    val caption=label+if(totals.refunds>0L)"净支出" else "支出"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val pad=if(maxWidth<326.dp)17.dp else 22.dp
        val sizeFactor=(maxWidth.value-310f).coerceIn(0f,120f)
        val h=(50+sizeFactor*.12f).dp
        val stacked=!n.masked && (longest>15 || longest>=12 && (maxWidth<317.dp || LocalDensity.current.fontScale>1.35f))
        Cover(Modifier.fillMaxWidth(),extended) {
            Column(Modifier.fillMaxWidth().padding(horizontal=pad).padding(top=10.dp,bottom=18.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                    Txt(caption,15,palette.caption,FontWeight.Medium,modifier=Modifier.weight(1f,false),lines=2)
                    if(!preview)RoundAction(if(n.masked)R.drawable.g_eye_off else R.drawable.g_eye,
                        if(n.masked)"显示金额" else "隐藏金额",palette.caption,size=19) {n.toggleMask()}
                }
                Box(Modifier.fillMaxWidth().heightIn(min=h).clip(RoundedCornerShape(10.dp))
                    .then(if(!preview)Modifier.clickable(onClickLabel="查看支出"){n.bills(1)} else Modifier),
                    contentAlignment=Alignment.CenterStart) {
                    LargeAmount(totals.expense,palette.title,true)
                }
                Spacer(Modifier.height((21+sizeFactor*.18f).dp))
                if(stacked) {
                    listOf("收入" to totals.received,"结余" to totals.net).forEachIndexed {i,(title,value)->
                        val click=if(!preview)Modifier.clickable{n.bills(if(i==0)2 else 0)} else Modifier
                        Row(Modifier.fillMaxWidth().heightIn(min=46.dp).clip(RoundedCornerShape(10.dp)).then(click),
                            verticalAlignment=Alignment.CenterVertically) {
                            Txt(title,13,palette.caption,FontWeight.Medium)
                            Space(9)
                            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
                                AmountText(n.yuan(value),18,if(value<0 && palette.dark)palette.gold else palette.title)
                            }
                        }
                    }
                } else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    SummaryCell("收入",totals.received,Modifier.weight(1f),palette.title,palette.caption,
                        if(preview)null else ({n.bills(2)}))
                    Space(7)
                    Box(Modifier.width(.7.dp).height(35.dp).background(palette.caption.copy(alpha=.26f)))
                    Space(17)
                    SummaryCell("结余",totals.net,Modifier.weight(1f),
                        if(totals.net<0 && palette.dark)palette.gold else palette.title,palette.caption,
                        if(preview)null else ({n.bills()}))
                }
            }
        }
    }
}

internal fun List<Entry>.within(date:LocalDate,daily:Boolean):List<Entry> {
    val start=if(daily)date else date.withDayOfMonth(1)
    val end=if(daily)start.plusDays(1) else start.plusMonths(1)
    val range=(start..end.minusDays(1)).timestamps()
    return filter {it.at in range}
}

/** Native paging supplies velocity, edge resistance and cancellation on vertical drags.
 * Only the settled page changes the ledger filter. A canceled swipe must leave it alone. */
@Composable fun PeriodPages(entries:List<Entry>,totals:Totals,margin:Dp) {
    val n=nav
    val date=n.selectedDay
    val month=n.month
    val daily=n.dayMode
    val today=n.today
    val start=LocalDate.of(1971,1,1)
    val unit=if(daily)ChronoUnit.DAYS else ChronoUnit.MONTHS
    val position=unit.between(start,if(daily)date else month.atDay(1)).toInt()
    val last=unit.between(start,today).toInt()
    val pager=remember(position,daily,last) {PagerState(position.coerceIn(0,last)){last+1}}
    val haptic=LocalHapticFeedback.current
    LaunchedEffect(pager) {
        snapshotFlow {pager.settledPage}.collect { index->
            if(index!=position) {
                val target=start.plus(index.toLong(),unit)
                if(daily)n.setDate(target) else n.setPeriod(YearMonth.from(target))
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }
    HorizontalPager(pager,Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=margin),
        pageSpacing=margin*2,verticalAlignment=Alignment.Top) { index->
        val target=start.plus(index.toLong(),unit)
        val sum=if(index==position)totals else remember(entries,daily,target){entries.within(target,daily).totals()}
        val label=when {
            daily->target.heading(today)
            index==last->"本月"
            target.year==today.year->"${target.monthValue}月"
            else->"${target.year}年${target.monthValue}月"
        }
        SummaryCard(sum,label)
    }
}
