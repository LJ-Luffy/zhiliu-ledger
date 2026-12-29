package dev.shisui.ledger

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

@Composable fun CalendarPage() {
    val n = nav
    val b = book
    val month = n.month
    val selected = n.selectedDay
    val entries = remember(b, n.accountFilter) { b.timelineFor(n.accountFilter) }
    val current = remember(month, entries) { entries.within(month.atDay(1), false) }
    val days = remember(current) { current.groupByDay() }
    val sums = remember(days) { days.mapValues { it.value.totals() } }
    val dayRows = days[selected].orEmpty()
    val monthly = remember(current) { current.totals() }
    val list = tabListState(Page.CALENDAR)
    var picker by remember { mutableStateOf(false) }
    var accounts by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf<Entry?>(null) }
    val haptic = LocalHapticFeedback.current
    val first = YearMonth.of(1971, 1)
    val last = YearMonth.from(n.today)
    fun change(target: YearMonth) {
        if (target in first..last && target != n.month) {
            n.setPeriod(target)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    var previous by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (previous != selected && list.firstVisibleItemIndex > 0) list.scrollToItem(0)
        previous = selected
    }
    val calendar: @Composable () -> Unit = {
        BoxCard(padding = 11) {
            PeriodSelector("${month.year}年${month.monthValue}月", month > first, month < last,
                previous = { change(month.minusMonths(1)) }, next = { change(month.plusMonths(1)) }) { picker = true }
            Row(Modifier.fillMaxWidth()) {
                "一二三四五六日".forEach { FitLabel(it.toString(),13,Modifier.weight(1f),ink.faint) }
            }
            Gap(7)
            Box(Modifier.fillMaxWidth().pointerInput(month) {
                var dx = 0f
                detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                    if (abs(dx) > 45.dp.toPx()) change(month.plusMonths(if (dx > 0) -1L else 1L))
                }) { pointer, shift -> pointer.consume(); dx += shift }
            }) {
                AnimatedContent(month, transitionSpec = {
                    val sign = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(205)) { sign * it / 4 } + fadeIn(tween(165,40))) togetherWith
                        (slideOutHorizontally(tween(150)) { -sign * it / 4 } + fadeOut(tween(120)))
                }, label = "切换月份") { m ->
                    // The outgoing page still needs its own totals during the slide.
                    val amounts = remember(m,entries) {
                        if (m == month) sums
                        else entries.within(m.atDay(1),false).groupByDay().mapValues { it.value.totals() }
                    }
                    MonthGrid(m,amounts)
                }
            }
            Gap(9)
            Hairline()
            Gap(11)
            Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                listOf("月净支出" to monthly.expense, "月收入" to monthly.received).forEachIndexed { i, pair ->
                    val tint = if (i == 0) ink.expense else ink.gain
                    val amount = n.yuan(pair.second)
                    val big = maxOf(n.yuan(monthly.expense).length, n.yuan(monthly.received).length) >= 10 ||
                        LocalDensity.current.fontScale > 1.17f
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorKey(pair.first, tint)
                            if (!big) {
                                Space(6)
                                AmountText(amount, 14, weight = FontWeight.SemiBold, tracking = -.23)
                            }
                        }
                        if (big) {
                            Gap(4)
                            AmountText(amount, 15, modifier = Modifier.fillMaxWidth(), tracking = -.23)
                        }
                    }
                }
            }
            Gap(3)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Top("收支日历", false) {
            if (selected != n.today) TextButton(onClick = { n.setDate(n.today); n.returnTop = Page.CALENDAR }) {
                Glyph(R.drawable.g_undo_2, 16, ink.primary)
                Space(4)
                Txt("今天", 14, ink.primary, FontWeight.Medium)
            }
            RoundAction(R.drawable.g_wallet, "筛选账户", ink.primary, if(n.accountFilter.isEmpty())Color.Transparent else ink.soft) {
                accounts = true
            }
            MaskButton()
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 556.dp && maxHeight < 520.dp
            val pad = if (wide) 10.dp else 16.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = pad, bottom = 18.dp)) {
                        calendar()
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = list,
                    contentPadding = PaddingValues(pad, 3.dp, pad, 22.dp)) {
                    if (n.accountFilter.isNotEmpty()) item("filter") {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(ink.soft)
                            .clickable { n.accountFilter = "" }.heightIn(min = 48.dp).padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Txt("仅看 " + n.accountFilter, 14, ink.primary, modifier = Modifier.weight(1f), lines = 2)
                            Glyph(R.drawable.g_x, 16, ink.primary, "显示全部账户")
                        }
                        Gap(10)
                    }
                    if (!wide) item("calendar") { calendar(); Gap(10) }
                    item("day") {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Heading(selected.heading(n.today) + " · " + selected.weekday(), 18,
                                Modifier.weight(1f), lines = 2)
                            TextButton(onClick = { n.editor(d = selected) }, contentPadding = PaddingValues(horizontal = 3.dp)) {
                                Glyph(R.drawable.g_plus,16,ink.primary)
                                Space(3)
                                Txt("补记",14,ink.primary,FontWeight.Medium)
                            }
                        }
                        val sum = sums[selected]
                        if (sum == null) BoxCard { EmptyState("当天没有收支", "", R.drawable.g_calendar_days, true) }
                        else {
                            Txt("净支出 ${n.yuan(sum.expense)}　收入 ${n.yuan(sum.received)}", 14, ink.faint,
                                modifier = Modifier.padding(start = 3.dp), lines = 4)
                            Gap(12)
                        }
                    }
                    itemsIndexed(dayRows, key = { _, e -> e.id }) { i, e ->
                        val t = if (i == 0) 19.dp else 0.dp
                        val u = if (i == dayRows.lastIndex) 19.dp else 0.dp
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(t,t,u,u)).background(ink.paper)) {
                            TimelineEntry(e, i == 0, i == dayRows.lastIndex) { quick = e }
                        }
                    }
                }
            }
        }
    }
    quick?.let { QuickActions(it) { quick = null } }
    if (accounts) AccountSelector { accounts = false }
    if (picker) MonthPicker(month, { picker = false }) { change(it); picker = false }
}

@Composable private fun MonthGrid(month: YearMonth, sums: Map<LocalDate,Totals>) {
    val n = nav
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val span = maxWidth.value / LocalDensity.current.fontScale
        val dots = n.masked || span < 279f
        val height = if (dots) 51.dp else 61.dp
        val daySize = if (span < 177f) 12 else 16
        Column {
            val offset = month.atDay(1).dayOfWeek.value - 1
            repeat((offset + month.lengthOfMonth() + 6) / 7) { r ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { i ->
                        val day = r * 7 + i - offset + 1
                        if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                        else {
                            val date = month.atDay(day)
                            val sum = sums[date]
                            val active = date == n.selectedDay
                            val enabled = month == n.month && date <= n.today
                            val desc = buildString {
                                append(date.toString())
                                if (sum != null) {
                                    append("，${sum.count}笔")
                                    if (!n.masked) append("，净支出${n.yuan(sum.expense)}，收入${n.yuan(sum.received)}")
                                }
                            }
                            val tile = RoundedCornerShape(14.dp)
                            Column(Modifier.weight(1f).padding(.5.dp).clip(tile)
                                .background(if (active) ink.primary else if (date == n.today) ink.soft else Color.Transparent)
                                .selectable(active, enabled = enabled) {
                                    if (!active) {
                                        n.selectedDay = date
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }.semantics(mergeDescendants = true) { contentDescription = desc }
                                .heightIn(min = height).padding(horizontal = 1.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                AmountText(day.toString(), daySize, when {
                                    active -> ink.onPrimary
                                    !enabled -> ink.faint.copy(alpha = .46f)
                                    else -> ink.text
                                }, weight = if (active || date == n.today) FontWeight.Bold else FontWeight.Medium)
                                Gap(if (dots) 6 else 3)
                                if (sum != null) {
                                    val expense = sum.paid != 0L || sum.refunds != 0L
                                    if (dots) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            if (expense) DayMarker(false, if (active) ink.onPrimary else ink.expense)
                                            if (sum.received != 0L) DayMarker(true, if (active) ink.onPrimary else ink.gain)
                                        }
                                    } else {
                                        if (expense) AmountText(shortMoney(sum.expense), 11,
                                            if (active) ink.onPrimary else ink.expense, weight = FontWeight.SemiBold, minSize = 7)
                                        if (sum.received > 0L) AmountText("+" + shortMoney(sum.received), 11,
                                            if (active) ink.onPrimary else ink.gain, weight = FontWeight.SemiBold, minSize = 7)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Distinct marks even on the single-colour selection pill, or when amounts are hidden. */
@Composable private fun DayMarker(income: Boolean, color: Color) {
    Canvas(Modifier.size(10.dp)) {
        val end = 3.25.dp.toPx()
        val horizontal = Offset(end, 0f)
        val vertical = Offset(0f, end)
        drawLine(color, center - horizontal, center + horizontal, 1.6.dp.toPx(), StrokeCap.Round)
        if (income) drawLine(color, center - vertical, center + vertical, 1.6.dp.toPx(), StrokeCap.Round)
    }
}
