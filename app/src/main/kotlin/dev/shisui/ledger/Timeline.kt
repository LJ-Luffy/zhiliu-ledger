package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate

@Composable fun TimelineDay(date: LocalDate, count: Int, totals: Totals? = null, interactive: Boolean = false) {
    val n = nav
    val relative = date.heading(n.today)
    val scale = LocalDensity.current.fontScale
    val hint = when {
        totals == null || scale > 1.22f || n.masked -> "$count 笔"
        totals.paid == 0L && totals.refunds == 0L -> "收 " + n.yuan(totals.received)
        totals.expense < 0L -> "净退款 " + n.yuan(-totals.expense)
        else -> (if (totals.refunds == 0L) "支 " else "净支出 ") + n.yuan(totals.expense)
    }
    val action = if (!interactive) Modifier else Modifier.clickable(onClickLabel = "查看当天账单") {
        n.setDate(date)
        n.dayMode = true
    }
    Row(Modifier.fillMaxWidth().then(action).heightIn(min = if (interactive) 48.dp else 42.dp)
        .padding(horizontal = 17.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f),verticalAlignment = Alignment.CenterVertically) {
            Txt(relative, 14, ink.text, FontWeight.Bold, Modifier.weight(1f,false),lines = 2)
            if (scale < 1.28f) {
                Space(8)
                val label = if (relative == "今天" || relative == "昨天") "${date.monthValue}月${date.dayOfMonth}日  " else ""
                Txt(label + date.weekday(), 12, ink.faint, FontWeight.Medium)
            }
        }
        Space(5)
        Txt(if(hint.length>14)"$count 笔" else hint, 12, ink.faint, FontWeight.Medium)
        if (interactive) {
            Space(2)
            Glyph(R.drawable.g_chevron_right, 13, ink.faint)
        }
    }
}

@Composable fun TimelineEntry(e:Entry,first:Boolean,last:Boolean,preview:Boolean=false,longPress:()->Unit) {
    val n=nav
    val b=book
    val haptic=LocalHapticFeedback.current
    val palette=ink
    val account=b.accountFor(e)
    val linked=b.evidence[e.id]?.isNotEmpty()==true
    val note = e.timelineNote
    val badge=when {
        e.kind==Kind.REFUND && !e.name.contains("退款") && note!="已抵扣支出" -> "退款"
        linked->"已合并"
        e.source==MANUAL && account!=MANUAL->"手记"
        else->""
    }
    val color=if(e.kind==Kind.REFUND)ink.teal else if(linked)ink.gold else ink.primary
    val interaction=if(preview)Modifier else Modifier.combinedClickable(
        onClickLabel="查看账目",onClick={n.detail(e)},onLongClickLabel="快捷操作",onLongClick={
            haptic.performHapticFeedback(HapticFeedbackType.LongPress);longPress()
        })
    BoxWithConstraints(Modifier.fillMaxWidth().then(interaction)
        .semantics(mergeDescendants = true) { stateDescription = e.kind.label }) {
        val scale=LocalDensity.current.fontScale
        val axis=maxWidth.value/scale>=321f
        val pad=if(maxWidth<321.dp)12.dp else 16.dp
        val widthForTime=if(maxWidth<354.dp)42.dp else 48.dp
        val small=maxWidth<333.dp
        val chip = badge.isNotEmpty() && !small && scale < 1.2f
        val refund = e.kind == Kind.REFUND
        val compactNote = if (refund && note != "已抵扣支出") "退款 · $note" else note
        val amount=if(n.masked)"••••" else (if(e.kind==Kind.OUT)"−" else "+")+currency(e.amount)
        if((scale>1.5f && maxWidth.value/scale<245) || (amount.length>=13 && maxWidth.value/scale<380)) {
            Column(Modifier.fillMaxWidth().padding(horizontal=pad,vertical=10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    LedgerGlyph(e.category,35)
                    Space(9)
                    Txt(e.name,16,ink.text,FontWeight.Medium,modifier=Modifier.weight(1f),lines=2)
                }
                Gap(7)
                Txt(e.at.hm()+"  ·  "+compactNote+"  ·  "+account,12,ink.faint,lines=3)
                Gap(5)
                AmountText(amount,18,ink.color(e.kind),minSize=11,tracking=-.28)
            }
            return@BoxWithConstraints
        }
        Row(Modifier.fillMaxWidth().heightIn(min=73.dp).drawBehind {
            if(axis) {
                val x=(pad+widthForTime).toPx()
                val y=size.height/2f
                if(!(first && last))drawLine(palette.line,Offset(x,if(first)y else 0f),
                    Offset(x,if(last)y else size.height),1.dp.toPx())
                drawCircle(palette.paper,3.5.dp.toPx(),Offset(x,y))
                drawCircle(palette.primary.copy(alpha=.64f),3.1.dp.toPx(),Offset(x,y),style=Stroke(1.15.dp.toPx()))
            }
        }.padding(horizontal=pad,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            if(axis){
                Box(Modifier.width(widthForTime).padding(end=7.dp),contentAlignment=Alignment.CenterStart) {
                    AmountText(e.at.hm(),12,ink.faint,weight=FontWeight.Medium,minSize=10)
                }
                Space(11)
            }
            LedgerGlyph(e.category,if(small)37 else 41)
            Space(if(small)9 else 11)
            Column(Modifier.weight(1f)) {
                Txt(e.name,16,ink.text,FontWeight.Medium,lines=if(scale>1.45)2 else 1)
                Gap(4)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    val secondary = when {
                        refund && (!chip || badge != "退款") -> compactNote + if (axis) "" else " · " + e.at.hm()
                        axis -> note
                        else -> e.at.hm()+" · "+note
                    }
                    Txt(secondary,13,ink.faint,
                        modifier=Modifier.weight(1f,false),lines=if(scale>1.35)2 else 1)
                    if(chip) {
                        Space(5)
                        Box(Modifier.clip(RoundedCornerShape(5.dp)).background(color.copy(alpha=.105f))
                            .padding(horizontal=5.dp,vertical=1.dp)) {
                            Txt(badge,10,color,FontWeight.Medium)
                        }
                    }
                }
            }
            Space(7)
            val percent=when {amount.length>12->.48f;axis->.326f;else->.40f}
            Column(Modifier.widthIn(max=this@BoxWithConstraints.maxWidth*percent),horizontalAlignment=Alignment.End) {
                AmountText(amount,if(small)17 else 18,ink.color(e.kind),tracking=-.24,
                    minSize=(10/scale).toInt().coerceIn(6,10))
                Gap(4)
                Txt(if(account==MANUAL)"手动记账" else account,12,ink.faint)
            }
        }
    }
}

/** A consistent silhouette, with lighter enamel in the dark palettes. */
@Composable fun LedgerGlyph(category:String,size:Int=40) {
    val palette=ink
    val hue=if(palette.monochrome)palette.text else catColor(category)
    val light=lerp(palette.paper,hue,if(palette.dark).25f else .10f)
    val shade=lerp(palette.paper,hue,if(palette.dark).12f else .19f)
    val shape=RoundedCornerShape((size*.32).dp)
    Box(Modifier.size(size.dp).clip(shape).background(Brush.linearGradient(listOf(light,shade)))
        .border(.6.dp,hue.copy(alpha=if(palette.dark).145f else .065f),shape),
        contentAlignment=Alignment.Center) {
        Glyph(catIcon(category),(size*.55).toInt(),lerp(hue,palette.text,if(palette.dark).23f else .12f))
    }
}
@Composable fun QuickActions(e:Entry,close:()->Unit) {
    val n=nav
    var del by remember {mutableStateOf(false)}
    if(del) {
        Confirm("移到回收站？","移除后不再计入收支，可从回收站恢复。","移除",true,{del=false}) {
            n.runTask {n.repo.trash(e.id,true);close();n.toast("已移到回收站")}
        }
    } else Sheet(e.name,close) {
        Txt(e.at.displayDate()+"  ·  "+e.source+"  ·  "+if(n.masked)"••••" else e.signed,14,ink.faint,lines=2)
        Gap(10)
        ActionRow(R.drawable.g_pencil_line,"编辑这笔账") { close();n.editor(e) }
        Hairline(48)
        ActionRow(R.drawable.g_copy,"再记一笔","沿用金额、分类和商户") {
            close()
            n.editor(d=n.today)
            n.draft?.let { draft->
                draft.kind.value=e.kind;draft.category.value=e.category;draft.digits.value=money(e.amount,false)
                draft.who.value=e.who; draft.source.value=if(e.automatic)MANUAL else e.source
                draft.account.value=(n.repo.state.value as? VaultState.Open)?.ledger?.accountFor(e).orEmpty()
                draft.resetAmount.value=true;draft.edited.value=true
            }
        }
        Hairline(48)
        ActionRow(R.drawable.g_trash_2,"移到回收站",fg=ink.red) {del=true}
    }
}
