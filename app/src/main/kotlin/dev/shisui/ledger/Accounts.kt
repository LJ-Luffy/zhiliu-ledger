package dev.shisui.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs

fun Ledger.accountEntries(filter:String)=if(filter.isEmpty())posted else balances.firstOrNull{it.name==filter}?.entries.orEmpty()
fun currency(v:Long)=if(v<0)"−¥"+money(-v) else "¥"+money(v)
fun Navigator.yuan(v:Long)=if(masked)"••••" else currency(v)

@Composable fun AccountBadge(name:String,selected:Boolean=false) {
    val (glyph,c)=when(name) {
        WECHAT -> R.drawable.g_message_square_text to ink.gain
        ALIPAY -> R.drawable.g_wallet to ink.primary
        CMB,"掌上生活" -> R.drawable.g_landmark to ink.red
        in bankSources -> R.drawable.g_landmark to ink.teal
        MANUAL -> R.drawable.g_pencil_line to ink.gold
        "现金" -> R.drawable.g_banknote to ink.gain
        else -> R.drawable.g_credit_card to ink.primary
    }
    BadgeIcon(glyph,if(selected)ink.onPrimary else c,if(selected)ink.primary else c.copy(alpha=0.14f),39)
}

@Composable fun AccountSelector(close:()->Unit) {
    val n=nav; val b=book
    Sheet("查看账本",close) {
        Txt("只筛选首页和日历，不影响统计和备份。",13,ink.faint,lines=3)
        Gap(10)
        BoxCard(padding=0) {
            (listOf("" to b.posted.size)+b.balances.map { it.name to it.entries.size }).forEachIndexed { i,(label,count)->
                if(i>0)Hairline(68)
                val active=n.accountFilter==label
                Row(Modifier.fillMaxWidth().clickable { n.accountFilter=label; close() }
                    .padding(horizontal=15.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(label.isEmpty()) BadgeIcon(R.drawable.g_book_open) else AccountBadge(label)
                    Space(12)
                    Txt(label.ifBlank { "我的账本" },16,if(active)ink.primary else ink.text,
                        FontWeight.Medium,modifier=Modifier.weight(1f))
                    Txt("$count 笔",13,ink.faint)
                    Space(10)
                    if(active)Glyph(R.drawable.g_check,18,ink.primary) else Space(18)
                }
            }
        }
        Gap(12)
        Secondary("管理账户",icon=R.drawable.g_wallet_cards) { close();n.push(Page.ACCOUNTS) }
    }
}

@Composable fun AccountsPage() {
    val b=book;val n=nav;val accounts=b.balances
    val hasOpening=b.profile.opening.isNotEmpty()
    var create by remember { mutableStateOf(false) }
    val totals=remember(b){ b.posted.totals() }
    Column(Modifier.fillMaxSize()) {
        Top("账户管理") {
            RoundAction(if(n.masked)R.drawable.g_eye_off else R.drawable.g_eye,if(n.masked)"显示金额" else "隐藏金额") { n.toggleMask() }
            if(accounts.isNotEmpty()) RoundAction(R.drawable.g_plus,"添加账户",size=24){create=true}
        }
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(17.dp,8.dp,17.dp,28.dp)) {
            if(accounts.isNotEmpty())item {
                Cover(Modifier.fillMaxWidth(),extended=!n.masked && money(b.balance).length>9) {
                    Column(Modifier.fillMaxWidth().padding(21.dp)){
                        Txt(if(hasOpening)"账面总余额" else "累计结余",15,ink.caption,FontWeight.Medium)
                        Gap(12)
                        LargeAmount(b.balance,ink.title,illustrated=true)
                        Gap(29)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                            SummaryCell(if(hasOpening)"期初合计" else "累计收入",
                                if(hasOpening)b.profile.opening.values.sum() else totals.received,
                                Modifier.weight(1f),ink.title,ink.caption)
                            SummaryCell(if(hasOpening)"收支变动" else "累计净支出",
                                if(hasOpening)totals.net else totals.expense,
                                Modifier.weight(1f),ink.title,ink.caption)
                        }
                    }
                }
                Gap(13)
                Txt("按已记收支估算，未设期初的账户从 0 开始。实际余额请以银行或支付应用为准。",13,ink.faint,lines=6)
                Gap(8)
                Section("我的账户","${accounts.size} 个")
            }
            items(accounts,key={it.name}) { account->
                Row(Modifier.fillMaxWidth().glass(17).clickable { n.openAccount(account.name) }
                    .padding(horizontal=15.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                    AccountBadge(account.name); Space(12)
                    Column(Modifier.weight(1f)) {
                        Txt(account.name,16,weight=FontWeight.SemiBold)
                        Gap(3)
                        Txt("${account.entries.size} 笔"+if(account.name in b.profile.opening)" · 已设期初" else "",12,ink.faint,lines=2)
                    }
                    Space(7)
                    AmountText(n.yuan(account.balance),16,if(account.balance<0)ink.gold else ink.text,Modifier.widthIn(max=158.dp))
                    Space(6);Glyph(R.drawable.g_chevron_right,15,ink.faint)
                }
                Gap(9)
            }
            if(accounts.isEmpty())item {
                BoxCard {
                    EmptyState("还没有账户","开始记账后按支付渠道汇总，也可以先添加现金、储蓄卡等账户。",R.drawable.g_wallet,true)
                }
                Gap(6)
                Secondary("添加账户",icon=R.drawable.g_plus) {create=true}
            }
        }
    }
    if(create) OpeningDialog(null){create=false}
}

@Composable fun AccountPage() {
    val b=book;val n=nav
    val a=b.balances.firstOrNull {it.name==n.accountName}
    if(a==null) { LaunchedEffect(Unit){n.back()};return }
    var edit by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    val days=remember(a.entries){ a.entries.groupByDay() }
    Column(Modifier.fillMaxSize()) {
        Top(a.name) {
            RoundAction(R.drawable.g_plus,"为这个账户记一笔") { n.editor() }
        }
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(17.dp,6.dp,17.dp,26.dp)) {
            item {
                BoxCard(padding=19) {
                    Txt(if(a.name in b.profile.opening)"账面余额" else "累计结余",14,ink.faint)
                    Gap(7); AmountText(n.yuan(a.balance),30); Gap(15)
                    Row {
                        SummaryCell("累计收入",a.totals.received,Modifier.weight(1f))
                        SummaryCell("累计净支出",a.totals.expense,Modifier.weight(1f))
                    }
                    Gap(14); Hairline()
                    Row(Modifier.fillMaxWidth().clickable { edit=true }.padding(top=14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Txt("期初金额",14,ink.faint,modifier=Modifier.weight(1f))
                        Txt(if(a.name in b.profile.opening)n.yuan(a.initial) else "去设置",15,ink.primary,FontWeight.Medium)
                        Space(6);Glyph(R.drawable.g_chevron_right,16,ink.primary)
                    }
                }
                Gap(10)
                Secondary("在首页查看本账户",icon=R.drawable.g_house){ n.showAccount(a.name) }
                Gap(10);Section("收支明细","${a.entries.size} 笔")
                if(a.entries.isEmpty()) BoxCard {
                    EmptyState("这个账户还没有记录","点右上角 ＋ 记一笔",R.drawable.g_receipt_text,true)
                    TextButton(onClick={remove=true}){Txt("移除空账户",14,ink.red)}
                }
            }
            entryGroups(days,n.today)
        }
    }
    if(edit)OpeningDialog(a){ edit=false }
    if(remove)Confirm("移除空账户？","这会移除「${a.name}」的期初金额。","移除",true,{remove=false}){
        n.runTask { n.repo.setProfile { it.copy(opening=it.opening-a.name) }; n.back() }
    }
}

@Composable private fun OpeningDialog(account:Balance?,close:()->Unit) {
    val n=nav; val b=book
    var label by remember { mutableStateOf(account?.name.orEmpty()) }
    var value by remember { mutableStateOf(account?.initial?.let { money(abs(it),false) }.orEmpty()) }
    var debt by remember { mutableStateOf((account?.initial ?: 0)<0) }
    val name=label.trim()
    val raw=value.trim().ifEmpty{"0"}
    val amount=if(Regex("0([.]0{0,2})?").matches(raw))0L else cents(raw)
    val exists=account==null && b.balances.any{it.name==name}
    AlertDialog(onDismissRequest=close,containerColor=ink.paper,title={
        Txt(if(account==null)"添加账户" else "设置期初金额",19,weight=FontWeight.Bold)
    },text={ Column(Modifier.verticalScroll(rememberScrollState())) {
        if(account==null) {
            Field(label,"账户名称",{label=it},max=12,placeholder="如 现金、日常卡")
            Gap(8)
            if(exists) {Txt("账户已存在，可直接打开修改期初金额",13,ink.red,lines=2);Gap(7)}
        } else { Txt(account.name,15,ink.primary,FontWeight.Medium);Gap(10) }
        Segments(listOf("余额","欠款"),if(debt)1 else 0){debt=it==1};Gap(10)
        Field(value,"期初金额（元）",{value=it},max=12,decimal=true,placeholder="0.00")
        Gap(10)
        Txt("请填开始记账前的余额或欠款。期初金额只改变账户余额，不计入收入和支出。",13,ink.faint,lines=6)
    }},dismissButton={TextButton(onClick=close){Txt("取消",15,ink.faint)}},
        confirmButton={TextButton(enabled=validAccount(name) && !exists && amount!=null,onClick={
            if(amount!=null)n.runTask {
                n.repo.setProfile { it.copy(opening=it.opening+(name to if(debt)-amount else amount)) }
                close()
            }
        }){ Text("保存") }})
}
