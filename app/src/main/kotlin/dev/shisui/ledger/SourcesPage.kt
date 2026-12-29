package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit

private val pinnedSources=listOf(WECHAT,ALIPAY,CMB,BOCOM,UNION,"掌上生活","买单吧",SMS)

private fun Source.subtitle(limited:Boolean)=when(group) {
    SourceGroup.MESSAGES -> if(limited)"当前仅限招行、交行的通知" else "只看银行提醒，不读短信箱"
    SourceGroup.CREDIT -> institution
    SourceGroup.CUSTOM -> id
    SourceGroup.WALLET -> when(name) {
        WECHAT -> "只识别支付、收款与红包提醒"
        QQ_PAY -> "仅钱包通知"
        "移动钱包" -> "原和包"
        "OPPO钱包" -> "欢太钱包"
        "三星钱包" -> "三星智付"
        "星图金融" -> "原苏宁金融"
        else -> ""
    }
    SourceGroup.BANK -> when(name) {
        "平安银行" -> "平安口袋银行"
        "浙江农商银行" -> "丰收互联"
        "四川农商银行" -> "个人手机银行"
        else -> ""
    }
    else -> if(id=="me.ele")"原饿了么" else ""
}

@Composable private fun SourceRow(item:Source,picker:Boolean,checked:Boolean,limited:Boolean,remove:()->Unit) {
    val n=nav
    val focus=LocalFocusManager.current
    val info=item.subtitle(limited)
    val action=if(picker)Modifier.clickable {
        n.simulationId=item.id
        n.back()
    } else Modifier.toggleable(checked,role=Role.Switch) {
        focus.clearFocus()
        n.options.setSources(setOf(item.id),it)
    }
    Row(Modifier.fillMaxWidth().background(ink.paper),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).then(action).heightIn(min=59.dp).padding(vertical=9.dp,horizontal=16.dp),
            verticalAlignment=Alignment.CenterVertically) {
            if (LocalDensity.current.fontScale <= 1.3f && item.name in pinnedSources) {
                if (item.name == SMS) ActionIcon(R.drawable.g_message_square_text,ink.gold)
                else AccountBadge(item.name)
                Space(11)
            }
            Column(Modifier.weight(1f)) {
                Txt(item.name,16,weight=FontWeight.Medium,lines=2)
                if(info.isNotBlank()) { Gap(3); Txt(info,13,ink.faint,lines=5) }
            }
            Space(9)
            if(!picker)Switch(checked,null,Modifier.height(40.dp))
            else if(item.id==n.simulationId)Glyph(R.drawable.g_check,21,ink.primary,"当前来源")
            else Glyph(R.drawable.g_chevron_right,16,ink.faint)
        }
        if(!picker && item.group==SourceGroup.CUSTOM)RoundAction(R.drawable.g_trash_2,"移除"+item.name,ink.faint,size=18,click=remove)
    }
}

@Composable private fun ExpandSources() {
    val n=nav
    val opts=n.options
    val ids=opts.newFinancialIds
    var confirming by remember { mutableStateOf(false) }
    if(ids.isEmpty() && !opts.limitedSms)return
    BoxCard(color=ink.soft,padding=14) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(if(ids.isEmpty())"扩展银行短信" else "新增 ${ids.size} 个金融来源",16,ink.text,FontWeight.SemiBold,lines=3)
                Gap(3)
                Txt(if(ids.isEmpty())"识别更多银行发出的交易提醒" else "保留已关闭的来源，购物和出行另选",12,ink.faint,lines=4)
            }
            TextButton(onClick={confirming=true}) { Txt("启用",15,ink.primary,FontWeight.SemiBold) }
            RoundAction(R.drawable.g_x,"不再提示",ink.faint,size=16) {opts.store.edit{putBoolean("showExpansion",false)}}
        }
    }
    Gap(12)
    if(confirming) Confirm("启用新增来源？",
        buildString {
            if(ids.isNotEmpty())append("加入 ${ids.size} 个银行、信用卡、钱包及收款应用。")
            if(opts.limitedSms)append("银行短信将从招行和交行扩展至来源列表中的银行。")
            append("仅识别启用后收到的新通知，不读取历史记录。")
        },"启用",cancel={confirming=false}) {
        opts.setSources(ids,true,expand=true)
        confirming=false
        n.toast("已启用新增金融来源")
    }
}

@Composable private fun FilterButton(current:SourceGroup?,label:String,show:()->Unit) {
    val selected=current!=null
    val tint=if(selected)ink.onPrimary else ink.primary
    Row(Modifier.heightIn(min=48.dp).clip(RoundedCornerShape(13.dp)).clickable(onClick=show),
        verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.clip(RoundedCornerShape(13.dp)).background(if(selected) ink.primary else ink.soft)
            .padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Txt(label,13,tint,FontWeight.Medium,lines=1)
            Space(5)
            Glyph(R.drawable.g_chevron_down,15,tint)
        }
    }
}

private fun sourceIcon(group:SourceGroup?)=when(group) {
    SourceGroup.WALLET->R.drawable.g_wallet
    SourceGroup.BANK->R.drawable.g_landmark
    SourceGroup.CREDIT->R.drawable.g_credit_card
    SourceGroup.POS->R.drawable.g_banknote
    SourceGroup.SHOP->R.drawable.g_shopping_bag
    SourceGroup.FOOD->R.drawable.g_utensils
    SourceGroup.TRAVEL->R.drawable.g_bus_front
    SourceGroup.LIFE->R.drawable.g_house
    SourceGroup.MESSAGES->R.drawable.g_message_square_text
    SourceGroup.CUSTOM->R.drawable.g_smartphone
    else->R.drawable.g_layout_grid
}

@Composable private fun SourceGroups(rows:List<Source>,selected:Set<String>,picker:Boolean,filter:String,
    close:()->Unit,choose:(String)->Unit) {
    val groups=SourceGroup.entries.filter { g-> rows.any { it.group==g } }
    val cells=buildList {
        add("" to "全部")
        if(!picker)add("enabled" to "已启用")
        groups.forEach { add(it.name to it.label) }
    }
    Sheet("按类别筛选",close) {
        val columns=if(LocalDensity.current.fontScale>1.48f)1 else 2
        cells.chunked(columns).forEach { line->
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                line.forEach { (id,title)->
                    val group=groups.firstOrNull { it.name==id }
                    val picked=filter==id
                    val fg=if(picked)ink.onPrimary else ink.text
                    val number=when(id) {
                        ""->rows.size
                        "enabled"->selected.size
                        else->rows.count {it.group==group}
                    }
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(if(picked)ink.primary else ink.pale)
                        .clickable{choose(id)}.heightIn(min=58.dp).padding(horizontal=12.dp,vertical=8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Glyph(if(id=="enabled")R.drawable.g_circle_check else sourceIcon(group),18,if(picked)fg else ink.primary)
                        Space(9)
                        Txt(title,14,fg,FontWeight.Medium,Modifier.weight(1f),lines=2)
                        Space(3)
                        Txt(number.toString(),12,if(picked)fg else ink.faint)
                    }
                }
                if(line.size<columns)Spacer(Modifier.weight(1f))
            }
            Gap(10)
        }
        if(!picker)Txt("这里列出可识别的来源，未安装的应用不会产生通知。",13,ink.faint,lines=5)
    }
}

@Composable fun SourcesPage() {
    val n=nav
    val options=n.options
    val tick=LocalTick.current
    val picker=n.selectingSource
    val focus=LocalFocusManager.current
    val selectedIds=remember(tick){options.selected}
    val custom=remember(tick){options.extra}
    val rows=remember(custom) { sourceRows(custom).sortedBy { item->
        val pin=pinnedSources.indexOf(item.name)
        when {
            pin>=0 -> pin
            item.group==SourceGroup.CUSTOM -> 8
            else -> 9
        }
    } }
    var filter by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var add by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf("") }
    var batch by remember { mutableStateOf(false) }
    val list=rememberLazyListState()
    var showFilters by remember {mutableStateOf(false)}
    val current=SourceGroup.entries.find { it.name==filter }
    fun choose(value:String) {
        focus.clearFocus()
        showFilters=false
        filter=value
    }
    fun show() { focus.clearFocus();showFilters=true }
    if(showFilters)SourceGroups(rows,selectedIds,picker,filter,{showFilters=false},::choose)
    LaunchedEffect(custom) {
        if(filter=="CUSTOM" && custom.isEmpty())filter=""
    }
    val visible=remember(rows,filter,search,selectedIds) {
        rows.filter { it.matches(search) && when {
            filter=="enabled" -> it.id in selectedIds
            current!=null -> current==it.group
            else -> true
        } }
    }
    val count=visible.count {it.id in selectedIds}
    val allOn=count==visible.size
    LaunchedEffect(search,filter){list.scrollToItem(0)}
    val selected=n.host.chosenSource
    val known=selected?.let { value->rows.firstOrNull { it.id==value.first } }
    LaunchedEffect(known) {
        if(known!=null) {
            add=false
            n.host.chosenSource=null
            focus.clearFocus()
            filter=""
            search=known.name
            n.toast("已找到来源，可在此切换")
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val short=maxHeight<430.dp
        val large=LocalDensity.current.fontScale>1.30f || maxWidth<355.dp
        Column(Modifier.fillMaxSize()) {
            if(!short)Top(if(picker)"选择测试来源" else "通知来源") {
                if(!picker) TextButton(onClick={focus.clearFocus();add=true}) {
                    Glyph(R.drawable.g_plus,17,ink.primary)
                    Space(3)
                    Txt("添加",15,ink.primary,FontWeight.Medium)
                }
            }
            val inset=if(short)5.dp else 17.dp
            Row(Modifier.fillMaxWidth().padding(start=inset,end=inset,top=5.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if(short)RoundAction(R.drawable.g_chevron_left,"返回",size=24){n.back()}
                Column(Modifier.weight(1f)) {
                    FindBar(search,sourceSearch=true,compact=short || large){search=it}
                }
                if(short || large) {
                    Space(9)
                    FilterButton(current,current?.label ?: if(filter=="enabled")"已启用" else "全部",::show)
                }
                if(short && !picker)RoundAction(R.drawable.g_plus,"添加",ink.primary){focus.clearFocus();add=true}
            }
            if(!short && !large) Row(Modifier.fillMaxWidth().padding(horizontal=17.dp),
                horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                Pill("全部",filter=="") {choose("")}
                if(!picker)Pill("已启用",filter=="enabled") {choose("enabled")}
                Spacer(Modifier.weight(1f))
                FilterButton(current,current?.label ?: "按类别筛选",::show)
            }
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal=17.dp)) {
                if(!short)Gap(4)
                LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(17.dp)),state=list,contentPadding=PaddingValues(bottom=20.dp)) {
                    item("summary") {
                        Row(Modifier.fillMaxWidth().heightIn(min=42.dp).padding(horizontal=3.dp),verticalAlignment=Alignment.CenterVertically) {
                            val label=when {
                                picker -> "${visible.size} 个来源，仅作识别测试"
                                filter=="enabled" -> "已启用 $count 个来源"
                                search.isNotBlank() -> "找到 ${visible.size} 个，已启用 $count 个"
                                current==null -> "已启用 $count / ${rows.size} 个来源"
                                else -> "已启用 $count / ${visible.size}"
                            }
                            Txt(label,13,ink.faint,modifier=Modifier.weight(1f),lines=3)
                            if(!picker && visible.isNotEmpty() && search.isBlank() && current!=null && current!=SourceGroup.MESSAGES)
                                TextButton(onClick={batch=true}) { Txt(if(allOn)"关闭本组" else "启用本组",14,ink.primary,FontWeight.Medium) }
                        }
                    }
                    if(options.showExpansion && !picker && filter.isEmpty() && search.isBlank()) item("expand"){ ExpandSources() }
                    if(current!=null && !current.direct && current!=SourceGroup.CUSTOM && !picker && visible.isNotEmpty())
                        item("policy") {
                            Note("只识别明确完成且带金额的交易。疑似重复的收支会留待核对。")
                            Gap(10)
                        }
                    if(!picker && options.limitedSms && visible.any { it.id==SMS_ID } && !(options.showExpansion && filter.isEmpty() && search.isBlank()))
                        item("sms-limit"){
                            BoxCard(padding=0){
                                ActionRow(R.drawable.g_message_square_text,"扩展银行短信","仅从通知栏识别，不读取短信箱","启用") {
                                    options.setSources(setOf(SMS_ID),true)
                                }
                            }
                            Gap(10)
                        }
                    if(visible.isEmpty())item("empty") {
                        EmptyState(if(search.isNotBlank())"没有匹配的来源" else "还没有启用来源",
                            if(filter.isNotBlank())"试试切换到「全部」" else if(!picker)"点右上角添加其他支付应用" else "试试搜索应用名称或银行简称",
                            R.drawable.g_search)
                        if(filter.isNotBlank())Secondary("查看全部来源"){ choose("") }
                    }
                    itemsIndexed(visible,key={_,item->item.id},contentType={_,_->if(picker)"test" else "switch"}) { index,item->
                        val first=index==0
                        val last=index==visible.lastIndex
                        val top=if(first)18.dp else 0.dp
                        val bottom=if(last)18.dp else 0.dp
                        Column(Modifier.clip(RoundedCornerShape(top,top,bottom,bottom)).background(ink.paper)) {
                            if(!first)Hairline(if(item.name in pinnedSources && !large) 65 else 16)
                            SourceRow(item,picker,item.id in selectedIds,options.limitedSms){ remove=item.id }
                        }
                    }
                }
            }
        }
    }
    if(batch && current!=null) {
        val action=if(allOn)"关闭" else "启用"
        Confirm("$action「${current.label}」全部来源？",
            if(allOn)"已保存的账目会保留。再次开启也不会补记暂停期间的通知。"
            else "这组包含 ${visible.size} 个来源。只处理新通知，你可以随时关闭单个来源。",action,cancel={batch=false}) {
                options.setSources(visible.mapTo(hashSetOf()){it.id},!allOn)
                batch=false
            }
    }
    if(known==null && (add || selected!=null)) {
        var pkg by remember(selected) { mutableStateOf(selected?.first.orEmpty()) }
        var label by remember(selected) { mutableStateOf(selected?.second.orEmpty()) }
        fun closeSource() { add=false;n.host.chosenSource=null }
        AlertDialog(onDismissRequest=::closeSource,containerColor=ink.paper,
            title={Txt("添加通知来源",19,weight=FontWeight.Bold)},
            text={Column(Modifier.verticalScroll(rememberScrollState())) {
                Txt("仅添加你信任的支付应用。新来源使用通用中文规则，可能无法识别所有格式。",13,ink.faint,lines=5)
                Gap(11)
                Secondary(if(selected==null)"从手机选择应用" else "重新选择应用",icon=R.drawable.g_smartphone) { n.host.choosePaymentApp() }
                Gap(8);Field(label,"应用名称",{label=it},max=12)
                Gap(8);Field(pkg,"Android 包名",{pkg=it},max=130,placeholder="例如 com.example.wallet")
            }},
            dismissButton={TextButton(onClick=::closeSource){Txt("取消",15,ink.faint)}},
            confirmButton={TextButton(onClick={
                try {
                    options.addExtra(pkg.trim(),label.trim()); choose("CUSTOM");search="";closeSource();n.toast("已添加通知来源")
                } catch(_:IllegalArgumentException) {n.toast("请检查名称和包名，内置来源请直接开关")}
            }){Txt("添加",15,ink.primary,FontWeight.Bold)}})
    }
    if(remove.isNotBlank()) Confirm("移除来源？","已记下的账目会继续保留。","移除",true,{remove=""}) {options.removeExtra(remove);remove=""}
}

