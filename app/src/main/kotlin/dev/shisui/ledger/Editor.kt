package dev.shisui.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

// This draft survives a screen lock, but is never written to the saved-state bundle.
class EntryDraft(initial: Entry?, date: LocalDate) {
    val kind=mutableStateOf(initial?.kind ?: Kind.OUT)
    val category=mutableStateOf(initial?.category ?: "餐饮")
    val who=mutableStateOf(initial?.who.orEmpty())
    val memo=mutableStateOf(initial?.memo.orEmpty())
    val source=mutableStateOf(initial?.source ?: MANUAL)
    val account=mutableStateOf(initial?.account.orEmpty())
    val day=mutableStateOf(initial?.day ?: date)
    val time=mutableStateOf(initial?.at?.time() ?: LocalTime.now())
    val digits=mutableStateOf(initial?.amount?.takeIf { it>0 }?.let { money(it,false) }.orEmpty())
    val learn=mutableStateOf(false)
    val showMore=mutableStateOf(false)
    val edited=mutableStateOf(false)
    val resetAmount=mutableStateOf(digits.value.isNotEmpty())
    val clearedAmount=mutableStateOf<String?>(null)

    // Called on a new manual draft. Never copy the payment ID, original timestamp,
    // notification references, memo or merge state into a refund.
    fun fillRefund(payment:Entry,fundingAccount:String) {
        require(payment.kind==Kind.OUT && payment.posted)
        kind.value=Kind.REFUND
        category.value=payment.category
        who.value=payment.who
        source.value=if(fundingAccount in channels)fundingAccount else MANUAL
        account.value=if(source.value==fundingAccount)"" else fundingAccount
        digits.value=money(payment.amount,false)
        resetAmount.value=true
    }
}

@Composable fun Editor() {
    val n=nav; val b=book; val initial=n.edit
    val draft=n.draft ?: return
    var kind by draft.kind
    var category by draft.category
    var who by draft.who
    var memo by draft.memo
    var source by draft.source
    var account by draft.account
    var day by draft.day
    var time by draft.time
    var digits by draft.digits
    var learn by draft.learn
    var showMore by draft.showMore
    var newCategory by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var similar by remember { mutableStateOf<Entry?>(null) }
    var edited by draft.edited
    var resetAmount by draft.resetAmount
    var clearedAmount by draft.clearedAmount
    val ime=WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)>0
    val focus=LocalFocusManager.current
    val scroll=rememberScrollState()
    val scope=rememberCoroutineScope()
    val feedback=LocalHapticFeedback.current
    var details by remember { mutableIntStateOf(-1) }
    val categories=remember(b.profile,kind){ b.profile.categories(kind) }
    fun cancel() {
        if(edited) discard=true else n.back()
    }
    BackHandler(!n.busy) { cancel() }
    fun save(confirmed:Entry?=null) {
        val value=cents(digits)
        if (value==null) { n.toast("请输入大于 0 的金额，最多两位小数"); return }
        if (day.isAfter(LocalDate.now())) { n.toast("请选择今天或之前的日期"); return }
        val base=initial ?: Entry(kind=kind,category=category,amount=value)
        val row=base.copy(kind=kind,category=category,amount=value,who=who.trim(),memo=memo.trim(),at=day.stamp(time),source=source,account=account)
        n.runTask {
            val conflict=n.repo.save(row,learn,initial,confirmed)
            if(conflict!=null) {
                similar=conflict
                return@runTask
            }
            n.setDate(day)
            n.back()
            if(initial==null && n.page==Page.DETAIL)n.focus=row.id
            if(initial==null && n.page in listOf(Page.STATS,Page.SETTINGS,Page.ACCOUNTS)) n.home()
            if(initial==null && n.page==Page.HOME)n.returnTop=Page.HOME
            if(initial==null && n.page==Page.HOME && n.accountFilter.isNotEmpty()) {
                val liveBook=(n.repo.state.value as? VaultState.Open)?.ledger
                if(liveBook?.accountFor(row)!=n.accountFilter)n.accountFilter=""
            }
            n.toast(when {
                initial!=null -> "已保存"
                row.kind==Kind.REFUND -> "已记退款，支出已抵扣"
                else -> "已记一笔"
            })
        }
    }
    fun press(key: String) {
        focus.clearFocus()
        if(scroll.value>0 && !scroll.isScrollInProgress)scope.launch {scroll.animateScrollTo(0)}
        val state=AmountDraft(digits, resetAmount, clearedAmount)
        val next=state.press(key)
        if(next==null) {
            n.toast("最多九位整数和两位小数")
        } else if (next!=state) {
            feedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            digits=next.text
            clearedAmount=next.cleared
            resetAmount=next.replace
            edited=true
        }
    }
    val shortcuts=remember(categories,kind){
        val preferred=if(kind==Kind.IN)listOf("工资","转账","红包","奖金","副业","理财","其他")
            else listOf("餐饮","购物","交通","日用","住房","娱乐","医疗","转账","红包")
        (preferred.filter{it in categories}+categories).distinct()
    }
    val accountName=account.ifBlank {initial?.let{b.accountFor(it.copy(account="",source=source))} ?: source}
    val form:@Composable (Modifier,KeypadLayout)->Unit={modifier,layout->
        val compact=layout.compact
        Column(modifier.verticalScroll(scroll).padding(horizontal=16.dp),
            verticalArrangement=Arrangement.SpaceEvenly) {
            val tone = when (kind) {
                Kind.OUT -> ink.primary
                Kind.IN -> ink.gain
                Kind.REFUND -> ink.teal
            }
            Column(Modifier.fillMaxWidth().glass(if (compact) 18 else 23)
                .background(Brush.linearGradient(listOf(tone.copy(alpha = if (ink.dark) .105f else .065f), Color.Transparent)))
                .padding(horizontal=if (compact) 8.dp else 15.dp,vertical=if (compact) 2.dp else 7.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                val tint = if (digits.isEmpty()) ink.faint else ink.text
                Box(Modifier.fillMaxWidth().heightIn(min=if(compact)56.dp else 92.dp)
                    .clip(RoundedCornerShape(14.dp)).clickable(onClickLabel="继续输入金额") {
                        focus.clearFocus()
                        resetAmount=false
                    }.semantics(mergeDescendants = true) {
                        if (resetAmount) stateDescription = "新数字会替换原金额，点此改为追加"
                    }, contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                        AmountText("¥",if(compact)20 else 26,tone,Modifier.alignByBaseline())
                        Space(5)
                        AmountText(typedMoney(digits),if(compact)39 else 54,tint,
                            Modifier.weight(1f,false).alignByBaseline().clip(RoundedCornerShape(10.dp))
                                .background(if(resetAmount)tone.copy(alpha=.19f) else Color.Transparent).padding(horizontal=4.dp),
                            weight=FontWeight(650),tracking=-1.3)
                    }
                }
                if (resetAmount) {
                    Txt("直接输入替换金额，点金额继续编辑",12,ink.faint,lines=2,center=true)
                    Gap(5)
                }
                Hairline()
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                    val short=LocalDensity.current.fontScale>1.4f || compact
                    Row(Modifier.weight(1.03f).clip(CircleShape).heightIn(min=48.dp)
                        .clickable(onClickLabel="选择日期") { pickDate(n.host,day){day=it;edited=true} }
                        .padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.Center) {
                        if(!short){Glyph(R.drawable.g_calendar_days,16,tone);Space(6)}
                        FitLabel(day.heading(n.today),14,Modifier.weight(1f,false),ink.text)
                    }
                    Box(Modifier.clip(CircleShape).heightIn(min=48.dp).widthIn(min=55.dp,max=81.dp)
                        .clickable(onClickLabel="选择时间"){ pickTime(n.host,time){time=it;edited=true} }
                        .padding(horizontal=6.dp),contentAlignment=Alignment.Center) {
                        AmountText(timeLabel(time.hour*60+time.minute),14,ink.text,weight=FontWeight.Medium)
                    }
                    Space(6)
                    Box(Modifier.width(.8.dp).height(15.dp).background(ink.faint.copy(alpha=.45f)))
                    Space(6)
                    Row(Modifier.weight(1.25f).clip(CircleShape).heightIn(min=48.dp)
                        .clickable(onClickLabel="选择记入账户"){showSources=true}.padding(horizontal=4.dp),
                        horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                        if(!short){Glyph(R.drawable.g_wallet,17,tone);Space(6)}
                        Txt(accountName,14,ink.text,FontWeight.Medium,Modifier.weight(1f,false))
                        Space(4)
                        Glyph(R.drawable.g_chevron_down,14,ink.faint)
                    }
                }
            }
            Column {
                Gap(if(compact)2 else 10)
                CategoryGrid(shortcuts,category,false,compact,layout.singleRow,{showMore=true}){cat->
                    if(category!=cat){category=cat;edited=true}
                }
                Gap(if(compact)5 else 10)
            }
            Row(Modifier.fillMaxWidth().padding(bottom=if(compact)5.dp else 13.dp).glass(17)
                .padding(horizontal=7.dp,vertical=if(compact)0.dp else 3.dp),
                verticalAlignment=Alignment.CenterVertically) {
                listOf("商户" to who,"备注" to memo).forEachIndexed { i,(hint,v)->
                    if(i==1)Box(Modifier.width(.8.dp).height(17.dp).background(ink.line))
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {details=i}
                        .heightIn(min=48.dp).padding(horizontal=11.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=if(v.isBlank())Arrangement.Center else Arrangement.Start) {
                        Glyph(if(i==0)R.drawable.g_store else R.drawable.g_notebook_pen,18,ink.faint)
                        Space(8)
                        Txt(v.ifBlank {hint},14,if(v.isBlank())ink.faint else ink.text,modifier=Modifier.weight(1f,false))
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min=66.dp).padding(start=6.dp,end=18.dp),
            verticalAlignment=Alignment.CenterVertically) {
            RoundAction(R.drawable.g_x,"取消",ink.faint, size=23,click=::cancel)
            Space(8)
            Segments(Kind.entries.map { it.label },kind.ordinal) { index->
                if (index!=kind.ordinal) {
                    kind=Kind.entries[index]
                    if(category !in b.profile.categories(kind))category=b.profile.categories(kind).first()
                    edited=true
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val valid=cents(digits)!=null && !n.busy
            val action=if(initial==null)"记入" else "保存"
            val wide=maxWidth>500.dp && maxHeight<450.dp && !ime
            val layout=KeypadLayout(maxHeight.value,LocalDensity.current.fontScale,wide)
            if(wide) {
                Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically) {
                    form(Modifier.weight(1.08f).fillMaxHeight(),layout)
                    QuickPad(Modifier.weight(1f),layout,action,category,valid,clearedAmount!=null,::press){save()}
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    form(Modifier.weight(1f),layout)
                    if(!ime)QuickPad(Modifier.fillMaxWidth(),layout,action,category,valid,clearedAmount!=null,::press){save()}
                }
            }
        }
    }
    if(showMore)Sheet(if(kind==Kind.IN)"收入分类" else "支出分类",{showMore=false}) {
        CategoryGrid(categories,category,true,false,false,{}) {cat->
            if(category!=cat){category=cat;edited=true}
            showMore=false
        }
        Gap(15)
        Secondary("自定义分类",icon=R.drawable.g_plus){showMore=false;newCategory=true}
    }
    if(details>=0)Sheet("补充信息",{details=-1}) {
        val requester=remember { FocusRequester() }
        LaunchedEffect(details) { requester.requestFocus() }
        fun field(i:Int)=if(i==details)Modifier.fillMaxWidth().focusRequester(requester) else Modifier.fillMaxWidth()
        Field(who,"商户或对方（选填）",{ who=it;edited=true },field(0),next=true)
        Gap(9)
        Field(memo,"备注（选填）",{memo=it;edited=true},field(1),max=500,lines=3)
        if(who.isNotBlank()) SwitchRow("记住这个分类","下次相同商户和收支类型用「$category」",learn){learn=it}
        Gap(12)
        Primary("完成"){details=-1}
    }
    similar?.let { existing->
        val state=if(existing.posted)"已记账" else "待确认"
        Confirm("有一笔相近的退款","${existing.at.displayDate()}，${b.accountFor(existing)} 有一笔 ¥${n.amount(existing.amount)} 的退款（$state）。请确认这是另一笔退款，避免重复抵扣。",
            "仍要记入",false,{similar=null}) { similar=null;save(existing) }
    }
    if(discard) Confirm("放弃修改吗？","还没有保存这笔账。","放弃",true,{discard=false}) { n.back() }
    if(showSources)Sheet("记入账户",{showSources=false}) {
        val auto=initial?.automatic==true
        val items=((if(auto)listOf("") else emptyList())+b.profile.opening.keys+channels+b.balances.map { it.name }).distinct()
        if(auto) {
            Note("原始通知来源会保留。修改账户只影响这笔收支的归属。")
            Gap(10)
        }
        items.forEach { method->
            val label=method.ifEmpty { "自动判断" }
            Row(Modifier.fillMaxWidth().clickable {
                if(auto) account=method else {
                    source=if(method in channels)method else MANUAL
                    account=if(method==source)"" else method
                }
                showSources=false;edited=true
            }.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
                AccountBadge(label);Space(12)
                Txt(label,16,modifier=Modifier.weight(1f))
                if(method==(if(auto)account else account.ifBlank{source}))Glyph(R.drawable.g_check,20,ink.primary)
            }
        }
    }
    if(newCategory) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={newCategory=false},containerColor=ink.paper,title={Txt("添加${if(kind==Kind.IN)"收入" else "支出"}分类",18,weight=FontWeight.Bold)},
            text={ Field(name,"分类名称",{name=it},max=6) },dismissButton={ TextButton(onClick={newCategory=false}) { Txt("取消",15,ink.faint) } },
            confirmButton={TextButton(onClick={
                val clean=name.trim()
                if(clean.isEmpty() || clean in categories)n.toast("请填写一个新名称")
                else n.runTask {
                    n.repo.setProfile { if(kind==Kind.IN)it.copy(customIncome=it.customIncome+clean) else it.copy(customSpend=it.customSpend+clean) }
                    category=clean; edited=true; newCategory=false; showMore=false
                }
            }) { Txt("添加",15,ink.primary,FontWeight.Bold) }})
    }
}
