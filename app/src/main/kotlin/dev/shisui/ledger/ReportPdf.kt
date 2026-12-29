package dev.shisui.ledger

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.graphics.withClip
import java.io.OutputStream
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.min

/** The report is drawn locally. No HTML, network assets, hidden transaction notes or tracking metadata. */
class ReportPdf(private val context: Context, private val report: MoneyReport) {
    // With some system CJK fonts, Android's PDF writer maps common ideographs to
    // their visually identical radical code points. Use unaliased cmaps and genuine
    // TrueType outlines to match the PDF writer’s FontFile2 declaration.
    private val regular by lazy { context.resources.getFont(R.font.noto_ui_regular) }
    private val strong by lazy { context.resources.getFont(R.font.noto_ui_bold) }
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink=Color.rgb(18,39,51)
    private val green=Color.rgb(11,48,70)
    private val moss=Color.rgb(22,125,119)
    private val mist=Color.rgb(232,245,245)
    private val muted=Color.rgb(73,94,108)
    private val faint=Color.rgb(215,229,233)
    private val gold=Color.rgb(220,135,37)
    private val soft=Color.rgb(195,228,234)
    private lateinit var c: Canvas
    private var count=0
    private val date=LocalDate.now()
    private fun box(x:Float,y:Float,w:Float,h:Float,color:Int,r:Float=0f) {
        p.color=color; p.style=Paint.Style.FILL
        c.drawRoundRect(x,y,x+w,y+h,r,r,p)
    }
    private fun text(s:String,x:Float,y:Float,size:Float=10f,fg:Int=ink,bold:Boolean=false,
                     align:Paint.Align=Paint.Align.LEFT,limit:Float=500f) {
        p.typeface=if(bold)strong else regular
        p.textSize=size; p.color=fg; p.style=Paint.Style.FILL; p.textAlign=align
        var str=s.replace(Regex("[\\p{Cntrl}\\u2028\\u2029]+")," ")
        val width=p.measureText(str)
        if(width>limit) {
            p.textSize=(size*limit/width).coerceAtLeast(min(size,8.0f))
            if(p.measureText(str)>limit) {
                val chars=p.breakText(str,true,limit-p.measureText("…"),null)
                str=str.take(chars).trimEnd { it.isHighSurrogate() }+"…"
            }
        }
        c.drawText(str,x,y,p)
    }
    private fun right(s:String,x:Float,y:Float,size:Float=10f,color:Int=ink,bold:Boolean=false,width:Float=113f) {
        text(s,x,y,size,color,bold,Paint.Align.RIGHT,width)
    }
    private fun centered(s:String,x:Float,y:Float,size:Float,color:Int,width:Float) {
        text(s,x,y,size,color,false,Paint.Align.CENTER,width)
    }
    private fun rule(y:Float)=box(36f,y,523f,0.65f,faint)
    private fun heading(title:String,y:Float) {
        box(36f,y-11f,3f,13f,moss,1.5f);text(title,46f,y,13f,ink,true)
    }
    private fun page(doc:PdfDocument, pages:Int, draw:()->Unit) {
        val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,++count).create())
        try {
            c=page.canvas
            c.drawColor(Color.WHITE)
            c.withClip(android.graphics.Path().apply {
                addRoundRect(36f,27f,60f,51f,6f,6f,android.graphics.Path.Direction.CW)
            }) {
                androidx.core.content.ContextCompat.getDrawable(context,R.drawable.mark)?.let {
                    it.setBounds(36,27,60,51)
                    it.draw(this)
                }
            }
            text("知流记账",68f,44f,13f,green,true)
            right("生成日期　$date",559f,44f,9f,muted,width=200f)
            draw()
            rule(794f)
            text(report.spec.title+"   /   "+report.spec.subtitle,36f,813f,9f,muted)
            right("$count  /  $pages",559f,813f,9f,muted)
        } finally { doc.finishPage(page) }
    }
    private fun categoryTable(rows:List<Breakdown>,y:Float,label:String="分类") {
        box(36f,y,523f,25f,mist,5f)
        text(label,46f,y+17f,9f,green,true)
        listOf(157f to "笔数",251f to "支出原额",347f to "退款",448f to "净支出",550f to "收入")
            .forEach { (x,s)->right(s,x,y+17f,9f,green,true) }
        rows.forEachIndexed { i,row->
            val v=row.sums;val line=y+44f+27f*i
            if(label=="时段" && row.label.contains(" 至 ")) {
                text(row.label.substringBefore(" 至 "),46f,line-6,8.5f,limit=76f)
                text("至 "+row.label.substringAfter(" 至 "),46f,line+5,8.5f,limit=76f)
            } else text(row.label,46f,line,10f,limit=76f)
            right(v.count.toString(),157f,line,10f,muted,width=30f)
            right(money(v.paid),251f,line,width=88f)
            right(money(v.refunds),347f,line,color=muted,width=91f)
            right(money(v.expense),448f,line,bold=true,width=95f)
            right(money(v.received),550f,line,color=green,width=94f)
            rule(line+9f)
        }
        if(rows.isEmpty()) centered("这个区间没有已入账的收支",297f,y+64f,12f,muted,300f)
    }

    private fun overview() {
        val d=report;val t=d.totals
        text(d.spec.title,36f,94f,27f,ink,true)
        right(d.spec.subtitle,559f,93f,12f,green,true,284f)
        box(36f,114f,523f,98f,green,15f)
        listOf("净支出" to t.expense,"收入" to t.received,"结余" to t.net).forEachIndexed { i,(label,total)->
            val x=53f+i*172f
            text(label+"（元）",x,145f,10f,soft)
            text(money(total),x,181f,22f,Color.WHITE,true,limit=149f)
            if(i>0) box(x-12f,135f,0.5f,54f,moss)
        }
        val spans=listOf("已入账" to "${t.count} 笔","有记录的天数" to "${d.daysWithRecords} / ${d.spec.days} 天",
            "日均净支出" to money(d.mean),"退款合计" to money(t.refunds))
        spans.forEachIndexed { i,(label,v)->
            text(label,37f+i*135f,239f,9f,muted)
            text(v,37f+i*135f,259f,13f,ink,true,limit=116f)
        }
        heading("收支趋势",291f)
        box(408f,284f,7f,7f,gold,3f);text("净支出",420f,291f,9f,muted)
        box(476f,284f,7f,7f,moss,3f);text("收入",488f,291f,9f,muted)
        val points=d.buckets
        val high=points.maxOf { maxOf(it.sums.expense,it.sums.received) }.coerceAtLeast(0)
        val low=points.minOf { it.sums.expense }.coerceAtMost(0)
        val scale=98f/(high-low).coerceAtLeast(1L)
        val zero=410f+low*scale
        listOf(high,low).distinct().forEach { v->
            val y=zero-v*scale
            box(110f,y,449f,0.7f,faint)
            right(shortMoney(v),102f,y+3,8.5f,muted,width=65f)
        }
        box(110f,zero,449f,0.9f,soft)
        val step=449f/points.size;val bw=min(14f,step*0.25f)
        points.forEachIndexed { i,point->
            val mid=110f+step*(i+0.5f)
            listOf(point.sums.expense to gold,point.sums.received to moss).forEachIndexed { j,(value,color)->
                if (value!=0L) {
                    val h=(abs(value)*scale).coerceAtLeast(1f)
                    box(if(j==0) mid-bw-1.3f else mid+1.3f,if(value>0)zero-h else zero,bw,h,color,min(h/2f,2.5f))
                }
            }
            centered(point.tick,mid,430f,9f,muted,step-2)
        }
        val before=d.spec.previous
        val comparison=if(d.previous.count==0)"对照区间没有已确认的收支"
            else "净支出比对照区间"+(if(t.expense>=d.previous.expense)"增加 " else "减少 ")+money(abs(t.expense-d.previous.expense))+" 元"
        box(36f,449f,523f,32f,mist,7f)
        text(comparison,46f,469f,10f,green,true,limit=286f)
        right("${before.start} 至 ${before.endInclusive}",549f,469f,9f,muted,width=210f)
        heading("分类汇总",510f)
        right("单位为人民币元",559f,510f,9f,muted)
        categoryTable(report.byCategory.take(7),522f)
        val footer="退款按到账日期抵扣支出。待确认 ${d.pending} 笔，未计入收支。"
        text(footer,36f,768f,9f,muted,limit=338f)
        if (d.byCategory.size>7) right("其余分类见下页",559f,768f,9f,green)
        if(d.budget>0) {
            val balance=d.budget-t.expense
            val msg="月预算 "+money(d.budget)+" 元    "+(if(balance>=0)"剩余 " else "超出 ")+money(abs(balance))+" 元"
            text(msg,36f,784f,9f,green,true,limit=508f)
        }
    }
    private fun details(rows:List<Entry>,index:Int) {
        text("收支明细",36f,89f,22f,ink,true)
        right(report.spec.subtitle,559f,88f,10f,green,width=245f)
        box(36f,107f,523f,27f,mist,5f)
        listOf(44f to "时间",157f to "类型",203f to "分类",278f to "商户或对方",400f to "来源")
            .forEach { (x,label)->text(label,x,125f,9f,green,true) }
        right("金额（元）",550f,125f,9f,green,true)
        rows.forEachIndexed { i,e->
            val y=155f+29f*i
            text(e.at.displayDate(),44f,y,9.4f,muted,limit=105f)
            text(e.kind.label,157f,y,10f,if(e.kind==Kind.OUT)ink else green)
            text(e.category,203f,y,10f,limit=68f)
            text(e.who.ifEmpty{"-"},278f,y,10f,limit=110f)
            text(e.source,400f,y,9.5f,muted,limit=62f)
            right(money(e.amount),550f,y,10f,if(e.kind==Kind.OUT)ink else green,true,85f)
            rule(y+10f)
        }
        text("第 ${index+1} 至 ${index+rows.size} 笔，共 ${report.rows.size} 笔。此表不包含备注。",36f,774f,9f,muted)
    }
    fun write(output: OutputStream, includeRows: Boolean) {
        count=0
        val extra=report.appendices(includeRows)
        val lines=if(includeRows)report.rows.chunked(21) else emptyList()
        val pages=1+extra.size+lines.size
        val doc=PdfDocument()
        try {
            page(doc,pages){overview()}
            extra.forEach { group -> page(doc,pages) {
                var y=88f
                right("单位为人民币元",559f,y,9f,muted)
                group.forEach { section ->
                    heading(section.title,y)
                    categoryTable(section.rows,y+14f,section.label)
                    y+=section.height
                }
            } }
            lines.forEachIndexed { index,rows -> page(doc,pages){ details(rows,index*21) } }
            doc.writeTo(output)
        } finally { doc.close() }
    }
}
