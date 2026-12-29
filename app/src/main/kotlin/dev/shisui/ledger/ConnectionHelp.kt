package dev.shisui.ledger

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Inspect only Android's coarse reason code for this process. A process exit
// is not evidence of a missed payment. Never fetch traces or log descriptions.
private fun lastExit(context:Context,since:Long):String? {
    if(Build.VERSION.SDK_INT<30)return null
    val manager=context.getSystemService(ActivityManager::class.java)
    val last=manager.getHistoricalProcessExitReasons(context.packageName,0,1).firstOrNull()
        ?.takeIf { it.processName==context.packageName && it.timestamp in since..now() } ?: return null
    val reason=when {
        Build.VERSION.SDK_INT>=35 && manager.getHistoricalProcessStartReasons(1).firstOrNull()
            ?.let { it.pid==Process.myPid() && it.wasForceStopped() }==true -> "启动前曾被强行停止"
        else -> when(last.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "内存不足"
            ApplicationExitInfo.REASON_ANR -> "应用未响应"
            ApplicationExitInfo.REASON_CRASH,ApplicationExitInfo.REASON_CRASH_NATIVE -> "应用异常退出"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "权限变更"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "系统记录为用户请求结束应用"
            else -> if(Build.VERSION.SDK_INT>=34 && last.reason==ApplicationExitInfo.REASON_PACKAGE_UPDATED)
                "应用更新" else return null
        }
    }
    return "上次应用进程结束  "+last.timestamp.displayDate()+" · "+reason
}

@Composable internal fun BackgroundHelp(status:LinkState) {
    val n=nav
    val opts=n.options
    if(!opts.capture || !opts.hasSources || status.access!=Access.GRANTED)return
    val since=opts.enabledSince
    val store=opts.store
    val lost=store.getLong("listenerLost",0L)
    val restored=store.getLong("listenerRestored",0L)
    val context=n.host.applicationContext
    val exit by produceState<String?>(null,n.host.resumedAt,since) {
        value=withContext(Dispatchers.IO) {
            if(since<=0L)null else runCatching { lastExit(context,maxOf(since,now()-86_400_000L)) }.getOrNull()
        }
    }
    Txt("后台连接",15,ink.text,FontWeight.SemiBold)
    Gap(6)
    if(since>0 && lost in since..now()) {
        fun Long.atSecond()=hm()+":"+time().second.toString().padStart(2,'0')
        val detail=if(restored in lost..now()) {
            val day=if(restored.date()==lost.date())"" else restored.date().toString()+" "
            "  ·  "+day+restored.atSecond()+" 恢复"
        } else ""
        Txt(lost.date().heading()+"  "+lost.atSecond()+" 断开"+detail,13,ink.primary,lines=4)
        Gap(6)
    }
    exit?.let {
        Txt(it+"。这条系统记录不能确定哪一笔漏记。",13,ink.faint,lines=5)
        Gap(6)
    }
    Txt("收到断开信号后会立即尝试重连。若知流仍在后台且没有接通，解锁时还会再试。系统可能推迟后台检查。强行停止后，请重新打开知流。已清除且未送达的通知无法找回。",14,ink.faint,lines=10)
    Gap(10)
}
