package dev.shisui.ledger

/**
 * A posted account movement may give the time, rail, operation and amount without
 * a word like "成功". Only apply this grammar to an identified bank or bank SMS.
 * Never store the account suffix or use a rounded transaction minute as an ID.
 */
internal object BankReceipts {
    private val brokenWords=Regex(
        """快 *捷 *支 *付|支 *付 *退 *款|退 *款|财 *付 *通|拼 *多 *多|支 *付|退 *回|到 *账|入 *账|预 *计|验 *证 *码"""
    )
    fun joinWrappedWords(text:String) =
        if(' ' in text) brokenWords.replace(text) { it.value.replace(" ","") } else text

    private const val card = """(?:账户|帐户|账号|储蓄卡|借记卡|信用卡|银行卡|一卡通|卡)"""
    private const val tail = """(?:尾号(?:为)?)?(?:[*×xX•]{0,12}\d{4}|[*×xX•]{4,16})"""
    private const val account = """(?:您(?:的)?)?(?:$card\(?$tail\)?|$tail(?:的)?$card)"""
    private const val month = """(?:0?[1-9]|1[0-2])"""
    private const val day = """(?:0?[1-9]|[12]\d|3[01])"""
    private const val date = """(?:\d{4}年)?(?:${month}月${day}日|$month[-/]$day)"""
    private const val time = """(?:[01]?\d|2[0-3]):[0-5]\d(?::[0-5]\d)?"""
    private const val price = """(?:人民币|RMB|CNY|¥)?(?:\d{1,3}(?:,\d{3})+|\d{1,9})(?:\.\d{1,2})?(?:元|圆)"""
    private const val extra = """(?:[,;。](?:账户余额|可用余额|余额|原支付金额|原交易金额|原订单金额)[:为]?$price){0,3}"""
    private const val start = """$account(?:于|在)($date\s*$time)(?:在|通过|经由)"""
    private val opening=Regex(start)
    private val startsReceipt=Regex("""^(?:[【\[][^】\]]{2,18}[】\]])?$start""")
    private val postingPattern = Regex(
        """^(?:[【\[][^】\]]{2,18}[】\]])?$start""" +
        """([^,;。!?:¥【】\[\]\s]{1,36}?)(快捷支付退款|支付退款|消费退款|快捷支付|退款)[:为]?$price$extra[。.!]?$"""
    )
    private val uncertainRail = Regex("""申请|预估|预计|预订|即将|提交|审核|等待|正在|未|待|活动|优惠|尝试|进度|办理|请求|可以|可获|可退|拟|将于|示例|测试""")
    private val gaps = Regex("""(?<!\d)\s+|\s+(?!\d)""")

    // "预计一个工作日内到账" is a forecast even though it contains 到账.
    private val notFinal = Regex(
        """预计|预估|申请中|已申请|申请已|提交申请|已提交|将在|将(?:原路)?(?:退回|退还|返回|退至|到账|入账)|""" +
        """会在|(?:工作)?日内(?:退回|退还|到账|入账)|等待|待确认|待银行|待退|尚未|未退|未完成|未到账|未入账|""" +
        """处理中|正在处理|正在退|退款中|退回中|退还中|退款审核|审核中|退款进度|退款通知设置|""" +
        """(?:[0-9一二三四五六七八九十两几]+个?)(?:工作日|日|天|小时|分钟)(?:内|后|左右)?(?:原路)?(?:退回|退还|到账|入账)|""" +
        """到账以|以实际到账|可申请|可退款|待审批|已发起|在途|受理中|已受理|退还失败|仅为示例"""
    )
    fun isUnsettled(text:String):Boolean =
        ("退款" in text || "退回" in text || "退还" in text || "退至" in text) && notFinal.containsMatchIn(text)

    private val movement = Regex("""(?:快捷支付|支付退款|消费退款|交易金额|已支付|账户支出|入账|支出|收入|转入|消费|退款)[^,。;]{0,16}?(?:元|圆|¥|CNY|RMB)""")
    fun hasMovement(line:String):Boolean {
        val text=joinWrappedWords(line.normalized())
        return text.any { it.isDigit() } && movement.containsMatchIn(text)
    }

    /** The caller normalizes full-width punctuation and invisible characters. */
    data class Posting(val kind:Kind,val bankTime:String)

    // This looser test may only help isolate a line or display a diagnostic.
    // It must never authorize a booking, e.g. for "退款处理中".
    fun looksLikePosting(body:String):Boolean = body.length>=14 &&
        startsReceipt.containsMatchIn(gaps.replace(body,""))

    fun multiplePostings(body:String):Boolean = body.length>35 &&
        opening.findAll(gaps.replace(body,"")).take(2).count()==2

    fun posting(body:String):Posting? {
        if(body.length !in 14..360 || ("退款" !in body && "快捷支付" !in body))return null
        val match=postingPattern.matchEntire(gaps.replace(body,"")) ?: return null
        if(uncertainRail.containsMatchIn(match.groupValues[2]))return null
        val kind=if(match.groupValues[3].endsWith("退款"))Kind.REFUND else Kind.OUT
        return Posting(kind,match.groupValues[1].replace(" ",""))
    }
}
