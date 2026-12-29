package dev.shisui.ledger

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

// Android can have the process removed without onDestroy. Only a system job
// can still check in that case if no further callbacks or app launches occur.
// This is a flexible opportunity, never an exact alarm or a foreground service.
internal const val CONNECTION_JOB_ID=24701
internal const val CHECK_INTERVAL_MS=15*60_000L
internal const val CHECK_FLEX_MS=5*60_000L

internal fun syncConnectionCheck(context:Context,policy:CheckPolicy):Boolean {
    if(policy==CheckPolicy.UNCHANGED)return true
    val scheduler=context.getSystemService(JobScheduler::class.java)
    val previous=scheduler.getPendingJob(CONNECTION_JOB_ID)
    if(policy==CheckPolicy.CANCEL) {
        if(previous!=null)scheduler.cancel(CONNECTION_JOB_ID)
        return true
    }
    val service=ComponentName(context,ConnectionCheckJob::class.java)
    // Replacing a periodic job would keep moving the next run into the future.
    if(previous!=null && previous.service==service && previous.isPeriodic && previous.isPersisted &&
        previous.intervalMillis==CHECK_INTERVAL_MS && previous.flexMillis==CHECK_FLEX_MS)return true
    val job=JobInfo.Builder(CONNECTION_JOB_ID,service)
        .setPersisted(true)
        .setPeriodic(CHECK_INTERVAL_MS,CHECK_FLEX_MS)
        .build()
    return scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS
}

class ConnectionCheckJob : JobService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private var check:Job?=null

    override fun onStartJob(params:JobParameters):Boolean {
        if(params.jobId!=CONNECTION_JOB_ID)return false
        val monitor=(application as LedgerApp).listener
        // Let Android release the job immediately when no bind is necessary.
        // Don't post a probe, touch the notification list or reset a live owner.
        monitor.refresh()
        if(!monitor.state.value.busy)return false
        check?.cancel()
        check=scope.launch {
            // Allow the short bind sequence to complete even on a cold launch.
            withTimeoutOrNull(16_000L) { monitor.state.first { !it.busy } }
            jobFinished(params,false)
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean {
        check?.cancel()
        check=null
        return false
    }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
