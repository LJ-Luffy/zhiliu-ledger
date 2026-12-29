package dev.shisui.ledger

import android.app.Activity
import android.app.Instrumentation
import android.app.job.JobScheduler
import android.content.ContextWrapper
import android.os.SystemClock
import android.os.Bundle
import android.os.SystemClock.elapsedRealtimeNanos
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first

/**
 * Standalone, dependency-free instrumentation. Only the debug APK can be targeted.
 * All measurements use a new temporary synthetic book in the app cache. No user
 * entries are copied, enumerated or deleted. The test APK is never distributed.
 */
class LedgerBench : Instrumentation() {
    private var count=10_000
    private var checkConnection:String?=null
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        count=arguments?.getString("count")?.toIntOrNull()?.coerceIn(100,30_000) ?: count
        checkConnection=arguments?.getString("checkConnection")
        start()
    }
    private fun line(s:String)=sendStatus(0, Bundle().apply { putString("stream","$s\n") })
    override fun onStart() {
        val result=runCatching {
            val app=targetContext.applicationContext as LedgerApp
            check(app.packageName=="dev.shisui.ledger.debug")
            val test=checkConnection
            if(test!=null) {
                verifyConnection(app,test)
                return@runCatching
            }
            // A background-only process starts with a closed vault.
            app.repository.start()
            runBlocking { withTimeout(20_000L) { app.repository.state.first { it !is VaultState.Loading } } }
            val root=File(app.cacheDir, "synthetic-"+UUID.randomUUID())
            check(root.mkdir())
            try {
                val ctx=object:ContextWrapper(app) { override fun getNoBackupFilesDir()=root }
                val receipts=File(root,"receipts")
                check(receipts.mkdir())
                val isolated=object:ContextWrapper(app) { override fun getNoBackupFilesDir()=receipts }
                val cases=verifyReceiptCorpus(isolated,context)
                line("Android receipt corpus passed ($cases samples)")
                verifyBankNotifications(isolated)
                line("Android bank fixtures passed, including encrypted reopen")
                verifyReportExport(ctx, root)
                line("Android PDF summary and detail render, pagination and repeat export passed")
                measure(Vault(ctx))
            } finally {
                root.deleteRecursively()
            }
        }
        finish(if(result.isSuccess)Activity.RESULT_OK else Activity.RESULT_CANCELED,Bundle().apply {
            putString("stream",result.exceptionOrNull()?.stackTraceToString() ?:
                if(checkConnection!=null)"verified listener $checkConnection\n" else "verified $count rows\n")
        })
    }

    // Opt-in, debug-only integration test. Do not modify grants, trigger a
    // payment, read other notifications or change the user's capture settings.
    private fun verifyConnection(app:LedgerApp,test:String) {
        check(app.settings.capture && app.settings.hasSources)
        check(app.settings.bankRecoverySince==0L) { "Use an isolated debug install with bank recovery off." }
        val connection=app.listener
        runOnMainSync { connection.refresh() }
        val before=runBlocking { withTimeout(25_000L) { connection.state.first { it.active } } }
        val session=connection.deliveries.session
        val scheduler=app.getSystemService(JobScheduler::class.java)
        fun awaitCondition(predicate:()->Boolean) {
            val until=SystemClock.elapsedRealtime()+3_000L
            while(!predicate()) {
                check(SystemClock.elapsedRealtime()<until) { "Scheduler did not converge for $test" }
                SystemClock.sleep(15L)
            }
        }
        fun periodic()=scheduler.getPendingJob(CONNECTION_JOB_ID)?.let {
            it.isPeriodic && it.isPersisted && it.intervalMillis==CHECK_INTERVAL_MS && it.flexMillis==CHECK_FLEX_MS
        }==true
        fun oneShot()=scheduler.getPendingJob(RETRY_JOB_ID)
        awaitCondition { periodic() && oneShot()==null }
        check(app.repository.state.value===VaultState.Loading) { "Connection check unexpectedly opened a ledger" }
        when(test) {
            "audit" -> {
                // Simulate a vendor dropping a scheduled job, then return to
                // the app without restarting the process or toggling access.
                scheduler.cancel(CONNECTION_JOB_ID)
                check(!periodic())
                runOnMainSync { connection.foreground();connection.background() }
                awaitCondition { periodic() }
                check(connection.state.value.active && connection.deliveries.session==session && oneShot()==null)
                line("Evicted periodic job restored with the same live listener")
                return
            }
            "interrupted" -> {
                // Inject the lifecycle signal only. Finishing instrumentation
                // subsequently ends the process. An external observer checks
                // whether the real system job later restores the listener.
                runOnMainSync { connection.bankReader(session).onListenerDisconnected() }
                awaitCondition { oneShot()!=null }
                val job=checkNotNull(oneShot())
                check(!job.isPeriodic && !job.isPersisted && job.minLatencyMillis==RETRY_MIN_MS &&
                    job.maxExecutionDelayMillis==RETRY_TARGET_MS && periodic())
                check(!connection.state.value.active)
                line("Simulated disconnect registered an independent one-off job")
                return
            }
            "rebind" -> Unit
            else -> error("Unknown connection check")
        }
        val started=elapsedRealtimeNanos()
        runOnMainSync { connection.bankReader(session).requestUnbind() }
        runBlocking {
            withTimeout(25_000L) { connection.state.first {
                it.active && it.connectedAt>=before.connectedAt && connection.deliveries.session!=session
            } }
        }
        val elapsed=(elapsedRealtimeNanos()-started)/1_000_000
        val lost=app.settings.store.getLong("listenerLost",0L)
        val restored=app.settings.store.getLong("listenerRestored",0L)
        check(lost>=before.connectedAt && restored>=lost)
        awaitCondition { periodic() && oneShot()==null }
        line("Android confirmed new connection after requested unbind in "+elapsed+" ms")
    }
    private fun measure(vault:Vault) {
        val base=LocalDate.of(2026,11,30).stamp()
        val items=List(count) { i->
            val stamp=base-3_600_000L*i
            val incoming=i%22==0
            Entry(id=UUID(1L,i.toLong()).toString(),at=stamp,modified=stamp,
                kind=if(incoming)Kind.IN else Kind.OUT,amount=200L+15*i,
                category=if(incoming)"工资" else "餐饮",who="测试商户"+(i%37),
                source=if(i%2==0)WECHAT else ALIPAY, event=digest("bench-$i"))
        }
        val initial=Ledger(items)
        fun time(block:()->Unit):Double {
            val t=elapsedRealtimeNanos()
            block()
            return (elapsedRealtimeNanos()-t)/1e6
        }
        fun run(label:String,repeat:Int,block:()->Unit) {
            val times=List(repeat){ time(block) }
            fun f(t:Double)=String.format(Locale.ROOT,"%.2f",t)
            line("$label ms median="+f(times.sorted()[repeat/2])+" samples="+times.joinToString(",") { f(it) })
        }
        line("Synthetic entries=$count")
        var book=vault.create(initial)
        check(book==initial)
        run("open",3) { book=vault.open() }
        check(book==initial)
        val period=ReportSpec(2,LocalDate.of(2026,11,1),LocalDate.of(2026,11,30))
        fun monthly() {
            val report=MoneyReport(period,book)
            check(report.rows.size==minOf(count,697))
        }
        monthly()
        run("report",11,::monthly)
        // Replay the same 12 page swipes using both range lookups and a full scan.
        // Timings are diagnostic. Only equivalence is a pass/fail condition.
        val months = (0L..11L).map { period.start.minusMonths(it) }
        val spans = months.map { (it..it.withDayOfMonth(it.lengthOfMonth())).timestamps() }
        val expected = spans.map { range -> book.posted.filter { it.at in range }.totals() }
        fun lookup() {
            months.forEachIndexed { i, day -> check(book.timeline.within(day, false).totals() == expected[i]) }
        }
        fun scan() {
            spans.forEachIndexed { i, span -> check(book.posted.filter { it.at in span }.totals() == expected[i]) }
        }
        lookup()
        scan()
        run("12-month-scan", 11, ::scan)
        run("12-month-index", 11, ::lookup)
        var index=0
        fun append() {
            val i=++index
            val stamp=base+86_400_000L+10_000L*i
            val next=book.capture(Notice(CMB,"消费提醒","消费人民币 28.55 元，余额 3421.30 元，商户：风铃咖啡，订单号 12345678$i",stamp,"key-$i"))!!
            check(next.tag==ResultTag.BOOKED)
            vault.save(book,next.ledger)
            book=next.ledger
        }
        run("daily-first",1,::append)
        repeat(3){append()}
        run("notification+save",17,::append)
        check(book.posted.size==count+index)
        val latest=vault.open()
        check(latest==book)
        check(vault.getCopy(vault.snapshots().first())==initial)
        verifyUpdates(vault,latest)
    }

    // Also exercise the real SQLite transaction path, which host JVM tests cannot cover.
    private fun verifyUpdates(vault:Vault,latest:Ledger) {
        var current=latest
        fun apply(next:Ledger,bulk:Boolean=false) {
            vault.save(current,next,bulk)
            current=next
        }
        val top=latest.posted.first()
        val modified=top.copy(amount=8_800L,modified=top.modified+5,who="修订的记录",memo="二次核对")
        apply(current.change(modified))
        val removed=modified.copy(deleted=modified.modified+1)
        apply(current.change(removed))
        check(removed in current.trash && removed !in current.posted)
        apply(current.change(modified))
        val linked=modified.copy(id=UUID.randomUUID().toString(),source=SMS,event=digest("attached"),
            trade="",parent=modified.id,at=modified.at+1)
        apply(current.change(linked))
        check(current.evidence[modified.id]?.single()==linked)
        check(runCatching { vault.save(current,current.change(modified.copy(amount=0))) }.isFailure)
        check(runCatching { vault.save(latest,latest.change(removed)) }.isFailure)
        val broken=linked.copy(parent=UUID.randomUUID().toString())
        check(runCatching { vault.save(current,current.change(broken)) }.isFailure)
        val disk=vault.open()
        check(disk==current)
        current=disk
        val settings=current.profile.copy(budget=81_000,opening=mapOf("现金" to 20_000L))
        apply(current.copy(profile=settings))
        val split=linked.copy(parent="",distinct=true)
        apply(current.change(split))
        check(split in current.posted)
        val restorePoint=current
        apply(latest,bulk=true)
        check(vault.getCopy(vault.snapshots().first { it.name.startsWith("import-") })==restorePoint)
        check(vault.open()==latest)
        line("edit, trash, undo, link, split, profile, invalid writes, restore and rollback copy PASS")
    }
}
