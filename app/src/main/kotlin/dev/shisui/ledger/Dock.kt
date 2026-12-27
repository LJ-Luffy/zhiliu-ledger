package dev.shisui.ledger

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Keep actions reachable without painting an opaque rectangle above the last row. */
@Composable fun Dock() {
    val n=nav
    val palette=ink
    val base=if(palette.dark)lerp(palette.background,palette.paper,.32f) else palette.paper
    val windowWidth=LocalWindowInfo.current.containerSize.width.toFloat()
    val icons=listOf(R.drawable.g_book_open,R.drawable.g_chart_no_axes_column,
        R.drawable.g_calendar_days,R.drawable.g_user_round)
    val titles=listOf("账本","统计","日历","我的")
    Row(Modifier.fillMaxWidth().selectableGroup().drawWithCache {
        val fade=14.dp.toPx()
        val feather=Brush.verticalGradient(listOf(base.copy(alpha=0f),base.copy(alpha=.68f)),
            startY=-fade,endY=0f)
        val line=palette.text.copy(alpha=.075f)
        // Extend only the surface into wide gutters. The five touch targets stay within reach.
        val bleed=((windowWidth-size.width)*.5f).coerceAtLeast(0f)
        val width=size.width+2*bleed
        onDrawBehind {
            drawRect(feather,Offset(-bleed,-fade),Size(width,fade))
            drawRect(base,Offset(-bleed,0f),size=Size(width,size.height+100.dp.toPx()))
            drawLine(line,Offset(-bleed,0f),Offset(size.width+bleed,0f),1f)
        }
    }.padding(horizontal=6.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        tabs.forEachIndexed { i,page->
            if(i==2)AddEntry(Modifier.weight(1.12f))
            val active=n.tab==page
            val fg by animateColorAsState(if(active)palette.primary else palette.faint,tween(135),label="导航")
            val scale by animateFloatAsState(if(active)1.06f else 1f,spring(stiffness=640f),label="选中标签")
            Column(Modifier.weight(1f).clip(RoundedCornerShape(19.dp)).selectable(active,role=Role.Tab){
                n.selectTab(page)
            }.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.size(26.dp).graphicsLayer{scaleX=scale;scaleY=scale},contentAlignment=Alignment.Center) {
                    Glyph(icons[i],23,fg)
                }
                Gap(3)
                Txt(titles[i],12,fg,if(active)FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable private fun AddEntry(modifier:Modifier) {
    val n=nav
    val palette=ink
    val interactions=remember {MutableInteractionSource()}
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed).91f else 1f,spring(stiffness=820f,dampingRatio=.77f),label="记账")
    val shape=RoundedCornerShape(18.dp)
    Box(modifier.heightIn(min=56.dp).clickable(interactionSource=interactions,indication=null,
        role=Role.Button,onClickLabel="记一笔"){n.editor()},contentAlignment=Alignment.Center) {
        Box(Modifier.graphicsLayer{scaleX=scale;scaleY=scale}.size(58.dp,46.dp)
            .shadow(5.dp,shape,ambientColor=palette.primary.copy(alpha=.34f),spotColor=palette.primary.copy(alpha=.42f))
            .clip(shape).background(Brush.linearGradient(listOf(lerp(palette.primary,Color.White,.15f),palette.primary)))
            .border(.8.dp,Color.White.copy(alpha=.19f),shape),contentAlignment=Alignment.Center) {
            Glyph(R.drawable.g_plus,28,palette.onPrimary,"记账")
        }
    }
}
