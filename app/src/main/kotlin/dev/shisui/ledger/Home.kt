package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

@Composable fun Home() {
    val n=nav
    val b=book
    val filter=n.accountFilter
    val entries=remember(b,filter){b.accountEntries(filter)}
    val selection=if(n.dayMode)n.selectedDay else n.month.atDay(1)
    val current=remember(entries,selection,n.dayMode){entries.within(selection,n.dayMode)}
    val totals=remember(current){current.totals()}
    val recent=remember(current){current.take(10).groupBy {it.day}}
    val lastDate=recent.keys.lastOrNull()
    val lastCount=remember(current,lastDate){
        if(current.size<=10 || lastDate==null)0 else current.asSequence().drop(10).takeWhile{it.day==lastDate}.count()+recent[lastDate].orEmpty().size
    }
    val tick=LocalTick.current
    val status by n.app.listener.state.collectAsState()
    val live=status.active && !status.unverified && n.options.capture && remember(tick){n.options.hasSources}
    val pending=b.pending.size
    val budget=if(filter.isEmpty() && !n.dayMode)b.profile.limit(n.month) else 0L
    var accounts by remember {mutableStateOf(false)}
    var quick by remember {mutableStateOf<Entry?>(null)}
    val list=tabListState(Page.HOME)
    val first=b.entries.isEmpty()
    val disconnected=n.options.capture && status.needsHelp && !first &&
        (status.access==Access.GRANTED || n.options.store.contains("since"))
    val period=n.periodLabel()
    val large=LocalDensity.current.fontScale>1.55f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide=maxWidth>=600.dp && maxHeight<510.dp
        val margin=when {wide->11.dp;maxWidth<350.dp->13.dp;maxWidth<390.dp->16.dp;else->19.dp}
        val context=Triple(selection,n.dayMode,filter)
        var previous by remember { mutableStateOf(context) }
        LaunchedEffect(context) {
            if(previous!=context)list.scrollToItem(0)
            previous=context
        }
        Row(Modifier.fillMaxSize()) {
            if(wide) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    HomeHeader(margin,dense=true)
                    PeriodPages(entries,totals,margin)
                    Gap(12)
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(),state=list,contentPadding=PaddingValues(bottom=23.dp)) {
                if(!wide) {
                    item("header") { HomeHeader(margin) }
                    item("total") { PeriodPages(entries,totals,margin) }
                }
                if(filter.isNotEmpty())item("account") {
                    Row(Modifier.fillMaxWidth().padding(horizontal=margin).padding(top=9.dp)
                        .clip(RoundedCornerShape(17.dp)).background(ink.soft)
                        .clickable{accounts=true}.padding(start=14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Glyph(R.drawable.g_wallet,18,ink.primary);Space(8)
                        Txt("仅看 $filter",14,ink.primary,FontWeight.Medium,Modifier.weight(1f))
                        RoundAction(R.drawable.g_x,"显示全部账户",ink.primary,size=18){n.accountFilter=""}
                    }
                }
                if(pending>0 || disconnected)item("review") {
                    val review=pending>0
                    val tint=if(review)ink.gold else ink.primary
                    Row(Modifier.fillMaxWidth().padding(horizontal=margin).padding(top=10.dp)
                        .glass(16,if(review)ink.butter else ink.soft).clickable{n.push(if(review)Page.PENDING else Page.AUTO)}
                        .heightIn(min=51.dp).padding(horizontal=15.dp),verticalAlignment=Alignment.CenterVertically) {
                        Glyph(if(review)R.drawable.g_inbox else R.drawable.g_bell_ring,18,tint)
                        Space(10)
                        Txt(if(review)"$pending 笔收支待确认" else when(status.link) {
                            Link.NO_ACCESS -> "自动记账权限已关闭"
                            Link.STALLED -> "已授权，连接需要修复"
                            Link.ONLINE -> "自动记账自检未收到通知"
                            else -> "请检查自动记账"
                        },
                            14,ink.text,FontWeight.Medium,modifier=Modifier.weight(1f),lines=2)
                        Txt(if(review)"核对" else "检查",13,tint)
                        Space(4);Glyph(R.drawable.g_chevron_right,15,tint)
                    }
                }
                if(budget>0)item("budget") {
                    BudgetLine(budget,totals.expense,Modifier.padding(horizontal=margin).padding(top=12.dp))
                }
                if(current.isEmpty())item("empty") {
                    StartHere(first,live,period,Modifier.padding(horizontal=margin).padding(top=20.dp))
                } else {
                    item("ledger") {
                        Row(Modifier.fillMaxWidth().padding(horizontal=margin).padding(top=11.dp,bottom=2.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).heightIn(min=49.dp).clip(RoundedCornerShape(14.dp))
                                .clickable(onClickLabel="切换账户"){accounts=true}.padding(start=2.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Heading(if(large)"账单" else if(n.dayMode)"当日账单" else "最近账单",19)
                                Space(6);Glyph(R.drawable.g_chevron_down,16,ink.faint,"筛选账户")
                            }
                            TextButton(onClick={n.bills()},contentPadding=PaddingValues(horizontal=2.dp)) {
                                Txt(if(large)"全部" else "全部 ${current.size} 笔",14,ink.faint,FontWeight.Medium)
                                Space(3);Glyph(R.drawable.g_chevron_right,16,ink.faint)
                            }
                        }
                    }
                    recent.forEach { (date,lines)->
                        item("day:$date") {
                            Column(Modifier.padding(horizontal=margin).padding(bottom=12.dp).fillMaxWidth().glass(20)) {
                                TimelineDay(date,if(date==lastDate && lastCount>0)lastCount else lines.size)
                                lines.forEachIndexed { i,e->
                                    key(e.id){TimelineEntry(e,i==0,i==lines.lastIndex){quick=e}}
                                }
                                Gap(6)
                            }
                        }
                    }
                    if(current.size>10)item("all"){
                        TextButton(onClick={n.bills()},modifier=Modifier.fillMaxWidth()) {
                            Txt("查看全部 ${current.size} 笔",14,ink.primary)
                            Space(5);Glyph(R.drawable.g_chevron_right,15,ink.primary)
                        }
                    }
                }
            }
        }
    }
    if(accounts)AccountSelector{accounts=false}
    quick?.let {QuickActions(it){quick=null}}
}

@Composable private fun HomeHeader(margin:Dp,dense:Boolean=false) {
    val n=nav
    var chooseMonth by remember {mutableStateOf(false)}
    val daily=n.dayMode
    val date=n.selectedDay
    val month=n.month
    val current=if(daily)date==n.today else month==YearMonth.from(n.today)
    val larger=LocalDensity.current.fontScale>1.5f
    val label=when {
        larger && !daily && month.year==n.today.year->"${month.monthValue}月"
        daily && date.year==n.today.year->"${date.monthValue}月${date.dayOfMonth}日"
        daily->"${date.year}.${date.monthValue}.${date.dayOfMonth}"
        else->"${month.year}年${month.monthValue}月"
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start=margin+1.dp,end=margin)) {
        val compact=maxWidth<343.dp
        val scale=LocalDensity.current.fontScale
        val roomy=if(compact)maxWidth>=288.dp && scale<=1.12f else (maxWidth.value-154f)/scale>165f
        Row(Modifier.fillMaxWidth().heightIn(min=if(dense)60.dp else 77.dp),verticalAlignment=Alignment.CenterVertically) {
            if(roomy) {
                if(current) {
                    Heading("知流",if(compact)23 else 27)
                } else {
                    Row(Modifier.heightIn(min=48.dp).clip(CircleShape).clickable{n.setDate(n.today)},
                        verticalAlignment=Alignment.CenterVertically) {
                        Row(Modifier.clip(CircleShape).background(ink.soft).padding(horizontal=10.dp,vertical=7.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Glyph(R.drawable.g_undo_2,14,ink.primary)
                            Space(4)
                            Txt(if(daily)"今天" else "本月",13,ink.primary,FontWeight.Medium)
                        }
                    }
                }
                Space(if(compact)5 else 10)
            }
            Row(Modifier.weight(1f).heightIn(min=48.dp).clip(RoundedCornerShape(13.dp))
                .clickable(onClickLabel=if(daily)"选择日期" else "选择月份"){
                    if(daily)pickDate(n.host,date){n.setDate(it)} else chooseMonth=true
                }.padding(start=if(roomy)5.dp else 0.dp),verticalAlignment=Alignment.CenterVertically) {
                val shortLabel=if(compact && roomy && month.year==n.today.year && !daily)"${month.monthValue}月" else label
                FitLabel(shortLabel,if(roomy)15 else 18,Modifier.weight(1f,false),if(roomy)ink.faint else ink.text)
                Space(4);Glyph(R.drawable.g_chevron_down,16,ink.faint)
            }
            RoundAction(R.drawable.g_search,"搜索账目",size=22){n.search()}
            Space(if(compact)0 else 6)
            SwitchTrack(listOf("日","月"),if(daily)0 else 1,Modifier.width(98.dp),true){n.dayMode=it==0}
        }
    }
    if(chooseMonth)MonthPicker(month,{chooseMonth=false}){n.setPeriod(it);chooseMonth=false}
}

@Composable private fun StartHere(first:Boolean,live:Boolean,period:String,modifier:Modifier) {
    val n=nav
    val connection by n.app.listener.state.collectAsState()
    val connecting=n.options.capture && connection.busy
    Column(modifier.fillMaxWidth().glass(22).padding(horizontal=22.dp,vertical=25.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        if(first)Mark(56) else BadgeIcon(R.drawable.g_book_open,size=46)
        Gap(15)
        Heading(when { !first->"${period}还没有收支";live->"自动记账已开启";connecting->"正在连接自动记账";else->"从第一笔开始" },19,lines=2)
        Gap(8)
        Txt(when{
            !first->"点下方的 ＋ 补记一笔"
            live->"收到可识别的支付通知后，会记在这里"
            connecting->"正在等待系统响应，仍可手动记一笔"
            connection.unverified->"上次自检没有收到通知，点下方检查"
            connection.link==Link.STALLED->"已获通知使用权，点下方检查连接"
            else->"点下方 ＋ 手动记，或开启自动记账"
        },14,ink.faint,lines=4,center=true)
        if(first){
            if(!live) {
                Gap(20)
                Primary(if(connecting)"查看连接进度" else "设置自动记账",icon=R.drawable.g_bell_ring){n.push(Page.AUTO)}
            }
            Gap(7)
            TextButton(onClick={n.push(Page.TRANSFER)}) {
                Glyph(R.drawable.g_folder_open,17,ink.primary);Space(7);Txt("从旧手机导入账本",14,ink.primary)
            }
        }
    }
}

@Composable private fun BudgetLine(limit:Long,expense:Long,modifier:Modifier) {
    val n=nav
    val over=expense>limit
    val tint=if(over)ink.red else ink.primary
    val fraction=(expense.toFloat()/limit).coerceIn(0f,1f)
    Row(modifier.fillMaxWidth().glass(18).clickable{n.push(Page.BUDGET)}.padding(horizontal=16.dp,vertical=14.dp),
        verticalAlignment=Alignment.CenterVertically) {
        if(!n.masked){
            CircularProgressIndicator(progress={ fraction },Modifier.size(24.dp).clearAndSetSemantics{},
                color=tint,strokeWidth=3.5.dp,trackColor=ink.pale,gapSize=0.dp)
            Space(11)
        }
        val value=n.yuan(abs(limit-expense))
        val large=LocalDensity.current.fontScale>1.38f
        val compact=large || value.length>11
        val label=if(compact){if(over)"超出预算" else "剩余预算"} else if(over)"已超预算" else "月预算剩余"
        if(large && value.length>10 || value.length>17) {
            Column(Modifier.weight(1f)){
                Txt(label,13,ink.faint)
                Gap(3)
                AmountText(value,16,if(over)tint else ink.text)
            }
        } else {
            Txt(label,14,ink.faint,FontWeight.Medium)
            Space(8)
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
                AmountText(value,16,if(over)tint else ink.text)
            }
        }
        Space(8);Glyph(R.drawable.g_chevron_right,16,ink.faint)
    }
}
@Composable fun BudgetBar(limit: Long,expense: Long) {
    val n=nav
    val over=expense>limit
    val color=if(over)ink.red else ink.primary
    Row(verticalAlignment=Alignment.CenterVertically) {
        Glyph(R.drawable.g_piggy_bank,18,color); Space(7)
        Txt(if(over)"超出预算" else "月预算剩余",14,ink.text,FontWeight.Medium)
        Space(8)
        Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
            AmountText(n.yuan(abs(limit-expense)),15,color)
        }
    }
    if(n.masked)return
    Gap(11)
    LinearProgressIndicator(progress={ (expense.toFloat()/limit.coerceAtLeast(1)).coerceIn(0f,1f) },
        modifier=Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),color=color,trackColor=ink.pale,drawStopIndicator={})
}
fun timeLabel(minute: Int) = "%02d:%02d".format(java.util.Locale.ROOT,minute/60,minute%60)

/** Opening the evening notification must not discard an unfinished draft. */
@Composable fun DailyDigest(day:LocalDate,close:()->Unit) {
    val n=nav
    val b=book
    val rows=remember(b,day){b.posted.within(day,true)}
    val t=remember(rows){rows.totals()}
    val month=YearMonth.from(day)
    val budget=b.profile.limit(month)
    val total=remember(b,month){b.posted.within(month.atDay(1),false).totals()}
    val canNavigate=n.page!=Page.TRANSFER && n.draft==null
    Sheet(if(day==n.today)"今日收支" else day.heading(n.today)+"收支",close) {
        Txt("${day.year} 年 ${day.monthValue} 月 ${day.dayOfMonth} 日  ·  ${day.weekday()}  ·  已记 ${t.count} 笔",13,ink.faint,lines=2)
        Gap(15)
        SummaryCard(t,"",preview=true)
        if(t.refunds>0) { Gap(10);Txt("已抵扣退款 "+n.yuan(t.refunds),13,ink.teal,lines=2) }
        if(budget>0) { Gap(20); BudgetBar(budget,total.expense) }
        Gap(17)
        if(canNavigate) {
            if(b.pending.isNotEmpty()) {
                ActionRow(R.drawable.g_inbox,"还有 ${b.pending.size} 笔待确认","核对后才计入账本",fg=ink.gold) {
                    close(); n.push(Page.PENDING)
                }
                Gap(12)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Secondary("补记一笔",Modifier.weight(1f)) { close(); n.editor(d=day) }
                Primary("查看当日账单",Modifier.weight(1.25f)) {
                    close();n.home();n.accountFilter="";n.setDate(day);n.dayMode=true;n.bills()
                }
            }
        } else Secondary("继续刚才的操作",click=close)
    }
}
