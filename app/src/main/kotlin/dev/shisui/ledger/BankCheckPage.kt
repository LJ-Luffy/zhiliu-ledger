package dev.shisui.ledger

import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable internal fun BankCheckPage() {
    val n=nav
    val opts=n.options
    val monitor=n.app.listener
    val link by monitor.state.collectAsStateWithLifecycle()
    val tick=LocalTick.current
    val live=link.active && opts.capture
    val count=remember(tick) { opts.selected.count { bySourceId[it]?.isBank==true } }
    val sms=SMS_ID in opts.selected
    val enabled=live && (count>0 || sms)
    val session=monitor.deliveries.session
    val automatic=opts.bankRecoverySince>0L
    var optIn by remember { mutableStateOf(false) }
    // Do not retain a financial preview across app switches, screen locks,
    // a settings change or a new listener session.
    val sources=opts.selected
    var results by remember(session,enabled,sources,n.host.resumedAt) { mutableStateOf<List<BankFinding>?>(null) }
    var chosen by remember(session,enabled,sources,n.host.resumedAt) { mutableStateOf<BankFinding?>(null) }
    fun check(item:BankFinding?=null) {
        n.runTask(if(item==null)"正在核对通知栏" else "正在核对并补记") {
            chosen=null
            results=null
            results=n.repo.reviewBanks(session,item)
            if(item!=null)n.toast("已补记一笔")
        }
    }
    ScrollPage("核对银行通知") {
        BoxCard {
            Heading("检查仍在通知栏的提醒",17,lines=2)
            Gap(7)
            Txt("只核对开启自动记账和对应来源后，近 24 小时内仍可见的银行提醒。每条通知只检查当前一笔，不读短信箱。",14,ink.faint,lines=8)
            Gap(14)
            Hairline()
            ActionRow(R.drawable.g_landmark,"通知来源",
                "银行及信用卡应用 ${count} 个 · 银行短信"+if(sms)"已开启" else "已关闭") { n.sourcesForTest() }
            Gap(8)
            if(enabled) {
                Primary(if(results==null)"预览通知栏" else "重新核对",icon=R.drawable.g_search){check()}
                Gap(9)
                Txt("预览不会记账，确认补记前请核对金额和时间。",13,ink.faint,lines=3)
            } else Note(if(!live)"请先返回自动记账，开启记录并连接通知服务。" else "请先在通知来源中启用需要的银行或银行短信。",gold=true)
        }
        val items=results
        if(items!=null) {
            Gap(10)
            Section("核对结果")
            if(items.isEmpty()) {
                Note("没有找到符合条件的银行提醒。请检查来源开关。已清除或系统未提供的通知无法恢复，可在日历中补记。")
            } else {
                items.forEach { item ->
                    val d=item.delivery
                    val existing=d.target(book)
                    BoxCard {
                        Txt(d.time.displayDate()+"  ·  "+item.label,13,ink.faint,lines=3)
                        Gap(6)
                        if(item.amount>0L) {
                            Heading(d.kind?.label.orEmpty()+"  ¥"+n.amount(item.amount),19,lines=2)
                            Gap(5)
                        }
                        Txt(d.status.label,14,if(d.status.check)ink.gold else ink.primary,FontWeight.Medium,lines=3)
                        if(item.available) {
                            Gap(10)
                            Secondary("补记这笔") { chosen=item }
                        } else if(existing!=null) {
                            TextButton({ n.detail(existing) }){Txt("查看账目",14,ink.primary)}
                        }
                    }
                    Gap(9)
                }
            }
        }
        Gap(14)
        BoxCard(padding=0) {
            SwitchRow("重连时自动补记","仅补记开启后仍在通知栏、信息明确且未发现重复的银行交易",automatic) {
                if(it)optIn=true else opts.bankRecoverySince=0
            }
        }
        Gap(12)
        Txt("系统未提供正文、已移除或无法区分的交易不会自动补记。时间按通知送达时间计算。",13,ink.faint,lines=6)
    }
    if(optIn)Confirm("开启重连补记？","每次重新连接时，知流会在本机检查通知栏，只处理已选银行和银行短信中，开启此功能后近 24 小时的提醒。明确的新交易会自动入账，疑似重复的请手动核对。随时可以关闭。","开启",cancel={optIn=false}) {
        opts.bankRecoverySince=now()
        optIn=false
    }
    chosen?.let { row->
        val d=row.delivery
        Confirm("确认补记这笔"+d.kind?.label.orEmpty()+"？",
            row.label+"  ·  "+d.time.displayDate()+"\n金额 ¥"+n.amount(row.amount)+"\n请确认没有在其他渠道或手动记过这笔。","确认补记",cancel={chosen=null}) { check(row) }
    }
}
