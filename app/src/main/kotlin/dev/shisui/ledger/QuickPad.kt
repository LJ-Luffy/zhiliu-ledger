package dev.shisui.ledger

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Allocate vertical space from the actual keypad height, not from screen width.
 * Large text or a short split window can still scroll the entry form independently. */
internal class KeypadLayout(heightDp:Float,scale:Float,sideBySide:Boolean) {
    val keyDp=if(sideBySide) ((heightDp-48f)/4).coerceIn(35f,57f)
        else ((heightDp-119f)*.097f).coerceIn(48f,65f)
    val gapDp=if(keyDp>=55f)8 else 6
    val padDp=24f+gapDp*3+4*keyDp
    private val formDp=if(sideBySide)heightDp else heightDp-padDp
    private val enlargement=(scale-1f).coerceIn(0f,1f)
    val compact=formDp<418f+enlargement*110f
    val singleRow=formDp<326f+enlargement*87f
}

private val keyRows=listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf(".","0","退格"))

@Composable private fun PadKey(modifier:Modifier,background:Color,click:()->Unit,enabled:Boolean=true,
                               content:@Composable ()->Unit) {
    val state=remember {MutableInteractionSource()}
    val pressed by state.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed).93f else 1f,spring(stiffness=1250f,dampingRatio=.84f),label="按键")
    val shape=RoundedCornerShape(if (enabled) 17.dp else 18.dp)
    Box(modifier.graphicsLayer{scaleX=scale;scaleY=scale}.clip(shape)
        .background(Brush.verticalGradient(listOf(
            lerp(background,Color.White,if (ink.dark) .039f else .012f),background)))
        .border(.7.dp, ink.text.copy(alpha = if (ink.dark) .058f else .066f),shape)
        .clickable(interactionSource=state,indication=LocalIndication.current,enabled=enabled,
            role=Role.Button,onClick=click),contentAlignment=Alignment.Center){content()}
}

@Composable internal fun QuickPad(modifier:Modifier,layout:KeypadLayout,action:String,category:String,canSave:Boolean,canUndo:Boolean,
                                  press:(String)->Unit,save:()->Unit) {
    val haptic=LocalHapticFeedback.current
    val palette=ink
    val keyFill=if(palette.dark)lerp(palette.paper,palette.primary,.095f) else palette.paper
    val keyHeight=layout.keyDp.dp
    val gap=layout.gapDp.dp
    val container=if(palette.dark)palette.paper else lerp(palette.background,palette.text,.023f)
    val top=RoundedCornerShape(topStart=26.dp,topEnd=26.dp)
    Row(modifier.clip(top).background(container).padding(horizontal=12.dp,vertical=12.dp),
        horizontalArrangement=Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(3f),verticalArrangement=Arrangement.spacedBy(gap)) {
            keyRows.forEach { keys->
                Row(horizontalArrangement=Arrangement.spacedBy(gap)) {
                    keys.forEach { k->
                        PadKey(Modifier.weight(1f).height(keyHeight),keyFill,{press(k)}) {
                            if(k=="退格") Glyph(R.drawable.g_delete,23,palette.text,k)
                            else AmountText(k,24,weight=FontWeight.Medium)
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(gap)) {
            val clear = if (canUndo) "撤回" else "清空"
            PadKey(Modifier.fillMaxWidth().height(keyHeight),palette.soft,{press(clear)}) {
                FitLabel(clear,15,Modifier.padding(horizontal=4.dp),palette.primary)
            }
            val fg=if(canSave)palette.onPrimary else palette.faint
            PadKey(Modifier.fillMaxWidth().height(keyHeight*3+gap*2),
                if(canSave)palette.primary else lerp(palette.paper,palette.primary,.117f),
                {haptic.performHapticFeedback(HapticFeedbackType.Confirm);save()},canSave) {
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Glyph(R.drawable.g_check,24,fg)
                    Gap(5)
                    FitLabel(action,17,Modifier.padding(horizontal=4.dp),fg,FontWeight.Bold)
                    Gap(4)
                    Txt(category,12,fg,FontWeight.Medium,Modifier.padding(horizontal=5.dp),center=true)
                }
            }
        }
    }
}

@Composable private fun RowScope.CategoryButton(
    label:String,selected:Boolean,icon:Int?,height:Int,click:()->Unit
) {
    val haptic=LocalHapticFeedback.current
    val scale by animateFloatAsState(if(selected)1.06f else 1f,
        spring(stiffness=580f,dampingRatio=.71f),label="分类")
    val action:()->Unit={
        if(!selected)haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        click()
    }
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
        .then(if(icon==null)Modifier.selectable(selected,role=Role.RadioButton,onClick=action)
              else Modifier.clickable(role=Role.Button,onClick=action))
        .padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer{scaleX=scale;scaleY=scale}) {
            if(icon!=null)BadgeIcon(icon,ink.faint,ink.paper,height)
            else if(selected)BadgeIcon(catIcon(label),ink.onPrimary,ink.primary,height)
            else LedgerGlyph(label,height)
        }
        Gap(5)
        Txt(label,13,if(selected)ink.primary else ink.text,if(selected)FontWeight.Bold else FontWeight.Normal,
            lines=if(label.length>3)2 else 1,center=true)
    }
}

@Composable internal fun CategoryGrid(list:List<String>,selected:String,full:Boolean,compact:Boolean,singleRow:Boolean,
                                      onMore:()->Unit,onSelect:(String)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=when{
            maxWidth.value/LocalDensity.current.fontScale<180->3
            maxWidth<306.dp || maxWidth.value/LocalDensity.current.fontScale<257->4
            else->5
        }
        val size=if(compact)37 else 44
        val slots=columns*(if(!full && singleRow)1 else 2)-1
        @Composable fun grid(values: List<String>) {
            Column(Modifier.fillMaxWidth()) {
                values.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { cat ->
                            if (cat.isBlank()) CategoryButton("更多",false,R.drawable.g_layout_grid,size,onMore)
                            else CategoryButton(cat,cat==selected,null,size) { onSelect(cat) }
                        }
                        repeat(columns-row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (full) {
            grid(list)
            return@BoxWithConstraints
        }
        // Keep the category slots in the same positions as you swipe. The last
        // slot always opens all categories, including user-defined ones.
        val choices = remember(list, selected) { if (selected in list) list else list + selected }
        val pages = remember(choices, slots) {
            choices.chunked(slots).ifEmpty { listOf(emptyList()) }
        }
        val target = choices.indexOf(selected).coerceAtLeast(0) / slots
        key(choices, slots) {
            val pager = rememberPagerState(initialPage = target) { pages.size }
            LaunchedEffect(selected) {
                if (pager.currentPage != target) pager.scrollToPage(target)
            }
            Column(Modifier.fillMaxWidth()) {
                HorizontalPager(pager,Modifier.fillMaxWidth(),pageSpacing=8.dp,
                    verticalAlignment=Alignment.Top) { index ->
                    val current = pages[index]
                    Column {
                        val n = if (singleRow) 1 else 2
                        repeat(n) { row ->
                            Row(Modifier.fillMaxWidth()) {
                                repeat(columns) { col ->
                                    val slot = row * columns + col
                                    val cat = current.getOrNull(slot)
                                    when {
                                        slot == slots -> CategoryButton("更多",false,R.drawable.g_layout_grid,size,onMore)
                                        cat == null -> Spacer(Modifier.weight(1f))
                                        else -> CategoryButton(cat,cat==selected,null,size) { onSelect(cat) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (pages.size > 1) {
                    Row(Modifier.fillMaxWidth().height(11.dp).clearAndSetSemantics {},
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.Center) {
                        val shown = minOf(5,pages.size)
                        val offset = (pager.currentPage-2).coerceIn(0, pages.size-shown)
                        repeat(shown) { i ->
                            if(i>0)Space(4)
                            val active = offset+i==pager.currentPage
                            val w by animateDpAsState(if(active)13.dp else 5.dp,tween(145),label="分类页")
                            Box(Modifier.size(w,4.dp).background(if(active) ink.primary else ink.line,CircleShape))
                        }
                    }
                }
            }
        }
    }
}
