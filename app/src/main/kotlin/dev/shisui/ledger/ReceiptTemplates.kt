package dev.shisui.ledger

/** Short, source-specific clauses. Match an entire notification component, never a
 * quoted fragment of a chat, a promotion or a prompt to make a future payment. */
internal object ReceiptTemplates {
    private const val price=ReceiptAmounts.PRICE
    private const val merchant="""[^,;:!?。¥【】\[\]\r\n]{1,38}?"""
    private const val debit="""(?:支出|免密\s*/\s*自动扣款支付|自动扣款支付)"""
    private const val aliEvent="""(?:交易提醒[: ]*)?(?:你|您)(?:在\s*$merchant\s*)?有一笔\s*$price\s*的\s*$debit"""
    private val aliNotice=Regex(
        """^($aliEvent)[,。! ]*\s*(?:(?:点击)?领(?:取)?\s*(?:(?:\d+\s*个)?支付宝积分|""" +
        """$price\s*(?:生活缴费红包|立减券|电费红包|话费券|红包))|(?:点此|点击)查看(?:账单)?详情)[,。! ]*""" +
        """(?:使用花呗支付,(?:更多优惠尽在支付宝|(?:确认收货的订单)?请及时还款)[。!]?)?$"""
    )
    private val aliShop=Regex("""^(?:交易提醒[: ]*)?(?:你|您)在\s*($merchant)\s*有一笔\s*$price\s*的\s*$debit""")
    private val redPromotion=Regex(
        """^((?:支付成功|付款成功)\s*$price\s*,\s*红包抵扣\s*$price)[。!]\s*另有消费红包即将到期[。!]?$"""
    )
    private val monthly=Regex("""^(?:【美团月付】|\[美团月付\])\s*(?:成功支付|支付成功)\s*$price[。!]?$""")
    private val reminder=Regex("""^还款日每月\d{1,2}号,记得按时还款(?:,查看额度变化[> ]*)?[。!]?$""")
    private val instalments=Regex(
        """^(.{1,68}信用卡[^,。!;]{0,34}消费$price)。消费满${price}可申请分期(?:,公务卡除外)?(?:,详询\d{5})?。?$"""
    )
    private val cmbCard=Regex(
        """^(您在(?:财付通|支付宝|微信支付)-${merchant}有一笔\s*$price\s*的消费已成功),点击查看详情""" +
        """【\d{1,2}元抽手机\s*\d{1,2}\.\d{1,2}巅峰盛典】[。!]?$"""
    )
    private val wxTotals=Regex(
        """^((?:微信支付)?收款\s*$price(?:\([^()]{1,18}\))?(?:\s*收款金额\s*$price)?)\s*汇总今日第\d+笔收款,共计\s*$price[。!]?$"""
    )

    // Some merchant receipts give the individual amount and a running total.
    // Require the completed, labelled receipt first. A total by itself is never a sale.
    private const val cashOrMask="""(?:$price|¥?(?:[*×•]{2,16}(?:\.[*×•]{1,2})?|已隐藏)元?)"""
    private val wxRunningTotal=Regex(
        """^((?:面对面收款到账通知|收款成功|已收款)[,。! ]{0,3}(?:本次)?(?:收款金额[:为]?\s*)?""" +
        """$cashOrMask)[,。! ]{1,3}""" +
        """(?:今日)?累计收款金额[:为]?\s*$price[。! ]*$"""
    )

    // The requested amount can exceed a partial cash refund after a discount.
    // Only a complete refund receipt can disambiguate it from a pending request.
    private val wxSettledRefund=Regex(
        """^退款到账通知[,。 ]{1,3}(?:原(?:订单金额|实付金额|实付)[:为]?\s*$price[,。 ]{1,3}){0,2}""" +
        """申请退款金额[:为]?\s*$price[,。 ]{1,3}((?:本次|实际)?退款金额[:为]?\s*$cashOrMask)[。! ]*$"""
    )

    private val advisory=Regex(
        """[,;。!]\s*(?:如有疑问请联系(?:银行)?客服|(?:交易后)?(?:当前|本次)?""" +
        """(?:账户余额|可用余额|活期余额|余额|可用额度|手续费|优惠金额)[:为]?\s*$price)[。! ]*$"""
    )

    private val money=Regex(price)

    /** Match only a whole, non-posting addendum at the very end. Validate
     * the complete notification for failure states, codes and currencies first.
     * Keep the original when the remaining text has no price of its own. */
    fun withoutAdvisory(title:String,body:String):String {
        if(body.length<8 || (',' !in body && '。' !in body && ';' !in body && '!' !in body))return body
        var core=body
        repeat(3) {
            val match=advisory.find(core) ?: return core
            val before=core.substring(0,match.range.first).trimEnd()
            if(!money.containsMatchIn(before) && !money.containsMatchIn(title))return core
            core=before
        }
        return core
    }

    /** Trim only known, fully matched non-monetary tails. Security and pending
     * checks always see the complete text before any extraction. */
    fun focused(app:String?,bank:Boolean,title:String,body:String):String? {
        fun part(pattern:Regex)=pattern.matchEntire(body)?.groupValues?.get(1)
        return when {
            app==ALIPAY -> part(aliNotice) ?: part(redPromotion)
            app==WECHAT -> part(wxTotals) ?: part(wxRunningTotal)
                ?: part(wxSettledRefund)?.let { "退款到账通知 $it" }
            (app=="美团" || app=="美团外卖") && monthly.matches(title) && reminder.matches(body) -> ""
            app=="掌上生活" && title=="交易提醒" && "抽手机" in body -> part(cmbCard)
            bank && "可申请分期" in body -> part(instalments)
            else -> null
        }
    }

    private val wxIncome=Regex(
        """^(?:(?:\[\d+条(?:消息)?\]\s*)?(?:微信支付|微信收款商业版|微信收款助手)[: ]*)?""" +
        """(?:收款|店员收款|顾客(?:已)?付款|收款通知,?金额)\s*[:为]?\s*$price""" +
        """(?:成功|已到账|,经营账户已更新|\([^()]{1,24}\))?(?:\s*收款金额\s*$price)?[。!]?$"""
    )
    private val aliIncome=Regex("""^(?:商家服务|店员通)收款\s*$price[。!]?$""")
    private val wxFee=Regex("""^$price\s*的自动扣费[。!]?$""")
    private val refundReceived=Regex(
        """^(?:(?:你|您)(?:已)?)?收到(?:一笔)?(?:退款\s*$price|$price\s*(?:的)?退款)(?:[,。! ]*(?:点击|点此)查看(?:账单|退款)详情)?[。!]?$"""
    )
    private val unionMovement=Regex(
        """^您尾号(?:为)?[*\d]{4,16}的(?:[\u4e00-\u9fa5]{2,10}银行)?(?:银行卡|借记卡|信用卡|储蓄卡|卡)于""" +
        """(?:(?:0?[1-9]|1[0-2])月)?(?:0?[1-9]|[12]\d|3[01])日(?:[01]?\d|2[0-3])时[0-5]?\d分(消费|退款|入账)$price(?:,请注意查收)?[。!]?$"""
    )
    private val unionConsumption=Regex("""^您尾号(?:为)?[*\d]{4,16}的账户消费$price[。!]?$""")
    fun cardFeed(title:String,body:String)=
        ("动账" in title || title==UNION) && (unionMovement.matches(body) || unionConsumption.matches(body))
    private val dcep=Regex("""^您的[^,。]{1,22}钱包在${merchant}支付(?:了)?\s*$price(?:,本次交易已享受优惠,点此查看详情)?[。!]?$""")
    private val xiaomi=Regex("""^刷卡完成[, ]*\s*交易金额\s*:\s*$price(?:[, ]+\s*(?:卡内)?余额\s*[:为]?\s*$price)?[。!]?$""")
    private val oppo=Regex("""^本次消费\s*:\s*$price[。!]?$""")
    private val jdCredit=Regex(
        """^(?:【未分期】|\[未分期\])?您于\d{1,2}月\d{1,2}日打白条$price(?:\(订单尾号\s*\d{1,8}\))?(?:,已优惠$price)?[。!]?$"""
    )
    private val didi=Regex("""^滴滴支付\s*$price,网商银行交易提醒[。!]?$""")
    private val creditRefund=Regex("""^您有一笔\s*$price\s*的退款\(尾号\d{4}\)[。!]?$""")
    private val reward=Regex("""^您${price}现金奖励笔笔返${price}已成功返现至您的信用卡账户中[。!]?$""")

    // Additional formats for a user-selected custom sender. Both the title
    // and the entire untrimmed transaction clause must agree. Do not search
    // arbitrary chat, order, promotion or partial receipt text for a fragment.
    private val movementHeading=Regex("""(?:交易|动账|收支|资金变动|账户变动)(?:提醒|通知)""")
    private val customPaid=Regex(
        """(?:您|你)?(?:已经|已)向\s*(?![你您])([\p{L}][\p{L}\d·()&\- ]{0,27}?)\s*(?:支付|付款)\s*$price[。!]?""")
    private val unsafeParty=Regex("""支付|付款|转账|收款|退款|扣款|到账|待付|代金券|优惠券|抵用券|\d元""")
    private val customRefund=Regex("""(?:本次)?退款(?:金额)?[: ]*\s*$price\s*,?\s*已(?:成功)?到账[。!]?""")
    private val customTransfer=Regex(
        """(?:你|您)?(?:已)?收到(?:一笔)?转账[: ]*\s*$price\s*,?\s*已(?:成功)?到账[。!]?""")
    fun customKind(title:String,body:String):Kind? {
        val general=movementHeading.matches(title)
        if(general || title in listOf("付款提醒","支付提醒","付款通知","支付通知","消费提醒","消费通知")) {
            val party=customPaid.matchEntire(body)?.groupValues?.get(1)
            if(party!=null && !unsafeParty.containsMatchIn(party))return Kind.OUT
        }
        if((general || title=="退款通知" || title=="退款提醒") && customRefund.matches(body))
            return Kind.REFUND
        if((general || title in listOf("收款提醒","转账提醒","收款通知","转账通知")) && customTransfer.matches(body))
            return Kind.IN
        return null
    }

    fun kind(app:String?,title:String,body:String):Kind? = when(app) {
        WECHAT -> when {
            wxIncome.matches(body) && ("收款" in body || "收款" in title) -> Kind.IN
            wxFee.matches(body) -> Kind.OUT
            refundReceived.matches(body) -> Kind.REFUND
            else -> null
        }
        ALIPAY -> when {
            aliIncome.matches(body) -> Kind.IN
            refundReceived.matches(body) -> Kind.REFUND
            didi.matches(body) -> Kind.OUT
            else -> null
        }
        UNION -> when(unionMovement.matchEntire(body)?.groupValues?.get(1)) {
            "消费" -> Kind.OUT
            "退款" -> Kind.REFUND
            "入账" -> Kind.IN
            else -> if(unionConsumption.matches(body))Kind.OUT else null
        }
        "数字人民币" -> if(dcep.matches(body))Kind.OUT else null
        "小米智能卡" -> if(xiaomi.matches(body))Kind.OUT else null
        "OPPO钱包" -> if(oppo.matches(body))Kind.OUT else null
        "京东金融" -> if(title=="白条交易提醒" && jdCredit.matches(body))Kind.OUT else null
        "动卡空间" -> when {
            creditRefund.matches(body) -> Kind.REFUND
            reward.matches(body) -> Kind.IN
            else -> null
        }
        else -> null
    }

    private val between=Regex(
        """(?:在|于)(?:【([^【】\n]{1,72})】|〖([^〖〗\n]{1,72})〗|\[([^\[\]\n]{1,72})\]|"([^"]{1,72})")\s*(?:发生|完成)?(?:快捷|网上|扫码|消费)?(?:支付|扣款|退款|消费)"""
    )
    private val detail=Regex(
        """(?:支出|收入|消费)\((?:(?:消费|退款|退货)(?=支付宝|财付通|微信支付|美团支付|京东支付))?([^\d();,。]{2,45})\)\s*$price"""
    )
    private val suffix=Regex(
        """在\s*($merchant)\s*(?:(?:发生|完成)?(?:网上支付|快捷支付|一网通支付|消费)|的退货|有一笔\s*$price\s*的消费)"""
    )
    private val channel=Regex("""^(?:(?:财付通|微信支付|支付宝|拼多多支付|银联在线支付|网银在线|京东支付|京东商城|美团支付|消费)-)+""")
    private val paidTo=Regex("""(?:付款给|支付给)[: ]+([^\s:;¥,。]{1,36})""")

    fun shop(app:String?,bank:Boolean,body:String):String? {
        if(bank) {
            val name=between.find(body)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
                ?: detail.find(body)?.groupValues?.get(1)
                ?: suffix.find(body)?.groupValues?.get(1)
                ?: return null
            val cleaned=name.replaceFirst(channel,"").removePrefix("支付宝").trim()
            return cleaned.takeUnless { it in nonMerchants || it.contains("退款") || it.contains("支付") }
        }
        if(app==ALIPAY)aliShop.find(body)?.let { return it.groupValues[1] }
        return paidTo.find(body)?.groupValues?.get(1)
    }
    private val nonMerchants=setOf("转账","工资","理财","报销","卡存","网转","个人购汇","信使费","快捷","消费","存款","财付通")
}
