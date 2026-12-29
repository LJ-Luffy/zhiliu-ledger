package dev.shisui.ledger

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable internal fun BudgetPage() {
    val n = nav
    val b = book
    val month = n.month
    val monthName = "${month.monthValue} 月"
    val separate = month.toString() in b.profile.budgets
    var monthly by remember(month) { mutableStateOf(separate) }
    val scope = if (monthly) month else null
    val existing = if (monthly) b.profile.limit(month) else b.profile.budget
    fun format(limit: Long) = if (limit > 0) money(limit, false) else ""
    // Keep each draft separate so switching the two tabs never copies a value across months.
    var defaultDraft by remember(month) { mutableStateOf(format(b.profile.budget)) }
    var monthDraft by remember(month) { mutableStateOf(format(b.profile.limit(month))) }
    val draft = if (monthly) monthDraft else defaultDraft
    val value = cents(draft)
    val expense = remember(b.version, month) { b.timeline.within(month.atDay(1), false).totals().expense }
    var reveal by remember(month, n.masked, monthly) { mutableStateOf(!n.masked || existing == 0L) }
    val preview = value != null && (value != existing || !monthly && separate)
    val scopeLabel = if (monthly) monthName else "默认"
    fun apply(amount: Long) {
        n.runTask {
            n.repo.setProfile { it.withBudget(scope, amount) }
            n.back()
            n.toast(if (amount == 0L) "已关闭${scopeLabel}预算" else "已保存${scopeLabel}预算")
        }
    }

    ScrollPage("月预算") {
        BudgetPreview(month, value ?: existing, expense, preview)
        Gap(17)
        Segments(listOf("每月默认", "仅 $monthName"), if (monthly) 1 else 0) { monthly = it == 1 }
        Gap(13)
        if (reveal) Field(draft, "预算金额（元）", {
            if (monthly) monthDraft = it else defaultDraft = it
        }, max = 12, decimal = true)
        else Secondary("显示并编辑预算", icon = R.drawable.g_eye) { reveal = true }
        Gap(9)
        val invalid = reveal && draft.isNotBlank() && value == null
        Txt(when {
            invalid -> "请输入大于零的金额，最多保留两位小数。"
            monthly -> "单独设置 $monthName 的额度，不影响其他月份。"
            separate -> "$monthName 已单独设置，修改默认额度不会覆盖它。"
            else -> "适用于所有没有单独设置预算的月份。"
        }, 13, if (invalid) ink.red else ink.faint, lines = 4)
        Gap(19)
        Primary("保存预算", enabled = reveal && value != null) { value?.let(::apply) }
        if (existing > 0) {
            Gap(9)
            Secondary("关闭${scopeLabel}预算") { apply(0L) }
        }
        if (monthly && separate) {
            Gap(6)
            TextButton(onClick = {
                n.runTask {
                    n.repo.setProfile { it.restoreBudget(month) }
                    n.back()
                    n.toast("$monthName 已恢复默认预算")
                }
            }, modifier = Modifier.fillMaxWidth()) { Txt("$monthName 恢复默认预算", 14, ink.primary) }
        }
        Gap(17)
        Txt("支出扣除退款后计入预算。超出时会在首页和已开启的晚报中提示。",
            13, ink.faint, lines = 5)
    }
}

@Composable private fun BudgetPreview(month: YearMonth, limit: Long, expense: Long, preview: Boolean) {
    val n = nav
    val enabled = limit > 0
    val over = enabled && expense > limit && !n.masked
    val color = if (over) ink.red else ink.primary
    val ratio = if (enabled && !n.masked) (expense.toDouble() / limit).coerceAtLeast(0.0) else 0.0
    val progress = animateFloatAsState(ratio.coerceAtMost(1.0).toFloat(), tween(240), label = "预算进度")
    val large = LocalDensity.current.fontScale > 1.45f
    val value = n.yuan(if (enabled) abs(limit - expense) else expense)
    BoxCard(padding = 19) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("${month.year} 年 ${month.monthValue} 月", 15, ink.faint, FontWeight.Medium, Modifier.weight(1f))
            Txt(if (preview && !n.masked) "试算" else "全部账户", 13, if (preview && !n.masked) color else ink.faint)
        }
        Gap(16)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(when { over -> "超出预算"; enabled -> "预算剩余"; else -> "当月净支出" },
                    15, ink.text, FontWeight.Medium)
                Gap(6)
                AmountText(value, 30, color, Modifier.fillMaxWidth(), tracking = -.6)
            }
            if (enabled && !n.masked && !large && value.length <= 12) {
                Space(9)
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { progress.value }, modifier = Modifier.matchParentSize(),
                        color = color, strokeWidth = 7.dp, trackColor = ink.pale, gapSize = 0.dp)
                    AmountText(if (ratio >= 10.0) "999%+" else "${(ratio * 100).roundToInt()}%", 15,
                        color, Modifier.widthIn(max = 55.dp))
                }
            }
        }
        if (enabled) {
            Gap(17)
            Hairline()
            Gap(13)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(17.dp)) {
                SummaryCell("净支出", expense, Modifier.weight(1f), ink.text, ink.faint)
                SummaryCell("预算", limit, Modifier.weight(1f), ink.text, ink.faint)
            }
        }
    }
}
