package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** A paper edge with two cutouts. The gap is transparent so it inherits the page tint. */
@Composable private fun Perforation() {
    val palette=ink
    Canvas(Modifier.fillMaxWidth().height(19.dp)){
        val w=size.width
        val h=size.height
        val r=h/2
        val paper=Path().apply {
            moveTo(0f,0f);lineTo(w,0f)
            cubicTo(w-r*1.32f,0f,w-r*1.32f,h,w,h)
            lineTo(0f,h)
            cubicTo(r*1.32f,h,r*1.32f,0f,0f,0f)
            close()
        }
        drawPath(paper,palette.paper)
        val margin=20.dp.toPx()
        drawLine(palette.faint.copy(alpha=.32f),Offset(margin,r),Offset(w-margin,r),.82.dp.toPx(),
            pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),4.dp.toPx())))
    }
}

@Composable private fun ReceiptField(label:String,value:String) {
    if(value.isBlank())return
    val large=LocalDensity.current.fontScale>1.38f
    if(large || value.length>32 || '\n' in value) {
        Column(Modifier.fillMaxWidth().padding(vertical=8.dp)){
            Txt(label,13,ink.faint)
            Gap(5)
            Txt(value,15,lines=Int.MAX_VALUE)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.Top) {
            Txt(label,14,ink.faint)
            Space(16)
            Box(Modifier.weight(1f),contentAlignment=Alignment.TopEnd) {
                Txt(value,15,ink.text,FontWeight.Medium,lines=5)
            }
        }
    }
}

@Composable private fun Receipt(e:Entry) {
    val account=book.accountFor(e)
    val named=e.who.isNotBlank() && e.who.length<=12 && '\n' !in e.who
    val main=if(named)e.who else e.category
    val subtitle=if(main==e.category)e.kind.label else e.category+"  ·  "+e.kind.label
    val palette=ink
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
        Box(Modifier.fillMaxWidth().background(palette.paper)){
            ReceiptScene(money(e.amount).length>8 || main.length>6 || LocalDensity.current.fontScale>1.32f)
            Column(Modifier.fillMaxWidth().padding(horizontal=21.dp).padding(top=25.dp,bottom=17.dp)) {
                Row(Modifier.fillMaxWidth(if(main.length>6).99f else .75f),verticalAlignment=Alignment.CenterVertically){
                    LedgerGlyph(e.category,45)
                    Space(13)
                    Column(Modifier.weight(1f)) {
                        Heading(main,19,color=palette.title,lines=5)
                        Gap(3)
                        Txt(subtitle,13,palette.caption,FontWeight.Medium,lines=4)
                    }
                }
                Gap(23)
                if(e.amount==0L) Txt("待补金额",27,palette.title,FontWeight.Bold,lines=2)
                else LargeAmount(if(e.kind==Kind.OUT)-e.amount else e.amount,palette.title,illustrated=true,showPlus=true)
            }
        }
        Perforation()
        Column(Modifier.fillMaxWidth().background(palette.paper)
            .padding(horizontal=21.dp).padding(top=9.dp,bottom=19.dp)) {
            ReceiptField("时间",e.day.toString()+"  "+e.day.weekday()+"  "+e.at.hm())
            if(!named)ReceiptField("商户或对方",e.who)
            ReceiptField("来源",e.sourceLabel)
            if(account!=e.source)ReceiptField("记入账户",account)
            if(e.via!=account && e.via!=e.source)ReceiptField("渠道提示",e.via)
            ReceiptField("备注",e.memo)
        }
    }
}

@Composable fun Detail() {
    val n=nav; val b=book
    val e=b.byId[n.focus]
    if(e==null) { LaunchedEffect(Unit){n.back()}; return }
    var del by remember { mutableStateOf(false) }
    var split by remember { mutableStateOf<Entry?>(null) }
    var link by remember { mutableStateOf<Entry?>(null) }
    val linked=b.evidence[e.id].orEmpty()
    val possible=remember(b,e) { b.posted.filter {
        it.id!=e.id && it.amount==e.amount && it.kind==e.kind && abs(e.at-it.at)<600000
    }.sortedBy { abs(e.at-it.at) } }
    ScrollPage(if(!e.active)"回收站明细" else if(e.posted)"账目详情" else "待确认",actions={
        if(e.active && e.parent.isEmpty()) RoundAction(R.drawable.g_trash_2,"移到回收站",ink.faint) {del=true}
    }) {
        Receipt(e)
        Gap(14)
        if(!e.active) {
            Note("删除于 ${e.deleted.displayDate()}。这笔账当前不计入收支。")
            Gap(15)
            Primary("恢复这笔记录",icon=R.drawable.g_rotate_ccw) { n.runTask { n.repo.trash(e.id,false); n.back(); n.toast("已恢复") } }
        } else {
            if(e.review.isNotEmpty()) {
                Note(e.review+"。当前未计入收支。",gold=true); Gap(12)
                if(e.amount>0L) {
                    Primary("确认是独立的一笔") { n.runTask { n.repo.save(e,expected=e); n.back() } }
                    Gap(8)
                    Secondary("修改后再记账") { n.editor(e) }
                } else Primary("补充金额并记账") { n.editor(e) }
            } else if (e.kind==Kind.REFUND) {
                Note("退款在到账日冲减支出，不增加收入。")
            }
            if(linked.isNotEmpty()) {
                Gap(12); Section("已合并的通知","${linked.size+1} 条只计一次")
                BoxCard(padding=0) {
                    linked.forEach { other->
                        ActionRow(R.drawable.g_unlink_2,other.source+" · "+other.at.hm(),other.name,"拆为两笔") { split=other }
                    }
                }
            }
            if(possible.isNotEmpty()) {
                Gap(10); Section("附近的同额记录")
                Txt("确认是同一笔时，点选下方要保留的记录。",13,ink.faint,lines=3)
                Gap(8)
                BoxCard(padding=0) { possible.take(10).forEach { near-> EntryRow(near) { link=near } } }
            }
            if(e.posted) {
                if(linked.isNotEmpty() || possible.isNotEmpty() || e.kind==Kind.REFUND)Gap(14)
                Primary("编辑这笔账",icon=R.drawable.g_pencil_line){ n.editor(e) }
                if(e.kind==Kind.OUT) {
                    Gap(8)
                    Secondary("补记退款",icon=R.drawable.g_rotate_ccw) {
                        n.editor(d=n.today)
                        n.draft?.fillRefund(e,b.accountFor(e))
                    }
                }
            }
        }
    }
    if(del) Confirm("移到回收站？","之后可以从「我的」里的回收站恢复。","移入",true,{del=false}) {
        n.runTask { n.repo.trash(e.id,true); n.back(); n.toast("已移到回收站") }
    }
    split?.let { child -> Confirm("拆成两笔？","将以「${child.source}」再记一笔 ¥${n.amount(child.amount)}。","拆分",false,{split=null}) {
        n.runTask { n.repo.unlink(child.id); split=null }
    } }
    link?.let { other -> Confirm("合并同一笔收支？","保留「${other.name}」的金额和分类，当前记录会作为关联信息保存，可从详情里拆分。","合并",false,{link=null}) {
        n.runTask { n.repo.link(e.id,other.id); n.back(); n.toast("已合并") }
    } }
}

private data class EntryQuery(val page:Page,val filter:Int,val query:String,val spec:ReportSpec?,
    val income:Boolean,val category:String,val byChannel:Boolean) {
    fun evaluate(b:Ledger,checkActive:()->Unit={}):EntrySections {
        val list=when(page) {
            Page.PENDING -> b.pending
            Page.TRASH -> b.trash
            Page.CATEGORY -> {
                val span=checkNotNull(spec).interval.timestamps()
                b.posted.filter { e->
                    e.at in span && (e.kind==Kind.IN)==income && (if(byChannel)e.source else e.category)==category
                }
            }
            else -> if(filter==0 && query.isEmpty())b.posted else b.posted.filterIndexed { i,e->
                if(i%128==0)checkActive()
                (filter==0 || filter==1+e.kind.ordinal) &&
                    (query.isEmpty() || b.matchesReceipt(e,query))
            }
        }
        checkActive()
        return EntrySections(list.groupByDay(),list.totals())
    }
}
private class EntrySections(val days:Map<LocalDate,List<Entry>>,val totals:Totals)

@Composable fun EntriesPage(page: Page) {
    val n=nav; val b=book
    val filter=n.searchFilter
    val request=EntryQuery(page,filter,n.query.trim(),if(page==Page.CATEGORY)n.reportSpec() else null,
        n.statIncome,n.category,n.byChannel)
    val sections=if(b.entries.size<600) remember(request,b){request.evaluate(b)}
        else key(request) {
            produceState<EntrySections?>(null,b) {
                value=withContext(Dispatchers.Default) { request.evaluate(b) { ensureActive() } }
            }.value
        }
    Column(Modifier.fillMaxSize()) {
        val title=when(page) {
            Page.PENDING->"待确认"
            Page.TRASH->"回收站"
            Page.CATEGORY->n.category+"明细"
            else->"搜索账目"
        }
        Top(title)
        Column(Modifier.padding(horizontal=18.dp)) {
            if(page==Page.SEARCH) {
                FindBar(n.query,global=true){n.query=it}
                Segments(listOf("全部","支出","收入","退款"),filter) { n.searchFilter=it }
            }
            if(page==Page.PENDING && b.pending.isNotEmpty()) Note("核对金额和是否重复，确认前不计入收支。")
            if(page==Page.TRASH && b.trash.isNotEmpty()) Note("这里的记录不计入收支，点开可以恢复。")
            if((page==Page.CATEGORY || page==Page.SEARCH) && sections!=null){
                val sums=sections.totals
                Gap(12); Txt("共 ${sums.count} 笔　净支出 ${n.amount(sums.expense)}　收入 ${n.amount(sums.received)}",13,ink.faint,lines=2); Gap(5)
            }
        }
        if(sections==null) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal=18.dp),color=ink.primary)
        } else LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(18.dp,8.dp,18.dp,24.dp)) {
            if(sections.days.isEmpty()) item {
                EmptyState(when(page){Page.PENDING->"没有待确认的记录";Page.TRASH->"回收站是空的";else->"没有符合条件的记录"},"")
            }
            entryGroups(sections.days,n.today,page in listOf(Page.TRASH,Page.PENDING))
        }
    }
}
