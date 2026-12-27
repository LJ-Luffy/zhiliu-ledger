package dev.shisui.ledger

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.abs

@Composable internal fun Trend(report:MoneyReport) {
    val n=nav
    val palette=ink
    val buckets=report.buckets
    val haptic=LocalHapticFeedback.current
    var selected by remember(report) {mutableIntStateOf(buckets.indices.maxBy {
        val s=buckets[it].sums
        abs(s.expense)+s.received
    })}
    fun choose(index:Int) {
        if(index!=selected && index in buckets.indices){
            selected=index
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val high=buckets.maxOf { maxOf(it.sums.expense,it.sums.received) }
    val low=buckets.minOf { it.sums.expense }.coerceAtMost(0)
    val span=(high-low).coerceAtLeast(1L)
    val year=report.spec.period==3
    val height=115.dp
    val animated by animateFloatAsState(selected.toFloat(),spring(stiffness=880f,dampingRatio=.97f),label="所选时段")
    val grow=remember(report.spec) {Animatable(.42f)}
    LaunchedEffect(grow){grow.animateTo(1f,tween(325,easing=FastOutSlowInEasing))}
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth().pointerInput(report) {
            fun index(x:Float)=(x/size.width*buckets.size).toInt().coerceIn(buckets.indices)
            detectHorizontalDragGestures(onDragStart={choose(index(it.x))}) { change,_->
                change.consume()
                choose(index(change.position.x))
            }
        }) {
            Canvas(Modifier.fillMaxWidth().height(height)) {
                val width=size.width/buckets.size
                val r=CornerRadius(minOf(11.dp.toPx(),width*.38f))
                val x=width*animated
                val band=width.coerceAtMost(75.dp.toPx())
                drawRoundRect(brush=Brush.verticalGradient(listOf(palette.soft,palette.soft.copy(alpha=.16f))),
                    topLeft=Offset(x+(width-band)*.5f,0f),size=Size(band,size.height),cornerRadius=r)
                val pad=8.dp.toPx()
                val spanH=size.height-2*pad
                val zero=pad+spanH*(if(high==low)1f else high.toFloat()/span)
                val dash=PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(),4.dp.toPx()))
                for(i in 0..2) {
                    val y=pad+spanH*i/2f
                    if(abs(y-zero)>4.dp.toPx()){
                        drawLine(palette.line.copy(alpha=.65f),Offset(0f,y),Offset(size.width,y),
                            .7.dp.toPx(),pathEffect=dash)
                    }
                }
                drawLine(palette.line,Offset(0f,zero),Offset(size.width,zero),1.dp.toPx())
                val w=minOf(if(year)7.dp.toPx() else 10.dp.toPx(),width*.304f)
                val gap=minOf(1.75.dp.toPx(),w/4)
                buckets.forEachIndexed { i,point->
                    val mid=width*(i+.5f)
                    fun bar(value:Long,left:Float,color:Color){
                        if(value==0L)return
                        val h=(spanH*abs(value)/span*grow.value).coerceAtLeast(2.dp.toPx())
                        val cr=minOf(h*.5f,w*.5f)
                        val top=if(value>0)zero-h else zero
                        val alpha=if(i==selected)1f else .86f
                        drawRoundRect(Brush.verticalGradient(
                            listOf(color.copy(alpha=alpha),color.copy(alpha=alpha*.82f)),
                            startY=top,endY=top+h
                        ),Offset(left,top),Size(w,h),CornerRadius(cr))
                    }
                    val sums=point.sums
                    bar(sums.expense,mid-gap-w,if(sums.expense<0)palette.teal else palette.flowOut)
                    bar(sums.received,mid+gap,palette.flowIn)
                }
            }
            val tight=maxWidth.value/buckets.size/LocalDensity.current.fontScale<18.5f && buckets.size>7
            Row(Modifier.fillMaxWidth()) {
                buckets.forEachIndexed { i,point->
                    val current=i==selected
                    val description=if(n.masked)point.label else
                        "${point.label}，净支出${n.yuan(point.sums.expense)}，收入${n.yuan(point.sums.received)}"
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .selectable(current,role=Role.Tab){choose(i)}
                        .semantics(mergeDescendants=true){contentDescription=description},
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(height))
                        val label=if(tight && i%2==0 && i!=buckets.lastIndex)" " else point.tick
                        val size=when {tight->8;year || point.tick.length>3->11;else->12}
                        FitLabel(label,size,
                            Modifier.fillMaxWidth().padding(horizontal=1.dp,vertical=2.dp),
                            if(current)palette.primary else palette.faint,
                            if(current)FontWeight.Bold else FontWeight.Medium,min=8)
                    }
                }
            }
        }
        val point=buckets[selected]
        val vals=point.sums
        val long=point.label.length>11 || n.yuan(vals.expense).length+n.yuan(vals.received).length>21 ||
            LocalDensity.current.fontScale>1.32f
        Gap(12)
        if(long){Txt(point.label,13,ink.faint,lines=2);Gap(5)}
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(if(long)13.dp else 5.dp)) {
            if(!long){
                FitLabel(point.label,12,Modifier.weight(1.04f),ink.faint,min=9)
            }
            listOf(vals.expense to if(vals.expense<0)palette.teal else palette.flowOut,
                vals.received to palette.flowIn).forEach { (sum,color)->
                Row(Modifier.weight(1.2f),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(color));Space(5)
                    AmountText(n.yuan(sum),13,ink.text,weight=FontWeight.Medium,minSize=9)
                }
            }
        }
        if(low<0){Gap(7);Txt("零线以下为净退款",12,ink.teal)}
    }
}
