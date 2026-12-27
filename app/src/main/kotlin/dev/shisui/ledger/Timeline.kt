package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate

@Composable fun TimelineDay(date:LocalDate,count:Int) {
    val n=nav
    Row(Modifier.fillMaxWidth().padding(horizontal=17.dp).padding(top=14.dp,bottom=5.dp),
        verticalAlignment=Alignment.CenterVertically) {
        val md="${date.monthValue}月${date.dayOfMonth}日"
        val relative=when(date){n.today->"今天";n.today.minusDays(1)->"昨天";else->""}
        if(relative.isNotEmpty()){
            Txt(relative,14,ink.text,FontWeight.Bold)
            Space(9)
        }
        val dayLabel=if(LocalDensity.current.fontScale>1.5f)md else "$md  ${date.weekday()}"
        Txt(dayLabel,13,ink.faint,FontWeight.Medium,modifier=Modifier.weight(1f),lines=2)
        Space(6);Txt("$count 笔",12,ink.faint)
    }
}

@Composable fun TimelineEntry(e:Entry,first:Boolean,last:Boolean,preview:Boolean=false,longPress:()->Unit) {
    val n=nav
    val b=book
    val haptic=LocalHapticFeedback.current
    val palette=ink
    val account=b.accountFor(e)
    val linked=b.evidence[e.id]?.isNotEmpty()==true
    val note=e.timelineNote
    val badge=when {
        e.kind==Kind.REFUND && !e.name.contains("退款") && note!="已抵扣支出" -> "退款"
        linked->"已合并"
        e.source==MANUAL && account!=MANUAL->"手记"
        else->""
    }
    val color=if(e.kind==Kind.REFUND)ink.teal else if(linked)ink.gold else ink.primary
    val interaction=if(preview)Modifier else Modifier.combinedClickable(
        onClickLabel="查看账目",onClick={n.detail(e)},onLongClickLabel="快捷操作",onLongClick={
            haptic.performHapticFeedback(HapticFeedbackType.LongPress);longPress()
        })
    BoxWithConstraints(Modifier.fillMaxWidth().then(interaction)) {
        val scale=LocalDensity.current.fontScale
        val axis=maxWidth.value/scale>=325f
        val pad=if(maxWidth<321.dp)12.dp else 16.dp
        val widthForTime=if(maxWidth<354.dp)41.dp else 47.dp
        val small=maxWidth<354.dp
        val amount=if(n.masked)"••••" else (if(e.kind==Kind.OUT)"−" else "+")+currency(e.amount)
        if((scale>1.5f && maxWidth.value/scale<245) || (amount.length>=13 && maxWidth.value/scale<294)) {
            Column(Modifier.fillMaxWidth().padding(horizontal=pad,vertical=10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    LedgerGlyph(e.category,35)
                    Space(9)
                    Txt(e.name,16,ink.text,FontWeight.Medium,modifier=Modifier.weight(1f),lines=2)
                }
                Gap(7)
                Txt(e.at.hm()+"  ·  "+note+"  ·  "+account,12,ink.faint,lines=2)
                Gap(5)
                AmountText(amount,18,ink.color(e.kind),minSize=11,tracking=-.28)
            }
            return@BoxWithConstraints
        }
        Row(Modifier.fillMaxWidth().heightIn(min=70.dp).drawBehind {
            if(axis) {
                val x=(pad+widthForTime).toPx()
                val y=size.height/2f
                if(!(first && last))drawLine(palette.line,Offset(x,if(first)y else 0f),
                    Offset(x,if(last)y else size.height),1.dp.toPx())
                drawCircle(palette.paper,3.5.dp.toPx(),Offset(x,y))
                drawCircle(palette.faint.copy(alpha=.68f),3.2.dp.toPx(),Offset(x,y),style=Stroke(1.1.dp.toPx()))
            }
        }.padding(horizontal=pad,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            if(axis){
                Box(Modifier.width(widthForTime).padding(end=7.dp),contentAlignment=Alignment.CenterStart) {
                    AmountText(e.at.hm(),12,ink.faint,weight=FontWeight.Medium,minSize=10)
                }
                Space(11)
            }
            LedgerGlyph(e.category,if(small)36 else 39)
            Space(if(small)9 else 11)
            Column(Modifier.weight(1f)) {
                Txt(e.name,16,ink.text,FontWeight.Medium,lines=if(scale>1.45)2 else 1)
                Gap(4)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Txt(if(axis)note else e.at.hm()+" · "+note,12,ink.faint,
                        modifier=Modifier.weight(1f,false),lines=if(scale>1.35)2 else 1)
                    if(badge.isNotEmpty() && !small && scale<1.2f) {
                        Space(5)
                        Box(Modifier.clip(RoundedCornerShape(5.dp)).background(color.copy(alpha=.105f))
                            .padding(horizontal=5.dp,vertical=1.dp)) {
                            Txt(badge,10,color,FontWeight.Medium)
                        }
                    }
                }
            }
            Space(7)
            val percent=when {amount.length>12->.48f;axis->.326f;else->.40f}
            Column(Modifier.widthIn(max=this@BoxWithConstraints.maxWidth*percent),horizontalAlignment=Alignment.End) {
                AmountText(amount,if(small)16 else 17,ink.color(e.kind),tracking=-.24,
                    minSize=(10/scale).toInt().coerceIn(6,10))
                Gap(4)
                Txt(if(account==MANUAL)"手动记账" else account,12,ink.faint)
            }
        }
    }
}

/** A consistent silhouette, with lighter enamel in the dark palettes. */
@Composable fun LedgerGlyph(category:String,size:Int=40) {
    val palette=ink
    val hue=if(palette.monochrome)palette.text else catColor(category)
    val light=lerp(palette.paper,hue,if(palette.dark).205f else .115f)
    val shade=lerp(palette.paper,hue,if(palette.dark).115f else .17f)
    val shape=RoundedCornerShape((size*.334).dp)
    Box(Modifier.size(size.dp).clip(shape).background(Brush.linearGradient(listOf(light,shade)))
        .border(.6.dp,hue.copy(alpha=if(palette.dark).145f else .065f),shape),
        contentAlignment=Alignment.Center) {
        Glyph(catIcon(category),(size*.54).toInt(),lerp(hue,palette.text,.11f))
    }
}
@Composable fun QuickActions(e:Entry,close:()->Unit) {
    val n=nav
    var del by remember {mutableStateOf(false)}
    if(del) {
        Confirm("移到回收站？","移除后不再计入收支，可从回收站恢复。","移除",true,{del=false}) {
            n.runTask {n.repo.trash(e.id,true);close();n.toast("已移到回收站")}
        }
    } else Sheet(e.name,close) {
        Txt(e.at.displayDate()+"  ·  "+e.source+"  ·  "+if(n.masked)"••••" else e.signed,14,ink.faint,lines=2)
        Gap(10)
        ActionRow(R.drawable.g_pencil_line,"编辑这笔账") { close();n.editor(e) }
        Hairline(48)
        ActionRow(R.drawable.g_copy,"再记一笔","沿用金额、分类和商户") {
            close()
            n.editor(d=n.today)
            n.draft?.let { draft->
                draft.kind.value=e.kind;draft.category.value=e.category;draft.digits.value=money(e.amount,false)
                draft.who.value=e.who; draft.source.value=if(e.automatic)MANUAL else e.source
                draft.account.value=(n.repo.state.value as? VaultState.Open)?.ledger?.accountFor(e).orEmpty()
                draft.resetAmount.value=true;draft.edited.value=true
            }
        }
        Hairline(48)
        ActionRow(R.drawable.g_trash_2,"移到回收站",fg=ink.red) {del=true}
    }
}

@Composable fun BillPage() {
    val n=nav;val b=book
    val filter=n.billFilter
    val query=n.billQuery
    var selected by remember { mutableStateOf<Entry?>(null) }
    val text=query.trim()
    val period=remember(b,n.accountFilter,n.month,n.dayMode,n.selectedDay) {
        b.accountEntries(n.accountFilter).within(if(n.dayMode)n.selectedDay else n.month.atDay(1),n.dayMode)
    }
    val rows=remember(period,filter,text) {
        if(filter==0 && text.isEmpty())period else period.filter { e->
            when(filter) { 1->e.kind!=Kind.IN;2->e.kind==Kind.IN;3->e.kind==Kind.REFUND;else->true } &&
                (text.isEmpty() || e.matches(text,b.accountFor(e)))
        }
    }
    val days=remember(rows){ rows.groupByDay() }
    Column(Modifier.fillMaxSize()) {
        Top(n.periodLabel()+"账单")
        Column(Modifier.padding(horizontal=16.dp)) {
            FindBar(query){n.billQuery=it}
            Segments(listOf("全部","净支出","收入","退款"),filter){n.billFilter=it}
            Gap(11)
            val t=remember(rows){rows.totals()}
            Txt(n.accountFilter.ifBlank{"我的账本"}+"  ·  ${t.count} 笔　净支出 ${n.yuan(t.expense)}　收入 ${n.yuan(t.received)}",
                12,ink.faint,lines=3)
            Gap(11)
        }
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp,0.dp,16.dp,25.dp)) {
            if(rows.isEmpty())item { EmptyState("没有符合条件的账目","试试其他关键词或收支类型") }
            days.forEach { (day,entries)->
                item(key=day.toString()) { TimelineDay(day,entries.size) }
                itemsIndexed(entries,key={_,e->e.id}){i,e->
                    val radius=17.dp
                    val t=if(i==0)radius else 0.dp
                    val u=if(i==entries.lastIndex)radius else 0.dp
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(t,t,u,u)).background(ink.paper)) {
                        TimelineEntry(e,i==0,i==entries.lastIndex) {selected=e}
                    }
                }
            }
        }
    }
    selected?.let { QuickActions(it) {selected=null} }
}
