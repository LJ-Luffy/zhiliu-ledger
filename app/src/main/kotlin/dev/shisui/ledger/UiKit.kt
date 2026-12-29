package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.input.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

val LocalInk = staticCompositionLocalOf { Ink(Folio.TIDE) }
val LocalNav = staticCompositionLocalOf<Navigator> { error("Missing navigator") }
val LocalBook = compositionLocalOf { Ledger() }
val ink: Ink @Composable get()=LocalInk.current
val nav: Navigator @Composable get()=LocalNav.current
val book: Ledger @Composable get()=LocalBook.current

@OptIn(ExperimentalTextApi::class)
val figures = FontFamily(*listOf(400,500,600,650,700,800).map { weight ->
    Font(R.font.inter,weight=FontWeight(weight),variationSettings=FontVariation.Settings(FontVariation.weight(weight)))
}.toTypedArray())

val reading = FontFamily(
    Font(R.font.noto_ui_regular,FontWeight.Normal),
    Font(R.font.noto_ui_medium,FontWeight.Medium),
    Font(R.font.noto_ui_bold,FontWeight.Bold)
)

val titles=FontFamily(Font(R.font.serif_title,FontWeight.Bold))

@Composable fun Heading(s:String,size:Int,modifier:Modifier=Modifier,color:Color=ink.text,lines:Int=1) {
    Text(s,modifier.semantics { heading() },color=color,fontSize=size.sp,fontFamily=if(ink.folio.literary)titles else reading,
        fontWeight=FontWeight.Bold,lineHeight=(size*1.4).sp,maxLines=lines,overflow=TextOverflow.Ellipsis,
        letterSpacing=(if(ink.folio.literary).5 else -.35).sp)
}

@Composable fun Txt(s: String, size: Int=15, color: Color=ink.text, weight: FontWeight=FontWeight.Normal,
                   modifier: Modifier=Modifier, lines: Int=1, center: Boolean=false, tracking: Double=0.0) {
    val numeric = s.any { it in '0'..'9' } && s.all { it.code < 128 || it in "¥￥−·" }
    Text(s,modifier,color=color,fontSize=size.sp,fontFamily=if(numeric)figures else reading,
        fontWeight=if(weight==FontWeight.SemiBold && !numeric)FontWeight.Medium else weight,
        maxLines=lines,overflow=TextOverflow.Ellipsis,
        textAlign=if(center) TextAlign.Center else TextAlign.Start,lineHeight=(size*1.42).sp,
        letterSpacing=tracking.sp)
}
@Composable fun Gap(h: Int) = Spacer(Modifier.height(h.dp))
@Composable fun Space(w: Int) = Spacer(Modifier.width(w.dp))
/** Monetary amounts should be readable in full, including when system text is enlarged. */
@Composable fun AmountText(value: String,size: Int,color: Color=ink.text,modifier: Modifier=Modifier,
                            weight: FontWeight=FontWeight.SemiBold,minSize: Int=10,tracking: Double=0.0) {
    // A minimum in sp alone can clip the last cent when the user has enlarged fonts.
    // Keep the preferred size scalable and only shrink the amount if it cannot fit.
    val minimum=with(LocalDensity.current){
        minOf(minSize.toFloat(),(if(value.length>=15)minOf(7,minSize) else minSize).dp.toSp().value).sp
    }
    BasicText(value,modifier,style=TextStyle(color=color,fontFamily=figures,fontWeight=weight,fontFeatureSettings="tnum",
        fontSize=size.sp,letterSpacing=tracking.sp),maxLines=1,softWrap=false,
        autoSize=TextAutoSize.StepBased(minFontSize=minimum,maxFontSize=size.sp,stepSize=0.5.sp))
}
@Composable fun Glyph(id: Int,size: Int=21,tint: Color=ink.text,desc: String?=null) {
    Icon(painterResource(id),contentDescription=desc,tint=tint,modifier=Modifier.size(size.dp))
}
@Composable fun Mark(size: Int=38) {
    Image(painterResource(R.drawable.mark),null,
        Modifier.size(size.dp).clip(RoundedCornerShape((size*0.245).dp)))
}
@Composable fun RoundAction(icon: Int,desc: String,tint: Color=ink.text,bg: Color=Color.Transparent,size: Int=21,
                            enabled: Boolean=true,click: ()->Unit) {
    IconButton(onClick=click,enabled=enabled,modifier=Modifier.size(48.dp)) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(bg),contentAlignment=Alignment.Center) { Glyph(icon,size,tint,desc) }
    }
}
@Composable fun BadgeIcon(icon: Int,fg: Color=ink.primary,bg: Color=ink.soft,size: Int=40) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size*0.34).dp)).background(bg),contentAlignment=Alignment.Center) {
        Glyph(icon,(size*0.52).toInt(),fg)
    }
}
@Composable fun Primary(label: String,modifier: Modifier=Modifier,enabled: Boolean=true,
                        alert: Boolean=false,icon: Int?=null,onClick: ()->Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed).975f else 1f,
        spring(stiffness=850f,dampingRatio=.85f),label="按下主按钮")
    Button(onClick,modifier.fillMaxWidth().heightIn(min=52.dp).graphicsLayer{scaleX=scale;scaleY=scale},enabled,
        shape=RoundedCornerShape(17.dp),interactionSource=interaction,
        colors=ButtonDefaults.buttonColors(containerColor=if(alert) ink.red else ink.primary, contentColor=ink.onPrimary),
        contentPadding=PaddingValues(vertical=12.dp,horizontal=14.dp)) {
        if(icon!=null) { Glyph(icon,19,LocalContentColor.current); Space(8) }
        Txt(label,16,LocalContentColor.current,FontWeight.SemiBold,lines=2)
    }
}
@Composable fun Secondary(label: String,modifier: Modifier=Modifier,icon: Int?=null,alert: Boolean=false,click: ()->Unit) {
    Surface(onClick=click,modifier=modifier.fillMaxWidth().heightIn(min=49.dp),shape=RoundedCornerShape(15.dp),color=if(alert)ink.rose else ink.soft) {
        Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
            if(icon!=null) { Glyph(icon,18,if(alert)ink.red else ink.primary); Space(6) }
            Txt(label,15,if(alert)ink.red else ink.primary,FontWeight.Medium,lines=2,center=true)
        }
    }
}
@Composable fun BoxCard(
    modifier: Modifier=Modifier, padding: Int=17, color: Color=ink.paper, click: (()->Unit)?=null,
    content: @Composable ColumnScope.()->Unit
) {
    Column(modifier.fillMaxWidth().glass(18,base=color)
        .then(if(click==null)Modifier else Modifier.clickable(onClick=click)).padding(padding.dp),content=content)
}
// A short heading should stay together, even beside two actions on a narrow screen.
@Composable private fun BarHeading(label: String, size: Int, modifier: Modifier) {
    if (label.length > 6) {
        Heading(label, size, modifier, lines = 2)
        return
    }
    val minimum = with(LocalDensity.current) { minOf(14.sp.value, 17.dp.toSp().value).sp }
    BasicText(label, modifier.semantics { heading() }, maxLines = 1, softWrap = false,
        style = TextStyle(color = ink.text, fontSize = size.sp, fontWeight = FontWeight.Bold,
            fontFamily = if (ink.folio.literary) titles else reading,
            letterSpacing = (if (ink.folio.literary) .5 else -.35).sp),
        autoSize = TextAutoSize.StepBased(minimum, size.sp, .5.sp))
}

@Composable fun Top(title: String, back: Boolean=true,actions: @Composable RowScope.()->Unit={}) {
    val n=nav
    Row(Modifier.fillMaxWidth().heightIn(min=if(back)60.dp else 70.dp).padding(start=if(back) 5.dp else 21.dp,end=11.dp),
        verticalAlignment=Alignment.CenterVertically) {
        if(back) RoundAction(R.drawable.g_chevron_left,"返回",size=26) { n.back() }
        BarHeading(title,if(back)20 else 26,Modifier.weight(1f))
        actions()
    }
}
@Composable fun Section(label: String,tail: String="",click: (()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().heightIn(min=46.dp).padding(horizontal=2.dp),verticalAlignment=Alignment.CenterVertically) {
        BarHeading(label,17,Modifier.weight(1f))
        if (tail.isNotEmpty()) {
            if(click==null) Txt(tail,13,ink.faint)
            else TextButton(onClick=click,contentPadding=PaddingValues(horizontal=3.dp)) {
                Txt(tail,13,ink.primary); Glyph(R.drawable.g_chevron_right,15,ink.primary)
            }
        }
    }
}
@Composable fun Hairline(start: Int=0) = HorizontalDivider(Modifier.padding(start=start.dp),0.7.dp,ink.line)
@Composable internal fun ActionIcon(icon: Int, tint: Color) {
    val tone = if (ink.monochrome && tint != ink.red) ink.text else tint
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
        .background(tone.copy(alpha=if(ink.dark).12f else .095f)),
        contentAlignment=Alignment.Center) { Glyph(icon,19,tone) }
}
@Composable fun ActionRow(icon: Int, label: String, hint: String="", end: String="",fg: Color=ink.primary,
                          showArrow: Boolean=true, onClick: () -> Unit) {
    val stacked=end.isNotBlank() && (LocalDensity.current.fontScale>1.30f || end.length>11)
    Row(Modifier.fillMaxWidth().clickable(onClick=onClick).padding(horizontal=16.dp,vertical=9.dp).heightIn(min=45.dp),
        verticalAlignment=Alignment.CenterVertically) {
        ActionIcon(icon,fg); Space(12)
        Column(Modifier.weight(1f)) {
            Txt(label,16,weight=FontWeight.Medium,lines=2)
            if(hint.isNotBlank()) { Gap(3); Txt(hint,13,ink.faint,lines=7) }
            if(stacked){ Gap(2);Txt(end,13,ink.faint,lines=2) }
        }
        if(!stacked && end.isNotBlank()) { Space(7); Txt(end,13,ink.faint,FontWeight.Medium) }
        if(showArrow) { Space(7); Glyph(R.drawable.g_chevron_right,16,ink.faint) }
    }
}
@Composable fun SwitchRow(label: String,hint: String="",checked: Boolean,onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked,role=Role.Switch,onValueChange=onChange).padding(vertical=8.dp,horizontal=15.dp).heightIn(min=45.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(label,16,weight=FontWeight.Medium,lines=2)
            if(hint.isNotEmpty()) { Gap(3); Txt(hint,12,ink.faint,lines=4) }
        }
        Space(10)
        Switch(checked,null,Modifier.height(40.dp))
    }
}
@Composable fun Note(text: String, icon: Int=R.drawable.g_info, gold: Boolean=false) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(if(gold) ink.butter else ink.pale).padding(13.dp),
        verticalAlignment=Alignment.Top) {
        Glyph(icon,18,if(gold) ink.gold else ink.primary); Space(8)
        Txt(text,13,if(gold)ink.gold else ink.faint,modifier=Modifier.weight(1f),lines=12)
    }
}
@Composable fun EmptyState(title: String,content: String,icon: Int=R.drawable.g_inbox,small: Boolean=false) {
    Column(Modifier.fillMaxWidth().padding(vertical=if(small)16.dp else 35.dp,horizontal=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        BadgeIcon(icon,size=if(small)42 else 54)
        Gap(12); Txt(title,16,weight=FontWeight.SemiBold,lines=3,center=true)
        if (content.isNotBlank()) { Gap(6); Txt(content,13,ink.faint,lines=5,center=true) }
    }
}
@Composable fun Segments(labels: List<String>,selected: Int,onSelect: (Int)->Unit) {
    SwitchTrack(labels,selected,Modifier.fillMaxWidth(),onSelect=onSelect)
}
@Composable fun Pill(label: String,selected: Boolean=false,click: ()->Unit) {
    Box(Modifier.heightIn(min=48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick=click),contentAlignment=Alignment.Center) {
        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if(selected)ink.primary else ink.pale)
            .padding(horizontal=14.dp,vertical=8.dp)) {
            Txt(label,13,if(selected) ink.onPrimary else ink.faint,FontWeight.Medium)
        }
    }
}
/** Keep the query only in the current navigator. It never enters preferences or backup files. */
@Composable fun FindBar(value:String,global:Boolean=false,sourceSearch:Boolean=false,compact:Boolean=false,update:(String)->Unit) {
    val n=nav
    val focus=LocalFocusManager.current
    val requester=remember { FocusRequester() }
    var active by remember { mutableStateOf(false) }
    val keyboard=LocalSoftwareKeyboardController.current
    val shape=RoundedCornerShape(17.dp)
    val hint=if(sourceSearch && compact)"搜索来源" else if(sourceSearch)"搜索应用、银行简称或包名" else if(LocalDensity.current.fontScale>1.3f)"搜索账目" else if(global)"商户、分类、来源、备注或金额" else "搜商户、分类、备注或金额"
    Row(Modifier.fillMaxWidth().clip(shape).background(ink.paper)
        .border(if(active)1.3.dp else .7.dp,if(active)ink.primary else ink.border,shape)
        .clickable(onClickLabel=if(sourceSearch)"搜索来源" else "搜索账目"){requester.requestFocus();keyboard?.show()}
        .heightIn(min=52.dp).padding(start=15.dp),verticalAlignment=Alignment.CenterVertically) {
        Glyph(R.drawable.g_search,19,if(active)ink.primary else ink.faint)
        Space(10)
        BasicTextField(value=value,onValueChange={if(it.length<=(if(sourceSearch)130 else 80))update(it)},
            modifier=Modifier.weight(1f).focusRequester(requester).onFocusChanged{active=it.isFocused}
                .semantics {contentDescription=if(sourceSearch)"搜索通知来源" else if(global)"搜索所有账目" else "搜索当前账单"}.padding(vertical=10.dp),
            textStyle=TextStyle(fontSize=16.sp,color=ink.text,fontFamily=reading),
            cursorBrush=SolidColor(ink.primary),singleLine=true,
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search,autoCorrectEnabled=false),
            keyboardActions=KeyboardActions(onSearch={focus.clearFocus()}),
            decorationBox={input->
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterStart) {
                    if(value.isEmpty())Txt(hint,14,ink.faint,lines=1)
                    input()
                }
            })
        if(value.isNotEmpty())RoundAction(R.drawable.g_x,"清空搜索",ink.faint,size=18){
            update("")
            requester.requestFocus()
            keyboard?.show()
        } else Space(13)
    }
    if(global) LaunchedEffect(Unit) {
        if(n.startTyping) {
            n.startTyping=false
            requester.requestFocus()
            keyboard?.show()
        }
    }
    if(!compact)Gap(11)
}

@Composable fun Field(value: String,label: String,onChange: (String)->Unit, modifier: Modifier=Modifier,
                     max: Int=80,password: Boolean=false,decimal: Boolean=false,lines: Int=1,placeholder: String="",next:Boolean=false) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(value,{ if (it.length<=max) onChange(it) },modifier.fillMaxWidth(),label={Text(label)},
        singleLine=lines==1,maxLines=lines,shape=RoundedCornerShape(15.dp),
        placeholder=if (placeholder.isNotEmpty()) ({ Text(placeholder) }) else null,
        textStyle=TextStyle(fontSize=16.sp,color=ink.text),
        visualTransformation=if(password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon=if(password) ({ RoundAction(if(visible)R.drawable.g_eye_off else R.drawable.g_eye,
            if(visible)"隐藏密码" else "显示密码",ink.faint) { visible=!visible } }) else null,
        keyboardOptions=KeyboardOptions(keyboardType=when { password -> KeyboardType.Password; decimal -> KeyboardType.Decimal; else -> KeyboardType.Text },
            imeAction=if(next)ImeAction.Next else ImeAction.Default,
            autoCorrectEnabled=if(password)false else null),
        colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=ink.line,unfocusedContainerColor=ink.paper,focusedContainerColor=ink.paper))
}
@Composable fun Confirm(title: String,text: String,yes: String="确认",alert: Boolean=false,
                        cancel: ()->Unit,apply: ()->Unit) {
    AlertDialog(onDismissRequest=cancel,title={Txt(title,19,weight=FontWeight.Bold,lines=3)},
        text={ Txt(text,15,ink.faint,lines=14) },containerColor=ink.paper,
        dismissButton={ TextButton(cancel) { Txt("取消",15,ink.faint) } },
        confirmButton={ TextButton(apply) { Txt(yes,15,if(alert)ink.red else ink.primary,FontWeight.Bold) } })
}
// Preserve a tab’s position while navigating. Tap its icon again to go back to the top.
@Composable fun tabListState(page:Page):LazyListState {
    val n=nav
    val state=rememberLazyListState()
    LaunchedEffect(n.returnTop) {
        if(n.returnTop==page) {
            try { state.animateScrollToItem(0) }
            finally { if(n.returnTop==page)n.returnTop=null }
        }
    }
    return state
}

@Composable fun ScrollPage(title: String, back: Boolean=true, actions: @Composable RowScope.()->Unit={}, body: @Composable ColumnScope.()->Unit) {
    val state=rememberScrollState()
    if(!back) {
        val n=nav
        LaunchedEffect(n.returnTop) {
            if(n.returnTop==n.tab) {
                try { state.animateScrollTo(0) }
                finally { if(n.returnTop==n.tab)n.returnTop=null }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Top(title,back,actions)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(state).padding(horizontal=18.dp)) {
            Gap(6); body(); Gap(32)
        }
    }
}
/** A single, complete label inside date controls and other space-constrained buttons. */
@Composable fun FitLabel(label:String,size:Int,modifier:Modifier=Modifier,tint:Color=ink.text,
                         weight:FontWeight=FontWeight.Medium,min:Int=11) {
    val density=LocalDensity.current
    val minimum=with(density) {minOf(min.toFloat(),min.dp.toSp().value).sp}
    BasicText(label,modifier,style=TextStyle(color=tint,fontFamily=reading,fontWeight=weight,
        fontSize=size.sp,textAlign=TextAlign.Center),maxLines=1,softWrap=false,
        autoSize=TextAutoSize.StepBased(minimum,size.sp,.5.sp))
}
