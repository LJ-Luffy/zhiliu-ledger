package dev.shisui.ledger

import androidx.core.content.edit
import android.app.*
import android.content.*
import android.graphics.Color
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class PaymentListener: NotificationListenerService() {
    private val token=Any()
    private val posts=LivePostTimes()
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
        app.listener.connected(token,this)
    }
    override fun onListenerDisconnected() {
        posts.clear()
        app.listener.disconnected(token)
        super.onListenerDisconnected()
    }
    override fun onUnbind(intent:Intent?):Boolean {
        // Some framework versions notify us of unbinding before destruction.
        // All three callbacks refer to the same owner; only the first can act.
        app.listener.disconnected(token)
        posts.clear()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        app.listener.disconnected(token)
        super.onDestroy()
    }

    // Only a user-requested preview/confirmation or an explicitly enabled
    // reconnect check can reach this method. Android returns the current
    // shade, not history. Filter packages and time before looking at extras.
    internal fun currentBankNotices(at:Long,autoSince:Long?,skipped:(BankFinding)->Unit):List<Notice> {
        val opts=app.settings
        val selected=opts.selected
        if(selected.none { it==SMS_ID || bySourceId[it]?.isBank==true })return emptyList()
        val sms=if(SMS_ID in opts.selected)runCatching { Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull() else null
        val current=activeNotifications ?: throw DataWarning("系统暂时无法读取通知栏，请稍后重试")
        return current.mapNotNull { item->
            val id=sourceId(item.packageName,sms)
            val src=bySourceId[id] ?: return@mapNotNull null
            if((!src.isBank && id!=SMS_ID) || id !in selected || src.name!=opts.sourceName(id))return@mapNotNull null
            val start=bankStart(opts.activeSince(id,src.name),at,autoSince)
            if(item.postTime !in start..at)return@mapNotNull null
            fun explain(status:DeliveryStatus) {
                // Without a verified sender we cannot say a text is from a bank.
                if(autoSince==null && src.isBank)
                    skipped(BankFinding(Delivery(id,src.name,item.postTime,status),src.name))
            }
            // Never guess a current transaction from a summary, an ongoing
            // notification, or an earlier message in an inbox.
            val n=runCatching {
                item.notification.toReceipt(src.name,id,item.postTime,item.key,start,opts.limitedSms,
                    opts.store.getLong("expandedSmsSince",0L),::explain)
            }.getOrElse {
                explain(DeliveryStatus.UNREADABLE)
                null
            } ?: return@mapNotNull null
            n.takeIf { it.issued in start..at && it.bankForCheck()!=null }
        }.sortedBy { it.posted }
    }

    override fun onNotificationRemoved(sbn:StatusBarNotification) {
        posts.removed(sbn.key)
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
            val start=opts.activeSince(id,source)
            if(sbn.postTime<start)return
            val bank=bySourceId[id]?.isBank==true || id==SMS_ID
            fun skipped(status:DeliveryStatus) {
                val deliveries=app.listener.deliveries
                if(bank)deliveries.add(deliveries.session,Delivery(id,source,sbn.postTime,status))
            }
            val notice=runCatching {
                notification.toReceipt(source,id,sbn.postTime,sbn.key,start,opts.limitedSms,
                    opts.store.getLong("expandedSmsSince",0L),::skipped)
            }.getOrElse {
                // Bad parcel data must not crash the listener or leave a silent bank failure.
                skipped(DeliveryStatus.UNREADABLE)
                return
            } ?: return posts.removed(sbn.key)
            val previous=posts.previous(notice,notification.extras.containsKey(Notification.EXTRA_MESSAGES))
                ?.takeIf { it>=start }
            app.repository.receive(notice,previous)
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
        val sums=book.timeline.within(day,true).totals()
        val extra=book.pending.size
        val limit=book.profile.limit(java.time.YearMonth.from(day))
        val over=limit>0 && book.timeline.within(day,false).totals().expense>limit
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
        // Reuse existing boot, clock-change and summary wakeups. No new alarms.
        val checks=when(intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED, Evening.ACTION ->
                app.listener.refresh(opportunity=true,verifyChecks=true)
            else -> null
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
                try {
                    runCatching { Evening.schedule(app) }
                    if(checks!=null)withTimeoutOrNull(2_000L) { checks.join() }
                } finally { work.finish() }
            }
        }
    }
}
