package dev.shisui.ledger

/** Short-lived fields only. No Notification, PendingIntent or historic-message array enters storage. */
internal data class LatestMessage(val text:String,val sender:String="",val time:Long=0)

internal data class NotificationFields(
    val title:String="", val expandedTitle:String="", val text:String="", val expanded:String="",
    val lastLine:String="",val message:LatestMessage?=null,val groupConversation:Boolean=false,
    val fallback:String="", val lineCount:Int=if(lastLine.isBlank())0 else 1
) {
    fun notice(source:String,origin:String,postTime:Long,whenTime:Long,key:String,
               start:Long,limitSms:Boolean=false,expandedSmsSince:Long=0L):Notice? {
        if(start<=0 || postTime<start || groupConversation)return null
        val eventTime=message?.time?.takeIf { it>0L } ?: whenTime.takeIf { it>0L } ?: postTime
        if(eventTime<start || whenTime in 1 until start)return null
        // Android 15+ may replace a notification with a privacy placeholder.
        // Never try to recover a hidden amount from a title or stale alternate field.
        if(title.trim() in hiddenMessages || expandedTitle.trim() in hiddenMessages ||
            text.trim() in hiddenMessages || expanded.trim() in hiddenMessages ||
            message?.text.orEmpty().trim() in hiddenMessages || lastLine.trim() in hiddenMessages) {
            return Notice(source,"","",postTime,"",eventTime,origin,hidden=true)
        }
        val privateChannel=source==WECHAT || source==SMS || source==QQ_PAY
        val generic=title.trim() in genericTitles
        val label=when {
            privateChannel && generic && !message?.sender.isNullOrBlank() -> message.sender
            generic && expandedTitle.isNotBlank() -> expandedTitle
            !privateChannel && expandedTitle.isNotBlank() && expandedTitle!=title -> "$title $expandedTitle"
            else ->title
        }
        // The latest sender may be different from the conversation label. Do
        // not give a private chat or an unknown SMS a payment service's identity.
        if(privateChannel && !generic && !message?.sender.isNullOrBlank() &&
            message.sender.trim()!=title.trim()) {
            if(source!=SMS)return null
            val current=message.text.normalized()
            val owner=Institutions.smsBank(title.normalized(),current) ?: return null
            if(Institutions.smsBank(message.sender.normalized(),current)!=owner)return null
        }
        val financial=source==SMS || bySourceId[origin]?.isBank==true
        // A bank/SMS BigTextStyle update can contain earlier receipts. The short
        // field identifies the current line. Never replay the rest or guess from
        // the order of lines (some applications put the newest one first).
        val compact=text.trim()
        val grouped=if(financial && message==null && ('\n' in expanded || '\r' in expanded))
            expanded.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList() else emptyList()
        if(grouped.any { it in hiddenMessages })
            return Notice(source,"","",postTime,"",eventTime,origin,hidden=true)
        // Require independent, complete receipts. A second line can instead be
        // a security code, balance or a warning that the first line is tentative.
        val currentLine=grouped.size>1 && compact.isNotEmpty() &&
            grouped.any { it.normalized()==compact.normalized() } &&
            grouped.all { BankReceipts.looksLikePosting(it.normalized()) }
        val bankLabel=financial && (compact in bankHeadings || compact==source)
        val summary=message==null && (compact.isBlank() || bankLabel || previewCount.matches(compact)) &&
            (expanded.isBlank() || previewCount.matches(expanded.trim()))
        if((message==null && financial && !currentLine && grouped.count { BankReceipts.hasMovement(it) }>1) ||
                (summary && lineCount>1)) {
            return Notice(source,"","",postTime,"",eventTime,origin,ambiguous=true)
        }
        val body=when {
            // A MessagingStyle update can carry many messages even when only one is new.
            // Never fall back to an older text if the newest message is an attachment.
            message!=null -> message.text.takeIf { it.isNotBlank() } ?: return null
            currentLine -> compact
            summary && bankLabel && lineCount==1 && BankReceipts.posting(lastLine.normalized())!=null -> lastLine
            bankLabel && summary -> text
            summary && financial && lineCount==1 -> lastLine
            text.isBlank() && expanded.isBlank() -> lastLine.ifBlank { if(privateChannel)"" else fallback }
            expanded.isBlank() || text.contains(expanded) -> text
            text.isBlank() || expanded.contains(text) -> expanded
            // Expanded text can be only a merchant or balance. Preserve the short receipt
            // and let the parser reject conflicting prices and safety codes in either field.
            else -> (if(financial)BankReceipts.samePosting(text,expanded) else null) ?: "$text $expanded"
        }
        if(financial && BankReceipts.multiplePostings(body.normalized()))
            return Notice(source,"","",postTime,"",eventTime,origin,ambiguous=true)
        if(label.length>160 || body.length>2400)return null
        val limited=origin==SMS_ID && (limitSms || minOf(eventTime,postTime)<expandedSmsSince)
        return Notice(source,label,body,postTime,key,eventTime,origin,limited)
    }
    private companion object {
        val bankHeadings=setOf("交易提醒","动账提醒","账户变动通知")
        // Exact system strings only. An arbitrary chat message is not a sensitive payment.
        private val hiddenMessages=setOf("已隐藏敏感通知内容","已隱藏敏感通知內容",
            "系統已隱藏含有私密資訊的通知內容","Sensitive notification content hidden",
            "敏感通知内容已隐藏","通知内容已隐藏","已隐藏通知内容","内容已隐藏")
        private val previewCount=Regex("""(?:您有|你有|共|收到|您收到)?\s*[0-9一二两三四五六七八九十]*\s*条(?:新的?|交易|未读)?(?:消息|通知|短信)[。!！]?""")
        val genericTitles=setOf("","微信","服务通知","QQ","短信","信息","消息","Messages","短信通知","新短信","新信息")
    }
}
