package dev.shisui.ledger

import androidx.core.content.edit
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class LedgerApp : Application() {
    val settings by lazy { Options(this) }
    internal val listener by lazy { ListenerMonitor(this) }
    val repository by lazy { Repository(this) }
    override fun onCreate() {
        super.onCreate()
        // Warm the preferences cache without waiting for disk on the main thread.
        getSharedPreferences("device",Context.MODE_PRIVATE)
        repository.scope.launch(Dispatchers.IO) { runCatching { Evening.createChannel(this@LedgerApp) } }
    }
}

class Options(context: Context) {
    val store: SharedPreferences=context.getSharedPreferences("device",Context.MODE_PRIVATE)
    var capture: Boolean
        get()=store.getBoolean("capture",true)
        set(v) {
            if(v==capture) return
            store.edit {
                putBoolean("capture",v)
                if(v) putLong("since",now())
            }
        }
    var evening: Boolean
        get()=store.getBoolean("evening",true)
        set(v){ store.edit { putBoolean("evening",v) } }
    var minute: Int
        get()=store.getInt("minute",21*60+30)
        set(v){ store.edit { putInt("minute",v.coerceIn(0,1439)) } }
    var amountsHidden: Boolean
        get()=store.getBoolean("amountsHidden",false)
        set(v){store.edit { putBoolean("amountsHidden",v) }}
    var theme: Int
        get()=store.getInt("theme",2)
        set(v){ store.edit { putInt("theme",v) } }
    var lock: Boolean
        get()=store.getBoolean("lock",false)
        set(v){ store.edit { putBoolean("lock",v) } }
    var enabledSince: Long
        get()=store.getLong("since",0)
        set(v){ store.edit { putLong("since",v) } }
    var bankRecoverySince:Long
        get()=store.getLong("bankRecoverySince",0L)
        set(value){store.edit { putLong("bankRecoverySince",value) }}

    // One bank status survives a reconnect. Never persist a message, amount,
    // SMS sender, receipt ID, notification key or any chat activity here.
    internal fun noteBank(item:Delivery) {
        val id=item.id
        if(bySourceId[id]?.isBank!=true && (id!=SMS_ID || item.kind==null))return
        if(item.status==DeliveryStatus.SUMMARY || !capture || id !in selected ||
            item.time<activeSince(id,item.source) || item.time<store.getLong("bankAt",0))return
        store.edit {
            putString("bankId",id)
            putLong("bankAt",item.time)
            putString("bankStatus",item.status.name)
        }
    }
    internal fun lastBank():Delivery? {
        val id=store.getString("bankId",null) ?: return null
        val source=bySourceId[id] ?: return null
        val time=store.getLong("bankAt",0)
        if(!capture || id !in selected || time<activeSince(id,source.name))return null
        val code=store.getString("bankStatus",null)
        val status=DeliveryStatus.entries.firstOrNull { it.name==code } ?: return null
        return Delivery(id,source.name,time,status)
    }
    val extra get()=store.all.filterKeys { it.startsWith("app:") }
        .map { it.key.substring(4) to it.value.toString() }.toMap()
    init {
        if(!store.contains("selectedIds")) {
            val custom=extra
            val older=store.contains("since") || store.contains("disabled") || store.contains("capture") || custom.isNotEmpty()
            val prior=store.getStringSet("disabled",emptySet()).orEmpty()
            val initial=startingSources(older,prior,custom)
            store.edit {
                putStringSet("selectedIds",initial)
                putBoolean("showExpansion",older)
                putBoolean("limitedSms",older && SMS_ID in initial)
            }
        }
    }
    val selected get()=store.getStringSet("selectedIds",emptySet()).orEmpty()
    val hasSources get()=selected.isNotEmpty()
    val limitedSms get()=store.getBoolean("limitedSms",false)
    val showExpansion get()=store.getBoolean("showExpansion",false)
    val newFinancialIds get()=sources.filter { it.defaultOn && !it.old }.mapTo(linkedSetOf()) { it.id }-
        selected-extra.keys-store.getStringSet("declinedNew",emptySet()).orEmpty()
    fun setSources(ids:Set<String>,enabled:Boolean,expand:Boolean=false) {
        val old=selected
        val at=now()
        store.edit {
            putStringSet("selectedIds",if(enabled) old+ids else old-ids)
            if(enabled) (ids-old).forEach { putLong("startId:$it",at) }
            if(expand)putBoolean("showExpansion",false)
            if(!enabled && showExpansion)putStringSet("declinedNew",store.getStringSet("declinedNew",emptySet()).orEmpty()+ids)
            if((SMS_ID in ids && enabled) || (expand && SMS_ID in old)) {
                if(limitedSms)putLong("expandedSmsSince",at)
                putBoolean("limitedSms",false)
            }
        }
    }
    fun activeSince(id:String,source:String):Long {
        val start=enabledSince
        return if(start==0L) Long.MAX_VALUE else maxOf(start,store.getLong("startId:$id",store.getLong("sourceSince:$source",0L)))
    }
    fun sourceName(id:String)=store.getString("app:$id",null) ?: bySourceId[id]?.name
    fun addExtra(pkg: String, name: String) {
        require(pkg.matches(Regex("""[a-zA-Z]\w*(\.\w+)+""")) && pkg.length<=130 && pkg !in builtInSources &&
            pkg !in smsPackages && !pkg.startsWith("dev.shisui.ledger"))
        require(name.isNotBlank() && name.length<=12 && name !in bySourceName && name!=MANUAL && extra.size<100)
        require(pkg !in extra && name !in extra.values)
        store.edit {
            putString("app:$pkg",name)
            putStringSet("selectedIds",selected+pkg)
            putLong("startId:$pkg",now())
        }
    }
    fun removeExtra(pkg: String) {
        val name=extra[pkg] ?: return
        store.edit {
            remove("app:$pkg")
            remove("sourceSince:$name")
            remove("startId:$pkg")
            putStringSet("selectedIds",selected-pkg)
            if(showExpansion && pkg in bySourceId)
                putStringSet("declinedNew",store.getStringSet("declinedNew",emptySet()).orEmpty()+pkg)
        }
    }
    fun mark(label: String) {
        store.edit { putString("lastResult",label).putLong("lastTime",now()) }
    }
}

sealed interface VaultState {
    data object Loading: VaultState
    data class Open(val ledger: Ledger) : VaultState
    data class Blocked(val reason: String) : VaultState
}
data class Preview(val original: Ledger?, val imported: Ledger, val plan: MergePlan?, val label: String)

class Repository(private val app: LedgerApp) {
    private val dispatcher=Dispatchers.IO.limitedParallelism(1)
    val scope=CoroutineScope(SupervisorJob()+dispatcher)
    private val vault by lazy { Vault(app) }
    private val mutable=MutableStateFlow<VaultState>(VaultState.Loading)
    val state=mutable.asStateFlow()
    // A system-only wakeup must not decrypt the whole ledger. All paths below
    // run on the same serial dispatcher, with no suspension between checking
    // state and reading the vault. Never replace a live edit or retry Blocked
    // implicitly if a receipt and the activity arrive at the same time.
    private fun book():Ledger {
        if(state.value===VaultState.Loading)readVault()
        return (state.value as? VaultState.Open)?.ledger ?: throw DataWarning("账本还未打开")
    }
    fun start() { scope.launch { if(state.value===VaultState.Loading)readVault() } }
    suspend fun open()=withContext(dispatcher) {
        mutable.value=VaultState.Loading
        readVault()
    }
    private fun readVault() {
        mutable.value=try { VaultState.Open(vault.open()) }
        catch(e: Exception) { VaultState.Blocked((e as? DataWarning)?.message ?: "暂时无法读取账本。原文件已保留，请检查可用空间，或使用下方的副本恢复。") }
    }
    suspend fun current(): Ledger=withContext(dispatcher) { book() }

    private fun markBackupStale() {
        val store=app.settings.store
        // Err on the side of advising a fresh export, even if the following write fails.
        if(!store.getBoolean("backupStale",true)) store.edit { putBoolean("backupStale",true) }
    }
    private fun commit(after: Ledger, bulk: Boolean=false) {
        val before=book()
        if (before==after) return
        markBackupStale()
        vault.save(before,after,bulk)
        mutable.value=VaultState.Open(after)
    }
    /** Check at commit time in case an automatic refund arrived while editing.
     * A non-null result is a possible duplicate. Nothing has been written in that case. */
    suspend fun save(entry: Entry,rememberCategory: Boolean=false,expected: Entry?=null,
                     confirmedRefund:Entry?=null):Entry?=withContext(dispatcher) {
        val old=book()
        val previous=old.byId[entry.id]
        if (expected!=null && previous!=expected) throw DataWarning("这笔记录已有变化，请重新打开查看")
        if (previous!=null && !previous.active) throw DataWarning("这笔记录已移至回收站")
        require(entry.amount in 1..LIMIT_FEN)
        if(previous==null && !entry.automatic && entry.kind==Kind.REFUND) {
            val similar=old.similarRefund(entry)
            if(similar!=null && similar!=confirmedRefund)return@withContext similar
        }
        val new=entry.copy(modified=now(),review="",parent="",distinct=entry.distinct || previous?.review?.isNotEmpty()==true)
        var next=old.change(new)
        if (rememberCategory && entry.who.isNotBlank()) {
            next=next.copy(profile=old.profile.copy(rules=old.profile.rules+("${entry.kind.name}|${entry.who}" to entry.category)))
        }
        commit(next)
        null
    }
    suspend fun setProfile(transform: (Profile)->Profile)=withContext(dispatcher) {
        val old=book()
        commit(old.copy(profile=transform(old.profile)))
    }
    suspend fun trash(id: String,delete: Boolean)=withContext(dispatcher) {
        val old=book()
        val e=old.byId.getValue(id)
        val stamp=now()
        // Linked evidence stays attached. Restoring the parent restores the group.
        commit(old.change(e.copy(deleted=if(delete) stamp else 0,modified=stamp)))
    }
    suspend fun link(id: String,targetId: String)=withContext(dispatcher) {
        val ledger=book()
        val child=ledger.byId.getValue(id)
        val target=ledger.byId.getValue(targetId)
        require(target.posted && child.active && child.kind==target.kind && child.amount==target.amount && target.id!=child.id)
        val children=ledger.evidence[id].orEmpty().map { it.copy(parent=targetId,modified=now()) }
        commit(ledger.change(child.copy(parent=targetId,review="",modified=now()),*children.toTypedArray()))
    }
    suspend fun unlink(id: String)=withContext(dispatcher) {
        val ledger=book()
        val child=ledger.byId.getValue(id)
        require(child.active && child.amount>0)
        commit(ledger.change(child.copy(parent="",review="",modified=now(),distinct=true)))
    }
    fun receive(n: Notice,previousIssue:Long?=null) {
        val session=app.listener.deliveries.session
        scope.launch {
            try {
                val settings=app.settings
                fun allowed()=settings.capture && n.origin in settings.selected &&
                    settings.sourceName(n.origin)==n.source &&
                    minOf(n.issued,n.posted)>=settings.activeSince(n.origin,n.source)
                if(!allowed())return@launch
                if(n.isOrdinaryMessage())return@launch
                if(n.hidden || n.ambiguous) {
                    app.listener.noteArrival(n,session,n.reasonForNoCapture())
                    return@launch
                }
                val old=book()
                val captured=old.capture(n,previousIssue)
                if(captured==null) {
                    app.listener.noteArrival(n,session,n.reasonForNoCapture())
                    return@launch
                }
                // Opening a large vault can outlast a change of capture settings.
                if(!allowed())return@launch
                commit(captured.ledger)
                app.listener.deliveries.add(session,captured.delivery(n))
                app.settings.mark(n.source+" · "+captured.tag.label)
            } catch(e: Exception) {
                app.listener.noteArrival(n,session,DeliveryStatus.FAILED)
                app.settings.mark("未能保存，请检查账本和手机空间")
            }
        }
    }
    internal fun onBankReconnect(session:Long,at:Long,since:Long) {
        scope.launch {
            try {
                checkBank(session,at,since)
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) {
                if(app.settings.bankRecoverySince==since && app.settings.capture &&
                    app.listener.deliveries.session==session)app.settings.mark("银行通知补查未完成，请在自动记账中核对")
            }
        }
    }

    internal suspend fun reviewBanks(session:Long,chosen:BankFinding?=null):List<BankFinding> =
        checkBank(session,now(),chosen=chosen)

    // On confirmation, reread current notifications and re-run reconciliation
    // against the live vault. A stale preview cannot resurrect a disappeared
    // notification or overwrite a concurrent receipt, edit or import.
    private suspend fun checkBank(session:Long,at:Long,autoSince:Long?=null,chosen:BankFinding?=null):List<BankFinding> {
        val opts=app.settings
        fun current():PaymentListener {
            if(autoSince!=null && (autoSince==0L || opts.bankRecoverySince!=autoSince))
                throw DataWarning("重连补记设置已更改")
            return app.listener.bankReader(session)
        }
        val rows=mutableListOf<BankFinding>()
        val notices=withContext(Dispatchers.IO) {
            current().currentBankNotices(at,autoSince) { rows+=it }
        }
        return withContext(dispatcher) {
            current()
            var added=false
            for(n in notices) {
                if(n.origin !in opts.selected || n.source!=opts.sourceName(n.origin) ||
                    minOf(n.issued,n.posted)<bankStart(opts.activeSince(n.origin,n.source),now(),autoSince))continue
                val decision=book().inspectBank(n) ?: continue
                val row=decision.finding
                val captured=decision.capture
                if(captured==null || !row.available || (autoSince==null && (added || chosen!=row))) {
                    rows+=row
                    continue
                }
                current()
                commit(captured.ledger)
                added=true
                val done=captured.delivery(n).copy(status=DeliveryStatus.RECOVERED)
                app.listener.deliveries.add(session,done)
                opts.mark(n.source+" · "+done.status.label)
                rows+=row.copy(delivery=done,fingerprint="")
            }
            if(chosen!=null && !added)throw DataWarning("通知或账本有变化，未补记。请重新核对")
            rows.sortedByDescending { it.delivery.time }
        }
    }
    suspend fun listCopies()=withContext(dispatcher) { vault.snapshots() }
    suspend fun snapshot()=withContext(dispatcher) { vault.snapshot(book()) }
    suspend fun localPreview(copy: SafetyCopy)=withContext(dispatcher) {
        preview(vault.getCopy(copy),copy.label+" · "+copy.date.displayDate())
    }
    private fun preview(incoming: Ledger, label: String): Preview {
        val old=(state.value as? VaultState.Open)?.ledger
        return Preview(old,incoming,old?.planMerge(incoming),label)
    }
    suspend fun apply(preview: Preview, replace: Boolean)=withContext(dispatcher) {
        val old=(state.value as? VaultState.Open)?.ledger
        if (old !== preview.original) throw DataWarning("预览期间本机账本发生了变化，请重新选择备份")
        if (old==null) {
            require(replace && state.value is VaultState.Blocked)
            markBackupStale()
            mutable.value=VaultState.Open(vault.create(preview.imported))
        } else {
            commit(if(replace) preview.imported else checkNotNull(preview.plan).result,true)
        }
    }
    suspend fun import(uri: Uri, pass: CharArray): Preview {
        val incoming=try {
            withContext(Dispatchers.IO) {
                val bytes=app.contentResolver.openInputStream(uri)?.use { it.readBounded() } ?: throw DataWarning("无法读取文件")
                Portable.unpack(bytes,pass)
            }
        } finally { pass.fill(' ') }
        return withContext(dispatcher) { preview(incoming,"换机备份") }
    }
    suspend fun export(uri: Uri, pass: CharArray?): Int {
        try {
            val ledger=current()
            withContext(Dispatchers.IO) {
                fun output()=app.contentResolver.openOutputStream(uri,"wt") ?: throw DataWarning("无法写入文件，请选择本机目录")
                if(pass!=null) {
                    Portable.pack(ledger,pass) { file->
                        output().use { it.write(file) }
                        app.contentResolver.openInputStream(uri)?.use { it.readBounded() }
                    }
                    // A new payment may arrive while encryption or the document provider is busy.
                    withContext(dispatcher) {
                        val current=(state.value as? VaultState.Open)?.ledger
                        app.settings.store.edit {
                            putLong("lastBackup",now())
                            putBoolean("backupStale",current !== ledger)
                        }
                    }
                } else output().use { exportTable(ledger,it) }
            }
            return ledger.posted.size
        } finally { pass?.fill(' ') }
    }
}
