package dev.shisui.ledger

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

const val LIMIT_FEN = 99_999_999_999L
const val MAX_ENTRIES = 100_000
const val MANUAL = "手动"
const val SMS = "银行短信"
const val WECHAT = "微信"
const val ALIPAY = "支付宝"
const val CMB = "招商银行"
const val BOCOM = "交通银行"
const val UNION = "云闪付"

val channels = listOf(MANUAL, WECHAT, ALIPAY, CMB, BOCOM, UNION, "现金", "掌上生活", "买单吧", "其他")
val spendCategories = listOf("餐饮","购物","交通","日用","住房","娱乐","医疗","通讯","学习","旅行","转账","红包","人情","宠物","其他")
val earnCategories = listOf("工资","奖金","副业","理财","转账","红包","其他")

enum class Kind(val label: String) { OUT("支出"), IN("收入"), REFUND("退款") }

private val moneyPattern=Regex("""\d{1,9}(?:\.\d{0,2})?""")
fun cents(input: String): Long? {
    val s = input.trim()
    if (!moneyPattern.matches(s)) return null
    return runCatching { BigDecimal(s).movePointRight(2).longValueExact() }.getOrNull()?.takeIf { it in 1..LIMIT_FEN }
}
/** Group the integer digits without rounding an unfinished decimal while typing. */
internal fun typedMoney(raw:String):String {
    if(raw.isEmpty())return "0.00"
    val whole=raw.substringBefore('.')
    return whole.reversed().chunked(3).joinToString(",").reversed()+raw.drop(whole.length)
}

fun money(value: Long, group: Boolean = true): String {
    val plain = BigDecimal.valueOf(value, 2).toPlainString()
    if (!group) return plain
    return (if (value < 0) "−" else "") + typedMoney(plain.removePrefix("-"))
}
fun shortMoney(value: Long): String = when {
    kotlin.math.abs(value) >= 100_000_000_00L -> BigDecimal.valueOf(value, 10).setScale(1,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+"亿"
    kotlin.math.abs(value) >= 1_000_000L -> BigDecimal.valueOf(value, 6).setScale(1,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+"万"
    else -> BigDecimal.valueOf(value, 2).stripTrailingZeros().toPlainString()
}
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
fun Long.date(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
fun Long.time(): LocalTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalTime()
fun Long.hm() = time().format(clockFormat)
fun LocalDate.stamp(time: LocalTime = LocalTime.MIDNIGHT) = atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
fun LocalDate.weekday() = "周" + "一二三四五六日"[dayOfWeek.value-1]
fun LocalDate.heading(today: LocalDate = LocalDate.now()) = when (this) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    else -> (if (year != today.year) "${year}年" else "") + "${monthValue}月${dayOfMonth}日"
}
fun Long.displayDate() = "${date()} ${hm()}"
fun now() = System.currentTimeMillis()

// Match the same canonical, lower-case UUID form as UUID.fromString(id).toString()
// without allocating UUIDs and formatted strings for every row on each open.
private fun Char.isHexDigit()=this in '0'..'9' || this in 'a'..'f'
private fun String.isCanonicalId():Boolean {
    if(length!=36)return false
    for(i in indices) {
        if(i==8 || i==13 || i==18 || i==23) { if(this[i]!='-')return false }
        else if(!this[i].isHexDigit())return false
    }
    return true
}
private fun String.validDigest()=isEmpty() || (length==64 && all { it.isHexDigit() })

// All amounts are non-negative integer fen. A missing amount is allowed only for review.
data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val at: Long = now(),
    val kind: Kind,
    val amount: Long,
    val category: String,
    val who: String = "",
    val memo: String = "",
    val source: String = MANUAL,
    val event: String = "",         // Digest of a specific notification, never its raw text
    val trade: String = "",         // Digest of a scoped transaction reference if available
    val via: String = "",
    val review: String = "",
    val parent: String = "",        // Corroborating message. May be detached by the user.
    val deleted: Long = 0,
    val modified: Long = now(),
    val distinct: Boolean = false,
    val account: String = "",
    // Optional receipt evidence. Older backups omit all three. The app never
    // stores an Android notification key or a payment reference in plain text.
    val rail:String = "",            // Wallet named alongside a funding bank
    val deliveryKey:String = "",     // Android slot/time when trade also depends on an ID or merchant
    val orderKey:String = ""         // Explicit merchant order or refund reference, hashed
) {
    val active get() = deleted == 0L
    val posted get() = active && review.isEmpty() && parent.isEmpty()
    val automatic get() = event.isNotEmpty()
    // A redacted receipt must still have a meaningful title. Keep generated labels out of
    // the stored merchant field so that they never become merchant categorisation rules.
    val name get() = who.ifBlank { memo.ifBlank {
        when {
            category!="其他" -> category
            source!=MANUAL -> source + when(kind) {
                Kind.OUT -> "支出"
                Kind.IN -> "收款"
                Kind.REFUND -> "退款"
            }
            kind==Kind.REFUND -> "退款到账"
            else -> "其他"+kind.label
        }
    } }
    val timelineNote get() = when {
        kind==Kind.REFUND && (name==category || name.contains("退款")) -> "已抵扣支出"
        name==category -> kind.label
        category=="其他" && who.isBlank() && memo.isBlank() -> if(automatic)"通知记账" else "未分类"
        else -> category
    }
    val sourceLabel get() = when {
        automatic -> "$source · 自动识别"
        source==MANUAL -> "手动记账"
        else -> "$source · 手动记录"
    }
    fun matches(query:String,accountName:String):Boolean = query.isBlank() ||
        name.contains(query,true) || category.contains(query,true) || memo.contains(query,true) ||
        kind.label.contains(query,true) || source.contains(query,true) || via.contains(query,true) || rail.contains(query,true) ||
        (via==WECHAT && source in bankSources && "财付通".contains(query)) ||
        accountName.contains(query,true) || (query.any { it.isDigit() } &&
            (at.displayDate().contains(query) || money(amount,false).contains(query.replace(",",""))))
    val signed get() = (if (kind == Kind.OUT) "−" else "+") + money(amount)
    val day get() = at.date()
    fun checkValid(): Entry {
        require(id.isCanonicalId())
        require(at in 0..253402214399999L && modified in 0..253402214399999L && deleted in 0..253402214399999L)
        require(amount in 1..LIMIT_FEN || (amount == 0L && review.isNotBlank()))
        require(category.isNotBlank() && category.length <= 32 && source.isNotBlank() && source.length <= 50)
        require(who.length <= 80 && memo.length <= 500 && via.length <= 60 && review.length <= 90)
        require(account.isEmpty() || validAccount(account))
        require(parent.isEmpty() || (parent != id && parent.length == 36 && review.isEmpty()))
        require(event.validDigest() && trade.validDigest() && deliveryKey.validDigest() && orderKey.validDigest())
        require(rail.length<=50)
        return this
    }
}

data class Profile(
    val budget: Long = 0,
    val budgets: Map<String, Long> = emptyMap(),
    val rules: Map<String,String> = emptyMap(),
    val customSpend: List<String> = emptyList(),
    val customIncome: List<String> = emptyList(),
    val opening: Map<String,Long> = emptyMap()
) {
    fun limit(month: YearMonth) = budgets[month.toString()] ?: budget
    /** A value of zero explicitly suspends a month. Only restoring removes an override. */
    internal fun withBudget(month: YearMonth?, value: Long): Profile {
        require(value in 0..LIMIT_FEN)
        return if (month == null) copy(budget = value)
        else copy(budgets = budgets + (month.toString() to value))
    }
    internal fun restoreBudget(month: YearMonth) = copy(budgets = budgets - month.toString())
    fun categories(kind: Kind) = if (kind == Kind.IN) earnCategories.dropLast(1) + customIncome + "其他"
        else spendCategories.dropLast(1) + customSpend + "其他"
    fun checkValid(): Profile {
        require(budget in 0..LIMIT_FEN && budgets.size <= 2000)
        budgets.forEach { (m,v) -> YearMonth.parse(m); require(v in 0..LIMIT_FEN) }
        require(rules.size <= 3000 && rules.all { it.key.length in 1..100 && it.value.length in 1..32 })
        require(opening.size<=150 && opening.all { validAccount(it.key) && it.value in -LIMIT_FEN..LIMIT_FEN })
        listOf(customSpend,customIncome).forEach { list ->
            require(list.size <= 80 && list.distinct().size == list.size && list.all { it.isNotBlank() && it.length <= 16 })
        }
        return this
    }
}

data class Ledger(val entries: List<Entry> = emptyList(), val profile: Profile = Profile()) {
    val posted by lazy { entries.filter { it.posted } }
    internal val timeline by lazy { EntryTimeline(posted) }
    val pending by lazy { entries.filter { it.active && it.review.isNotBlank() } }
    val trash by lazy { entries.filterNot { it.active }.sortedByDescending { it.deleted } }
    val byId by lazy { entries.associateBy { it.id } }
    val evidence by lazy { entries.filter { it.active && it.parent.isNotBlank() }.groupBy { it.parent } }
    val balances by lazy {
        val groups=posted.groupBy { accountFor(it) }
        (groups.keys+profile.opening.keys).map { name->
            val items=groups[name].orEmpty()
            Balance(name,profile.opening[name] ?: 0L,items)
        }.sortedByDescending { it.entries.firstOrNull()?.at ?: 0L }
    }
    val balance get()=balances.sumOf { it.balance }
    /** Search linked receipts as well, but return only the posted row and count it once. */
    fun matchesReceipt(entry:Entry,query:String):Boolean = entry.matches(query,accountFor(entry)) ||
        evidence[entry.id].orEmpty().any { it.matches(query,accountFor(it)) }

    /** A warning only. Equal refunds can be legitimate, so never merge them on this heuristic. */
    fun similarRefund(row:Entry,manualOnly:Boolean=false):Entry? {
        if(row.kind!=Kind.REFUND || row.amount<=0)return null
        val account=accountFor(row)
        return entries.firstOrNull { other->
            other.kind==Kind.REFUND && (!manualOnly || !other.automatic) && other.active && other.parent.isEmpty() && other.id!=row.id &&
                other.amount==row.amount && kotlin.math.abs(row.at-other.at)<=86_400_000L &&
                (other.who.isBlank() || row.who.isBlank() || row.who==other.who) &&
                (account==MANUAL || accountFor(other)==account || accountFor(other)==MANUAL)
        }
    }
    fun accountFor(entry: Entry): String {
        if(entry.account.isNotBlank()) return entry.account
        // Only a named funding bank, or a linked bank receipt, takes priority over the wallet.
        fun bank(e:Entry): String?=when {
            e.source=="工银融e联" -> "工商银行"
            bankName(e.source)!=null ->e.source
            bankName(e.via)!=null ->e.via
            else ->null
        }
        val linked=evidence[entry.id].orEmpty()
        return bank(entry) ?: linked.firstNotNullOfOrNull { bank(it) }
            ?: if(entry.source in orderSources) {
                entry.via.takeIf { it in walletSources } ?: linked.firstOrNull { it.source in walletSources }?.source ?: entry.source
            } else entry.source
    }
    fun checkValid(): Ledger {
        require(entries.size <= MAX_ENTRIES && byId.size == entries.size)
        profile.checkValid()
        for (e in entries) {
            e.checkValid()
            if (e.parent.isNotEmpty()) require(byId[e.parent]?.parent == "")
        }
        return this
    }
    // A cheap proof of provenance for one primary row. It never owns an older ledger
    // or a mutable change log. copy(), imports and compound edits lose this shortcut.
    // Identity for UI work keyed to a snapshot, without hashing every entry on a keystroke.
    internal val version=Any()
    private var mutation:Mutation?=null
    internal class Mutation(val base:Any,val entry:Entry,val existing:Boolean)
    internal fun singleChangeFrom(previous:Ledger):Mutation? =
        mutation?.takeIf { it.base===previous.version && profile===previous.profile }

    fun change(vararg updated: Entry): Ledger {
        if(updated.size==1) {
            val row=updated[0]
            val result=ArrayList<Entry>(entries.size+1)
            var inserted=false
            var replaced=false
            var ordered=true
            var last=Long.MAX_VALUE
            for (entry in entries) {
                if(entry.id==row.id) {
                    require(!replaced)
                    replaced=true
                    continue
                }
                if(!inserted && entry.at<=row.at) {
                    result.add(row)
                    inserted=true
                }
                if(entry.at>last)ordered=false
                last=entry.at
                result.add(entry)
            }
            if(!ordered) {
                // Accept unsorted input in the model and keep the new row first on ties.
                if(inserted)result.remove(row)
                result.add(0,row)
                result.sortByDescending { it.at }
            } else if(!inserted)result.add(row)
            return copy(entries=java.util.Collections.unmodifiableList(result)).also {
                // A primary row cannot introduce a dangling parent or a link cycle.
                if(row.parent.isEmpty())it.mutation=Mutation(version,row,replaced)
            }
        }
        val ids = updated.mapTo(HashSet()) { it.id }
        return copy(entries=(updated.toList() + entries.filterNot { it.id in ids }).sortedByDescending { it.at })
    }
}

/** Group contiguous payments by local day without allocating a zoned date for
 * every row. Trash is sorted by deletion time, so also allow out-of-order days. */
internal fun List<Entry>.groupByDay(zone:ZoneId=ZoneId.systemDefault()):Map<LocalDate,List<Entry>> {
    val result=linkedMapOf<LocalDate,MutableList<Entry>>()
    var span=LongRange.EMPTY
    var bucket:MutableList<Entry>?=null
    for(entry in this) {
        if(entry.at !in span) {
            val day=Instant.ofEpochMilli(entry.at).atZone(zone).toLocalDate()
            bucket=result.getOrPut(day){ArrayList()}
            span=(day..day).timestamps(zone)
        }
        bucket!!.add(entry)
    }
    return result
}

fun validAccount(s:String)=s.isNotBlank() && s.length<=50 && s==s.trim() && s.none { it.isISOControl() }
data class Balance(val name:String,val initial:Long,val entries:List<Entry>) {
    internal val timeline by lazy { EntryTimeline(entries) }
    val totals=entries.totals()
    val balance=initial+totals.net
}

data class Totals(val paid: Long, val received: Long, val refunds: Long, val count: Int) {
    val expense get() = paid - refunds
    val net get() = received - expense
}
fun Iterable<Entry>.totals(): Totals {
    var paid=0L; var received=0L; var refunds=0L; var count=0
    for (entry in this) if (entry.posted) {
        when (entry.kind) {
            Kind.OUT -> paid += entry.amount
            Kind.IN -> received += entry.amount
            Kind.REFUND -> refunds += entry.amount
        }
        count++
    }
    return Totals(paid,received,refunds,count)
}
