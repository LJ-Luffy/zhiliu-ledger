package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    val entries=remember(b,filter){b.timelineFor(filter)}
    val selection=if(n.dayMode)n.selectedDay else n.month.atDay(1)
    val current=remember(entries,selection,n.dayMode){entries.within(selection,n.dayMode)}
    val overview=remember(current){ LedgerOverview(current) }
    val totals=overview.totals
    val recent=overview.recent
    val tick=LocalTick.current
    val status by n.app.listener.state.collectAsStateWithLifecycle()
    val configured=n.options.capture && remember(tick){n.options.hasSources}
    val pending=b.pending.size
    val budget=if(filter.isEmpty() && !n.dayMode)b.profile.limit(n.month) else 0L
    var accounts by remember {mutableStateOf(false)}
    var quick by remember {mutableStateOf<Entry?>(null)}
    val list=tabListState(Page.HOME)
    val first=b.entries.isEmpty()
    val needsAttention=configured && status.needsHelp && !first &&
        (status.access==Access.GRANTED || n.options.store.contains("since"))
    val period=n.periodLabel()
    val large=LocalDensity.current.fontScale>1.55f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide=maxWidth>=570.dp && maxHeight<526.dp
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
                    HomeHeader(margin,dense=true){accounts=true}
                    PeriodPages(entries,totals,margin)
                    Gap(12)
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(),state=list,contentPadding=PaddingValues(bottom=23.dp)) {
                if(!wide) {
                    item("header") { HomeHeader(margin){accounts=true} }
                    item("total") { PeriodPages(entries,totals,margin) }
                }
                if(filter.isNotEmpty())item("account") {
                    Row(Modifier.fillMaxWidth().padding(horizontal=margin).padding(top=10.dp)
                        .clip(RoundedCornerShape(16.dp)).background(ink.soft)
                        .clickable { n.accountFilter="" }.heightIn(min=48.dp).padding(horizontal=15.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Txt("仅看 $filter",14,ink.primary,FontWeight.Medium,Modifier.weight(1f),lines=2)
                        Space(7)
                        Txt("查看全部",13,ink.primary)
                        Space(4)
                        Glyph(R.drawable.g_x,16,ink.primary)
                    }
                }
                if (pending > 0 || needsAttention) item("review") {
                    // A pending receipt must never hide loss of notification access.
                    Column(Modifier.padding(horizontal = margin).padding(top = 10.dp)
                        .fillMaxWidth().glass(16, if (pending > 0 && !needsAttention) ink.butter else ink.soft)) {
                        if (needsAttention) {
                            val text = when (status.link) {
                                Link.NO_ACCESS -> "自动记账权限已关闭"
                                Link.STALLED -> "已授权，连接暂未恢复"
                                Link.ONLINE -> when {
                                    status.unverified -> "自动记账自检未收到通知"
                                    status.backgroundRestricted -> "自动记账后台运行受限"
                                    else -> "自动记账后台检查受限"
                                }
                                else -> "请检查自动记账"
                            }
                            AttentionRow(R.drawable.g_bell_ring, text, "检查", ink.primary) { n.push(Page.AUTO) }
                            if (pending > 0) Hairline(43)
                        }
                        if (pending > 0) {
                            AttentionRow(R.drawable.g_inbox, "$pending 笔收支待确认", "核对", ink.gold) {
                                n.push(Page.PENDING)
                            }
                        }
                    }
                }
                if(budget>0)item("budget") {
                    MonthStrip(n.month,budget,totals.expense,overview.recordedDays,Modifier.padding(horizontal=margin).padding(top=12.dp))
                }
                if(current.isEmpty())item("empty") {
                    StartHere(first,configured,status,period,Modifier.padding(horizontal=margin).padding(top=20.dp))
                } else {
                    item("ledger") {
                        Row(Modifier.padding(horizontal=margin).padding(top=14.dp)
                            .fillMaxWidth().background(ink.paper,RoundedCornerShape(topStart=23.dp,topEnd=23.dp))
                            .padding(start=17.dp,end=13.dp,top=6.dp),verticalAlignment=Alignment.CenterVertically) {
                            Heading(if(large)"账单" else if(n.dayMode)"当日账单" else "最近账单",19,Modifier.weight(1f))
                            TextButton(onClick={n.bills()},contentPadding=PaddingValues(horizontal=2.dp)) {
                                Txt(if(large)"全部" else "全部 ${current.size} 笔",14,ink.primary,FontWeight.Medium)
                                Space(3)
                                Glyph(R.drawable.g_chevron_right,16,ink.primary)
                            }
                        }
                    }
                    recent.forEach { (date,lines)->
                        val last = date == recent.keys.last()
                        item("day:$date") {
                            val edge = if(last)23.dp else 0.dp
                            Column(Modifier.padding(horizontal=margin).fillMaxWidth()
                                .clip(RoundedCornerShape(bottomStart=edge,bottomEnd=edge)).background(ink.paper)) {
                                if(date!=recent.keys.first()) Hairline(17)
                                val sum=remember(overview,date){overview.day(date)}
                                TimelineDay(date,sum.count,sum,interactive=!n.dayMode)
                                lines.forEachIndexed { i,e->
                                    key(e.id){TimelineEntry(e,i==0,i==lines.lastIndex){quick=e}}
                                }
                                Gap(if(last)10 else 6)
                            }
                        }
                    }
                    if(current.size>10)item("all"){
                        TextButton(onClick={n.bills()},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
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

@Composable private fun AttentionRow(icon: Int, text: String, action: String, tint: Color, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).heightIn(min = 51.dp)
        .padding(horizontal = 15.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, 18, tint)
        Space(10)
        Txt(text, 14, ink.text, FontWeight.Medium, modifier = Modifier.weight(1f), lines = 3)
        Space(7)
        Txt(action, 13, tint, FontWeight.Medium)
        Space(4)
        Glyph(R.drawable.g_chevron_right, 15, tint)
    }
}

@Composable private fun HomeHeader(margin: Dp, dense: Boolean = false, accounts: () -> Unit) {
    val n = nav
    val b = book
    val daily = n.dayMode
    val current = if (daily) n.selectedDay == n.today else n.month == YearMonth.from(n.today)
    val selected = n.accountFilter.isNotEmpty()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = margin + 1.dp, end = margin)) {
        val scale = LocalDensity.current.fontScale
        val roomy = maxWidth.value > 215 + 99 * scale
        val filterName = n.accountFilter.ifEmpty { "全部账户" }
        Row(Modifier.fillMaxWidth().heightIn(min = if (dense) 61.dp else 76.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (current) {
                Heading("知流", if (roomy) 28 else 24, Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * .29f))
            } else {
                Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable { n.setDate(n.today) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.g_undo_2, 16, ink.primary)
                    Space(4)
                    FitLabel(if (daily) "今天" else "本月", 15, Modifier.widthIn(max = 56.dp), ink.primary)
                }
            }
            Space(if (roomy) 11 else 5)
            Box(Modifier.weight(1f)) {
                if (selected || b.posted.isNotEmpty() || b.profile.opening.isNotEmpty()) {
                    Row(Modifier.clip(CircleShape).clickable(onClickLabel = "切换账户", onClick = accounts)
                        .heightIn(min = 48.dp).semantics(mergeDescendants = true) {
                            contentDescription = "按账户筛选，$filterName"
                        }, verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.clip(CircleShape).background(if (selected) ink.soft else ink.paper.copy(alpha = .72f))
                            .border(.65.dp, ink.border, CircleShape).padding(horizontal = if (roomy) 11.dp else 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val tint = if (selected) ink.primary else ink.faint
                            if (roomy || selected) Txt(filterName, 13, tint, FontWeight.Medium, Modifier.weight(1f, false))
                            else Glyph(R.drawable.g_wallet, 17, tint)
                            Space(3)
                            Glyph(R.drawable.g_chevron_down, 14, tint)
                        }
                    }
                }
            }
            RoundAction(R.drawable.g_search, "搜索账目", size = 22) { n.search() }
            Space(if (roomy) 5 else 0)
            SwitchTrack(listOf("日", "月"), if (daily) 0 else 1, Modifier.width(98.dp), true) {
                n.dayMode = it == 0
            }
        }
    }
}

@Composable private fun StartHere(first:Boolean,configured:Boolean,connection:LinkState,period:String,modifier:Modifier) {
    val n=nav
    val live=configured && connection.ready
    val connecting=configured && connection.busy
    if (!first) {
        Column(modifier.fillMaxWidth().glass(22).padding(23.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            BadgeIcon(R.drawable.g_book_open,size=44)
            Gap(12)
            Heading("${period}还没有收支",19,lines=2)
            Gap(12)
            TextButton(onClick={n.editor(d=if(n.dayMode)n.selectedDay else if(n.month==YearMonth.from(n.today))n.today else n.month.atDay(1))},
                modifier=Modifier.heightIn(min=48.dp)) {
                Glyph(R.drawable.g_plus,18,ink.primary)
                Space(7)
                Txt("记一笔",15,ink.primary,FontWeight.Medium)
            }
        }
        return
    }
    Column(modifier.fillMaxWidth()) {
        Heading(if(live)"自动记账已开启" else "从第一笔开始",21,Modifier.padding(start=3.dp))
        Gap(6)
        Txt(if(live)"收到能识别的交易通知后，账单会出现在这里。" else "账本只存在这台手机上，无需注册。",
            14,ink.faint,modifier=Modifier.padding(horizontal=3.dp),lines=3)
        Gap(17)
        BoxCard(padding=0) {
            if(!live) {
                ActionRow(R.drawable.g_bell_ring,when {
                    connecting->"正在连接自动记账"
                    configured && (connection.unverified || connection.limited || connection.link==Link.STALLED)->"检查自动记账"
                    else->"设置自动记账"
                },when {
                    connecting->"查看连接进度"
                    !configured->"从支付和银行通知中识别收支"
                    connection.unverified->"暂未收到自检通知"
                    connection.link==Link.STALLED->"已获授权，连接需要修复"
                    connection.active && connection.limited->if(connection.backgroundRestricted)"已连接，后台运行受限" else "已连接，后台检查受限"
                    else->"从支付和银行通知中识别收支"
                }) { n.push(Page.AUTO) }
                Hairline(60)
            }
            ActionRow(R.drawable.g_pencil_line,"手动记一笔","也可以点底部的 ＋") { n.editor() }
            Hairline(60)
            ActionRow(R.drawable.g_folder_open,"从旧手机导入账本","选择知流导出的加密备份") { n.push(Page.TRANSFER) }
        }
    }
}

@Composable fun BudgetBar(limit: Long,expense: Long) {
    val n=nav
    val over=!n.masked && expense>limit
    val color=if(over)ink.red else ink.primary
    Row(verticalAlignment=Alignment.CenterVertically) {
        Glyph(R.drawable.g_piggy_bank,18,color); Space(7)
        Txt(if(n.masked)"月预算" else if(over)"超出预算" else "月预算剩余",14,ink.text,FontWeight.Medium)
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
    val rows=remember(b,day){b.timeline.within(day,true)}
    val t=remember(rows){rows.totals()}
    val month=YearMonth.from(day)
    val budget=b.profile.limit(month)
    val total=remember(b,month){b.timeline.within(month.atDay(1),false).totals()}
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
