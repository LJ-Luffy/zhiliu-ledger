package dev.shisui.ledger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Search and period drill-down share the same display, while keeping their distinct scopes. */
@Composable fun EntriesPage(page: Page) {
    val n = nav
    val b = book
    val limited = page == Page.BILLS
    val searchable = page == Page.SEARCH || limited
    val review = page == Page.TRASH || page == Page.PENDING
    val request = when (page) {
        Page.BILLS -> EntryQuery(page, n.billFilter, n.billQuery.trim(), account = n.accountFilter,
            day = n.selectedDay, daily = n.dayMode)
        Page.SEARCH -> EntryQuery(page, n.searchFilter, n.query.trim())
        Page.CATEGORY -> EntryQuery(page, spec = n.reportSpec(), income = n.statIncome,
            category = n.category, byChannel = n.byChannel)
        else -> EntryQuery(page)
    }
    val sections = if (b.entries.size < 600) remember(request, b.version) { request.evaluate(b) }
    else key(request, b.version) {
        produceState<EntrySections?>(null) {
            value = withContext(Dispatchers.Default) { request.evaluate(b) { ensureActive() } }
        }.value
    }
    val list = rememberLazyListState()
    var previous by remember { mutableStateOf(request) }
    LaunchedEffect(request) {
        if (previous != request) list.requestScrollToItem(0)
        previous = request
    }
    val title = when (page) {
        Page.PENDING -> "待确认"
        Page.TRASH -> "回收站"
        Page.CATEGORY -> n.category + "明细"
        Page.BILLS -> n.periodLabel() + "账单"
        else -> "搜索账目"
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val short = maxHeight < 412.dp
        val wide = maxWidth >= 575.dp && short
        val tight = maxHeight < 220.dp
        val pad = if (maxWidth < 350.dp) 12.dp else 17.dp
        Column(Modifier.fillMaxSize()) {
            if (!short || !searchable) Top(title) { MaskButton() }
            if (searchable) {
                val labels = listOf("全部", if (limited) "净支出" else "支出", "收入", "退款")
                val filter: (Int) -> Unit = { if (limited) n.billFilter = it else n.searchFilter = it }
                Row(Modifier.fillMaxWidth().padding(start = if(short) 3.dp else pad, end = pad,
                    top = if (short) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (short) RoundAction(R.drawable.g_chevron_left,"返回",size=24) { n.back() }
                    Column(Modifier.weight(1f)) {
                        FindBar(if (limited) n.billQuery else n.query, global = !limited, compact = true) {
                            if (limited) n.billQuery = it else n.query = it
                        }
                    }
                    if (wide) {
                        Space(12)
                        Column(Modifier.weight(1.04f)) { Segments(labels, request.filter, filter) }
                    }
                }
                if (!wide && !tight) {
                    Column(Modifier.padding(horizontal = pad)) {
                        Gap(9)
                        Segments(labels, request.filter, filter)
                    }
                }
            }
            if (sections == null) {
                Gap(12)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal=pad),color=ink.primary)
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list,
                    contentPadding = PaddingValues(pad, 8.dp, pad, 24.dp)) {
                    if (!wide && tight && searchable) item("compact-filter") {
                        Segments(listOf("全部", if (limited) "净支出" else "支出", "收入", "退款"), request.filter) {
                            if (limited) n.billFilter = it else n.searchFilter = it
                        }
                    }
                    if (review && sections.days.isNotEmpty()) item("review") {
                        Note(if (page == Page.PENDING) "核对金额和是否重复，确认前不计入收支。"
                            else "这里的记录不计入收支，点开可以恢复。")
                    }
                    if (!review && sections.days.isNotEmpty()) item("totals") {
                        QueryTotals(sections.totals, request)
                    }
                    if (sections.days.isEmpty()) item("empty") {
                        EmptyState(when (page) {
                            Page.PENDING -> "没有待确认的记录"
                            Page.TRASH -> "回收站是空的"
                            else -> "没有符合条件的记录"
                        }, if(searchable) "试试其他关键词或收支类型" else "",
                            if(searchable)R.drawable.g_search else R.drawable.g_inbox)
                    }
                    entryGroups(sections.days, n.today, review)
                }
            }
        }
    }
}

@Composable private fun QueryTotals(sums: Totals, request: EntryQuery) {
    val n = nav
    val fields = request.summary(sums)
    val account = request.account
    val scale = LocalDensity.current.fontScale
    if (account.isNotEmpty()) {
        Txt("仅看 $account", 14, ink.primary, lines = 2)
        Gap(6)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal=3.dp, vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Txt("共 ${sums.count} 笔", 14, ink.text, FontWeight.Medium)
        fields.forEach { (label, value) ->
            Space(10)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Txt(label, 12, ink.faint)
                Gap(3)
                AmountText(n.yuan(value), if(scale > 1.3f) 16 else 17, tracking = -.34)
            }
        }
    }
    Hairline()
}
