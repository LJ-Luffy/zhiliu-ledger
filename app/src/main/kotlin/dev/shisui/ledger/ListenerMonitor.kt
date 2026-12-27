package dev.shisui.ledger

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** The optional troubleshooting panel can distinguish no delivery from a skipped
 * receipt. Keep only the most recent source label, time and outcome in RAM. */
internal data class Delivery(val id:String,val source:String,val time:Long,val outcome:String)

/** Single main-thread owner shared by all screens and Android callbacks, including cold service starts. */
internal class ListenerMonitor(private val app:LedgerApp) {
    private val component=ComponentName(app,PaymentListener::class.java)
    private val manager get()=app.getSystemService(NotificationManager::class.java)
    private val handler=Handler(Looper.getMainLooper())
    private val plan=ConnectionPlan()
    private val mutable=MutableStateFlow(LinkState())
    val state=mutable.asStateFlow()
    private val arrival=MutableStateFlow<Delivery?>(null)
    val latest=arrival.asStateFlow()
    fun noteArrival(n:Notice,outcome:String) {
        if(mutable.value.active)arrival.value=Delivery(n.origin,n.source,n.posted,outcome)
    }
    private val retry=Runnable { refresh() }
    private val observer=object : ContentObserver(handler) {
        override fun onChange(selfChange:Boolean) { refresh() }
    }
    private var watching=false
    private var testTag:String?=null
    private val timeout=Runnable { if(testTag!=null) finish(Probe.TIMEOUT) }

    fun foreground() {
        if(mutable.value.probe==Probe.POST_BLOCKED && runCatching {
                manager.areNotificationsEnabled() && manager.getNotificationChannel(TEST_CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
            }.getOrDefault(false)) finish(Probe.IDLE)
        if(!watching) watching=runCatching {
            app.contentResolver.registerContentObserver(Settings.Secure.getUriFor(ENABLED),false,observer)
        }.isSuccess
        refresh()
    }
    fun background() {
        if(watching) runCatching { app.contentResolver.unregisterContentObserver(observer) }
        watching=false
    }
    private fun access():Access {
        if(Build.VERSION.SDK_INT>=27) runCatching {
            return if(manager.isNotificationListenerAccessGranted(component))Access.GRANTED else Access.DENIED
        }
        // API 26 and ROMs where the binder query failed. Match this service, not another
        // component in the same package, and never reuse a cached granted set after revocation.
        return runCatching {
            val enabled=Settings.Secure.getString(app.contentResolver,ENABLED).orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it)==component }
            if(enabled)Access.GRANTED else Access.DENIED
        }.getOrDefault(Access.UNKNOWN)
    }
    private val unsupported by lazy {
        (Build.VERSION.SDK_INT>=30 && runCatching {
            app.getSystemService(UserManager::class.java).isManagedProfile
        }.getOrDefault(false)) ||
            (Build.VERSION.SDK_INT<=29 && runCatching {
                app.getSystemService(ActivityManager::class.java).isLowRamDevice
            }.getOrDefault(false))
    }

    fun refresh(manual:Boolean=false) {
        handler.removeCallbacks(retry)
        val access=access()
        if(access==Access.DENIED && app.settings.enabledSince!=0L)app.settings.enabledSince=0L
        val step=plan.evaluate(SystemClock.uptimeMillis(),access,unsupported,manual)
        if(step.link!=Link.ONLINE) {
            if(mutable.value.probe!=Probe.IDLE)finish(Probe.IDLE)
            arrival.value=null
        }
        mutable.value=mutable.value.copy(link=step.link,access=access)
        if(step.action==Recovery.REFRESH) announceService()
        if(step.action!=Recovery.NONE) runCatching { NotificationListenerService.requestRebind(component) }
        step.waitMs?.let { handler.postDelayed(retry,it) }
    }

    // A force-stop can leave the listener approved but absent from the live services.
    // Re-announce only this always-enabled service. Both DEFAULT and ENABLED resolve to
    // enabled in the manifest. No disable window, permission edit, process kill or polling.
    private fun announceService() {
        val pm=app.packageManager
        runCatching {
            val next=when(pm.getComponentEnabledSetting(component)) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                else -> return
            }
            pm.setComponentEnabledSetting(component,next,PackageManager.DONT_KILL_APP)
        }
    }

    fun connected(token:Any) {
        handler.removeCallbacks(retry)
        plan.connected(token)
        arrival.value=null
        if(app.settings.enabledSince==0L)app.settings.enabledSince=now()
        mutable.value=LinkState(Link.ONLINE,Access.GRANTED)
    }
    fun disconnected(token:Any) {
        if(plan.disconnected(token)) refresh()
    }
    fun owns(token:Any)=plan.owns(token)

    /** Sends one silent, short-lived notification only in response to an explicit user tap. */
    @SuppressLint("MissingPermission")
    fun test() {
        refresh()
        if(!mutable.value.active || testTag!=null) return
        runCatching {
            if(!manager.areNotificationsEnabled())return finish(Probe.POST_BLOCKED)
            manager.createNotificationChannel(NotificationChannel(TEST_CHANNEL,"连接自检",NotificationManager.IMPORTANCE_LOW).apply {
                description="仅在手动自检时短暂显示，收到后自动消失"
                setSound(null,null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility=Notification.VISIBILITY_SECRET
            })
            if(manager.getNotificationChannel(TEST_CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)
                return finish(Probe.POST_BLOCKED)
            val tag=UUID.randomUUID().toString()
            val notification=Notification.Builder(app,TEST_CHANNEL)
                .setSmallIcon(R.drawable.ic_summary)
                .setContentTitle("正在检查通知连接")
                .setContentText("自检结束后自动消失，不会记入账本")
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setTimeoutAfter(8_000L)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .build()
            testTag=tag
            mutable.value=mutable.value.copy(probe=Probe.WAITING,checkedAt=0L)
            handler.postDelayed(timeout,7_000L)
            manager.notify(tag,TEST_ID,notification)
        }.onFailure { finish(Probe.ERROR) }
    }
    fun received(id:Int, tag:String?) {
        if(id==TEST_ID && testTag!=null && tag==testTag) finish(Probe.PASSED)
    }
    private fun finish(result:Probe) {
        handler.removeCallbacks(timeout)
        testTag?.let { tag-> runCatching {manager.cancel(tag,TEST_ID)} }
        testTag=null
        mutable.value=mutable.value.copy(probe=result,checkedAt=if(result==Probe.PASSED)now() else 0L)
    }

    companion object {
        const val ENABLED="enabled_notification_listeners"
        const val TEST_CHANNEL="connection-check"
        const val TEST_ID=13021
    }
}
