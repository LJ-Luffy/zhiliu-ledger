package dev.shisui.ledger

import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs

@Composable fun Stats() {
    val n=nav
    val b=book
    val period=n.statPeriod
    val focus=n.statDay
    val incoming=n.statIncome
    val spec=n.reportSpec()
    val report=remember(b,spec){ MoneyReport(spec,b) }
    val sources=n.byChannel
    val categories=remember(report,incoming,sources){
        report.rows.filter { (it.kind==Kind.IN)==incoming }
            .groupBy { if(sources)it.source else it.category }.map { (name,rows)->
                val totals=rows.totals()
                Triple(name,if(incoming)totals.received else totals.expense,totals.count)
            }.sortedByDescending { it.second }
    }
    val total=categories.sumOf { it.second.coerceAtLeast(0) }
    val list=tabListState(Page.STATS)
    Column(Modifier.fillMaxSize()) {
        Top("收支报告",false) { ExportReport(report) }
        LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(17.dp,3.dp,17.dp,30.dp)) {
            item("options") {
                Segments(listOf("日报","周报","月报","年报","自选"),period) { n.statPeriod=it }
                if (period==4) CustomDates()
                else PeriodSelector(periodName(period,focus),
                    shiftPeriod(period,focus,-1).year>=1971,n.today !in spec.interval,
                    previous={n.statDay=shiftPeriod(period,focus,-1)},
                    next={n.statDay=shiftPeriod(period,focus,1).coerceAtMost(n.today)}) {
                    pickDate(n.host,focus,period){n.statDay=it}
                }
                ReportSummary(report)
            }
            if(report.rows.isNotEmpty()){
                item("structure") {
                    Gap(11)
                    Section(if(sources)"来源明细" else "分类明细",if(sources)"按分类查看" else "按来源查看"){
                        n.byChannel=!sources
                    }
                    Segments(listOf("支出","收入"),if(incoming)1 else 0){n.statIncome=it==1}
                    Gap(10)
                    if(categories.isEmpty())BoxCard {
                        EmptyState(if(incoming)"暂无收入" else "暂无支出","",R.drawable.g_chart_pie,true)
                    }
                }
                itemsIndexed(categories,key={_,item->"group:"+item.first}) { index,cat->
                    val amount=cat.second
                    val radius=19.dp
                    val top=if(index==0)radius else 0.dp
                    val end=if(index==categories.lastIndex)radius else 0.dp
                    val color=if(sources)ink.flowIn else catColor(cat.first)
                    val fraction=(amount.toFloat()/total.coerceAtLeast(1L)).coerceIn(0f,1f)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(top,top,end,end)).background(ink.paper)
                        .clickable {n.category=cat.first;n.push(Page.CATEGORY)}.padding(horizontal=15.dp,vertical=14.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        if(sources)AccountBadge(cat.first) else LedgerGlyph(cat.first)
                        Space(12)
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Txt(cat.first,15,weight=FontWeight.Medium,modifier=Modifier.weight(1f))
                                Space(7)
                                Box(Modifier.weight(1.19f),contentAlignment=Alignment.CenterEnd) {
                                    AmountText(n.yuan(amount),16,tracking=-.2)
                                }
                            }
                            Gap(6)
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Txt("${cat.third} 笔",12,ink.faint)
                                Space(9)
                                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(ink.pale)) {
                                    if(!n.masked)Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(CircleShape).background(color))
                                }
                                if(!n.masked){
                                    Space(9)
                                    Txt(if(amount<0)"净退款" else percent(amount,total),12,
                                        if(amount<0)ink.teal else ink.faint,FontWeight.Medium)
                                }
                            }
                        }
                        Space(8);Glyph(R.drawable.g_chevron_right,16,ink.faint)
                    }
                }
                if(categories.any {it.second<0}) item {
                    Gap(9);Txt("净退款单列，不计入支出占比。",12,ink.faint,lines=2)
                }
            }
        }
    }
}

@Composable fun PeriodSelector(title:String,back:Boolean,forward:Boolean,previous:()->Unit,next:()->Unit,
                               choose:()->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=59.dp),verticalAlignment=Alignment.CenterVertically) {
        RoundAction(R.drawable.g_chevron_left,"上个周期",if(back)ink.text else ink.line,enabled=back,click=previous)
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick=choose).heightIn(min=48.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            FitLabel(title,if(title.length>13)15 else 17,Modifier.weight(1f,false),ink.text,FontWeight.Bold,min=10)
            Space(5);Glyph(R.drawable.g_chevron_down,15,ink.faint)
        }
        RoundAction(R.drawable.g_chevron_right,"下个周期",if(forward)ink.text else ink.line,enabled=forward,click=next)
    }
}

private fun percent(part:Long,total:Long)=String.format(Locale.ROOT,"%.1f%%",100.0*part/total.coerceAtLeast(1))
    .replace(".0%","%")

@Composable internal fun ColorKey(label:String,color:Color) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Space(5)
    Txt(label,12,ink.faint)
}

@Composable private fun ReportSummary(report:MoneyReport) {
    val n=nav
    val sums=report.totals
    var expanded by remember(report.spec) {mutableStateOf(false)}
    val big=LocalDensity.current.fontScale>1.45f
    BoxCard(padding=16) {
        val fields=listOf("净支出" to sums.expense,"收入" to sums.received,"结余" to sums.net)
        if(big || fields.any { money(it.second).length>13 }){
            fields.forEach { (title,amt)-> Fact(title,n.yuan(amt)) }
        } else {
            val size=if(fields.any{money(it.second).length>9})16 else 18
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                fields.forEachIndexed { i,(title,amt)->
                    Column(Modifier.weight(1f)) {
                        Txt(title,13,ink.faint);Gap(5)
                        AmountText(n.amount(amt),size,when {
                            i==1->ink.flowIn
                            i==2 && amt<0->ink.expense
                            else->ink.text
                        },Modifier.fillMaxWidth(),minSize=9,tracking=-.35)
                    }
                }
            }
        }
        if(report.rows.isEmpty()) {
            Gap(15)
            EmptyState("这段时间没有收支","点日期可以查看其他时间",R.drawable.g_chart_no_axes_column,true)
        } else {
            Gap(16);Hairline();Gap(13)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Txt(if(big)"趋势" else "收支趋势",15,weight=FontWeight.Medium,modifier=Modifier.weight(1f))
                ColorKey("净支出",ink.flowOut)
                Space(12)
                ColorKey("收入",ink.flowIn)
            }
            Gap(10)
            Trend(report)
            Gap(13);Hairline()
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable{expanded=!expanded}
                .padding(top=11.dp,bottom=1.dp).heightIn(min=36.dp),verticalAlignment=Alignment.CenterVertically) {
                Txt(if(big)"${sums.count} 笔收支" else "共 ${sums.count} 笔  ·  日均净支出 ${n.yuan(report.mean)}",
                    13,ink.faint,modifier=Modifier.weight(1f),lines=2)
                Space(6);Txt(if(expanded)"收起" else "详情",13,ink.primary,FontWeight.Medium)
                Space(4);Glyph(if(expanded)R.drawable.g_chevron_up else R.drawable.g_chevron_down,14,ink.primary)
            }
            AnimatedVisibility(visible=expanded) { ReportFacts(report) }
        }
        if(report.pending>0) {
            Gap(9)
            TextButton(onClick={n.push(Page.PENDING)}) {
                Txt("另有 ${report.pending} 笔待确认，未计入统计",13,ink.gold,lines=3)
            }
        }
    }
}

@Composable private fun Fact(label:String,value:String,tint:Color=ink.text) {
    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Txt(label,14,ink.faint,modifier=Modifier.weight(1f),lines=2)
        Space(8)
        Box(Modifier.weight(1.35f),contentAlignment=Alignment.CenterEnd) { AmountText(value,15,tint,minSize=9) }
    }
}

@Composable private fun ReportFacts(report:MoneyReport) {
    val n=nav
    val spec=report.spec
    val delta=report.totals.expense-report.previous.expense
    val last=spec.previous
    Column(Modifier.fillMaxWidth()) {
        Gap(7)
        Txt(spec.subtitle,13,ink.faint,lines=2)
        Gap(5)
        Fact("日均净支出",n.yuan(report.mean))
        Fact("有收支的天数","${report.daysWithRecords} / ${spec.days}")
        if(report.totals.refunds>0)Fact("已扣除退款",n.yuan(report.totals.refunds),ink.teal)
        if(report.previous.count>0) {
            Fact("净支出较上期",if(n.masked)"••••" else if(delta==0L)"持平" else
                (if(delta>0)"+" else "−")+currency(abs(delta)),ink.primary)
            Txt("对照区间  ${last.start} 至 ${last.endInclusive}",12,ink.faint,lines=2)
        }
        if(report.budget>0) {
            Gap(12)
            BudgetBar(report.budget,report.totals.expense)
        }
    }
}
@Composable private fun CustomDates() {
    val n=nav
    Column(Modifier.fillMaxWidth().padding(vertical=13.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("开始日期" to n.rangeStart,"结束日期" to n.rangeEnd).forEachIndexed { i,(label,date)->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(ink.paper)
                    .clickable {
                        n.host.picker=RangePicker(n.rangeStart,n.rangeEnd,i==1) { first,last->
                            n.rangeStart=first
                            n.rangeEnd=last
                        }
                    }.padding(13.dp)) {
                    Txt(label,12,ink.faint);Gap(4)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        AmountText(date.toString(),15,ink.text,Modifier.weight(1f))
                        Glyph(R.drawable.g_chevron_down,15,ink.primary)
                    }
                }
            }
        }
        Gap(5)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols=if(maxWidth.value / LocalDensity.current.fontScale<291f)2 else 4
            val end=n.today
            val options=listOf(7,30,90).map{ "近${it}天" to end.minusDays(it-1L) }+
                ("今年至今" to end.withDayOfYear(1))
            val selected=if(n.rangeEnd==end)options.indexOfFirst{it.second==n.rangeStart} else -1
            Column(Modifier.fillMaxWidth().selectableGroup()){
                options.withIndex().chunked(cols).forEach { row->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        row.forEach { (index,preset)->
                            val on=index==selected
                            val shape=RoundedCornerShape(13.dp)
                            Box(Modifier.weight(1f).clip(shape)
                                .selectable(on,role=Role.RadioButton){n.rangeStart=preset.second;n.rangeEnd=end}
                                .heightIn(min=48.dp).padding(vertical=4.dp),contentAlignment=Alignment.Center) {
                                FitLabel(preset.first,13,Modifier.fillMaxWidth().clip(shape)
                                    .background(if(on)ink.soft else ink.pale).padding(vertical=8.dp,horizontal=4.dp),
                                    if(on)ink.primary else ink.faint,if(on)FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
        Txt("包含首尾日期，共 ${n.reportSpec().days} 天",12,ink.faint)
    }
}

@Composable private fun ExportReport(report: MoneyReport) {
    val n=nav
    val ledger=book
    var open by remember { mutableStateOf(false) }
    var include by remember { mutableStateOf(false) }
    fun start(table: Boolean) {
        open=false
        val withDetails=include
        val i=Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type=if(table)"text/csv" else "application/pdf"
            putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            putExtra(Intent.EXTRA_TITLE,report.spec.file(if(table)"csv" else "pdf"))
        }
        n.host.pickFile(i) { uri->
            if(uri!=null) n.runTask(if(table)"正在导出明细" else "正在生成"+report.spec.title) {
                withContext(Dispatchers.IO) {
                    val stream=n.app.contentResolver.openOutputStream(uri,"wt") ?: throw DataWarning("无法写入所选目录")
                    stream.use { if(table) exportTable(ledger,it,report.rows) else ReportPdf(n.app,report).write(it,withDetails) }
                }
                n.toast(if(table)"已导出 ${report.rows.size} 笔明细" else "已导出"+report.spec.title)
            }
        }
    }
    TextButton(onClick={open=true}) {
        Glyph(R.drawable.g_file_down,17,ink.primary);Space(6);Txt("导出",14,ink.primary,FontWeight.SemiBold)
    }
    if(open) AlertDialog(onDismissRequest={open=false},containerColor=ink.paper,
        title={Txt("导出"+report.spec.title,19,weight=FontWeight.Bold)},text={
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Txt(report.spec.subtitle,14,ink.primary,FontWeight.SemiBold,lines=2)
                Gap(7)
                Txt("已入账 ${report.rows.size} 笔，待确认的 ${report.pending} 笔未计入。",14,ink.faint,lines=3)
                Gap(12)
                SwitchRow("PDF 附逐笔明细","包含商户和来源，不含备注",include){include=it}
                Gap(10)
                Note("PDF 和 CSV 含真实金额，未加密。CSV 还含备注，请妥善保管。",gold=true)
                Gap(14)
                Primary("保存 PDF 报告",icon=R.drawable.g_file_down){start(false)}
                Gap(10)
                Secondary("导出 CSV 明细",icon=R.drawable.g_file_spreadsheet){start(true)}
            }
        },confirmButton={TextButton(onClick={open=false}) {Txt("取消",15,ink.faint)}})
}

