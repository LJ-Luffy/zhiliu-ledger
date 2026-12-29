package dev.shisui.ledger

import androidx.core.content.edit
import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.YearMonth

@Composable fun SettingsPage() {
    val n=nav; val b=book; val options=n.options
    val tick=LocalTick.current
    val status by n.app.listener.state.collectAsState()
    val canSend=remember(tick){Evening.canSend(n.host)}
    val isLocked=options.lock
    val capture=options.capture
    val noSource=remember(tick){ !options.hasSources }
    val autoStatus=when { !capture -> "已暂停"; noSource -> "待选择来源"; else -> status.summary }
    val reminder=when { !options.evening -> "已关闭"; !canSend -> "待授权"; else -> timeLabel(options.minute) }
    ScrollPage("我的",false,actions={
        RoundAction(R.drawable.g_circle_question_mark,"使用说明与隐私",ink.faint){n.push(Page.GUIDE)}
    }) {
        Row(Modifier.fillMaxWidth().glass(20).clickable{n.themes()}.padding(15.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Thumbnail(ink.folio,Modifier.size(93.dp,58.dp).clip(RoundedCornerShape(13.dp)))
            Space(15)
            Column(Modifier.weight(1f)) {
                Heading("外观主题",17)
                Gap(4)
                Txt(if(options.theme==0)"跟随系统" else ink.folio.title,14,ink.faint,lines=2)
            }
            Glyph(R.drawable.g_chevron_right,18,ink.faint)
        }
        Gap(15)
        BoxCard(padding=0) {
            ActionRow(R.drawable.g_bell_ring,"自动记账",end=autoStatus) { n.push(Page.AUTO) }
            Hairline(50)
            ActionRow(R.drawable.g_moon_star,"每日晚报",end=reminder) { n.push(Page.EVENING) }
            if(b.pending.isNotEmpty()) {
                Hairline(50)
                ActionRow(R.drawable.g_inbox,"待确认",end="${b.pending.size} 笔",fg=ink.gold) { n.push(Page.PENDING) }
            }
        }
        Gap(15)
        BoxCard(padding=0) {
            ActionRow(R.drawable.g_wallet_cards,"账户管理") { n.push(Page.ACCOUNTS) }
            Hairline(50)
            ActionRow(R.drawable.g_piggy_bank,"月预算",end=if(b.profile.limit(n.month)>0)"已设置" else "") { n.push(Page.BUDGET) }
            Hairline(50)
            ActionRow(R.drawable.g_tag,"商户分类规则") { n.push(Page.RULES) }
        }
        Gap(15)
        BoxCard(padding=0) {
            ActionRow(R.drawable.g_database,"备份与换机",end="导出 / 合并") {n.push(Page.TRANSFER)}
            Hairline(50)
            ActionRow(R.drawable.g_fingerprint_pattern,"账本锁",end=if(isLocked)"已开启" else "未开启") {
                n.host.authenticate(true)
            }
            Hairline(50)
            ActionRow(R.drawable.g_trash_2,"回收站",end=if(b.trash.isNotEmpty())"${b.trash.size} 笔" else ""){n.push(Page.TRASH)}
        }
        Gap(20)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .clickable {n.push(Page.GUIDE)}.padding(vertical=14.dp),
            horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
            Glyph(R.drawable.g_shield_check,16,ink.faint)
            Space(6)
            Txt("知流记账 ${BuildConfig.VERSION_NAME}  ·  ${b.posted.size} 笔收支仅存本机",13,ink.faint,lines=2)
        }
    }
}

internal fun Navigator.notificationAccess() {
    if(Build.VERSION.SDK_INT>=30) {
        val detail=Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,ComponentName(host,PaymentListener::class.java).flattenToString())
        if (runCatching { host.startActivity(detail) }.isSuccess) return
    }
    if(runCatching { host.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.isFailure) {
        toast("请在系统设置搜索「通知使用权」或「读取应用通知」")
        intent(Intent(Settings.ACTION_SETTINGS))
    }
}
internal fun Navigator.messageAccess() {
    if(runCatching { host.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE,host.packageName)) }.isFailure) applicationSettings()
}

@Composable internal fun FoldRow(icon:Int,title:String,summary:String,open:Boolean,toggle:()->Unit) {
    Row(Modifier.fillMaxWidth().semantics {stateDescription=if(open)"已展开" else "已收起"}
        .clickable(onClickLabel=if(open)"收起" else "展开",onClick=toggle)
        .padding(horizontal=16.dp,vertical=14.dp).heightIn(min=45.dp),verticalAlignment=Alignment.CenterVertically) {
        Glyph(icon,21,ink.primary)
        Space(13)
        Column(Modifier.weight(1f)) {
            Txt(title,15,weight=FontWeight.Medium,lines=2)
            Gap(3)
            Txt(summary,13,ink.faint,lines=4)
        }
        Space(9)
        Glyph(if(open)R.drawable.g_chevron_up else R.drawable.g_chevron_down,17,ink.faint)
    }
}

@Composable fun EveningPage() {
    val n=nav; val opts=n.options
    val tick=LocalTick.current
    val granted=remember(tick){Evening.canSend(n.host)}
    val enabled=opts.evening; val minute=opts.minute
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        n.host.tick++
        if(it) Evening.schedule(n.app) else n.toast("可以稍后在系统设置中允许晚报通知")
    }
    fun allow() {
        if(Build.VERSION.SDK_INT>=33 && !n.app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
            && (!opts.store.getBoolean("askedPost",false) || n.host.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            opts.store.edit { putBoolean("askedPost",true) }
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else n.messageAccess()
    }
    ScrollPage("每日晚报") {
        BoxCard(padding=0) {
            SwitchRow("每天汇总一次","只发送晚报，平时静默",enabled) {
                opts.evening=it
                if (it && !granted) allow()
                if (!it) Evening.dismiss(n.app)
                Evening.schedule(n.app)
            }
            AnimatedVisibility(enabled) {
                Column {
                    Hairline(16)
                    Row(Modifier.fillMaxWidth()
                        .clickable {pickTime(n.host,LocalTime.ofSecondOfDay(minute*60L),evening=true) {
                            opts.minute=it.hour*60+it.minute
                            Evening.schedule(n.app)
                        }}.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Glyph(R.drawable.g_moon_star,21,ink.primary)
                        Space(12)
                        Txt("发送时间",15,modifier=Modifier.weight(1f),lines=2)
                        AmountText(timeLabel(minute),22,ink.primary,Modifier.widthIn(max=128.dp),FontWeight.SemiBold)
                        Space(7);Glyph(R.drawable.g_chevron_right,16,ink.faint)
                    }
                }
            }
        }
        if(enabled) {
            Gap(14)
            val masked=opts.lock || n.masked
            if(!granted) {
                Note("收到晚报需要允许发送通知。暂不授权也能自动记账。",gold=true)
                Gap(12)
                Primary("允许发送晚报",icon=R.drawable.g_bell) {allow()}
            } else {
                BoxCard(padding=0) {
                    ActionRow(R.drawable.g_bell,"试发晚报",
                        if(masked)"仅提示查看，金额已隐藏" else "在通知栏查看今天的收入、净支出和待确认笔数") {
                        n.runTask { Evening.send(n.app,n.repo.current(),true); n.toast("已发送到通知栏") }
                    }
                    Hairline(50)
                    ActionRow(R.drawable.g_settings,"系统通知设置") { n.messageAccess() }
                }
            }
            Gap(14)
            Column(Modifier.padding(horizontal=6.dp)) {
                Txt("汇总截至发送时的收支。省电模式可能推迟送达。",13,ink.faint,lines=4)
                Gap(8)
                Txt("隐藏金额或开启账本锁后，晚报只提示查看。",13,ink.faint,lines=4)
            }
        }
    }
}

@Composable fun BudgetPage() {
    val n=nav; val b=book; val month=n.month
    val existing=b.profile.limit(month)
    var amount by remember(month) { mutableStateOf(if(existing>0)money(existing,false) else "") }
    var justMonth by remember { mutableStateOf(month.toString() in b.profile.budgets) }
    val sums=remember(b,month) { b.posted.within(month.atDay(1),false).totals() }
    var reveal by remember(month,n.masked){ mutableStateOf(!n.masked || existing==0L) }
    fun apply(value: Long) {
        n.runTask {
            n.repo.setProfile {
                if(justMonth) it.copy(budgets=it.budgets+(month.toString() to value))
                else it.copy(budget=value,budgets=it.budgets-month.toString())
            }
            n.back(); n.toast(if(value==0L)"预算已关闭" else "月预算已保存")
        }
    }
    ScrollPage("月预算") {
        BoxCard {
            Txt("${month.year} 年 ${month.monthValue} 月",16,weight=FontWeight.SemiBold)
            Gap(8);Txt("净支出 ${n.yuan(sums.expense)}",15,ink.faint,lines=2)
            if(existing>0) {Gap(16);BudgetBar(existing,sums.expense)}
        }
        Gap(14)
        Segments(listOf("每月默认","仅这个月"),if(justMonth)1 else 0) { justMonth=it==1 }
        Gap(13)
        if(reveal) Field(amount,"预算金额（元）",{amount=it},max=12,decimal=true)
        else Secondary("显示并编辑预算",icon=R.drawable.g_eye){reveal=true}
        Gap(8)
        Txt(if(justMonth)"只影响所选月份，其他月份继续使用原来的预算。" else "应用到本月及未单独设置预算的月份。",13,ink.faint,lines=3)
        Gap(13)
        Note("净支出超过预算时，首页与当日晚报会提示。平时不会逐笔提醒。")
        Gap(18)
        Primary("保存预算",enabled=reveal && cents(amount)!=null) { cents(amount)?.let { apply(it) } }
        if(existing>0) { Gap(9); Secondary(if(justMonth)"关闭当月预算" else "关闭默认预算") { apply(0) } }
        if(month.toString() in b.profile.budgets) {
            Gap(10)
            TextButton(onClick={ n.runTask {
                n.repo.setProfile{it.copy(budgets=it.budgets-month.toString())};n.back()
            } }){ Txt("本月恢复为默认预算",14,ink.primary) }
        }
    }
}

@Composable fun RulesPage() {
    val n=nav;val b=book
    var remove by remember { mutableStateOf("") }
    ScrollPage("商户分类规则") {
        Note("编辑一笔明细，填写商户后打开「记住这个分类」。同一商户的相同收支类型会自动套用，以前的账目保持不变。")
        Gap(12)
        BoxCard(padding=0) {
            if(b.profile.rules.isEmpty()) EmptyState("还没有自定义规则","默认会根据商户和支付信息分类",R.drawable.g_tag)
            b.profile.rules.forEach { (key,cat)->
                val kind=Kind.entries.firstOrNull { it.name==key.substringBefore("|") }?.label.orEmpty()
                ActionRow(catIcon(cat),key.substringAfter("|"),"$kind · $cat","移除") {remove=key}
            }
        }
        if(remove.isNotEmpty())Confirm("移除规则？","下次将使用默认分类规则。","移除",true,{remove=""}) {
            n.runTask { n.repo.setProfile {it.copy(rules=it.rules-remove)};remove="" }
        }
    }
}

@Composable fun GuidePage() {
    val n=nav
    ScrollPage("使用说明与隐私") {
        BoxCard {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Mark(46);Space(14);Column {
                    Txt("知流记账",19,weight=FontWeight.Bold)
                    Txt("版本 ${BuildConfig.VERSION_NAME} · 本地账本",13,ink.faint)
                }
            }
        }
        listOf(
            "第一次使用" to "在「我的 → 自动记账」选择来源并开启通知使用权。从连接后开始记录，可回桌面或锁屏。自检和晚报需要另行允许发送通知，自动记账本身无需此权限。",
            "核对银行通知" to "可手动预览通知栏里仍在的银行提醒，确认后补记。重连自动补记默认关闭。开启后仅在重连时检查此后近 24 小时的已选银行和银行短信。只另留最近一次银行处理的来源、时间和状态。",
            "收支如何计算" to "人民币按分记录。发出的转账和红包是支出，收到的计入收入。到账退款抵扣当天和当月支出。信用卡还款不作消费处理。结余等于收入减去净支出，并非银行卡余额。",
            "如果记重或漏记" to "明确重复的通知会合并，打开详情可以拆分。相近的金额会进入待确认。渠道没有通知、通知不含细节或系统限制后台时，可能漏记。可在日历点当天补记。",
            "换手机与更新" to "在原应用上直接安装同一签名的新版本，不要先卸载。换机前导出 .sui 加密备份，另存备份密码，在新设备解密并预览。合并保留本机修改，恢复整个账本会替换内容。",
            "数据在哪里" to "不申请联网权限，账目加密保存在应用私有目录。系统通知权限范围较广，知流记账仅处理启用的来源，不保存完整通知、验证码或聊天记录。系统保存应用的设置不包含账目金额。",
            "安全副本有边界" to "本机副本与账本共用手机密钥。清除数据、卸载、密钥失效或手机损坏都可能使这些副本无法使用。请定期把加密备份另存到电脑。",
            "界面图标" to "轻舟图标和主题封面包含为本应用制作的 AI 辅助插画、矢量图和程序绘图。界面使用 Inter、Noto Sans CJK SC 和 Noto Serif CJK SC 字体，遵循 SIL 开源字体许可。部分操作图标使用 Lucide，遵循 ISC 和 MIT 许可。"
        ).forEach { (heading,text) ->
            Gap(9); Section(heading); Txt(text,14,ink.faint,lines=20)
        }
        var licenses by remember { mutableStateOf(false) }
        TextButton({licenses=!licenses}) { Txt(if(licenses)"收起许可" else "查看开源许可",14,ink.primary) }
        if(licenses) Txt(remember { listOf("LUCIDE-LICENSE.txt","INTER-LICENSE.txt","NOTO-LICENSE.txt").joinToString("\n\n"){name-> n.app.assets.open(name).bufferedReader().use { it.readText() } } },12,ink.faint,lines=680)
    }
}

@Composable fun SimulatePage() {
    val n=nav; val b=book
    val examples=remember { linkedMapOf(
        WECHAT to ("微信支付" to "付款成功，向青禾面馆付款 ¥28.35"),
        ALIPAY to ("支付宝" to "你有一笔 66.66 元的收入"),
        CMB to (CMB to "您账户0000于05月12日08:21在财付通快捷支付73.60元"),
        BOCOM to ("交通银行" to "账户转出人民币 220.00元，可用余额1,530.00元"),
        "掌上生活" to ("交易提醒" to "信用卡消费人民币79.90元，商户：小山超市"),
        "买单吧" to ("消费提醒" to "您的信用卡消费20.68元，商家：风铃咖啡"),
        UNION to ("支付成功" to "支付金额：¥ 3.50 商户：地铁"),
        SMS to ("95555" to "您的招行卡支出人民币25.00元，余额315.00元")
    ) }
    val tick=LocalTick.current
    val selected=remember(n.simulationId,tick) {
        sourceRows(n.options.extra).firstOrNull { it.id==n.simulationId } ?: sources.first()
    }
    val source=selected.name
    val sample=examples[source] ?: when {
        source==QQ_PAY -> "QQ钱包" to "付款成功，实付 18.50 元"
        selected.isBank -> "交易提醒" to "您的尾号1234账户消费人民币 18.50 元，余额 501.00 元"
        selected.group==SourceGroup.POS -> "收款成功" to "微信收款到账 32.80 元"
        selected.group==SourceGroup.TRAVEL -> "扣款成功" to "车费 18.50 元，已通过支付宝支付"
        else -> "支付成功" to "实付 18.50 元，订单号 ABCDEFG1234"
    }
    var title by remember(selected.id) { mutableStateOf(sample.first) }
    var body by remember(selected.id) { mutableStateOf(sample.second) }
    var choice by remember(selected.id) { mutableIntStateOf(0) }
    val test=remember(selected,title,body,b.profile) {
        PaymentParser.parse(Notice(source,title,body,now(),origin=selected.id),b.profile)
    }
    ScrollPage("试一条通知") {
        Note("仅在本机预览识别结果，不会保存或记入账本。请勿填写验证码、完整卡号等敏感内容。")
        Gap(10)
        BoxCard(padding=0) {
            ActionRow(R.drawable.g_smartphone,"测试来源",end=source) { n.sourcesForTest(true) }
        }
        if(selected.id==bySourceName.getValue(CMB).id) {
            Gap(12)
            Segments(listOf("付款","退款","处理中","工资"),choice) { index->
                choice=index
                title=if(index==3)"账户变动通知" else CMB
                body=when(index) {
                    1 -> "您账户0000于05月12日08:25在拼多多支付退款18.50元"
                    2 -> "退款18.50元正在处理中，预计一个工作日内到账"
                    3 -> "尾号1234账户代发工资收入人民币8,800.00元，余额9,020.00元"
                    else -> sample.second
                }
            }
        }
        Gap(8); Field(title,"通知标题",{title=it;choice=-1},max=100); Gap(8)
        Field(body,"通知内容",{body=it;choice=-1},max=900,lines=6)
        Gap(12);Section("识别结果")
        BoxCard {
            if (test==null) Txt(if(BankReceipts.isUnsettled(body.normalized()))
                "退款尚未确认到账，暂不记账" else "没有识别出明确的人民币交易",14,ink.faint,lines=3)
            else {
                Txt(test.kind.label+" · "+test.category,16,ink.primary,FontWeight.SemiBold)
                Gap(6)
                if(test.posted) Txt("¥"+money(test.amount),28,weight=FontWeight.Bold) else Txt(test.review,14,ink.gold)
                if(test.who.isNotEmpty()) { Gap(5);Txt(test.who,14,ink.faint) }
            }
        }
    }
}
