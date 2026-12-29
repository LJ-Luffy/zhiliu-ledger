package dev.shisui.ledger

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun Navigator.applicationSettings() {
    intent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",host.packageName,null)))
}

@Composable private fun StatusPanel(status:LinkState,enabled:Boolean,hasSources:Boolean,latest:Delivery?) {
    val n=nav
    val restricted=remember(n.host.resumedAt) {
        Build.VERSION.SDK_INT>=28 && runCatching {
            n.host.getSystemService(ActivityManager::class.java).isBackgroundRestricted
        }.getOrDefault(false)
    }
    val warning=enabled && hasSources && status.access==Access.GRANTED &&
        (restricted || status.checkUnavailable)
    val ready=enabled && hasSources && status.active && !status.unverified && !warning
    val blocked=status.link==Link.STALLED || status.link==Link.UNSUPPORTED || status.unverified || warning
    val title=when {
        !enabled -> "自动记账已暂停"
        status.link==Link.CHECKING -> "正在检查通知使用权"
        status.link==Link.UNSUPPORTED -> "当前系统环境受限"
        status.link==Link.UNKNOWN -> "无法确认通知使用权"
        status.link==Link.NO_ACCESS -> "允许读取交易通知"
        status.link==Link.CONNECTING -> "正在连接通知服务"
        status.link==Link.RESTORING -> "正在恢复连接"
        status.link==Link.STALLED -> "已授权，连接暂未恢复"
        status.unverified -> "已连接，未收到自检通知"
        !hasSources -> "选择通知来源"
        warning -> if(restricted)"已连接，后台运行受限" else "已连接，后台检查受限"
        else -> "通知服务已连接"
    }
    val description=when {
        !enabled -> "暂停期间的收支不会补记。重新开启后，从下一条交易通知开始。"
        status.link==Link.CHECKING -> "正在向系统确认授权状态。"
        status.link==Link.UNSUPPORTED -> "工作资料或部分旧版低内存设备不支持通知监听。可在个人空间使用，或手动记账。"
        status.link==Link.UNKNOWN -> "系统暂时没有返回权限状态。请检查「通知使用权」，再回到这里。"
        status.link==Link.NO_ACCESS -> "在「通知使用权」中选择知流记账。系统授权范围包括所有通知，知流只处理选中的来源，不保存原文，也不读取历史账单。"
        status.busy -> "通知使用权已开启，正在等待系统接通。通常需要几秒，无需反复切换权限。"
        status.link==Link.STALLED -> "系统尚未接通通知服务。请点下方重试，重连后可核对通知栏里仍在的银行提醒。"
        status.unverified -> if(Build.VERSION.SDK_INT>=31)
            "请检查通知使用权里的「静默通知」和应用筛选。若要识别聊天应用的支付提醒，请同时检查「对话」。调整后再点一次自检。"
            else "服务已连接，但测试通知没有返回。请检查系统的通知设置与后台限制，然后再次自检。"
        !hasSources -> "选择常用的支付应用后，知流会尝试接通通知服务。"
        warning -> "本次连接始于 "+status.connectedAt.displayDate()
        else -> "本次连接始于 ${status.connectedAt.displayDate()}。可正常回到桌面或锁屏。"
    }
    BoxCard(color=when { ready->ink.soft; blocked && enabled->ink.butter; else->ink.paper }) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            if(enabled && status.busy) CircularProgressIndicator(Modifier.size(21.dp),strokeWidth=2.dp,color=ink.primary)
            else ActionIcon(when { ready->R.drawable.g_circle_check;blocked && enabled->R.drawable.g_circle_alert;else->R.drawable.g_bell_ring },
                when {ready->ink.gain;blocked && enabled->ink.gold;else->ink.primary})
            Space(11)
            Heading(title,19,lines=3)
        }
        Gap(9)
        Txt(description,14,ink.text,lines=12)
        if(warning) {
            Gap(10)
            Txt(if(restricted)"系统已限制知流在后台运行，锁屏后可能漏记。"
                else "系统未接受后台检查，自动恢复连接可能延迟。",14,ink.gold,lines=4)
            TextButton({ n.applicationSettings() }) { Txt("查看应用系统设置",14,ink.primary) }
        }
        when {
            !enabled || status.busy || status.link==Link.UNSUPPORTED -> Unit
            status.link==Link.IDLE -> {
                Gap(14)
                Primary("选择通知来源") { n.sourcesForTest() }
            }
            status.link==Link.STALLED -> {
                Gap(15)
                Primary("重新连接",icon=R.drawable.g_refresh_cw){n.app.listener.refresh(manual=true)}
            }
            !status.active -> {
                Gap(12)
                Txt("发送通知只用于自检和晚报，自动记账需要通知使用权。",13,ink.faint,lines=5)
                Gap(15)
                Primary(if(status.link==Link.UNKNOWN)"检查通知使用权" else "开启通知使用权",icon=R.drawable.g_bell){n.notificationAccess()}
            }
            status.unverified -> {
                Gap(14)
                Primary("检查通知使用权",icon=R.drawable.g_settings){ n.notificationAccess() }
            }
            !hasSources -> {
                Gap(14)
                Primary("选择通知来源") {n.sourcesForTest()}
            }
            else -> {
                val time=latest?.time ?: n.options.store.getLong("lastTime",0L)
                val last=latest?.let { it.source+" · "+it.outcome } ?:
                    n.options.store.getString("lastResult","").orEmpty()
                if(time>0L && last.isNotBlank()) {
                    Gap(13)
                    Hairline()
                    Gap(12)
                    Txt("最近处理　$last",14,if(latest?.status?.check==true)ink.gold else ink.text,FontWeight.Medium,lines=4)
                    Gap(2)
                    Txt(time.displayDate(),12,ink.faint)
                }
            }
        }
    }
}

@Composable private fun ConnectionTest(state:LinkState) {
    val n=nav
    val monitor=n.app.listener
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed->
        if(allowed) {
            runCatching { Evening.schedule(n.app) }
            monitor.test()
        }
        n.host.tick++
    }
    fun allowPosting() {
        val manager=n.app.getSystemService(NotificationManager::class.java)
        if(manager.areNotificationsEnabled()) {
            val channel=Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,n.app.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID,ListenerMonitor.TEST_CHANNEL)
            if(runCatching { n.host.startActivity(channel) }.isFailure) n.messageAccess()
            return
        }
        if(Build.VERSION.SDK_INT>=33 && (!n.options.store.getBoolean("askedPost",false) ||
                n.host.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            n.options.store.edit { putBoolean("askedPost",true) }
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else n.messageAccess()
    }
    val hint=when(state.probe) {
        Probe.IDLE -> "发送一条静默通知，收到后自动清除，不记账"
        Probe.WAITING -> "正在等待系统返回测试通知…"
        Probe.PASSED -> "${state.checkedAt.hm()} 收到知流的测试通知，仅证明当时连接正常"
        Probe.TIMEOUT -> "发送一条新的静默通知，不会记账"
        Probe.ERROR -> "测试通知未能发出，点按重试"
        Probe.POST_BLOCKED -> "自检需允许发送通知。这不影响读取其他应用的通知"
    }
    val blocked=state.probe==Probe.POST_BLOCKED
    ActionRow(if(state.probe==Probe.PASSED)R.drawable.g_circle_check else R.drawable.g_refresh_cw,
        when(state.probe) {
            Probe.PASSED -> "连接自检通过"
            Probe.WAITING -> "正在自检"
            Probe.TIMEOUT -> "重新自检"
            Probe.POST_BLOCKED -> "允许发送自检通知"
            else -> "连接自检"
        },hint,showArrow=state.probe!=Probe.WAITING
    ) {
        if(blocked)allowPosting() else if(state.probe!=Probe.WAITING)monitor.test()
    }
}

@Composable private fun RecentDeliveries(items:List<Delivery>) {
    val n=nav
    val ledger=book
    var expanded by remember { mutableStateOf(false) }
    val bank=n.options.lastBank()
    if(bank!=null && items.take(3).none { it.id==bank.id && it.time==bank.time }) {
        Txt("最近一次银行处理",15,ink.text,FontWeight.SemiBold)
        Gap(7)
        Txt(bank.time.displayDate()+"  ·  "+bank.source,12,ink.faint,lines=2)
        Gap(3)
        Txt(bank.status.label,14,if(bank.status.check)ink.gold else ink.text,lines=3)
        Gap(12)
        Hairline()
        Gap(12)
    }
    Txt("本次连接 · 处理记录",15,ink.text,FontWeight.SemiBold)
    Gap(5)
    if(items.isEmpty()) {
        Txt("本次连接还没有可显示的处理记录",14,ink.primary,lines=3)
    } else {
        items.take(if(expanded)8 else 3).forEachIndexed { index,item->
            val entry=item.target(ledger)
            if(index>0)Hairline()
            val action=if(entry==null) Modifier else Modifier.clickable(onClickLabel="查看对应账目"){ n.detail(entry) }
            Row(Modifier.fillMaxWidth().then(action).padding(vertical=8.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val clock=item.time.hm()+":"+item.time.time().second.toString().padStart(2,'0')
                    val date=if(item.time.date()==n.today)"" else item.time.date().heading(n.today)+" "
                    Txt("$date$clock  ·  ${item.source}",12,ink.faint,lines=2)
                    Gap(3)
                    Txt(item.outcome,14,when {
                        item.status.check -> ink.gold
                        entry!=null -> ink.primary
                        else -> ink.text
                    },FontWeight.Medium,lines=3)
                }
                if(entry!=null) {
                    Space(10)
                    Glyph(R.drawable.g_chevron_right,16,ink.faint)
                }
            }
        }
        if(items.size>3) {
            Box(Modifier.fillMaxWidth().clickable { expanded=!expanded }.heightIn(min=44.dp),
                contentAlignment=Alignment.Center) {
                Txt(if(expanded)"收起" else "查看最近 ${items.size} 条",14,ink.primary,FontWeight.Medium)
            }
        }
    }
    Gap(6)
    Txt("这里显示最多 8 条处理结果，不代表付款次数。普通微信和 QQ 消息不列入。重连后列表会清空，仅另留最近一次银行处理的来源、时间和状态，不存原文。",13,ink.faint,lines=9)
}

@Composable fun AutoPage() {
    val n=nav
    val tick=LocalTick.current
    val opts=n.options
    val status by n.app.listener.state.collectAsStateWithLifecycle()
    val selected=remember(tick){opts.selected.size}
    val total=remember(tick){sourceRows(opts.extra).size}
    val expand=remember(tick){opts.showExpansion && (opts.limitedSms || opts.newFinancialIds.isNotEmpty())}
    val granted=status.access==Access.GRANTED
    var help by rememberSaveable { mutableStateOf(false) }
    val log by n.app.listener.deliveries.recent.collectAsStateWithLifecycle()
    val recent=remember(log,tick) {
        log.filter { it.id in opts.selected && it.time>=opts.activeSince(it.id,it.source) }
    }
    val latest=recent.firstOrNull { it.status!=DeliveryStatus.SUMMARY } ?: recent.firstOrNull()
    val hint=when {
        !opts.capture || !status.active || recent.isEmpty() -> "检查授权、交易提醒和后台限制"
        recent.any { it.status.check } -> "有通知需要核对，点开查看处理结果"
        else -> "查看银行和支付提醒的处理结果"
    }
    ScrollPage("自动记账") {
        StatusPanel(status,opts.capture,selected>0,latest)
        Gap(15)
        BoxCard(padding=0) {
            if(granted || status.active || !opts.capture) {
                SwitchRow("自动记录收支",checked=opts.capture) {
                    opts.capture=it
                    if(!it)n.app.listener.deliveries.clear()
                }
                Hairline(16)
            }
            ActionRow(R.drawable.g_smartphone,"通知来源",
                if(expand)"点按启用新增的银行和支付应用" else "银行、支付、购物、出行等",
                "$selected / $total") { n.sourcesForTest() }
            if(status.active) {
                Hairline(16)
                ConnectionTest(status)
            }
        }
        Section("检查与帮助")
        BoxCard(padding=0) {
            ActionRow(R.drawable.g_landmark,"核对银行通知",
                if(opts.bankRecoverySince>0)"重连补记已开启，也可手动核对" else "通知栏还有银行提醒时，可预览并补记") {
                n.push(Page.BANK_CHECK)
            }
            Hairline(61)
            ActionRow(R.drawable.g_test_tube_diagonal,"试一条通知","用示例或自填内容检查识别结果，不会入账") {
                n.push(Page.SIMULATE)
            }
            Hairline(61)
            FoldRow(R.drawable.g_circle_question_mark,"连接与漏记帮助",hint,help){help=!help}
            AnimatedVisibility(help) {
                Column {
                    Hairline(16)
                    Column(Modifier.padding(16.dp)) {
                        if(status.active && opts.capture && selected>0) {
                            RecentDeliveries(recent)
                            Gap(12)
                            Hairline()
                            Gap(12)
                        }
                        BackgroundHelp(status)
                        Txt("请在支付应用里开启交易提醒。若系统隐藏敏感信息，通知栏可见的金额也可能无法送达知流。",14,ink.faint,lines=9)
                        Gap(10)
                        if(Build.VERSION.SDK_INT>=31 && granted) {
                            Txt("某些系统可以按类型或应用过滤通知。请在通知使用权中检查「对话」「通知」「静默通知」，以及是否排除了支付应用。",14,ink.faint,lines=10)
                            Gap(10)
                        }
                        if(Build.VERSION.SDK_INT>=33 && !granted) {
                            Txt("如果系统提示设置受限，请先核实安装包和开发者的可信度。在应用系统设置的更多菜单中，可查看系统提供的受限设置选项。",14,ink.faint,lines=10)
                            Gap(10)
                        }
                        Txt("锁屏后漏记，可在系统设置中允许知流后台活动和自启动。若点过「强行停止」，请再打开一次知流。",14,ink.faint,lines=10)
                        Gap(10)
                        Txt("已授权仍未接通时先试重新连接。若系统持续不响应，可在通知使用权中关闭再开启知流记账。请勿卸载或清除数据。",14,ink.faint,lines=12)
                    }
                    Hairline(16)
                    ActionRow(R.drawable.g_settings_2,"应用系统设置"){n.applicationSettings()}
                }
            }
            if(granted || status.link==Link.UNKNOWN) {
                Hairline(16)
                ActionRow(R.drawable.g_shield_check,"通知使用权",end=if(granted)"已授权" else "去查看"){n.notificationAccess()}
            }
        }
    }
}
