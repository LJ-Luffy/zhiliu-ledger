package dev.shisui.ledger

/**
 * A posted account movement may give the time, rail, operation and amount without
 * a word like "成功". Only apply this grammar to an identified bank or bank SMS.
 * Never store the account suffix or use a rounded transaction minute as an ID.
 */
internal object BankReceipts {
    private val brokenWords=Regex(
        """快 *捷 *支 *付|支 *付 *退 *款|退 *款|人 *民 *币|消 *费|尾 *号|财 *付 *通|拼 *多 *多|支 *付|退 *回|到 *账|入 *账|预 *计|验 *证 *码"""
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
    private const val price = ReceiptAmounts.PRICE
    private const val extra = """(?:[,;。](?:账户余额|可用余额|余额|原支付金额|原交易金额|原订单金额)[:为]?$price){0,3}"""
    private const val start = """$account(?:于|在)($date\s*在?$time)(?:在|通过|经由)"""
    private const val stamp="""(?:$date|${day}日)\s*在?(?:$time|(?:[01]?\d|2[0-3])时[0-5]?\d分)"""
    private val movementTime=Regex(stamp)
    // A displayed timestamp is only an additional discriminator within an exact
    // Android key + when. Never match two different notifications by the minute.
    fun timestamp(body:String):String?=movementTime.find(body)?.value?.replace(" ","")
    private const val datedAccount="""(?:贵)?$account(?:于|在)?$stamp"""
    private val lastDigits=Regex(
        """(?:尾号(?:为)?|账户|帐户|账号|信用卡|储蓄卡|借记卡)[ (]*[*×xX•]{0,12}(\d{4})(?!\d)"""
    )
    // Only contributes to a key + millisecond scoped digest. Never used as a
    // stand-alone identifier and never stored as a suffix or a stable card hash.
    fun discriminator(body:String):String=lastDigits.find(body)?.groupValues?.get(1).orEmpty()

    // Some banks omit both the transaction time and the word 成功. For this
    // form require a card/account with a suffix, the entire transaction verb
    // and one CNY price. Keep a bank label separate from the operation.
    private const val bankLabel="""([一-龥]{2,14}?)"""
    // Try the card name first: 银行卡 must not split into an issuer 银行 and 卡.
    private const val shortAccount="""(?:您(?:的)?)?(?:$tail(?:的)?$bankLabel??$card|$card(?:\($tail\)|$tail))"""
    private const val shortAction="""(?:发生)?(?:境内|境外|跨境)?(消费退款|快捷支付退款|支付退款|消费)"""
    private const val signature="""(?:【$bankLabel】|\[$bankLabel\])"""
    private val shortReceipt=Regex(
        """^$signature?$shortAccount$shortAction[:为]?$price$extra[。!]?$signature?[。!]?$"""
    )
    private val opening=Regex("""$datedAccount|$shortAccount$shortAction""")
    private val startsReceipt=Regex("""^(?:[【\[][^】\]]{2,18}[】\]])?$datedAccount""")
    private val postingPattern = Regex(
        """^(?:[【\[][^】\]]{2,18}[】\]])?$start""" +
        """((?:【[^【】,;。!?]{1,72}】|\[[^\[\],;。!?]{1,72}\]|"[^",;。!?]{1,72}"|[^,;。!?:¥【】\[\]\s]{1,36}?))""" +
        """(?:发生)?(快捷支付退款|支付退款|消费退款|快捷支付扣款|快捷支付|退款)[:,为]?$price$extra[。.!]?(?:【[^】]{2,16}】)?$"""
    )
    private val uncertainRail = Regex("""申请|预估|预计|预订|即将|提交|审核|等待|正在|未|待|活动|优惠|尝试|进度|办理|请求|可以|可获|可退|拟|将于|示例|测试""")
    private val gaps = Regex("""(?<!\d)\s+|\s+(?!\d)""")
    private val displaySpaces=Regex("""(?<![\d.,]) | (?![\d.,])""")
    private val billLink=Regex("""[,。;! ]+(?:点击|点此)查看账单(?:详情)?[。.!]?$""")

    // Compact and expanded fields can be different renderings of one posting.
    // Compare the ENTIRE text. Never splice digits or discard a warning, a
    // second movement or additional information from either representation.
    fun samePosting(a:String,b:String):String? {
        if(a.isBlank() || b.isBlank() || maxOf(a.length,b.length)>360 || a==b)return null
        val body=displaySpaces.replace(a.normalized(),"")
        return body.takeIf { it==displaySpaces.replace(b.normalized(),"") && posting(it)!=null }
    }

    fun withoutBillLink(body:String):String {
        if("查看账单" !in body)return body
        val tail=billLink.find(body) ?: return body
        val core=body.take(tail.range.first)
        return if(posting(core)!=null)core else body
    }

    // "预计一个工作日内到账" is a forecast even though it contains 到账.
    private val notFinal = Regex(
        """预计|预估|申请中|已申请|申请已|提交申请|已提交|将在|将收到|即将|将(?:原路)?(?:退回|退还|返回|退至|到账|入账)|""" +
        """会在|(?:工作)?日内(?:退回|退还|到账|入账)|等待|待确认|待银行|待退|尚未|未退|未完成|未到账|未入账|""" +
        """处理中|正在处理|正在退|退款中|退回中|退还中|退款审核|审核中|退款进度|退款通知设置|""" +
        """(?:[0-9一二三四五六七八九十两几]+个?)(?:工作日|日|天|小时|分钟)(?:内|后|左右)?(?:原路)?(?:退回|退还|到账|入账)|""" +
        """到账以|以实际到账|可申请|可退款|可退回|或将|将会|发起退款|申请退回|未成功|待审批|已发起|在途|受理中|已受理|退还失败|仅为示例"""
    )
    fun isUnsettled(text:String):Boolean =
        ("退" in text || "冲正" in text) && notFinal.containsMatchIn(text)

    private val movement = Regex("""(?:快捷支付|支付退款|消费退款|交易金额|已支付|账户支出|入账|支出|收入|转入|转出|转存|转支|消费|退款|扣款)[^。;]{0,36}?(?:元|圆|¥|CNY|RMB|人民币)""")
    fun hasMovement(line:String):Boolean {
        val text=joinWrappedWords(line.normalized())
        return text.any { it.isDigit() } && movement.containsMatchIn(text)
    }

    /** The caller normalizes full-width punctuation and invisible characters. */
    data class Posting(val kind:Kind,val undated:Boolean=false,val institution:String?=null)

    private fun shortPosting(text:String):Posting? {
        val match=shortReceipt.matchEntire(text) ?: return null
        // An embedded name or signature can constrain a known origin, never
        // turn a chat or an unknown sender into a bank.
        val (header,bracket,brand,action,footer,end)=match.destructured
        var issuer:String?=null
        for(label in listOf(header,bracket,brand,footer,end)) {
            if(label.isEmpty())continue
            val bank=Institutions.bankForLabel(label) ?: return null
            if(issuer!=null && issuer!=bank)return null
            issuer=bank
        }
        return Posting(if(action=="消费")Kind.OUT else Kind.REFUND,undated=true,institution=issuer)
    }

    // This looser test may only help isolate a line or display a diagnostic.
    // It must never authorize a booking, e.g. for "退款处理中".
    fun looksLikePosting(body:String):Boolean = body.length>=10 &&
        ((startsReceipt.containsMatchIn(gaps.replace(body,"")) && hasMovement(body)) ||
            (body.length<=360 && shortPosting(displaySpaces.replace(body,""))!=null))

    fun multiplePostings(body:String):Boolean = body.length>=20 &&
        opening.findAll(gaps.replace(body,"")).take(2).count()==2

    // Many bank alerts omit 成功. Only accept a compact, delimited
    // posting with its own account and action. A generic 退款提醒 is not enough.
    private val bankReturn=Regex(
        """^(?:[【\[][^】\]]{2,18}[】\]])?(?:您(?:的)?)?(?:尾号(?:为)?)?$tail(?:的)?(?:储蓄卡|银行卡|借记卡|账户|卡)""" +
        """(?:收到[^,。:;!?\s]{0,30}|支付宝|财付通|微信支付|银联)(?:支付)?退款$price[。!]?(?:【[^】]{2,16}】)?$"""
    )
    private val transferOut=Regex("""(?:实时转至他行|完成转支交易|完成跨行转支|完成支付交易|完成代扣交易)\s*[:为]?\s*(?:人民币|CNY|RMB|¥|[\d\-])""")
    private val transferIn=Regex("""(?:完成转存交易|向您(?:的)?尾号[*×xX•\d]{4,16}(?:的)?(?:账户|卡)完成(?:代付|转账)交易)\s*[:为]?\s*(?:人民币|CNY|RMB|¥|\d)""")
    private val cardSpend=Regex("""(?:信用卡|储蓄卡|账户|尾号[*×xX•\d]{4,16}卡)[^,;。!?]{0,40}消费\s*[\d,]+(?:\.\d+)?人民币""")
    private val creditRepayment=Regex("""信用卡(?:卡号)?(?:\(?尾号)?[*×xX•\d]{0,16}\)?[^。;!?,]{0,25}?(?:还款|存入|转入(?:人民币|RMB|CNY|¥|\d))""")

    fun isRepayment(s:String):Boolean =
        creditRepayment.containsMatchIn(s) || "账单欠款" in s || "还清账单" in s ||
            "支出(还款" in s || "支出(信用卡还款" in s

    fun statementKind(s:String):Kind? = when {
        "退货存入" in s || ("退款" in s && bankReturn.matches(gaps.replace(s,""))) -> Kind.REFUND
        transferIn.containsMatchIn(s) -> Kind.IN
        transferOut.containsMatchIn(s) || cardSpend.containsMatchIn(s) -> Kind.OUT
        else -> null
    }

    fun posting(body:String):Posting? {
        if(body.length !in 10..360)return null
        val text=body.replace('〖','【').replace('〗','】')
        if("退" in text || "消" in text)
            shortPosting(displaySpaces.replace(text,""))?.let { return it }
        if("退款" !in body && "快捷支付" !in body)return null
        val match=postingPattern.matchEntire(gaps.replace(text,"")) ?: return null
        if(uncertainRail.containsMatchIn(match.groupValues[2]))return null
        val kind=if(match.groupValues[3].endsWith("退款"))Kind.REFUND else Kind.OUT
        return Posting(kind)
    }
}
