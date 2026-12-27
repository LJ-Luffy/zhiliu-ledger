package dev.shisui.ledger

import androidx.core.content.edit
import android.app.*
import android.content.*
import android.graphics.Color
import android.os.Bundle
import android.os.Build
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class PaymentListener: NotificationListenerService() {
    private val token=Any()
    private val app get() = application as LedgerApp
    private var smsApp:String?=null
    private var smsCheckedAt=0L
    private fun source(pkg:String):String {
        if(pkg in builtInSources || pkg in smsPackages)return sourceId(pkg,null)
        val elapsed=android.os.SystemClock.elapsedRealtime()
        if(smsCheckedAt==0L || elapsed-smsCheckedAt>60_000L) {
            smsApp=runCatching { Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull()
            smsCheckedAt=elapsed
        }
        return sourceId(pkg,smsApp)
    }
    override fun onListenerConnected() {
        super.onListenerConnected()
        app.listener.connected(token)
        // Never request the active notifications list or any history.
    }
    override fun onListenerDisconnected() {
        app.listener.disconnected(token)
        super.onListenerDisconnected()
    }
    override fun onDestroy() {
        app.listener.disconnected(token)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        runCatching {
            if(!app.listener.owns(token)) return
            val pkg=sbn.packageName
            if(pkg==packageName) {
                app.listener.received(sbn.id,sbn.tag)
                return
            }
            val opts=app.settings
            if (!opts.capture || sbn.postTime < opts.enabledSince || opts.enabledSince==0L) return
            val id=source(pkg)
            if(id !in opts.selected) return
            val source=opts.sourceName(id) ?: return
            val notification=sbn.notification
            if ((notification.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT))!=0) return
            val start=opts.activeSince(id,source)
            if(minOf(notification.`when`.takeIf { it>0 } ?: sbn.postTime,sbn.postTime)<start) return
            val extras=notification.extras ?: return
            fun part(field:String,limit:Int=1200)=extras.getCharSequence(field)?.take(limit)?.toString().orEmpty()
            @Suppress("DEPRECATION")
            val latest=extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle
            val message=latest?.let { last->
                if(Build.VERSION.SDK_INT>=30) {
                    val item=Notification.MessagingStyle.Message.getMessagesFromBundleArray(arrayOf(last))
                        .lastOrNull() ?: return
                    LatestMessage(item.text?.take(1600)?.toString().orEmpty(),
                        item.senderPerson?.name?.take(160)?.toString().orEmpty(),item.timestamp)
                } else {
                    LatestMessage(last.getCharSequence("text")?.take(1600)?.toString().orEmpty(),
                        last.getCharSequence("sender")?.take(160)?.toString().orEmpty(),last.getLong("time",0))
                }
            }
            val fields=NotificationFields(
                title=part(Notification.EXTRA_TITLE,160),
                expandedTitle=part(Notification.EXTRA_TITLE_BIG,160),
                text=part(Notification.EXTRA_TEXT),
                expanded=part(Notification.EXTRA_BIG_TEXT),
                lastLine=extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()?.take(1600)?.toString().orEmpty(),
                message=message,
                groupConversation=Build.VERSION.SDK_INT>=28 && extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION),
                fallback=part(Notification.EXTRA_SUB_TEXT)
            )
            val notice=fields.notice(source,id,sbn.postTime,notification.`when`,sbn.key,start,opts.limitedSms,
                opts.store.getLong("expandedSmsSince",0L)) ?: return
            app.repository.receive(notice)
        }
    }
}

object Evening {
    const val OPEN_REPORT="dev.shisui.ledger.VIEW_DAY"
    const val CHANNEL="evening-local"
    private const val ID=2130
    const val ACTION="dev.shisui.ledger.EVENING"
    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)
    fun dismiss(c: Context) { manager(c).cancel(ID) }
    fun canSend(c: Context) = runCatching {
        manager(c).areNotificationsEnabled() &&
            manager(c).getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(false)
    fun createChannel(c: Context) {
        manager(c).createNotificationChannel(NotificationChannel(CHANNEL,"每晚收支汇总",NotificationManager.IMPORTANCE_LOW).apply {
            description="每天一次，汇总已记账的收支和待确认笔数"
            setSound(null,null); enableVibration(false); setShowBadge(false)
            lockscreenVisibility=Notification.VISIBILITY_PRIVATE
        })
    }
    fun intent(c: Context) = PendingIntent.getBroadcast(c,ID,Intent(c,EveningReceiver::class.java)
        .setAction(ACTION),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    @Synchronized fun schedule(app: LedgerApp) {
        val am=app.getSystemService(AlarmManager::class.java)
        val options=app.settings
        if(!options.evening || !canSend(app)) {
            am.cancel(intent(app))
            options.store.edit { remove("scheduledFor") }
            return
        }
        val now=ZonedDateTime.now()
        val due=nextEvening(now,options.minute,options.store.getString("sentDay",null),
            options.store.getLong("scheduledFor",0L))
        // Keep an overdue inexact alarm due when the user opens the app during the delivery window.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,intent(app))
        options.store.edit { putLong("scheduledFor",due) }
    }
    @Suppress("MissingPermission")
    fun send(app: LedgerApp,book: Ledger,preview: Boolean=false) {
        if (!canSend(app) || (!preview && !app.settings.evening)) return
        val options=app.settings
        val day=LocalDate.now()
        val dayKey=day.toString()
        if (!preview && options.store.getString("sentDay",null)==dayKey) return
        if (!preview && LocalTime.now().toSecondOfDay()<options.minute*60) return
        val sums=book.posted.within(day,true).totals()
        val extra=book.pending.size
        val limit=book.profile.limit(java.time.YearMonth.from(day))
        val over=limit>0 && book.posted.within(day,false).totals().expense>limit
        val text=if (options.lock) "点按解锁，查看今日收支"
        else if (options.amountsHidden) "打开账本，查看今日收支"
        else buildString {
            append(if(sums.refunds>0)"净支出 " else "支出 ")
            append("¥${money(sums.expense)}　收入 ¥${money(sums.received)}")
            if(extra>0) append("　待确认 ${extra} 笔")
            if (over) append("　已超月预算")
        }
        val action=PendingIntent.getActivity(app,0,Intent(app,MainActivity::class.java)
            .setAction(OPEN_REPORT).putExtra("day",day.toEpochDay())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice=Notification.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_summary).setColor(Color.rgb(22,125,119))
            .setContentTitle(if(preview) "晚报预览" else "今日收支 · ${day.monthValue}月${day.dayOfMonth}日")
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(action).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS).build()
        manager(app).notify(ID,notice)
        if (!preview) options.store.edit { putString("sentDay",dayKey) }
    }
}

class EveningReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app=context.applicationContext as LedgerApp
        if(intent.action==Intent.ACTION_MY_PACKAGE_REPLACED || intent.action==Intent.ACTION_BOOT_COMPLETED) {
            app.listener.refresh()
        }
        val work=goAsync()
        app.repository.scope.launch {
            try {
                if (intent.action==Evening.ACTION) {
                    app.settings.store.edit { remove("scheduledFor") }
                    Evening.send(app,app.repository.current())
                }
            } catch (_: Exception) {
                app.settings.mark("晚报暂不可用，请打开应用检查")
            } finally {
                try { runCatching { Evening.schedule(app) } } finally { work.finish() }
            }
        }
    }
}
