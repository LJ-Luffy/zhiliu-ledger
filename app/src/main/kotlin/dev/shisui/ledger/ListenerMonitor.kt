package dev.shisui.ledger

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

/** Single main-thread owner shared by all screens and Android callbacks, including cold service starts. */
internal class ListenerMonitor(private val app:LedgerApp) {
    private val component=ComponentName(app,PaymentListener::class.java)
    private val manager get()=app.getSystemService(NotificationManager::class.java)
    private val handler=Handler(Looper.getMainLooper())
    private val plan=ConnectionPlan(previouslyGranted=app.settings.enabledSince>0L)
    private val mutable=MutableStateFlow(LinkState())
    val state=mutable.asStateFlow()
    val deliveries=DeliveryLog { d->runCatching { app.settings.noteBank(d) } }
    @Volatile private var reader:PaymentListener?=null
    internal fun bankReader(session:Long):PaymentListener {
        val service=reader
        if(service==null || !state.value.active || deliveries.session!=session || !app.settings.capture)
            throw DataWarning("通知连接已变化，请连接后重新核对")
        return service
    }
    fun noteArrival(n:Notice,session:Long,status:DeliveryStatus) {
        if(mutable.value.active)deliveries.add(session,Delivery(n.origin,n.source,n.posted,status))
    }
    private val retry=Runnable { refresh() }
    private val enabled get()=app.settings.capture && app.settings.hasSources
    private val checkDispatcher=Dispatchers.IO.limitedParallelism(1)
    private var checkPolicyRequested:CheckPolicy?=null
    private var checkRevision=0L
    private var pendingLoss:Long?=null
    private var waitingForWake=false
    private val wake=object:BroadcastReceiver() {
        override fun onReceive(context:Context,intent:Intent) {
            if(waitingForWake && (intent.action==Intent.ACTION_SCREEN_ON ||
                    intent.action==Intent.ACTION_USER_PRESENT))refresh(opportunity=true)
        }
    }
    private val changes=SharedPreferences.OnSharedPreferenceChangeListener { _,key->
        if(key=="capture" || key=="selectedIds")refresh()
    }
    init { app.settings.store.registerOnSharedPreferenceChangeListener(changes) }

    private fun updateChecks(access:Access,link:Link,lost:Boolean=false,verify:Boolean=false):Job? {
        val policy=checkPolicy(access,enabled,!unsupported)
        // A wake signal can arrive before an unlock. Register only while
        // disconnected; do not save screen events, times or usage history.
        val wait=link!=Link.ONLINE && (policy==CheckPolicy.ENABLE ||
            (policy==CheckPolicy.UNCHANGED && waitingForWake))
        if(wait && !waitingForWake) {
            waitingForWake=runCatching {
                val filter=IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) }
                ContextCompat.registerReceiver(app,wake,filter,ContextCompat.RECEIVER_NOT_EXPORTED)
            }.isSuccess
        } else if(!wait && waitingForWake) {
            runCatching { app.unregisterReceiver(wake) }
            waitingForWake=false
        }
        val update=checkUpdate(policy,checkPolicyRequested,link==Link.ONLINE,lost,verify) ?: return null
        checkPolicyRequested=policy
        val revision=++checkRevision
        // Serialize even enable -> cancel -> enable. Protect the UI from a
        // late result of either of the first two requests.
        return app.repository.scope.launch(checkDispatcher) {
            val success=runCatching { syncConnectionCheck(app,update) }.getOrDefault(false)
            handler.post {
                if(revision==checkRevision) {
                    if(!success)checkPolicyRequested=null
                    mutable.value=mutable.value.copy(checkUnavailable=!success && policy==CheckPolicy.ENABLE)
                }
            }
        }
    }
    private val observer=object : ContentObserver(handler) {
        override fun onChange(selfChange:Boolean) { refresh() }
    }
    private var watching=false
    private var testTag:String?=null
    private val timeout=Runnable { if(testTag!=null) finish(Probe.TIMEOUT) }

    fun foreground() {
        val restricted=Build.VERSION.SDK_INT>=28 && runCatching {
            app.getSystemService(ActivityManager::class.java).isBackgroundRestricted
        }.getOrDefault(false)
        mutable.value=mutable.value.copy(backgroundRestricted=restricted)
        if(mutable.value.probe==Probe.POST_BLOCKED && runCatching {
                manager.areNotificationsEnabled() && manager.getNotificationChannel(TEST_CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
            }.getOrDefault(false)) finish(Probe.IDLE)
        if(!watching) watching=runCatching {
            app.contentResolver.registerContentObserver(Settings.Secure.getUriFor(ENABLED),false,observer)
        }.isSuccess
        // Reconcile with the system even if our previous schedule succeeded.
        refresh(opportunity=true,verifyChecks=true)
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

    // A short-lived receiver or JobService can wait for the scheduling IPC
    // before telling Android that it is finished. Never wait on the UI thread.
    fun refresh(manual:Boolean=false, lost:Boolean=false, opportunity:Boolean=false, verifyChecks:Boolean=false):Job? {
        handler.removeCallbacks(retry)
        val access=access()
        if(access==Access.DENIED && app.settings.enabledSince!=0L)app.settings.enabledSince=0L
        if(lost)pendingLoss=now()
        if(!enabled || unsupported || access==Access.DENIED)pendingLoss=null
        // Do not assume a grant after a failed IPC. Retain only the time of
        // this loss until we can recheck permission or Android connects again.
        val loss=pendingLoss?.takeIf { access==Access.GRANTED }
        if(loss!=null) {
            app.settings.store.edit { putLong("listenerLost",loss);remove("listenerRestored") }
            pendingLoss=null
        }
        val step=plan.evaluate(SystemClock.elapsedRealtime(),access,unsupported,manual,enabled,opportunity)
        if(step.link!=Link.ONLINE) {
            reader=null
            if(mutable.value.probe!=Probe.IDLE)finish(Probe.IDLE)
            deliveries.clear()
        }
        mutable.value=mutable.value.copy(link=step.link,access=access)
        val checks=updateChecks(access,step.link,lost=loss!=null,verify=verifyChecks || manual)
        if(step.action==Recovery.REFRESH) announceService()
        if(step.action!=Recovery.NONE) runCatching { NotificationListenerService.requestRebind(component) }
        step.waitMs?.let { handler.postDelayed(retry,it) }
        return checks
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

    fun connected(token:Any,service:PaymentListener) {
        handler.removeCallbacks(retry)
        if(plan.owns(token) && reader===service) {
            refresh()
            return
        }
        plan.connected(token)
        deliveries.clear()
        val at=now()
        val options=app.settings
        val returning=options.enabledSince>0L
        if(!returning)options.enabledSince=at
        val loss=pendingLoss
        pendingLoss=null
        val lost=loss ?: options.store.getLong("listenerLost",0L)
        if(enabled && lost in options.enabledSince..at && (loss!=null || !options.store.contains("listenerRestored")))
            options.store.edit {
                putLong("listenerLost",lost)
                putLong("listenerRestored",at)
            }
        reader=service
        mutable.value=LinkState(Link.ONLINE,Access.GRANTED,connectedAt=at,
            checkUnavailable=mutable.value.checkUnavailable,backgroundRestricted=mutable.value.backgroundRestricted)
        updateChecks(Access.GRANTED,Link.ONLINE,verify=true)
        if(returning && options.capture && options.bankRecoverySince>0L)
            app.repository.onBankReconnect(deliveries.session,at,options.bankRecoverySince)
    }
    fun disconnected(token:Any) {
        if(plan.disconnected(token)) refresh(lost=true)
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
