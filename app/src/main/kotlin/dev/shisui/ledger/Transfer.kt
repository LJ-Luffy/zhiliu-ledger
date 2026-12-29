package dev.shisui.ledger

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private fun pickerIntent(action: String,mime: String,filename: String?=null) = Intent(action).apply {
    type=mime
    addCategory(Intent.CATEGORY_OPENABLE)
    putExtra(Intent.EXTRA_LOCAL_ONLY,true)
    if(filename!=null) putExtra(Intent.EXTRA_TITLE,filename)
}
private fun filename(suffix: String): String = "知流记账-"+ LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))+suffix

class TransferState {
    val importUri=mutableStateOf<Uri?>(null)
    val passError=mutableStateOf("")
    val preview=mutableStateOf<Preview?>(null)
    val result=mutableStateOf("")
}

@Composable fun TransferPage(error: String="") {
    val n=nav; val b=book; val broken=error.isNotEmpty()
    var passwordDialog by remember { mutableStateOf(false) }
    var csvConfirm by remember { mutableStateOf(false) }
    var importUri by n.transfer.importUri
    var passError by n.transfer.passError
    var preview by n.transfer.preview
    var copies by remember { mutableStateOf<List<SafetyCopy>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(broken) }
    var result by n.transfer.result
    val tick=LocalTick.current
    val lastBackup=remember(tick) { n.options.store.getLong("lastBackup",0) }
    val changed=remember(tick,b.version) { n.options.store.getBoolean("backupStale",true) }
    LaunchedEffect(refresh,b) { copies=n.repo.listCopies() }
    val staging=preview
    if(staging!=null) {
        BackHandler(!n.busy) { preview=null }
        ImportPreview(staging,{preview=null}) { replace->
            n.runTask(if(replace)"正在恢复账本" else "正在合并账本") {
                try {
                    n.repo.apply(staging,replace)
                    n.setDate(n.today); n.accountFilter=""; n.dayMode=false
                    preview=null; n.home()
                    n.toast(if(replace)"已恢复 ${staging.imported.posted.size} 笔收支" else "已合并，新增 ${staging.plan?.added} 笔")
                } catch(e: DataWarning) { preview=null; throw e }
            }
        }
        return
    }
    ScrollPage(if(broken)"账本保护" else "备份与换机",back=!broken) {
        if(broken) {
            Note(error,R.drawable.g_shield_alert,true); Gap(12)
            Secondary("重新打开账本",icon=R.drawable.g_refresh_cw) { n.runTask { n.repo.open() } }
            Gap(10)
        } else {
            BackupStatus(b.posted.size, lastBackup, changed)
            Gap(17)
            Primary("导出加密备份",icon=R.drawable.g_file_key) { passwordDialog=true }
            Gap(10)
        }
        Secondary("导入或合并备份",icon=R.drawable.g_folder_open) {
            n.host.pickFile(pickerIntent(Intent.ACTION_OPEN_DOCUMENT,"*/*")) { passError=""; importUri=it }
        }
        if(result.isNotEmpty() && !(changed && result.startsWith("已导出并核验"))) {
            Gap(12); Note(result,R.drawable.g_circle_check)
        }
        Gap(11)
        Txt("换机时，将 .sui 文件复制到新手机。输入密码预览后，可合并账目或恢复整个账本。",
            13, ink.faint, lines = 7)
        Gap(22)
        BoxCard(padding=0) {
            if(!broken) {
                ActionRow(R.drawable.g_file_spreadsheet,"导出 CSV 明细表","只供查看，不能用来恢复账本") {csvConfirm=true}
                Hairline(50)
            }
            FoldRow(R.drawable.g_history,"本机安全副本",
                if(copies.isEmpty())"仅保存在本机" else "最近一次  "+copies.first().date.displayDate(),expanded) {
                expanded=!expanded
            }
            AnimatedVisibility(expanded) {
                Column {
                    Hairline(16)
                    Column(Modifier.padding(16.dp)) {
                        Txt("卸载后本机副本也会消失。保留最近 7 份每日副本，以及更新前、导入前和手动副本各 3 份。",13,ink.faint,lines=10)
                        if(!broken) {
                            Gap(12)
                            Secondary("保存一份本机副本",icon=R.drawable.g_plus) {
                                n.runTask { n.repo.snapshot(); refresh++; n.toast("已保存本机副本") }
                            }
                        }
                    }
                    if(copies.isEmpty()) EmptyState("暂无副本","有记录后会在写入前自动保护",R.drawable.g_history,true)
                    copies.forEach { copy->
                        Hairline(16)
                        ActionRow(R.drawable.g_history,copy.label,copy.date.displayDate(),"预览") {
                            n.runTask {preview=n.repo.localPreview(copy)}
                        }
                    }
                }
            }
        }
    }
    if (passwordDialog) PasswordDialog(true,{passwordDialog=false}) { pass->
        passwordDialog=false
        n.host.pickFile(pickerIntent(Intent.ACTION_CREATE_DOCUMENT,"application/octet-stream",filename(".sui"))) { target->
            if(target==null || n.busy) pass.fill(' ')
            else n.runTask("正在加密并核验备份") {
                val cnt=n.repo.export(target,pass)
                result="已导出并核验 $cnt 笔收支。换机前请把 .sui 文件另存到安全位置。"
            }
        }
    }
    val uri=importUri
    if(uri!=null) PasswordDialog(false,{importUri=null;passError=""},passError,{passError=""}) { pass->
        n.runTask("正在解密并检查账本") {
            try {
                preview=n.repo.import(uri,pass)
                importUri=null
            } catch (_: javax.crypto.BadPaddingException) {
                passError="密码不正确或备份受损，原账本未改动"
            }
        }
    }
    if(csvConfirm) Confirm("导出未加密的 CSV？","表格包含金额、商户和备注，拿到文件的人都能查看。换手机请使用加密备份。","导出明细",false,{csvConfirm=false}) {
        csvConfirm=false
        n.host.pickFile(pickerIntent(Intent.ACTION_CREATE_DOCUMENT,"text/csv",filename(".csv"))) { target->
            if(target!=null) n.runTask("正在导出明细") {
                val cnt=n.repo.export(target,null)
                result="已导出 $cnt 笔明细。CSV 没有加密，请妥善保管。"
            }
        }
    }
}

@Composable private fun BackupStatus(count: Int, last: Long, changed: Boolean) {
    val current = last > 0 && !changed
    val color = when {
        current -> ink.gain
        last > 0 -> ink.gold
        else -> ink.primary
    }
    BoxCard(padding = 18) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BadgeIcon(if (current) R.drawable.g_shield_check else R.drawable.g_database,
                color, color.copy(alpha = .12f), 44)
            Space(13)
            Column(Modifier.weight(1f)) {
                Txt("本机账本", 14, ink.faint, FontWeight.Medium)
                Gap(2)
                Heading("$count 笔收支", 23, lines = 2)
            }
        }
        Gap(15)
        Hairline()
        Gap(14)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(when {
                current -> R.drawable.g_circle_check
                last > 0 -> R.drawable.g_circle_alert
                else -> R.drawable.g_file_key
            }, 17, color)
            Space(7)
            Txt(when {
                current -> "上次备份已核验"
                last > 0 -> "账本有更新，请重新导出"
                else -> "尚未导出加密备份"
            }, 14, color, FontWeight.Medium, lines = 3)
        }
        Gap(5)
        if (last > 0) {
            Txt("上次导出  ${last.displayDate()}", 13, ink.faint, lines = 2)
            Gap(4)
        }
        Txt("更新应用请直接覆盖安装。换机、卸载或清除数据前，请先导出并另存备份。",
            13, ink.faint, lines = 6)
    }
}

@Composable private fun PasswordDialog(create: Boolean,cancel: ()->Unit,error:String="",onEdit:()->Unit={},apply: (CharArray)->Unit) {
    val n=nav
    var p by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest={if(!n.busy)cancel()},containerColor=ink.paper,
        title={Txt(if(create)"设置备份密码" else "解密备份",19,weight=FontWeight.Bold)},
        text={ Column(Modifier.verticalScroll(rememberScrollState())) {
            Txt(if(create)"请单独保存密码，需 8 至 128 位。丢失后无法找回。" else "输入旧手机导出时设置的密码。解密和校验都在这部手机上完成。",14,ink.faint,lines=6)
            Gap(11); Field(p,"备份密码",{p=it;onEdit()},max=128,password=true,next=create)
            if(error.isNotEmpty()) { Gap(6);Txt(error,13,ink.red,lines=3) }
            if(create) {
                Gap(7); Field(repeat,"再次输入",{repeat=it},max=128,password=true)
                if(repeat.isNotEmpty() && p!=repeat) { Gap(5);Txt("两次密码不一致",12,ink.red) }
            }
        } },
        dismissButton={TextButton(onClick=cancel,enabled=!n.busy){Txt("取消",15,ink.faint)}},
        confirmButton={TextButton(enabled=!n.busy && p.length>=8 && p.isNotBlank() && (!create || p==repeat),onClick={
            val pass=p.toCharArray();p="";repeat="";apply(pass)
        }){ Text(if(create)"选择保存位置" else "解密并预览") }})
}

@Composable private fun ImportPreview(data: Preview,cancel: ()->Unit,confirm: (Boolean)->Unit) {
    val n=nav
    val original=data.original
    val blank=original==null || (original.entries.isEmpty() && original.profile==Profile())
    var replace by remember { mutableStateOf(blank) }
    var ask by remember { mutableStateOf(false) }
    val plan=data.plan
    val from=data.imported
    val target=if(replace)from else checkNotNull(plan).result
    val totals=remember(target) { target.posted.totals() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min=58.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
            RoundAction(R.drawable.g_chevron_left,"返回备份",size=26,click=cancel)
            Txt("导入预览",20,weight=FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=18.dp)) {
            Txt(data.label,14,ink.faint); Gap(10)
            BoxCard {
                Txt("备份内有 ${from.posted.size} 笔收支",18,weight=FontWeight.Bold)
                Gap(6);Txt("待确认 ${from.pending.size} 笔　回收站 ${from.trash.size} 笔",13,ink.faint,lines=3)
                if(from.posted.isNotEmpty()) {
                    Gap(6);Txt("${from.posted.last().day} 至 ${from.posted.first().day}",13,ink.faint,lines=2)
                }
            }
            Gap(14)
            if (!blank) {
                Segments(listOf("合并到本机","恢复整个账本"),if(replace)1 else 0) { replace=it==1 }
                Gap(10)
            }
            if (!replace && plan!=null) {
                Note("保留本机账目和修改，按原编号添加缺少的记录。本机已有的分类偏好和预算优先。")
                Gap(12)
                BoxCard {
                    listOf("新增记录" to plan.added,"跳过相同记录或通知" to plan.ignored,"保留本机版本" to plan.conflicts.size,
                        "新增中需核对的相似项" to plan.toReview).forEach { (label,v)->
                        Row(Modifier.fillMaxWidth().padding(vertical=5.dp)) {
                            Txt(label,14,ink.faint,modifier=Modifier.weight(1f),lines=3); Txt("$v",15,weight=FontWeight.Bold)
                        }
                    }
                }
                if(plan.conflicts.isNotEmpty()) {
                    Gap(9); Section("同一记录有不同版本")
                    plan.conflicts.take(20).forEach { (left,right)->
                        BoxCard(padding=12) {
                            Txt(left.at.displayDate(),12,ink.faint)
                            Gap(4)
                            Txt(left.differences(right).joinToString("、")+"不同",13,ink.gold,lines=4)
                            Gap(6)
                            Txt("本机　"+(if(!left.active)"已删除 " else "")+left.name+" "+if(n.masked)"••••" else left.signed,13,weight=FontWeight.Medium,lines=2)
                            Txt("备份　"+(if(!right.active)"已删除 " else "")+right.name+" "+if(n.masked)"••••" else right.signed,13,ink.faint,lines=2)
                        }
                        Gap(6)
                    }
                    if(plan.conflicts.size>20) Txt("仅展示前 20 组，本机版本全部保留",12,ink.faint)
                }
            } else {
                Note(when {
                    original==null ->"将在新文件中恢复账本，保留原文件。"
                    blank ->"将恢复全部账目、分类与预算。通知授权、晚报和解锁设置由本机管理。"
                    else ->"本机当前有 ${original.posted.size} 笔收支。恢复会替换本机账目、分类与预算，替换前会先保存一份本机副本。"
                },gold=!blank)
            }
            Gap(14)
            BoxCard(color=ink.soft) {
                Txt("导入后共 ${target.posted.size} 笔收支",16,ink.primary,FontWeight.SemiBold,lines=2)
                Gap(9)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SummaryCell("净支出", totals.expense, Modifier.weight(1f), ink.text, ink.faint)
                    SummaryCell("收入", totals.received, Modifier.weight(1f), ink.text, ink.faint)
                }
            }
            Gap(15)
        }
        val submit = if (replace) "确认恢复" else "确认合并"
        val commit = { if (replace && !blank) ask = true else confirm(replace) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 475.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Secondary("取消，不改动账本", Modifier.weight(1f), click = cancel)
                    Primary(submit, Modifier.weight(1f), alert = replace && !blank, onClick = commit)
                }
            } else {
                Column(Modifier.padding(17.dp)) {
                    Primary(submit, alert = replace && !blank, onClick = commit)
                    Gap(8)
                    Secondary("取消，不改动账本", click = cancel)
                }
            }
        }
    }
    if(ask) Confirm("确定替换本机账本？","备份外的记录将不再显示。替换前会保存本机副本，如果副本保存失败则停止本次恢复。","替换",true,{ask=false}){ ask=false;confirm(true) }
}
