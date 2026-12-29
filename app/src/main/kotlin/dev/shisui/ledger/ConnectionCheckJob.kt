package dev.shisui.ledger

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

// System jobs can outlive an ordinary process exit. Neither can undo a force
// stop or wake a device out of Doze on demand. Never use a repeating alarm.
internal const val CONNECTION_JOB_ID=24701
internal const val RETRY_JOB_ID=24702
internal const val CHECK_INTERVAL_MS=15*60_000L
internal const val CHECK_FLEX_MS=5*60_000L
internal const val RETRY_MIN_MS=20_000L
internal const val RETRY_TARGET_MS=45_000L

// Called from a serial IO dispatcher, independent of database loading and backup.
internal fun syncConnectionCheck(context:Context,update:CheckUpdate):Boolean {
    val scheduler=context.getSystemService(JobScheduler::class.java)
    val service=ComponentName(context,ConnectionCheckJob::class.java)
    fun sync(id:Int,policy:CheckPolicy):Boolean {
        if(policy==CheckPolicy.UNCHANGED)return true
        val previous=scheduler.getPendingJob(id)
        if(policy==CheckPolicy.CANCEL) {
            if(previous!=null)scheduler.cancel(id)
            return true
        }
        val periodic=id==CONNECTION_JOB_ID
        // Replacing an existing job would keep postponing its next run.
        if(previous!=null && previous.service==service && previous.isPeriodic==periodic &&
            previous.isPersisted==periodic && (!periodic ||
                (previous.intervalMillis==CHECK_INTERVAL_MS && previous.flexMillis==CHECK_FLEX_MS)))return true
        val job=JobInfo.Builder(id,service).apply {
            if(periodic) {
                setPersisted(true)
                setPeriodic(CHECK_INTERVAL_MS,CHECK_FLEX_MS)
            } else {
                // Registered only on actual loss. A fresh boot already has its
                // own receiver. Android may defer this job beyond its target.
                setMinimumLatency(RETRY_MIN_MS)
                setOverrideDeadline(RETRY_TARGET_MS)
            }
        }.build()
        return scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS
    }
    // A vendor rejecting one request must not suppress the other one.
    val once=runCatching { sync(RETRY_JOB_ID,update.once) }.getOrDefault(false)
    val periodic=runCatching { sync(CONNECTION_JOB_ID,update.periodic) }.getOrDefault(false)
    return periodic && once
}

class ConnectionCheckJob : JobService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val checks=mutableMapOf<Int,Job>()

    override fun onStartJob(params:JobParameters):Boolean {
        val id=params.jobId
        if(id!=CONNECTION_JOB_ID && id!=RETRY_JOB_ID)return false
        // Jobs can overlap. Finishing/cancelling one must never strand the other.
        checks.remove(id)?.cancel()
        checks[id]=scope.launch {
            try {
                val monitor=(application as LedgerApp).listener
                val sync=monitor.refresh(opportunity=true,verifyChecks=true)
                // Android may have started a cold process. Give the short
                // recovery sequence time to receive a genuine connection.
                withTimeoutOrNull(17_000L) {
                    sync?.join()
                    monitor.state.first { !it.busy && it.link!=Link.UNKNOWN }
                }
            } finally {
                if(isActive && checks[id]===coroutineContext.job) {
                    checks.remove(id)
                    jobFinished(params,false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params:JobParameters):Boolean {
        checks.remove(params.jobId)?.cancel()
        return false
    }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
