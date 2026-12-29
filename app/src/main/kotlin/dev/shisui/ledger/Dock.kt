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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val destinations = listOf(
    R.drawable.g_book_open to "账本", R.drawable.g_chart_no_axes_column to "统计",
    R.drawable.g_calendar_days to "日历", R.drawable.g_user_round to "我的"
)

/** Keep one copy of the page and its scroll state when moving controls to the left. */
@Composable internal fun NavigationFrame(showTabs: Boolean, content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = showTabs && maxWidth >= 646.dp && maxHeight in 259.dp..525.dp
        val iconsOnly = maxHeight.value < 234 + 102 * LocalDensity.current.fontScale
        Row(Modifier.fillMaxSize()) {
            if (rail) {
                Column(Modifier.padding(vertical = 4.dp, horizontal = 3.dp).width(64.dp)
                    .fillMaxHeight().glass(24).selectableGroup().padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    tabs.forEachIndexed { i, page ->
                        if (i == 2) AddEntry(Modifier.weight(1.08f).fillMaxWidth(), compact = true)
                        Destination(i, page, iconsOnly, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                content(Modifier.weight(1f))
                if (showTabs && !rail) Dock()
            }
        }
    }
}

@Composable private fun Destination(index: Int, page: Page, iconOnly: Boolean, modifier: Modifier) {
    val n = nav
    val palette = ink
    val (icon, title) = destinations[index]
    val active = n.tab == page
    val fg by animateColorAsState(if (active) palette.primary else palette.faint, tween(135), label = "导航")
    val emphasis by animateFloatAsState(if (active) 1f else 0f,
        spring(stiffness = 640f, dampingRatio = .81f), label = "选中标签")
    Column(modifier.clip(RoundedCornerShape(19.dp)).selectable(active,role=Role.Tab) {
        n.selectTab(page)
    }.padding(vertical=5.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(52.dp,30.dp),contentAlignment=Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer {
                alpha = emphasis.coerceIn(0f,1f)
                scaleX = .54f + .46f * emphasis
            }.background(palette.soft,CircleShape))
            Box(Modifier.graphicsLayer { scaleX = 1f + .045f * emphasis; scaleY = scaleX }) {
                Glyph(icon,22,fg,if(iconOnly) title else null)
            }
        }
        if (!iconOnly) {
            Gap(2)
            FitLabel(title,12,tint=fg,weight=if(active)FontWeight.Bold else FontWeight.Medium)
        }
    }
}

/** Keep actions reachable without painting an opaque rectangle above the last row. */
@Composable private fun Dock() {
    val palette=ink
    val base=if(palette.dark)lerp(palette.background,palette.paper,.32f) else palette.paper
    val windowWidth=LocalWindowInfo.current.containerSize.width.toFloat()
    Row(Modifier.fillMaxWidth().selectableGroup().drawWithCache {
        val fade=19.dp.toPx()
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
            Destination(i,page,false,Modifier.weight(1f))
        }
    }
}

@Composable private fun AddEntry(modifier:Modifier, compact:Boolean=false) {
    val n=nav
    val palette=ink
    val interactions=remember {MutableInteractionSource()}
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed).91f else 1f,spring(stiffness=820f,dampingRatio=.77f),label="记账")
    val shape=CircleShape
    Box(modifier.heightIn(min=if(compact)48.dp else 56.dp).clickable(interactionSource=interactions,indication=null,
        role=Role.Button,onClickLabel="记一笔"){n.editor()},contentAlignment=Alignment.Center) {
        Box(Modifier.graphicsLayer{scaleX=scale;scaleY=scale}.size(if(compact)46.dp else 54.dp)
            .shadow(5.dp,shape,ambientColor=palette.primary.copy(alpha=.34f),spotColor=palette.primary.copy(alpha=.42f))
            .clip(shape).background(Brush.linearGradient(listOf(lerp(palette.primary,Color.White,if(palette.dark).32f else .07f),palette.primary,lerp(palette.primary,palette.background,.12f))))
            .border(.8.dp,Color.White.copy(alpha=.19f),shape),contentAlignment=Alignment.Center) {
            Glyph(R.drawable.g_plus,29,palette.onPrimary,"记账")
        }
    }
}
