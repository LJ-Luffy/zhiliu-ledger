package dev.shisui.ledger

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.abs

private fun Ink.tone(series: Series) = when (series) {
    Series.INCOME -> gain
    Series.EXPENSE -> if (monochrome) text else primary
    else -> if (monochrome) text else teal
}

@Composable internal fun Trend(report: MoneyReport) {
    val n = nav
    val palette = ink
    val points = report.buckets
    val haptic = LocalHapticFeedback.current
    var series by rememberSaveable { mutableStateOf(Series.EXPENSE) }
    val range = remember(report, series) { SeriesRange(series, points) }
    var choice by rememberSaveable(report.spec, series) { mutableIntStateOf(range.initial) }
    var detail by rememberSaveable(report.spec, series) { mutableStateOf(false) }
    val selected = choice.coerceIn(points.indices)
    val both = series == Series.BOTH
    val masked = n.masked
    fun choose(index: Int) {
        if (index != choice && index in points.indices) {
            choice = index
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    fun focus(target: Series) {
        if (series != target) {
            series = target
            if (target == Series.EXPENSE || target == Series.INCOME) n.statIncome = target == Series.INCOME
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    MetricTabs(report.totals, series, ::focus)
    if (masked) {
        Gap(15)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(palette.pale)
            .clickable(onClickLabel = "显示金额和趋势") { n.toggleMask() }
            .heightIn(min = 92.dp).padding(16.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.g_eye_off, 19, palette.faint)
            Space(8)
            Txt("金额和趋势已隐藏", 14, palette.faint, lines = 2)
        }
        return
    }
    if (report.rows.isEmpty()) {
        Gap(12)
        EmptyState("这段时间没有收支", "点日期可以查看其他时间", R.drawable.g_chart_no_axes_column, true)
        return
    }

    val big = LocalDensity.current.fontScale > 1.45f
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (both) {
            ColorKey("净支出", palette.flowOut)
            Space(9)
            ColorKey("收入", palette.flowIn)
            Spacer(Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f)) { FitLabel(series.title + "趋势", 15, weight = FontWeight.Medium) }
        }
        TextButton(onClick = { focus(if (both) Series.EXPENSE else Series.BOTH) },
            contentPadding = PaddingValues(horizontal = 3.dp), modifier = Modifier.heightIn(min = 48.dp)) {
            Glyph(if (both) R.drawable.g_trending_up else R.drawable.g_chart_no_axes_column, 16, palette.primary)
            Space(5)
            Txt(if (both) (if (big) "趋势" else "看净支出") else (if (big) "对比" else "收支对比"),
                13, palette.primary, FontWeight.Medium)
        }
    }
    Plot(points, series, range, selected, report.spec.period == 3) { choose(it) }
    Gap(11)
    val point = points[selected]
    val count = point.count(series)
    val label = point.label
    val value = if (both) "" else n.yuan(series.amount(point.sums))
    val stacked = both || big || label.length > 13 || value.length + label.length > 30 ||
        (LocalDensity.current.fontScale > 1.31f && label.length > 6)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.pale)
        .clickable(enabled = count > 0, onClickLabel = "查看时段账单") { detail = true }
        .heightIn(min = 50.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Txt(label, 13, weight = FontWeight.Medium, modifier = Modifier.weight(1f, false), lines = 2)
                    Space(6)
                    Txt("$count 笔", 12, palette.faint)
                }
                if (!stacked) {
                    Space(5)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        TrendValue(point.sums, series)
                    }
                }
            }
            if (stacked) {
                Gap(4)
                TrendValue(point.sums, series)
            }
        }
        if (count > 0) {
            Space(5)
            Glyph(R.drawable.g_chevron_right, 15, palette.faint)
        }
    }
    if (range.low < 0L && series != Series.NET) {
        Gap(6)
        Txt("零线以下为净退款", 12, palette.teal)
    }
    if (detail && count > 0) {
        val rows = remember(point, series) { series.included(point.rows) }
        IntervalSheet(label, rows, series) { detail = false }
    }
}

@Composable private fun TrendValue(sums: Totals, series: Series) {
    val n = nav
    if (series == Series.BOTH) {
        val left = n.yuan(sums.expense)
        val right = n.yuan(sums.received)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth.value / LocalDensity.current.fontScale
            val stacked = wide < 211 || maxOf(left.length, right.length) > 11
            @Composable fun item(label: String, value: String, tint: Color, slot: Modifier) {
                Row(slot, verticalAlignment = Alignment.CenterVertically) {
                    Txt(label, 12, ink.faint, FontWeight.Medium)
                    Space(5)
                    Box(Modifier.weight(1f), contentAlignment = if (stacked) Alignment.CenterEnd else Alignment.CenterStart) {
                        AmountText(value, 14, tint, minSize = 9)
                    }
                }
            }
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item("净支出", left, ink.expense, Modifier.fillMaxWidth())
                    item("收入", right, ink.gain, Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    item("净支出", left, ink.text, Modifier.weight(1.09f))
                    item("收入", right, ink.text, Modifier.weight(1f))
                }
            }
        }
    } else AmountText(n.yuan(series.amount(sums)), 16, ink.tone(series), tracking = -.24)
}

@Composable private fun MetricTabs(totals: Totals, series: Series, select: (Series) -> Unit) {
    val n = nav
    val palette = ink
    val fields = listOf(Series.EXPENSE, Series.INCOME, Series.NET)
    val large = LocalDensity.current.fontScale > 1.35f || (!n.masked && fields.any { money(it.amount(totals)).length > 11 })
    @Composable fun metric(field: Series, modifier: Modifier) {
        val active = field == series
        val tint = palette.tone(field)
        val value = field.amount(totals)
        val surface = if (active) tint.copy(alpha = if (palette.dark) .125f else .095f) else Color.Transparent
        val slot = modifier.clip(RoundedCornerShape(14.dp)).background(surface)
            .selectable(active, role = Role.Tab) { select(field) }
            .heightIn(min = 48.dp).padding(horizontal = 7.dp, vertical = 9.dp)
        val label: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    Box(Modifier.size(6.dp).background(tint, CircleShape))
                    Space(5)
                }
                Txt(field.title, 13, if (active) tint else palette.faint, FontWeight.Medium)
            }
        }
        val color = if (active) tint else if (value < 0 && !n.masked) palette.expense else palette.text
        if (large) {
            Row(slot, verticalAlignment = Alignment.CenterVertically) {
                label()
                Space(8)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    AmountText(n.yuan(value), 17, color)
                }
            }
        } else {
            Column(slot) {
                label()
                Gap(5)
                AmountText(n.amount(value), 19, color, Modifier.fillMaxWidth(), tracking = -.49)
            }
        }
    }
    if (large) {
        Column(Modifier.fillMaxWidth().selectableGroup()) { fields.forEach { metric(it, Modifier.fillMaxWidth()) } }
    } else {
        Row(Modifier.fillMaxWidth().selectableGroup()) { fields.forEach { metric(it, Modifier.weight(1f)) } }
    }
}

@Composable private fun Plot(
    points: List<TrendPoint>, series: Series, range: SeriesRange, selected: Int,
    year: Boolean, choose: (Int) -> Unit
) {
    val n = nav
    val palette = ink
    val both = series == Series.BOTH
    val tint = palette.tone(series)
    val height = 135.dp
    val marker by animateFloatAsState(selected.toFloat(),spring(stiffness = 835f,dampingRatio = .95f),label = "时段")
    val pick by rememberUpdatedState(choose)
    // Re-bind after switching periods or metrics, even when both have the same point count.
    // Leave taps to the accessible cells and vertical gestures to the scrolling page.
    BoxWithConstraints(Modifier.fillMaxWidth().pointerInput(range) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var tracking = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                if (!tracking) {
                    if (!change.pressed || abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) >= abs(delta.x)) break
                    if (abs(delta.x) <= viewConfiguration.touchSlop) continue
                    tracking = true
                }
                change.consume()
                pick((change.position.x / size.width * points.size).toInt().coerceIn(points.indices))
                if (!change.pressed) break
            }
        }
    }) {
        Box(Modifier.fillMaxWidth().height(height).drawWithCache {
            val gap = size.width / points.size
            val padding = 12.dp.toPx()
            val available = size.height - padding * 2
            fun y(value: Long) = padding + range.y(value) * available
            val zero = y(0L)
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
            val band = gap.coerceAtMost(68.dp.toPx())
            val focus = Brush.verticalGradient(listOf(palette.soft, palette.soft.copy(alpha = .06f)))
            val shade = Brush.verticalGradient(listOf(tint.copy(alpha = .30f), tint.copy(alpha = .015f)))
            val primary = points.mapIndexed { i, point ->
                Offset((i + .5f) * gap, y(if (both) point.sums.expense else series.amount(point.sums)))
            }
            // Horizontal tangents keep the curve between adjacent samples, without phantom peaks.
            val path = Path().apply {
                moveTo(primary.first().x, primary.first().y)
                for (index in 1..primary.lastIndex) {
                    val a = primary[index - 1]
                    val b = primary[index]
                    cubicTo(a.x + gap * .43f, a.y, b.x - gap * .43f, b.y, b.x, b.y)
                }
            }
            val fill = Path().apply {
                addPath(path)
                lineTo(primary.last().x, zero)
                lineTo(primary.first().x, zero)
                close()
            }
            val stroke = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round)
            onDrawBehind {
                for (i in 0..2) {
                    val h = padding + available * i / 2f
                    if (abs(h - zero) > 4.dp.toPx())
                        drawLine(palette.line, Offset(0f,h), Offset(size.width,h), .7.dp.toPx(), pathEffect = dash)
                }
                drawLine(palette.line, Offset(0f,zero), Offset(size.width,zero), 1.dp.toPx())
                val focusX = gap * (marker + .5f)
                if (both) {
                    drawRoundRect(focus, Offset(focusX - band / 2f,0f), Size(band,size.height), CornerRadius(11.dp.toPx()))
                    val w = minOf(12.dp.toPx(), gap * .3f)
                    val spacing = minOf(1.8.dp.toPx(), w / 4f)
                    fun bar(value: Long, left: Float, color: Color) {
                        if (value == 0L) return
                        val h = abs(y(value) - zero).coerceAtLeast(2.dp.toPx())
                        val cr = minOf(h * .5f,w * .47f)
                        drawRoundRect(color, Offset(left, if (value > 0) zero - h else zero), Size(w,h), CornerRadius(cr))
                    }
                    points.forEachIndexed { i, point ->
                        val centre = primary[i].x
                        bar(point.sums.expense, centre - spacing - w, palette.flowOut)
                        bar(point.sums.received, centre + spacing, palette.flowIn)
                    }
                } else {
                    drawPath(fill, shade)
                    drawLine(tint.copy(alpha = .5f), Offset(focusX,0f), Offset(focusX,size.height), 1.dp.toPx(), pathEffect = dash)
                    drawPath(path, tint, style = stroke)
                    primary.forEachIndexed { i, xy ->
                        if (i == selected) drawCircle(tint.copy(alpha = .22f),10.dp.toPx(), xy)
                        drawCircle(tint, (if (i == selected) 6.dp else 3.6.dp).toPx(), xy)
                        drawCircle(palette.paper, (if (i == selected) 3.dp else 1.65.dp).toPx(), xy)
                    }
                }
            }
        })
        val tight = maxWidth.value / points.size / LocalDensity.current.fontScale < 20f && points.size > 7
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            points.forEachIndexed { i, point ->
                val current = i == selected
                val description = if (both)
                    "${point.label}，净支出${n.yuan(point.sums.expense)}，收入${n.yuan(point.sums.received)}"
                    else "${point.label}，${series.title}${n.yuan(series.amount(point.sums))}"
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .selectable(current, role = Role.Tab) { choose(i) }
                    .semantics(mergeDescendants = true) { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(height))
                    val label = when {
                        tight && i % 2 == 0 && !current -> " "
                        year && !tight -> point.tick + "月"
                        point.tick.length == 1 && point.tick.first() in "一二三四五六日" -> "周" + point.tick
                        else -> point.tick
                    }
                    FitLabel(label, if (year || point.tick.length > 3) 11 else 12,
                        Modifier.fillMaxWidth().padding(horizontal = 1.dp,vertical = 2.dp),
                        if (current) tint else palette.faint, if (current) FontWeight.Bold else FontWeight.Medium, min = 8)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun IntervalSheet(label: String, rows: List<Entry>, series: Series, dismiss: () -> Unit) {
    val n = nav
    val days = remember(rows) { rows.groupByDay() }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state, containerColor = ink.background,
        contentColor = ink.text, shape = RoundedCornerShape(topStart = 27.dp, topEnd = 27.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp)) {
            Heading(label + " · " + series.title, 19, lines = 2)
            Gap(6)
            val total = remember(rows) { rows.totals() }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt("共 ${total.count} 笔", 14, ink.faint)
                Space(10)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { TrendValue(total, series) }
            }
            Gap(8)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 20.dp)) {
                entryGroups(days, n.today)
            }
        }
    }
}
