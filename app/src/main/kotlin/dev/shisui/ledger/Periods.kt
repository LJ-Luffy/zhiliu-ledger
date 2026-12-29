package dev.shisui.ledger

import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.YearMonth

fun timeWindow(period: Int,day: LocalDate): ClosedRange<LocalDate> = when(period){
    0 -> day..day
    1 -> day.minusDays(day.dayOfWeek.value-1L)..day.plusDays(7L-day.dayOfWeek.value)
    2 -> day.withDayOfMonth(1)..YearMonth.from(day).atEndOfMonth()
    else -> day.withDayOfYear(1)..day.withDayOfYear(day.lengthOfYear())
}
fun shiftPeriod(period: Int,day: LocalDate,n: Long): LocalDate = when(period){
    0 -> day.plusDays(n)
    1 -> day.plusWeeks(n)
    2 -> day.plusMonths(n)
    else -> day.plusYears(n)
}
fun periodName(period: Int,day: LocalDate): String {
    val w=timeWindow(period,day)
    fun LocalDate.md() = "${monthValue}月${dayOfMonth}日"
    return when(period) {
        0 -> "${day.year}年${day.md()}"
        1 -> if(w.start.year!=w.endInclusive.year) "${w.start} – ${w.endInclusive}"
            else "${w.start.year}年${w.start.md()} – ${w.endInclusive.md()}"
        2 -> "${day.year} 年 ${day.monthValue} 月"
        else -> "${day.year} 年"
    }
}

data class ReportSpec(val period: Int, val start: LocalDate, val end: LocalDate) {
    init { require(period in 0..4 && start<=end) }
    val interval get()=start..end
    val days get()=end.toEpochDay()-start.toEpochDay()+1
    val previous: ClosedRange<LocalDate> get() {
        if (period==4) return start.minusDays(days)..start.minusDays(1)
        val w=timeWindow(period,start.minusDays(1))
        return if (timeWindow(period,start).endInclusive==end) w
        else w.start..minOf(w.start.plusDays(days-1),w.endInclusive)
    }
    val title get()=listOf("收支日报","收支周报","收支月报","收支年报","自选收支报告")[period]
    val subtitle get()=if(start==end) start.toString() else "$start 至 $end"
    fun file(ext: String) = "知流记账-$title-$start"+(if(end==start)"" else "_$end")+".$ext"
}

fun reportRange(period: Int,focus: LocalDate,first: LocalDate,last: LocalDate,today: LocalDate): ReportSpec {
    if(period==4) return ReportSpec(4,first,last)
    val range=timeWindow(period,minOf(focus,today))
    return ReportSpec(period,range.start,minOf(range.endInclusive,today))
}

/** Calendar days may last 23 or 25 hours. Capture the current zone once per query. */
internal fun ClosedRange<LocalDate>.timestamps(zone:ZoneId=ZoneId.systemDefault()):LongRange =
    start.atStartOfDay(zone).toInstant().toEpochMilli() until
        endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

data class Breakdown(val label: String, val sums: Totals, val incomeCount: Int) {
    internal fun count(incoming: Boolean) = if (incoming) incomeCount else sums.count - incomeCount
    internal fun amount(incoming: Boolean) = if (incoming) sums.received else sums.expense
}
class MoneyReport(val spec: ReportSpec,ledger: Ledger) {
    private val zone=ZoneId.systemDefault()
    private val window=spec.interval.timestamps(zone)
    val rows=ledger.timeline.inRange(window)
    val totals=rows.totals()
    val pending=ledger.pending.count { it.at in window }
    val previous=spec.previous.timestamps(zone).let { period -> ledger.timeline.inRange(period).totals() }
    val mean=java.math.BigDecimal.valueOf(totals.expense).divide(java.math.BigDecimal.valueOf(spec.days),0,java.math.RoundingMode.HALF_UP).longValueExact()
    private val dates=ArrayList<LocalDate>(rows.size)
    val daysWithRecords:Int
    init {
        // Most payments fall on a day already visited. Rows are in descending order.
        var start=Long.MAX_VALUE
        var day=spec.end
        var count=0
        for (row in rows) {
            if(row.at<start) {
                day=Instant.ofEpochMilli(row.at).atZone(zone).toLocalDate()
                start=day.atStartOfDay(zone).toInstant().toEpochMilli()
                count++
            }
            dates.add(day)
        }
        daysWithRecords=count
    }
    val byCategory=breakdown { it.category }
    val bySource=breakdown { it.source }
    val outTop=rows.filter { it.kind==Kind.OUT }.maxByOrNull { it.amount }
    val buckets=makeBuckets()
    val budget=if (spec.period==2) ledger.profile.limit(YearMonth.from(spec.start)) else 0L

    private fun breakdown(slot: (Entry)->String) = rows.groupBy(slot)
        .map { (name,items) -> Breakdown(name,items.totals(),items.count { it.kind==Kind.IN }) }
        .sortedWith(compareByDescending<Breakdown> { it.sums.expense }.thenByDescending { it.sums.received }.thenBy { it.label })
    private fun makeBuckets(): List<TrendPoint> {
        if (spec.period==0 || (spec.period==4 && spec.days==1L)) {
            val groups=rows.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).hour/4 }
            return List(6) { i->TrendPoint("${i*4}时","${i*4} - ${i*4+3} 时",groups[i].orEmpty()) }
        }
        if (spec.period==3) {
            val groups=rows.indices.groupBy({ dates[it].monthValue },{ rows[it] })
            return (1..spec.end.monthValue).map { m->TrendPoint("$m","${m}月",groups[m].orEmpty()) }
        }
        val span=when {
            spec.period==1 || spec.days<=7 -> 1L
            spec.period==2 -> 5L
            else -> (spec.days+6)/7
        }
        val firstDay=spec.start.toEpochDay()
        val groups=rows.indices.groupBy({ (dates[it].toEpochDay()-firstDay)/span }, { rows[it] })
        val count=((spec.days+span-1)/span).toInt()
        return List(count) { i->
            val first=spec.start.plusDays(i*span)
            val last=minOf(first.plusDays(span-1),spec.end)
            val short=when {
                spec.period==1 -> first.weekday().takeLast(1)
                spec.period==2 || spec.days<=7 -> "${first.dayOfMonth}日"
                spec.days>365 -> "#${i+1}"
                else->"${first.monthValue}/${first.dayOfMonth}"
            }
            val long=when {
                first==last -> "${first.monthValue}月${first.dayOfMonth}日"
                spec.days>365 -> "$first 至 $last"
                else->"${first.monthValue}/${first.dayOfMonth} - ${last.monthValue}/${last.dayOfMonth}"
            }
            TrendPoint(short,long,groups[i.toLong()].orEmpty())
        }
    }
}

/** Keep each small table together. Tall tables break only between complete rows. */
data class ReportTable(val title:String,val label:String,val rows:List<Breakdown>) {
    val height get()=72+27*rows.size
}

fun MoneyReport.appendices(detail:Boolean):List<List<ReportTable>> {
    if(rows.isEmpty() || (!detail && byCategory.size<=7 && spec.period!=3 && spec.days<=31))return emptyList()
    val result=mutableListOf<List<ReportTable>>()
    val page=mutableListOf<ReportTable>()
    val available=700
    fun commit() {
        if(page.isNotEmpty())result+=page.toList()
        page.clear()
    }
    fun table(name:String,header:String,lines:List<Breakdown>) {
        val maxRows=(available-72)/27
        lines.chunked(maxRows).forEachIndexed { i,chunk->
            val block=ReportTable(if(i==0)name else name.removeSuffix("（续）")+"（续）",header,chunk)
            if(page.sumOf {it.height}+block.height>available)commit()
            page+=block
        }
    }
    table("分类汇总（续）","分类",byCategory.drop(7))
    table("收支来源","来源",bySource)
    table(when(spec.period) { 0->"分时汇总";1->"每日汇总";3->"每月汇总";else->"分段汇总" },"时段",
        buckets.map { point-> Breakdown(point.label,point.sums,point.incomeCount) })
    commit()
    return result
}
