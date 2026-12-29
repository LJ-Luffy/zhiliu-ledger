package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** The preview uses real UI and the current filter. Nothing is written until Apply. */
@Composable fun ThemeGallery() {
    val n=nav
    val b=book
    val haptic=LocalHapticFeedback.current
    val selected=n.previewTheme
    val page=ink.folio
    val entries=remember(b,n.month,n.selectedDay,n.dayMode,n.accountFilter) {
        val date=if(n.dayMode)n.selectedDay else n.month.atDay(1)
        b.timelineFor(n.accountFilter).within(date,n.dayMode)
    }
    val total=remember(entries){entries.totals()}
    fun preview(id:Int) {
        if(n.previewTheme!=id) {
            n.previewTheme=id
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min=62.dp).padding(horizontal=13.dp),
            verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick={n.back()},modifier=Modifier.widthIn(min=68.dp)) {
                Txt("取消",15,ink.faint)
            }
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
                Heading(if(LocalDensity.current.fontScale>1.55f)"主题" else "外观主题",20)
            }
            Button(onClick={n.applyTheme()},modifier=Modifier.widthIn(min=68.dp).heightIn(min=48.dp),shape=CircleShape,
                contentPadding=PaddingValues(horizontal=15.dp,vertical=8.dp)) {
                Txt("应用",15,ink.onPrimary,FontWeight.Medium)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val span=maxWidth
            val wide=span>=600.dp && maxHeight<530.dp
            val compact=maxHeight.value/LocalDensity.current.fontScale<723
            val flow=maxHeight<570.dp || LocalDensity.current.fontScale>1.4f
            // On a short landscape screen, keep the live preview visible as choices scroll.
            if(wide) {
                Row(Modifier.fillMaxSize().padding(horizontal=14.dp),horizontalArrangement=Arrangement.spacedBy(19.dp)) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Gap(8)
                        LiveCover(page,total,::preview)
                        Gap(12)
                    }
                    Column(Modifier.weight(1f)) { ThemeOptions(page,selected,span/2,false,::preview) }
                }
            } else {
                Column(Modifier.fillMaxSize().then(if(flow)Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal=18.dp)) {
                    Gap(5)
                    LiveCover(page,total,::preview)
                    if(!compact)entries.firstOrNull()?.let { entry->
                        Gap(10)
                        Box(Modifier.fillMaxWidth().glass(18)) {
                            TimelineEntry(entry,true,true,preview=true){}
                        }
                    }
                    Gap(7)
                    ThemeOptions(page,selected,span,flow,::preview)
                }
            }
        }
    }
}

@Composable private fun ColumnScope.ThemeOptions(page:Folio,selected:Int,span:Dp,flow:Boolean,preview:(Int)->Unit) {
    val tiny=span.value/LocalDensity.current.fontScale<226
    Row(Modifier.fillMaxWidth().heightIn(min=53.dp),verticalAlignment=Alignment.CenterVertically) {
        Heading(page.title,20)
        Space(9)
        if(tiny)Spacer(Modifier.weight(1f))
        else Txt(if(page.dark)"深色" else "浅色",13,ink.faint,modifier=Modifier.weight(1f))
        Row(Modifier.clip(CircleShape).selectable(selected==0,role=Role.RadioButton){preview(0)}
            .heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.clip(CircleShape).background(if(selected==0)ink.soft else ink.paper)
                .padding(horizontal=13.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                Glyph(if(selected==0)R.drawable.g_check else R.drawable.g_sun_moon,16,
                    if(selected==0)ink.primary else ink.faint)
                Space(6)
                Txt("跟随系统",13,if(selected==0)ink.primary else ink.faint,FontWeight.Medium)
            }
        }
    }
    val columns=when {
        span.value/LocalDensity.current.fontScale<290f->2
        span>510.dp->4
        else->3
    }
    Column(Modifier.fillMaxWidth().then(if(flow)Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState()))
        .selectableGroup(),verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Folio.entries.chunked(columns).forEach { row->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                row.forEach { theme->
                    Swatch(theme,selected==theme.id,Modifier.weight(1f)){preview(theme.id)}
                }
            }
        }
        Gap(13)
    }
}

@Composable private fun Swatch(theme:Folio,on:Boolean,modifier:Modifier,click:()->Unit) {
    val shape=RoundedCornerShape(15.dp)
    Column(modifier.clip(shape).selectable(on,role=Role.RadioButton,onClick=click)
        .padding(bottom=4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.84f).clip(shape)
            .then(if(on)Modifier.border(2.dp,ink.primary,shape) else Modifier).padding(3.5.dp)) {
            val corners=RoundedCornerShape(11.5.dp)
            Thumbnail(theme,Modifier.matchParentSize().clip(corners).border(.7.dp,ink.border,corners))
            if(on)Box(Modifier.padding(7.dp).align(Alignment.BottomStart).size(21.dp).clip(CircleShape)
                .background(ink.primary).border(1.dp,ink.paper,CircleShape),contentAlignment=Alignment.Center) {
                Glyph(R.drawable.g_check,14,ink.onPrimary)
            }
        }
        Gap(2)
        Txt(theme.title,14,if(on)ink.primary else ink.text,if(on)FontWeight.Bold else FontWeight.Medium)
    }
}

/** The selected palette stays local to the preview until Apply. Rebuilding the
 * pager on an external selection snaps to a swatch without animating past ten covers. */
@Composable private fun LiveCover(page: Folio, total: Totals, pick: (Int) -> Unit) {
    val n = nav
    val themes = Folio.entries
    val selected = themes.indexOf(page)
    val state = remember(selected) { PagerState(selected) { themes.size } }
    val update by rememberUpdatedState(pick)
    LaunchedEffect(state) {
        snapshotFlow { state.settledPage }.collect { i ->
            if (i != selected) update(themes[i].id)
        }
    }
    HorizontalPager(state, Modifier.fillMaxWidth(), pageSpacing = 14.dp, verticalAlignment = Alignment.Top) { i ->
        val theme = themes[i]
        val palette = remember(theme) { Ink(theme) }
        CompositionLocalProvider(LocalInk provides palette) {
            SummaryCard(total, n.periodLabel(), preview = true, drift = { state.currentPage - i + state.currentPageOffsetFraction })
        }
    }
}
