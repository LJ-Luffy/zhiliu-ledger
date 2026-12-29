package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate

fun catIcon(cat: String) = when (cat) {
    "餐饮" -> R.drawable.g_utensils
    "购物" -> R.drawable.g_shopping_bag
    "交通" -> R.drawable.g_bus_front
    "日用" -> R.drawable.g_milk
    "住房" -> R.drawable.g_house
    "娱乐" -> R.drawable.g_music
    "医疗" -> R.drawable.g_pill
    "通讯" -> R.drawable.g_smartphone
    "学习" -> R.drawable.g_book
    "旅行" -> R.drawable.g_plane
    "转账" -> R.drawable.g_arrow_right_left
    "红包" -> R.drawable.g_gift
    "人情" -> R.drawable.g_heart
    "宠物" -> R.drawable.g_paw_print
    "工资" -> R.drawable.g_briefcase_business
    "奖金" -> R.drawable.g_medal
    "副业" -> R.drawable.g_laptop
    "理财" -> R.drawable.g_trending_up
    "其他" -> R.drawable.g_ellipsis
    else -> R.drawable.g_tag
}
@Composable fun catColor(cat: String): Color {
    val group=when(cat) {
        "餐饮","奖金"->1
        "交通","通讯","旅行"->2
        "红包","人情","医疗"->3
        "娱乐","宠物","副业"->4
        "日用","理财","转账"->5
        "住房","其他"->6
        "购物"->7
        else->0
    }
    return ink.chart[group]
}
fun LazyListScope.entryGroups(days: Map<LocalDate,List<Entry>>,today: LocalDate,review: Boolean=false) {
    days.forEach { (day,lines)->
        item(key="header:$day") {
            val n=nav
            val t=remember(lines) { lines.totals() }
            Row(Modifier.fillMaxWidth().padding(top=9.dp,start=2.dp,end=2.dp,bottom=8.dp),
                verticalAlignment=Alignment.CenterVertically) {
                val big=LocalDensity.current.fontScale>1.24f
                val largeAmount=money(t.received).length+money(t.expense).length>17
                Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) {
                    Txt(day.heading(today),14,ink.text,FontWeight.Medium,Modifier.weight(1f,false),lines=2)
                    if(!big){Space(6);Txt(day.weekday(),12,ink.faint)}
                }
                Space(7)
                if(!review && !n.masked && !big && !largeAmount) {
                    if(t.received>0L) Txt("收 "+money(t.received),12,ink.gain)
                    if(t.paid>0L || t.refunds>0L) {
                        Space(9)
                        Txt(when {
                            t.expense < 0L -> "净退款 " + money(-t.expense)
                            t.refunds > 0L -> "净支出 " + money(t.expense)
                            else -> "支 " + money(t.expense)
                        },12,if(t.expense<0L)ink.teal else ink.faint)
                    }
                } else Txt("${lines.size} 笔",12,ink.faint)
            }
        }
        itemsIndexed(lines,key={ _,e->e.id }) { index,e->
            val top=if(index==0)19.dp else 0.dp
            val bottom=if(index==lines.lastIndex)19.dp else 0.dp
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top,top,bottom,bottom)).background(ink.paper)) {
                if(review) {
                    EntryRow(e)
                    if(index<lines.lastIndex)Hairline(65)
                } else {
                    var actions by remember{mutableStateOf(false)}
                    TimelineEntry(e,index==0,index==lines.lastIndex){actions=true}
                    if(actions)QuickActions(e){actions=false}
                }
            }
            if (index==lines.lastIndex) Gap(10)
        }
    }
}
@Composable fun EntryRow(e: Entry,click: (() -> Unit)?=null) {
    val n=nav
    val b=book
    Row(Modifier.fillMaxWidth().clickable { if(click==null)n.detail(e) else click() }
        .padding(horizontal=14.dp,vertical=13.dp).heightIn(min=45.dp),verticalAlignment=Alignment.CenterVertically) {
        LedgerGlyph(e.category)
        Space(11)
        Column(Modifier.weight(1f)) {
            Txt(e.name,15,weight=FontWeight.SemiBold)
            Gap(3)
            val extra=buildList {
                add(e.at.hm())
                if(e.name!=e.category && e.category!="其他")add(e.category)
                if(!e.name.startsWith(e.source)) add(e.source)
                if(e.active && b.evidence[e.id]!=null)add("已合并")
            }.joinToString(" · ")
            Txt(extra,12,ink.faint,lines=2)
            if(e.active && e.review.isNotBlank()) {
                Gap(3)
                Txt(e.review,12,ink.gold,lines=2)
            }
        }
        Space(7)
        Column(horizontalAlignment=Alignment.End) {
            if(e.amount==0L)FitLabel("待补金额",14,Modifier.widthIn(max=91.dp),ink.gold,FontWeight.Medium)
            else {
                val sign=if(e.kind==Kind.OUT)"−" else "+"
                AmountText(if(n.masked)"••••" else sign+currency(e.amount),16,ink.color(e.kind),Modifier.widthIn(max=132.dp))
            }
            if (e.kind==Kind.REFUND && !e.name.contains("退款")) Txt("退款",11,ink.teal)
        }
    }
}
