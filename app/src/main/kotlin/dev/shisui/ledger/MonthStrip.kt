package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.YearMonth
import kotlin.math.abs

/** Budget and recording days only occupy space when the user has set a monthly limit. */
@Composable internal fun MonthStrip(
    month: YearMonth,
    limit: Long,
    expense: Long,
    days: Set<Int>,
    modifier: Modifier = Modifier
) {
    val n = nav
    val palette = ink
    val over = expense > limit && !n.masked
    val tone = if (over) palette.red else palette.primary
    val value = n.yuan(abs(limit - expense))
    val ratio = (expense.toFloat() / limit.coerceAtLeast(1L)).coerceIn(0f, 1f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = maxWidth < 322.dp
        val big = LocalDensity.current.fontScale > 1.38f || maxWidth < 278.dp || value.length > 13
        val padding = if (compact) 13.dp else 16.dp
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1.17f).fillMaxHeight().glass(19).clickable(onClickLabel = "调整预算") {
                n.push(Page.BUDGET)
            }.padding(horizontal = padding, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Txt(if (n.masked) "月预算" else if (over) "已超预算" else "预算剩余", 13, palette.faint, FontWeight.Medium, Modifier.weight(1f))
                    Glyph(R.drawable.g_chevron_right, 14, palette.faint)
                }
                Gap(4)
                AmountText(value, 19, if (over) tone else palette.text, Modifier.fillMaxWidth(), tracking = -.42)
                if (!n.masked) {
                    Gap(9)
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(palette.pale)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(ratio).clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(tone.copy(alpha = .64f), tone))))
                    }
                }
            }
            if (!big && days.isNotEmpty()) {
                Row(Modifier.weight(1f).fillMaxHeight().glass(19).clickable(onClickLabel = "查看收支日历") {
                    n.selectTab(Page.CALENDAR)
                }.padding(horizontal = padding, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("已记账", 13, palette.faint, FontWeight.Medium)
                        Gap(4)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Txt(days.size.toString(), 20, palette.text, FontWeight.SemiBold, tracking = -.35)
                            Space(4)
                            Txt("天", 13, palette.faint, modifier = Modifier.padding(bottom = 2.dp))
                        }
                    }
                    val offset = month.atDay(1).dayOfWeek.value - 1
                    val cells = month.lengthOfMonth()
                    Canvas(Modifier.width(if (compact) 41.dp else 49.dp).height(40.dp)) {
                        val step = size.width / 7
                        val lines = (offset + cells + 6) / 7
                        for (day in 1..cells) {
                            val cell = offset + day - 1
                            val x = (cell % 7 + .5f) * step
                            val y = size.height / 2f + (cell / 7 - (lines - 1) * .5f) * step
                            drawCircle(if (day in days) palette.primary else palette.line,
                                step * .29f, Offset(x, y))
                        }
                    }
                }
            }
        }
    }
}
