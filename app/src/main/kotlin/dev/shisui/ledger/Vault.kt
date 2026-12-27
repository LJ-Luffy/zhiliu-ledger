package dev.shisui.ledger

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.time.LocalDate
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

class DataWarning(message: String) : Exception(message)
data class SafetyCopy(val name: String, val date: Long, val label: String, val bytes: Long)

private fun atomicWrite(file: File, bytes: ByteArray) {
    val af=AtomicFile(file)
    val output=af.startWrite()
    try {
        output.write(bytes)
        output.fd.sync()
        af.finishWrite(output)
    } catch (e: Exception) {
        af.failWrite(output)
        throw e
    }
    check(af.readFully().contentEquals(bytes))
}

private inline fun <T> SQLiteDatabase.transaction(block: () -> T): T {
    beginTransaction()
    try {
        val result=block()
        setTransactionSuccessful()
        return result
    } finally { endTransaction() }
}

/** All calls are confined to the repository's sequential dispatcher. Never reset on an open error. */
class Vault(context: Context) {
    private val root = File(context.noBackupFilesDir, "granary").apply { mkdirs() }
    private val active = File(root,"active")
    private val copies = File(root,"safety").apply { mkdirs() }
    private val alias = "shisui.master.v1"
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }
    private lateinit var db: SQLiteDatabase
    private lateinit var key: SecretKey
    private val dbSchema = BuildConfig.SCHEMA
    private var lastDaily: LocalDate?=null
    private var committed:Ledger?=null
    private var latestStamp = 0L
    private fun master(create: Boolean): SecretKey {
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        if (!create) throw DataWarning("手机密钥不可用。原文件已保留，请先尝试重启手机，或用换机备份恢复。")
        val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return generator.generateKey()
    }
    private fun createKey() = SecretKeySpec(Encryption.random(32),"AES")
    private fun wrap(k: SecretKey, label: String, create: Boolean=false) = Encryption.seal(master(create),k.encoded,label)
    private fun unwrap(bytes: ByteArray,label: String) = SecretKeySpec(Encryption.open(master(false),bytes,label),"AES")

    private fun openFile(file: File, create: Boolean): SQLiteDatabase {
        if (!create && (!file.isFile || file.length()<512L)) throw DataWarning("找不到完整的账本文件，请从安全副本恢复。")
        val db = SQLiteDatabase.openDatabase(file.path,null,
            if(create) SQLiteDatabase.CREATE_IF_NECESSARY else SQLiteDatabase.OPEN_READWRITE,
            DatabaseErrorHandler { throw SQLiteDatabaseCorruptException("账本损坏，已停止写入") })
        try {
            db.rawQuery("PRAGMA journal_mode=DELETE",null).use { check(it.moveToFirst()) }
            db.execSQL("PRAGMA synchronous=FULL")
            db.rawQuery("PRAGMA quick_check(1)",null).use { check(it.moveToFirst() && it.getString(0)=="ok") }
            return db
        } catch(e: Exception) { db.close(); throw e }
    }
    private fun putMeta(name: String,data: ByteArray) {
        db.execSQL("INSERT OR REPLACE INTO meta(k,v) VALUES(?,?)",arrayOf(name,data))
    }
    private fun meta(name: String): ByteArray = db.rawQuery("SELECT v FROM meta WHERE k=?",arrayOf(name)).use {
        check(it.moveToFirst()); it.getBlob(0)
    }
    private fun cipher(s: String, context: String) = Encryption.seal(key,s.toByteArray(),context)
    private fun plain(blob: ByteArray, context: String) = String(Encryption.open(key,blob,context),Charsets.UTF_8)
    private fun read(): Ledger {
        val config = Codec.parseProfile(plain(meta("profile"),"profile"))
        val expected=plain(meta("count"),"count").toInt()
        require(expected in 0..MAX_ENTRIES)
        val rows=ArrayList<Entry>(expected)
        val reader=Encryption.Reader(key)
        db.rawQuery("SELECT uid, payload FROM records ORDER BY rowid",null).use { cursor ->
            while(cursor.moveToNext()) {
                val uid=cursor.getString(0)
                check(rows.size<expected)
                val bytes=reader.open(cursor.getBlob(1),"row:$uid")
                val e=try { Codec.parseEntry(String(bytes,Charsets.UTF_8)) } finally { bytes.fill(0) }
                check(e.id==uid)
                rows.add(e)
            }
        }
        check(expected==rows.size)
        rows.sortByDescending { it.at }
        return Ledger(rows,config).checkValid()
    }
    private fun upgrade(from: Int) {
        var current = from
        while (current < dbSchema) {
            when(current) {
                1 -> db.execSQL("ALTER TABLE records ADD COLUMN revision INTEGER NOT NULL DEFAULT 1")
                else -> throw DataWarning("没有适用的升级步骤，已保留原账本。")
            }
            current++
            db.version=current
        }
    }

    /** Recovery creates a new file, verifies it, then changes the active pointer. Old files are left intact. */
    fun create(ledger: Ledger): Ledger {
        ledger.checkValid()
        if (::db.isInitialized && db.isOpen) db.close()
        val file = File(root,"book-${UUID.randomUUID()}.db")
        db=openFile(file,true)
        try {
            key=createKey()
            db.transaction {
                db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY NOT NULL, v BLOB NOT NULL)")
                db.execSQL("CREATE TABLE records(uid TEXT PRIMARY KEY NOT NULL, payload BLOB NOT NULL)")
                db.version=1
                upgrade(1)
                putMeta("key",wrap(key,"database",true))
                putMeta("build",BuildConfig.VERSION_CODE.toString().toByteArray())
                writeRows(null,ledger)
            }
            val verified = read()
            check(verified.byId==ledger.byId && verified.profile == ledger.profile)
            atomicWrite(active,file.name.toByteArray())
            committed=verified
            return verified
        } catch(e: Exception) {
            db.close()
            throw e
        }
    }
    fun open(): Ledger {
        val pointer = AtomicFile(active)
        if (!active.exists() && !File(root,"active.bak").exists()) {
            if (root.listFiles().orEmpty().any { it.name.endsWith(".db") } || snapshots().isNotEmpty())
                throw DataWarning("检测到未关联的历史数据。为避免覆盖，已停止创建空账本。")
            return create(Ledger())
        }
        val filename=String(pointer.readFully())
        require(Regex("""book-[a-f0-9-]{36}\.db""").matches(filename))
        if (::db.isInitialized && db.isOpen) db.close()
        db=openFile(File(root,filename),false)
        try {
            val schema=db.version
            if (schema !in 1..dbSchema) throw DataWarning("账本版本不兼容，请安装较新版本。原账本未修改。")
            key=unwrap(meta("key"),"database")
            val previousBuild=String(meta("build")).toInt()
            if (previousBuild>BuildConfig.VERSION_CODE) throw DataWarning("该账本已被更高版本使用，请先更新应用。")
            val before=read()
            if (schema < dbSchema || previousBuild != BuildConfig.VERSION_CODE) {
                snapshot(before,"upgrade")
                db.transaction {
                    upgrade(schema)
                    putMeta("build",BuildConfig.VERSION_CODE.toString().toByteArray())
                    check(read()==before)
                }
            }
            committed=before
            return before
        } catch(e: Exception) { db.close(); throw e }
    }
    private val update get()=if(dbSchema>=2) "UPDATE records SET payload=?, revision=revision+1 WHERE uid=?" else "UPDATE records SET payload=? WHERE uid=?"
    private val insert="INSERT INTO records(payload,uid) VALUES(?,?)"
    private fun writeRow(statement:android.database.sqlite.SQLiteStatement,e:Entry,existing:Boolean) {
        statement.bindBlob(1,cipher(Codec.entry(e),"row:${e.id}"))
        statement.bindString(2,e.id)
        if(existing)check(statement.executeUpdateDelete()==1) else check(statement.executeInsert()!=-1L)
    }
    private fun writeCount(size:Int) = putMeta("count",cipher(size.toString(),"count"))
    private fun writeRows(before: Ledger?, after: Ledger) {
        val old=before?.byId.orEmpty()
        if (before?.profile != after.profile) putMeta("profile",cipher(Codec.profile(after.profile),"profile"))
        val current=after.byId
        for (id in old.keys) if (id !in current) db.execSQL("DELETE FROM records WHERE uid=?",arrayOf(id))
        db.compileStatement(insert).use { add ->
            db.compileStatement(update).use { modify ->
                for (e in after.entries) if(old[e.id]!=e) {
                    val existing=old.containsKey(e.id)
                    writeRow(if(existing)modify else add,e,existing)
                }
            }
        }
        writeCount(current.size)
    }

    fun save(before: Ledger,after: Ledger,bulk: Boolean=false) {
        check(before===committed) { "Stale ledger revision" }
        if (before==after) return
        // Only a proven direct change of one primary row may take the fast path.
        // The previous snapshot was validated on open or commit. Full validation
        // remains mandatory for imports, profiles, parent changes and batches.
        val edit=if(bulk)null else after.singleChangeFrom(before)
        if(edit==null)after.checkValid() else {
            edit.entry.checkValid()
            require(after.entries.size<=MAX_ENTRIES &&
                after.entries.size==before.entries.size+(if(edit.existing)0 else 1))
        }
        if (before.entries.isNotEmpty() || before.profile != Profile()) {
            val today=LocalDate.now()
            if (bulk) snapshot(before,"import")
            else if (lastDaily!=today) {
                if (snapshots().none { it.name.startsWith("day-") && it.date.date()==today }) snapshot(before,"day")
                lastDaily=today
            }
        }
        db.transaction {
            if(edit==null)writeRows(before,after) else {
                db.compileStatement(if(edit.existing)update else insert).use {
                    writeRow(it,edit.entry,edit.existing)
                }
                if(!edit.existing)writeCount(after.entries.size)
            }
            if (bulk) {
                val verified=read()
                check(verified.byId==after.byId && verified.profile==after.profile)
            }
        }
        committed=after
    }
    private val labels = mapOf("upgrade" to "更新前","day" to "每日保护","import" to "导入前","manual" to "手动保存")
    fun snapshots(): List<SafetyCopy> = copies.listFiles().orEmpty().mapNotNull { file ->
        val type = file.name.substringBefore('-')
        val label=labels[type] ?: return@mapNotNull null
        val time=file.name.removeSuffix(".local").substringAfter('-').toLongOrNull() ?: return@mapNotNull null
        if (!file.name.endsWith(".local")) return@mapNotNull null
        SafetyCopy(file.name,time,label,file.length())
    }.sortedByDescending { it.date }
    fun snapshot(book: Ledger, type: String="manual") {
        require(type in labels)
        val all=snapshots()
        val stamp=maxOf(now(),latestStamp+1,(all.firstOrNull()?.date ?: 0L)+1)
        latestStamp=stamp
        val file = File(copies,"$type-$stamp.local")
        val part=createKey()
        val wrapped=wrap(part,"safety")
        check(wrapped.size==60)
        val bytes=Codec.encode(book)
        try { atomicWrite(file,wrapped + Encryption.seal(part,bytes,"safety-copy-v1")) }
        finally { bytes.fill(0) }
        val keep=if (type=="day") 7 else 3
        all.filter { it.name.startsWith("$type-") }.drop(keep-1).forEach { File(copies,it.name).delete() }
    }
    fun getCopy(copy: SafetyCopy): Ledger {
        require(copy in snapshots())
        val bytes=File(copies,copy.name).inputStream().use { it.readBounded() }
        val part=unwrap(bytes.copyOfRange(0,60),"safety")
        val plain=Encryption.open(part,bytes,"safety-copy-v1",60)
        return try { Codec.decode(plain) } finally { plain.fill(0) }
    }
}
