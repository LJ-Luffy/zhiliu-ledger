package dev.shisui.ledger

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable fun SwitchTrack(labels:List<String>,selected:Int,modifier:Modifier=Modifier,compact:Boolean=false,
                            onSelect:(Int)->Unit) {
    val haptic=LocalHapticFeedback.current
    val shape=RoundedCornerShape(if(compact)25.dp else 18.dp)
    val tint=if(ink.dark)ink.paper else androidx.compose.ui.graphics.lerp(ink.background,ink.text,.048f)
    val active=if(compact)ink.primary else if(ink.dark)ink.soft else ink.paper
    BoxWithConstraints(modifier.selectableGroup()) {
        val span=maxWidth/labels.size
        val pos by animateDpAsState(span*selected,spring(stiffness=510f,dampingRatio=0.88f),label="选项")
        val inner=RoundedCornerShape(if(compact)22.dp else 13.dp)
        Box(Modifier.matchParentSize().padding(vertical=if(compact)6.dp else 1.dp)
            .clip(shape).background(tint).border(.55.dp,ink.text.copy(alpha=.047f),shape)) {
            Box(Modifier.offset { IntOffset(pos.roundToPx(),0) }.width(span)
                .fillMaxHeight().padding(3.dp).clip(inner).background(active)
                .border(0.6.dp,ink.border,inner))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i,label->
                val on=selected==i
                val tintText by animateColorAsState(if(!on)ink.faint else if(compact)ink.onPrimary else ink.primary,tween(155),label="选项文字")
                Box(Modifier.weight(1f).clip(inner).selectable(on,role=Role.Tab) {
                    if(!on) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(i)
                    }
                }.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                    FitLabel(label,14,Modifier.padding(horizontal=4.dp),tintText,if(on)FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable fun PageMotion(page:Page,modifier:Modifier,content:@Composable ()->Unit) {
    val reveal=remember(page){ Animatable(0f) }
    LaunchedEffect(page) { reveal.animateTo(1f,tween(215,easing=FastOutSlowInEasing)) }
    Box(modifier.graphicsLayer {
        val delta=1f-reveal.value
        alpha=1f-delta*0.42f
        translationY=delta*(if(page in tabs) 5.dp else 12.dp).toPx()
    }) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheet(title:String,dismiss:()->Unit,footer:(@Composable ColumnScope.()->Unit)?=null,
                      body:@Composable ColumnScope.()->Unit) {
    val state=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    ModalBottomSheet(onDismissRequest=dismiss,sheetState=state,containerColor=ink.paper,contentColor=ink.text,
        shape=RoundedCornerShape(topStart=27.dp,topEnd=27.dp),
        dragHandle={ BottomSheetDefaults.DragHandle(color=ink.faint.copy(alpha=0.49f)) }) {
        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f,fill=false).verticalScroll(rememberScrollState())) {
                Heading(title,21,lines=2)
                Gap(13)
                body()
                Gap(if(footer==null)26 else 10)
            }
            if(footer!=null) { footer();Gap(15) }
        }
    }
}
