package dev.shisui.ledger

/**
 * Monetary tokens from one already identified movement. A label belongs to the
 * following price, not to every number in the message. Do not infer a direction
 * from a balance, a fee or a discount. Never round a partial/invalid price.
 */
internal object ReceiptAmounts {
    const val NUMBER="""(?:\d{1,3}(?:,\d{3}){1,2}|\d{1,9})(?:\.\d{1,2})?"""
    const val PRICE="""(?:(?:人民币|RMB|CNY|¥)\s*$NUMBER(?![\d.]|,\d)(?:元|圆)?|$NUMBER\s*(?:人民币|元|圆|CNY|RMB))"""
    private const val unit="""(?:人民币|元|圆|CNY|RMB)"""
    private const val prefix="""(?:人民币|RMB|CNY|¥)"""
    private const val left="""(?<![\d.])(?<!\d,)"""
    private const val right="""(?![\d.]|,\d)"""
    private val token=Regex(
        """(?:$prefix\s*[:+\-]?\s*($NUMBER)$right(?:\s*(?:元|圆))?|$left($NUMBER)\s*$unit)""",
        RegexOption.IGNORE_CASE)
    private val loose=Regex(
        """(交易金额|变动金额|发生额|收支金额|支付金额|付款金额|入账金额|实付金额|实付|支出金额|收入金额|退款金额|收款金额|红包金额)""" +
        """\s*(?:\((?:人民币|CNY|RMB)\))?\s*[:为]\s*[+\-]?\s*($NUMBER)$right(?=\s*(?:$|[,;。!)]|\s[^\d.,:/+\-万亿分%a-zA-Z]))""")
    private val unitlessPaid=Regex(
        """(?:本次实付|实际支付|实际付款)\s*(\d{1,9}\.\d{2})(?=$|[,;。!])""")
    private val hidden=Regex(
        """(?:支付|实付|交易|收入|支出|扣款|到账|退款|消费|转入|转出|收款)(?:金额|成功|人民币|[ :¥]){0,12}(?:[*•×]{2,}|已隐藏)|(?:[*•×]{2,}|已隐藏)\s*(?:元|人民币|圆)|金额(?:已)?隐藏""")
    // A newline splitting two digits is not evidence that they belong together.
    private val fragmented=Regex("""\d(?:\s+[.,]?\s*|[.,]\s+)\d[\d,. ]{0,14}\s*$unit""")
    private val excluded=Regex(
        """(?:余额|余款|结余|可用|额度|积分|还应还|待还|总计|累计|合计|原价|原金额|原商品价格|订单原金额|欠款|账单金额|""" +
        """(?:之前|此前|上次|前次|原)(?:已)?(?:退款|退回|退还|到账)|原(?:实付|支付|订单|消费|付款|交易|扣款)(?:金额|价款)?|订单原价|剩余零钱|零钱剩余|当前零钱|现有零钱|剩余|尚欠|应还|应付金额|""" +
        """抵扣|减免|优惠|优惠前|支付前金额|折扣前|原应付|立减|折扣|已省|共省|补贴|返现券|免单券|满减|""" +
        """手续费|服务费|利率|优惠金额|积分抵现|优惠券|收取手续费|券面额|账面|储蓄目标|限额|""" +
        """累计已退款|累计退款|已退合计|收款共计)(?:人民币|余额|RMB|CNY|金额|[为共约还剩是仅:≈¥\s()+\-])*$""",
        RegexOption.IGNORE_CASE)
    private val invalidUnit=Regex(
        """^\s*(?:[万亿兆%‰]|分(?:钱|[,。!;]|$)|[eE][+\-]?\d|/(?:次|月|年|天|日|周|件|人)|\.\d)"""
    )
    private val extraDigits=Regex("""^\s+\d""")
    private val exponent=Regex("""\d[eE][+\-]?$""")
    private val afterPrice=Regex("""^\s*(?:起|券|(?:优惠|红包|抵扣|满减|代金|话费|折扣|立减|消费|现金)券|的?手续费)""")
    private const val tail="""(?:金额|人民币|成功|RMB|CNY|[ ¥:为+\-])*$"""
    private val refunded=Regex("""(?:退款到账|已退还|退回|退货|退款|退还|退至|退到|退入)$tail""")
    private val thisRefund=Regex("""(?:(?:本次|实际)(?:已)?(?:退款|退货|退回|退还|到账|入账)|实退)$tail""")
    private val paid=Regex("""(?:实付|实际支付|实际付款|实收|实际扣款|实际到账)$tail""")
    private val initialPayment=Regex("""(?:支付|付款|订单|交易|消费|扣款)$tail""")
    private val returnFollows=Regex("""^\s*(?:已(?:原路)?(?:退款|退回|退还|退到|退至)|(?:的)?退款(?:已)?(?:到账|入账|成功))""")
    private val capturedCashback=Regex("""笔笔返\s*($NUMBER)元已成功返现至您的信用卡账户""")

    fun amount(s:String,kind:Kind):Long? {
        if(hidden.containsMatchIn(s) || fragmented.containsMatchIn(s))return null
        val refund=kind==Kind.REFUND
        val choices=mutableListOf<Pair<Int,Long>>()
        val cashback=if(kind==Kind.IN)capturedCashback.find(s)?.groups?.get(1)?.range?.first else null
        for(m in token.findAll(s)) {
            val before=s.substring(maxOf(0,m.range.first-38),m.range.first)
            val end=m.range.last+1
            val after=s.substring(end,minOf(s.length,end+18))
            if(excluded.containsMatchIn(before) || afterPrice.containsMatchIn(after))continue
            if(invalidUnit.containsMatchIn(after) || exponent.containsMatchIn(before) ||
                (m.value.last().isDigit() && extraDigits.containsMatchIn(after)))return null
            val price=m.groups[1]?.value ?: m.groupValues[2]
            // A zero / out-of-range principal must not leave a side amount as
            // the only candidate. Parsing will either ignore or request review.
            val value=cents(price.replace(",","")) ?: return null
            val weight=when {
                refund && thisRefund.containsMatchIn(before) -> 4
                refund && (refunded.containsMatchIn(before) || returnFollows.containsMatchIn(after)) -> 3
                refund && (paid.containsMatchIn(before) || initialPayment.containsMatchIn(before)) -> continue
                !refund && (paid.containsMatchIn(before) || m.range.first==cashback) -> 3
                else -> 1
            }
            choices+=weight to value
        }
        if(choices.isEmpty()) {
            // Unitless fields are only allowed after an explicit amount label.
            val labeled=loose.findAll(s).filterNot { m->
                val label=s.substring(maxOf(0,m.range.first-38),m.groups[1]!!.range.last+1)
                excluded.containsMatchIn(label) || (refund && !m.value.startsWith("退款金额"))
            }.map { cents(it.groupValues[2].replace(",","")) }
            val actual=if(kind!=Kind.OUT)emptySequence() else unitlessPaid.findAll(s)
                .filterNot { it.range.first>0 && s[it.range.first-1]=='原' }
                .map { cents(it.groupValues[1]) }
            return (labeled+actual).distinct().singleOrNull()
        }
        val best=choices.maxOf { it.first }
        return choices.filter { it.first==best }.map { it.second }.distinct().singleOrNull()
    }
}
