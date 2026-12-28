package dev.shisui.ledger

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

const val MAX_FILE_SIZE = 48 * 1024 * 1024

fun InputStream.readBounded(limit: Int = MAX_FILE_SIZE): ByteArray {
    val buf = ByteArray(16384)
    val output = ByteArrayOutputStream()
    while (true) {
        val n = read(buf)
        if (n == -1) break
        require(n > 0 && output.size() <= limit - n) { "文件过大或无法读取" }
        output.write(buf,0,n)
    }
    return output.toByteArray()
}

class ArchiveVersionException : Exception("备份版本过新，请更新应用后再导入")

/** Schema for backups is intentionally independent from SQLite's storage version. */
object Codec {
    private fun JSONObject.optional(key: String, value: String) = apply { if (value.isNotEmpty()) put(key,value) }
    private fun JSONObject.number(key: String): Long {
        val n = get(key)
        require(n is Int || n is Long)
        return (n as Number).toLong()
    }
    private fun JSONObject.text(key: String): String = get(key) as String
    private fun JSONObject.optText(key: String): String = if (has(key)) text(key) else ""
    fun entry(e: Entry): String = JSONObject().put("id",e.id).put("at",e.at).put("kind",e.kind.name)
        .put("fen",e.amount).put("cat",e.category).optional("who",e.who).optional("note",e.memo)
        .put("source",e.source).optional("event",e.event).optional("trade",e.trade).optional("via",e.via)
        .optional("rail",e.rail).optional("deliveryKey",e.deliveryKey).optional("orderKey",e.orderKey)
        .optional("review",e.review).optional("parent",e.parent).optional("account",e.account).put("modified",e.modified)
        .apply { if (e.deleted > 0) put("deleted",e.deleted); if (e.distinct) put("distinct",true) }.toString()
    fun parseEntry(line: String): Entry {
        require(line.length<=12000)
        val j = JSONObject(line)
        return with(j) {
            Entry(text("id"), number("at"),Kind.valueOf(text("kind")),number("fen"),text("cat"),
                optText("who"),optText("note"),text("source"),optText("event"),optText("trade"),optText("via"),
                optText("review"),optText("parent"), if (has("deleted")) number("deleted") else 0,
                number("modified"),optBoolean("distinct",false),optText("account"),
                optText("rail"),optText("deliveryKey"),optText("orderKey")).checkValid()
        }
    }
    fun profile(p: Profile) = JSONObject().put("budget",p.budget)
        .put("limits",JSONObject(p.budgets)).put("rules",JSONObject(p.rules))
        .put("spend",JSONArray(p.customSpend)).put("earn",JSONArray(p.customIncome)).put("opening",JSONObject(p.opening)).toString()
    fun parseProfile(line: String): Profile {
        require(line.length <= 1_600_000)
        val j = JSONObject(line)
        fun custom(name: String): List<String> {
            val a = j.optJSONArray(name) ?: return emptyList()
            require(a.length()<=80)
            return (0 until a.length()).map { a.get(it) as String }
        }
        val budgets = j.optJSONObject("limits") ?: JSONObject()
        val rules = j.optJSONObject("rules") ?: JSONObject()
        val opening = j.optJSONObject("opening") ?: JSONObject()
        return Profile(j.number("budget"),budgets.keys().asSequence().associateWith { budgets.number(it) },
            rules.keys().asSequence().associateWith { rules.text(it) },custom("spend"), custom("earn"),
            opening.keys().asSequence().associateWith { opening.number(it) }).checkValid()
    }
    fun encode(ledger: Ledger): ByteArray {
        ledger.checkValid()
        val out = ByteArrayOutputStream()
        out.bufferedWriter(Charsets.UTF_8).use { writer ->
            val format=if(ledger.profile.opening.isNotEmpty() || ledger.entries.any { it.account.isNotEmpty() }) 2 else 1
            writer.write(JSONObject().put("format",format).put("count",ledger.entries.size).toString())
            writer.newLine()
            writer.write(profile(ledger.profile))
            writer.newLine()
            for (e in ledger.entries) {
                writer.write(entry(e))
                writer.newLine()
                require(out.size()<MAX_FILE_SIZE-128)
            }
        }
        return out.toByteArray().also { require(it.size < MAX_FILE_SIZE-128) }
    }
    fun decode(bytes: ByteArray) = bytes.inputStream().bufferedReader(Charsets.UTF_8).use { input ->
        val header = JSONObject(input.readLine() ?: error("缺少备份标记"))
        if (header.number("format") !in 1L..2L) throw ArchiveVersionException()
        val count = header.number("count").also { require(it in 0..MAX_ENTRIES.toLong()) }.toInt()
        val profile = parseProfile(requireNotNull(input.readLine()))
        val entries = ArrayList<Entry>(count)
        repeat(count) { entries.add(parseEntry(requireNotNull(input.readLine()))) }
        require(input.readLine()==null)
        Ledger(entries.sortedByDescending { it.at },profile).checkValid()
    }
}

object Encryption {
    private val rng = SecureRandom()
    fun random(n: Int): ByteArray = ByteArray(n).also { rng.nextBytes(it) }
    fun seal(key: SecretKey, data: ByteArray, context: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        val iv = cipher.iv.also { require(it.size==12) }
        cipher.updateAAD(context.toByteArray())
        return iv + cipher.doFinal(data)
    }
    fun open(key: SecretKey, bytes: ByteArray, context: String, start: Int=0): ByteArray =
        Reader(key).open(bytes,context,start)

    // Confined to one database read. A fresh authenticated operation (IV, AAD and
    // verification) is still mandatory per row. Never share this across threads.
    internal class Reader(private val key:SecretKey) {
        private val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        fun open(bytes:ByteArray,context:String,start:Int=0):ByteArray {
            require(start>=0 && bytes.size-start>=28)
            cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes,start,12))
            cipher.updateAAD(context.toByteArray())
            return cipher.doFinal(bytes,start+12,bytes.size-start-12)
        }
    }
}

object Portable {
    private const val MAGIC = "SHISUI01"
    private const val ITERATIONS = 600_000
    private fun key(password: CharArray, salt: ByteArray): SecretKey {
        require(password.size in 8..128)
        val spec = PBEKeySpec(password,salt,ITERATIONS,256)
        return try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try { SecretKeySpec(raw,"AES") } finally { raw.fill(0) }
        } finally { spec.clearPassword() }
    }
    fun pack(ledger: Ledger, password: CharArray, writeAndRead: ((ByteArray)->ByteArray?)?=null): ByteArray {
        val salt = Encryption.random(16)
        val encryptionKey=key(password,salt)
        val payload = Codec.encode(ledger)
        val file=try { MAGIC.toByteArray() + salt + Encryption.seal(encryptionKey,payload,MAGIC) }
        finally { payload.fill(0) }
        if(writeAndRead!=null) {
            val saved=writeAndRead(file)
            if(saved==null || !file.contentEquals(saved)) throw DataWarning("保存后无法核对，请换一个本机目录导出")
            // The ephemeral derived key lives for this single export, including its read-back check.
            val check=read(saved,encryptionKey)
            if(check.byId!=ledger.byId || check.profile!=ledger.profile) throw DataWarning("备份核验失败，请重新导出")
        }
        return file
    }
    fun unpack(file: ByteArray, password: CharArray): Ledger {
        require(file.size in 52..MAX_FILE_SIZE && String(file,0,8,Charsets.UTF_8)==MAGIC) { "请选择本应用导出的 .sui 加密备份" }
        return read(file,key(password,file.copyOfRange(8,24)))
    }
    private fun read(file: ByteArray, key: SecretKey): Ledger {
        val plain = Encryption.open(key,file,MAGIC,24)
        return try { Codec.decode(plain) } finally { plain.fill(0) }
    }
}

fun exportTable(ledger: Ledger, stream: OutputStream,rows:List<Entry> = ledger.posted) {
    // Neutralise formula prefixes in user-controlled cells, including whitespace before a formula.
    fun cell(value: String): String {
        val v = value.replace('\r',' ').replace('\n',' ').replace('\t',' ')
        val prefix = if(v.trimStart().firstOrNull() in listOf('=','@','+','-','＝','＋','－','＠')) "'" else ""
        return "\"" + prefix + v.replace("\"","\"\"") + "\""
    }
    stream.bufferedWriter(Charsets.UTF_8).use { w ->
        w.write("\uFEFF日期,时间,类型,金额（元）,分类,商户或对方,备注,来源,渠道提示,记入账户,记录编号\r\n")
        rows.filter {it.posted}.forEach { e ->
            w.write(listOf(e.day.toString(),e.at.hm(),e.kind.label,money(e.amount,false),e.category,
                e.who,e.memo,e.source,e.via,ledger.accountFor(e),e.id).joinToString(",",transform=::cell))
            w.write("\r\n")
        }
    }
}
