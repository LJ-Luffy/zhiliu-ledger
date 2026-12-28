package dev.shisui.ledger

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/** Ephemeral input. Never persist or log the title/body, including when parsing fails. */
data class Notice(
    val source: String, val title: String, val body: String,
    val posted: Long, val key: String = "", val issued: Long = posted,
    val origin:String=bySourceName[source]?.id.orEmpty(), val limitSms:Boolean=false,
    val hidden:Boolean=false, val ambiguous:Boolean=false
)
internal fun Notice.postedReference(merchant:String):String =
    if(key.isNotEmpty() && issued>0L) digest("posted|$source|$key|$issued|$merchant") else ""
private fun String.has(vararg parts: String) = parts.any {
    contains(it,ignoreCase=it.isNotEmpty() && it[0].code<128)
}
private val invisible=Regex("[\\u200B-\\u200F\\uFEFF]")
private val spaces=Regex("\\s+")
internal fun String.normalized() = Normalizer.normalize(take(2400), Normalizer.Form.NFKC)
    .replace(invisible,"").replace(spaces," ").replace('−','-').trim()
fun digest(text: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
    val hex = "0123456789abcdef"
    return buildString(64) {
        bytes.forEach { append(hex[(it.toInt() and 255) ushr 4]); append(hex[it.toInt() and 15]) }
    }
}

object PaymentParser {
    private val wechatTitle = Regex("""^(?:\[\d+条\]\s*)?(?:微信支付(?:凭证|助手)?|微信收款助手|微信转账助手|微信红包|收款小账本|微信收款商业版|财付通|支付凭证|零钱明细|微信转账)(?:$|[ :·\-]|通知|提醒)""")
    private val number = """(?:\d{1,3}(?:,\d{3})+|\d{1,9})(?:\.\d{1,2})?"""
    private val amountPattern = Regex("""(?:(?:人民币|RMB|CNY|¥)\s*[:+\-]?\s*($number)(?![\d.]|,\d)|(?<![\d.])(?<!\d,)($number)\s*(?:元|圆|CNY|RMB))""", RegexOption.IGNORE_CASE)
    private val looseAmount = Regex("""(?:交易金额|支付金额|付款金额|入账金额|实付|支出金额|收入金额|退款金额|收款金额|红包金额)\s*[:为]\s*($number)(?![\d.]|,\d)""")
    private val excludedAmount = Regex("""(?:余额|可用|额度|积分|还应还|待还|总计|累计|原价|原金额|原实付金额|原支付金额|原订单金额|原消费金额|原交易金额|订单原价|可用信用额度|剩余|尚欠|应还|应付金额|抵扣|减免|优惠|立减|折扣|已省|共省|补贴|返现券|免单券|满减|手续费|服务费|利率|优惠金额|积分抵现|优惠券|收取手续费|券面额|账面|储蓄目标)(?:人民币|余额|RMB|CNY|[为共约还剩是仅:≈¥\s()])*$""")
    private val nearAction = Regex("""(?:支付|实付|消费|付款|扣款|已付|转账|转出|转入|转入金额|收入|入账|到账|存入|支出|转来|退款|退回|收款|收钱|打款|金额|汇款|汇入|微信红包|红包|存款|收到)(?:成功|金额|人民币|RMB|CNY|共计|共|为|了|[约:¥\s+\-])*$""")
    private val trade = Regex("""(?:商户订单号|交易单号|交易流水号|交易编号|交易号|订单号|流水号)\s*:?\s*([\da-zA-Z_-]{8,64})(?![\da-zA-Z_-])""")
    private val refundTrade = Regex("""(?:退款交易单号|退款订单号|退款单号|退款流水号|退款编号|退款号)\s*:?\s*([\da-zA-Z_-]{8,64})(?![\da-zA-Z_-])""")
    // Do not read just the suffix of a price broken across notification fields.
    private val brokenPrice = Regex("""\d(?:\s+[.,]?\s*|[.,]\s+)\d[\d,. ]{0,14}\s*(?:元|圆|CNY|RMB)""")
    private val nameField = Regex("""(?:商户名称|收款商户|商品说明|交易商户|商家名称|交易对象|付款方|收款方|付款人|收款人|对方户名|商户|商家|对方|收款单位|交易地点)[:为 ]+([^|,;。！!、【】\[\]<>\s]{1,36})""")
    private val nameBefore = Regex("""(?:向|给|在|于)\s*([^\d:|,;¥。!？【】\[\]\s][^:|,;¥。!？【】\[\]\s]{0,26}?)\s*(?:完成支付|完成付款|成功付款|成功支付|快捷支付|付款|支付|消费|转账|汇款|转出|发出红包)""")
    private val nameFrom = Regex("""(?:来自|收到来自|收到|收下了?|领取了?)\s*([^¥\d:|,;。!？【】\s]{1,24}?)\s*(?:的转账|的红包|的付款|转来|转入|付款|支付|发来)""")
    private val qqTitle=Regex("""^(?:QQ钱包|QQ支付|QQ红包|QQ转账|QQ收款助手|财付通)(?:$|[ :·\-]|通知|提醒)""", RegexOption.IGNORE_CASE)
    private val signed=Regex("""(?:变动金额|发生额|交易金额|本次交易|收支金额)\s*[:为]?\s*(?:人民币|RMB|CNY|¥)?\s*([+\-−])\s*(?:人民币|RMB|CNY|¥)?\s*[\d,]+(?:\.\d{1,2})?""")
    private val countSummary=Regex("""(?:共计?|累计|合计|今天|今日|昨日|本月|本周|收到|完成|您有|发生|包含|总计有)\s*(?:[2-9]|[1-9]\d+|[二两三四五六七八九十])\s*笔""")
    private val couponValue=Regex("""(?:到账|收到|领取|获赠|发放|赠送|瓜分|领到|获得|送你|送您).{0,22}(?:红包券|代金券|抵用券|消费券|优惠券|折扣券|现金券|满减券|理财券|积分|金币|金豆|代币|补贴券)""")
    private val paymentConfirmed=Regex("""(?:支付成功|成功支付|付款成功|成功付款|已(?:成功)?(?:付款|支付|扣款|扣费|扣除|缴费|续费|实付)|扣款成功|扣费成功|续费成功|缴费成功|代扣成功|实扣金额|实付金额|已完成(?:支付|付款)|支付已完成|实际支付|已扣车费)""")
    private val receiptConfirmed=Regex("""(?:收款成功|成功收款|收款到账|收钱到账|收钱成功|到账成功|已收款|实收金额|已收钱|货款已到账|款项已到账|已收取)""")
    private val refundConfirmed=Regex("""(?:退款(?:已)?(?:成功|到账|入账|完成)|已(?:原路)?(?:退还|退款|退回|退至)|已退到|已退入|退回至|原路退回|冲正)""")
    private val maskedPrice=Regex("""(?:支付|实付|交易|收入|支出|扣款|到账|退款|消费|转入|转出|收款)(?:金额|成功|人民币|[ :¥])*(?:[*•×]{2,}|已隐藏)""")
    private val toMerchant=Regex("""(?:^|[ :。!]|你|您|已|已经|成功)向\s*[^,|;。!?:¥]{1,28}?(?:支付|付款|转账|转帐|汇款|发(?:了|送)?红包)""")
    private val gotPacket=Regex("""(?:你|您)(?:已|成功)?(?:领(?:取)?(?:了)?|抢到|收到|收下|获得)[^,;。]{0,24}红包""")
    private val sentPacket=Regex("""(?:你|您)(?:已经|已|成功)?(?:(?:给|向)[^,;。:!？¥\d\s]{1,20}?)?发(?:出|送)?了?(?:一个|一份|一笔|个)?(?:普通|拼手气|微信|QQ|支付宝)?红包""")
    private val sentTransfer=Regex("""(?:你|您)(?:已经|已|成功)?(?:转给|转账给|转帐给|转款给|转了\s*(?:¥|人民币|[\d]))""")
    private val bankReceipt=Regex("""(?:收款|收款金额|收钱|收款入账)\s*[:为]?\s*(?:人民币|RMB|CNY|¥)?\s*\d""")
    private val summary=Regex("""(?:本日|本周|本月|本年|本季度|今日|当日|昨日|上月|上周|全年|本年度)(?:已|共|累计|合计|共计|总计|总共|总|共收到|共完成)?(?:支出|支付|消费|收入|收款|花费|开销|已付)""")
    private val refundPrice=Regex("""(?:退款金额|退款到账|已退还|退回|退货|退款|退还|退至)(?:金额|人民币|成功|[ ¥:为])*$""")
    private val paidPrice=Regex("""(?:实付|实际支付|实际付款|实收|实际扣款)(?:金额|人民币|成功|[ ¥:为])*$""")
    private val actions = Regex("""(?:支付成功|成功支付|已支付|已付款|扣款成功|已扣款|付款成功|交易成功|消费成功|已消费|收款成功|交易提醒|动账提醒|资金变动|账户变动|支付凭证|收款到账|成功到账|已入账|红包已领取|发出红包|发出微信红包|已转账|转账成功|退款成功|退款到账|已退还|红包已发送|支付了|付款了|成功付款|实付)""")

    private fun amounts(s: String, refund:Boolean): Long? {
        val choices = mutableListOf<Pair<Int,Long>>()
        for (match in amountPattern.findAll(s)) {
            val context = s.take(match.range.first).takeLast(24)
            val after = s.drop(match.range.last+1).take(6)
            if (excludedAmount.containsMatchIn(context) || after.trim().startsWith("起") || after.trim().startsWith("券") ||
                after.startsWith("优惠券") || after.startsWith("红包券") || after.startsWith("抵扣券")) continue
            val value = cents(match.groupValues.drop(1).first { it.isNotBlank() }.replace(",","")) ?: continue
            val score = when {
                refund && refundPrice.containsMatchIn(context) -> 5
                paidPrice.containsMatchIn(context) -> if(refund)0 else 4
                nearAction.containsMatchIn(context) -> 3
                context.endsWith("金额") || after.has("已到账","到账","已退回") -> 2
                else -> 1
            }
            choices += score to value
        }
        if(choices.isEmpty()) return looseAmount.findAll(s).filterNot { match->
            excludedAmount.containsMatchIn(s.take(match.range.first).takeLast(24)) ||
                (refund && match.value.startsWith("支付金额"))
        }.mapNotNull { cents(it.groupValues[1].replace(",","")) }.distinct().singleOrNull()
        val best = choices.maxOf { it.first }
        if (best==0) return null
        if (best < 4 && choices.map { it.second }.distinct().size > 1) return null
        return choices.filter { it.first == best }.map { it.second }.distinct().singleOrNull()
    }

    private fun merchant(s: String): String {
        val found = listOf(nameField,nameBefore,nameFrom).firstNotNullOfOrNull { it.find(s)?.groupValues?.get(1) } ?: return ""
        val merchant=found.removePrefix("财付通-").removePrefix("微信支付-").removePrefix("支付宝-")
        return merchant.trim(' ', '「','」','(',')','“','”','-').take(36).takeUnless {
            it.has("尾号","卡号","人民币","您的","你已","交易","余额","短信","可用","账户","安全","账单","已成功","您已","微信支付","支付宝","://","http")
                || it in listOf("你","您","TA","对方","他人","微信","我","财付通","财付通支付","财付通支付科技有限公司","银联在线支付","中国银联","云闪付") || Regex("\\d{5,}").containsMatchIn(it)
        }.orEmpty()
    }
    private val earnWords = listOf("工资" to listOf("工资","代发","薪资","薪酬"),"奖金" to listOf("奖金","年终奖","绩效"),
        "副业" to listOf("稿费","劳务","兼职"),"理财" to listOf("结息","利息","分红","理财收益"))
    private val outWords = linkedMapOf(
        "餐饮" to listOf("美团外卖","饿了么","外卖","咖啡","瑞幸","星巴克","蜜雪","奶茶","茶饮","餐厅","餐饮","饭店","快餐","面馆","早餐","午餐","晚餐","麦当劳","肯德基","火锅","烧烤","小吃","食堂","茶百道","面包","霸王茶姬","古茗","喜茶","甜品","汉堡"),
        "交通" to listOf("地铁","公交","滴滴","铁路","12306","单车","高德","停车","出租车","油站","加油","高速","出行","车票","ETC","客运","打车"),
        "住房" to listOf("房租","物业","水费","电费","燃气","租金","电网","供水","供暖"),
        "医疗" to listOf("医院","诊所","药店","药房","挂号","体检","门诊","医疗","药业"),
        "通讯" to listOf("联通","中国移动","中国电信","流量包","话费","宽带"),
        "旅行" to listOf("酒店","宾馆","航空","携程","民宿","旅行","飞猪","度假"),
        "学习" to listOf("书店","读书","图书","学费","培训","教育","课程","文具"),
        "娱乐" to listOf("电影","游戏","影院","音乐","健身","视频会员","爱奇艺","演出","哔哩哔哩","游乐"),
        "宠物" to listOf("宠物","猫粮","狗粮"),
        "日用" to listOf("超市","便利","生鲜","水果","菜场","盒马","朴朴","永辉","山姆","美宜佳","全家","百货","市场"),
        "购物" to listOf("淘宝","京东","天猫","拼多多","快递","商城","服饰","优衣库","购物","商店","杂货","数码","抖音","唯品会","商贸")
    )
    fun classify(kind: Kind, text: String): String {
        if (text.has("红包") && !text.has("红包抵扣","红包立减","红包优惠","红包减免","红包已抵")) return "红包"
        if (kind == Kind.IN) earnWords.firstOrNull { (_,w) -> w.any { text.contains(it) } }?.let { return it.first }
        if (text.has("转账","汇款","汇入","转出","转入","转给","转来","转帐","转了","转款给","汇出","汇往")) return "转账"
        if (kind != Kind.IN) return outWords.entries.firstOrNull { (_,w)-> w.any { text.contains(it,true) } }?.key ?: "其他"
        return "其他"
    }

    fun parse(n: Notice, profile: Profile = Profile()): Entry? {
        if(n.hidden || n.ambiguous) return null
        val policy=bySourceId[n.origin]
        val bank=policy?.isBank==true || n.source==SMS
        val title = n.title.normalized()
        val body = n.body.normalized().let { if(bank) BankReceipts.joinWrappedWords(it) else it }
        val raw = "$title $body".trim()
        if (raw.isBlank() || n.posted <= 0) return null
        if (n.source == WECHAT && !wechatTitle.containsMatchIn(title) &&
            !(title in listOf("微信","服务通知","") && wechatTitle.containsMatchIn(body))) return null
        if(n.source==QQ_PAY && !qqTitle.containsMatchIn(title) &&
            !(title in listOf("QQ","") && qqTitle.containsMatchIn(body)))return null
        val smsBank=if(n.source==SMS)Institutions.smsBank(title,body) ?: return null else null
        if(n.limitSms && n.source==SMS && smsBank!=CMB && smsBank!=BOCOM)return null
        if(raw.has("动态密码","短信码","授权口令","支付口令","短信口令","确认码","安全口令","验证码","动态码",
            "校验码","交易密码","口令码","OTP","支付密码","请勿泄露","请勿告知"))return null
        // Keep names for categorisation and the receipt, never for inferring direction.
        // For example, a shop may have 收入, 工资 or 付款 in its trading name.
        val s=nameField.replace(raw," ")
        if(countSummary.containsMatchIn(s) || couponValue.containsMatchIn(s) || summary.containsMatchIn(s))return null
        if(BankReceipts.isUnsettled(s))return null
        // Structured postings use the body, or a complete title-only receipt.
        // Do not join parts of independent transactions into one amount.
        val posting=if(bank)BankReceipts.posting(body.ifBlank { title }) else null
        val directRefund=posting?.kind==Kind.REFUND || refundConfirmed.containsMatchIn(s)
        if(!directRefund && s.has("未领取","领取你的红包","领取您的红包","领取你发","领取您发",
            "给你发了红包","给您发了红包","向你发了红包","向您发了红包","点击拆开","点击领取",
            "拆红包","待对方收款","快来抢","抢红包","拆开红包"))return null
        if(s.has("仅需","预计实付","预估实付","新客专享","新人专享","下单即","消费报告","收支报告",
            "消费周报","支付总额","今日账单","请核实后","请转给","请您转给","请你转给","将向","正在向","订单待付","可收款","收款上限","最多收款","最多付款","单笔限额","收款额度","收款提醒设置",
            "还需支付","支付后可","支付即可","可享受","待付金额","未扣款","汇总金额","未付款订单","即将扣除",
            "交易已拒绝","等待支付","需付款","尚未扣款","暂未扣款","收款计划"))return null
        if(s.has("口令码","认证码","登录验证","授权码","取款码","核销码","校验口令","安全验证","凭此码","预借现金",
            "待缴费","待扣费","即将扣费","即将续费","即将代扣","预计扣费","预计扣款","将自动","将扣除","还未支付",
            "尚未支付","没有支付","支付未完成","未付款","尚未付款","去支付","去付款","继续支付","重新支付","确认支付",
            "预估支付","预计支付","待完成","待受理","已受理","退款审核","审核通过","退款进度","退款处理中","退款发起",
            "待退款","尚未到账","预计于","预计将","到账时间以","请及时","免息券","红包即将","优惠到账","红包到账提醒",
            "本月累计","累计支出","支出合计","收支汇总","月度账单","账单汇总","结算汇总","收款日报","消费统计","收款总额",
            "交易被拒","交易已撤销","业务办理","贷款发放","还款日","待还金额","还款已","还款到账","已还清","支付有礼",
            "低至","首单","最高立减","红包雨","签到","限量","领红包","红包即将过期","现金红包待","可抵扣","可用券",
            "英镑","澳元","加元","新台币","泰铢","韩元","新加坡元","GBP","CAD","AUD","TWD","KRW","SGD","THB","€","£")) return null
        if (s.has("验证码","动态码","动态口令","校验码","登录码","安全码","交易密码","支付密码","短信密码","OTP",
                "支付失败","未成功","交易失败","扣款失败","退款失败","转账失败","支付不成功","未支付","支付超时","已取消",
                "已撤销","撤销成功","已关闭","已拒绝","交易拒绝","余额不足","即将扣款","待扣款","待付款","待支付","待收款",
                "收款请求","请求付款","待确认收款","待领取","请领取","请查收红包","请收款","待对方确认","等待对方",
                "退款申请","退款中","处理中","审核中","预计到账","预约转账","授权提醒","预授权","交易取消","还款提醒",
                "最低还款","账单日","信用卡还款","还款成功","还款入账","自动还款","贷款还款","本期账单","账单已出",
                "可领","点击领取","满减券","有机会","抽奖","上限","活动期间","最高可","免费领","优惠券到期","红包待领",
                "港币","美元","欧元","日元","外币","USD","HKD","EUR","JPY","到账通知设置")) return null
        if (s.has("失败","拒付","支付请求","请支付","完成支付即可","转账请求","索要","点击收款","点击确认","支付立减","付款码即将","消费满","领取后","待入账","预计返","待到账","将于","可享","限时","领取奖励")) return null
        if(s.has("请向","待你确认","待您确认","消费达标","消费额度","即将到期","待你收款","待您收款","未完成","尚未完成",
            "即可完成","发起收款","发起转账","被领取","收下你","收下您","收下了你","收下了您","支付优惠券","自动扣款提醒",
            "申请退款","退货申请","未到账","未入账","扣款预告","扣款通知设置","扣款计划","预扣款","将扣款","即将支付","待你领取",
            "可获得","可领取","可减","领券","应还款","应还金额","请还款","收款码已开启","领取资格","点击查看账单",
            "中奖","还款金额","消费分期","账单分期","累计消费","累计支付","累计收款","收款汇总"))return null
        if(s.has("收到一张","收到一份","到账一张","已领取一张","领取了","获得了","已到账") &&
            s.has("代金券","优惠券","满减券","现金券","折扣券","红包券","理财券","消费券"))return null
        val order=policy?.isOrder==true
        val directPayment=paymentConfirmed.containsMatchIn(s)
        val directReceipt=receiptConfirmed.containsMatchIn(s) || (bank && bankReceipt.containsMatchIn(s))
        val sent=sentPacket.containsMatchIn(s) || sentTransfer.containsMatchIn(s)
        // An order status, product price, delivery alert or discount is not a receipt.
        if(order && !directPayment && !directReceipt && !directRefund)return null
        if(order && s.has("已发货","已签收","配送中","已送达","待收货","待评价","取件码","买家已付款","卖家已发货","去评价","支付后","评价返现"))return null
        if(policy==null && !sent && !directPayment && !directReceipt && !directRefund &&
            !s.has("转账成功","已转账","转入成功","已转入","入账通知","已入账","收入人民币","支出人民币","消费成功","汇款成功"))return null
        val directed=toMerchant.containsMatchIn(s)
        val gotRed=gotPacket.containsMatchIn(s)
        val sign=if(bank)signed.find(s)?.groupValues?.get(1) else null
        val bankIncome=bank && (sign=="+" || s.has("存入","存现","存款收入","转存入","汇入","转账收入","贷方发生额","收到汇款"))
        val bankPayment=bank && (sign=="-" || sign=="−" ||
            s.has("网上支付","快捷支付","电子支付","银联支付","网联支付","刷卡支付","银行支付",
                "扫码支付","协议支付","代扣","扣缴","支付人民币","支取","取款","取现","消费人民币","借方发生额",
                "微信支付","支付宝支付","财付通支付","跨行汇出","转账汇出","消费金额","刷卡消费","POS消费"))
        val completed = sent || actions.containsMatchIn(s) || directed || gotRed || bankPayment || bankIncome ||
            directReceipt || directPayment || directRefund
        val income = gotRed || s.has("转给了你","转给了您") || bankIncome || directReceipt || s.has("向你付款","向您付款","向你支付","向您支付","转给你","转给您","给你转账","给您转账","向您转账","向你转账","转账给你","转账给您","已收款","收款成功","收款到账","收钱到账","收钱成功","你已收钱","您已收钱","成功收款","已存入","存入人民币","转来","到账","入账","转入","汇入","贷记入账","收入","代发","工资","结息","收到转账","收到付款","收到红包","领取了红包","已收下","获得红包")
        val out = sent || directed || bankPayment || directPayment || s.has("支付了","红包已发送","付款了","成功付款","微信支付凭证","支出","消费","付款","扣款","支付成功","已支付","成功支付","已付","转出","转账成功","转账给","已转账","汇出","汇款","实付","发出红包","发出微信红包","发了红包","发送红包","转给","支付金额","交易金额","扣收","扣划","扣除","借记支出")
        val refund = directRefund || s.has("退款","退回","退货","款项已退","退还","原路返回","冲正")
        val incomingTransfer=!directPayment && s.has("收到","领取了","收下了") && s.has("转账","转帐","红包","汇款","付款","打款")
        if (!bank && !completed && !income && !refund && !incomingTransfer && !s.has("支出","扣款","转出","转账给","发了红包","发送红包","消费人民币","已向","向商家","付款金额")) return null
        if (!bank && !completed && s.has("领取","送你","优惠券") && !s.has("已领取","领取了红包")) return null
        val kind = when {
            posting!=null -> posting.kind
            directRefund || (refund && s.has("到账","已退","退回","冲正","收入","退还至","原路返回","入账")) -> Kind.REFUND
            refund -> return null
            s.has("对方已收款","对方已领取","收款方已收款","领取了你","领取了您") -> return null
            gotRed || directReceipt || bankIncome || incomingTransfer -> Kind.IN
            order && directPayment -> Kind.OUT
            s.has("向你付款","向您付款","向你支付","向您支付","给你转账","给您转账","向您转账","向你转账","已收下","转给你","转给您","转账给你","转账给您","转给了你","转给了您","转来","收钱到账","已收款","收款到账","收款成功","代发","工资","结息","汇入","收入","转入") -> Kind.IN
            out && (!s.has("到账","入账") || s.has("付款成功","消费","支出","转出","扣款","已付款","成功支付")) -> Kind.OUT
            income -> Kind.IN
            else -> return null
        }
        if (kind == Kind.OUT && !bankPayment && !directed && s.has("交易金额") && !s.has("付款","支付成功","成功支付","消费","扣款","支出","转账","转出","已支付","实付")) return null
        val value = if(maskedPrice.containsMatchIn(s) || brokenPrice.containsMatchIn(s))null else amounts(s,kind==Kind.REFUND)
        if(order && value==null)return null
        if (value == null && !completed && !s.has("收入人民币","支出人民币","红包已发送","收款通知","已转出","付款凭证","收入通知","到账通知")) return null
        if (value == null && Regex("""(?:¥\s*0(?:\.0{1,2})?(?![\d.])|(?<![.\d])0(?:\.0{1,2})?元)""").containsMatchIn(s)) return null
        val who = merchant(raw)
        val category=profile.rules["${kind.name}|$who"] ?: classify(kind,raw).let { basic->
            if(basic!="其他" || kind==Kind.IN)basic else {
                val inferred=classify(kind,n.source)
                when {
                    inferred!="其他" -> inferred
                    policy?.group==SourceGroup.TRAVEL -> "交通"
                    policy?.group==SourceGroup.FOOD -> "餐饮"
                    policy?.group==SourceGroup.SHOP -> "购物"
                    else -> basic
                }
            }
        }
        val channel=smsBank ?: Institutions.channel(n.source,raw)
        val event = digest(listOf(n.source,n.key,n.issued,kind.name,value,who,raw).joinToString("|"))
        // Android can repost the same notification with an expanded body. Use its original
        // millisecond timestamp and key, never a rounded time window, as the fallback identity.
        // Equal partial refunds may refer to the same purchase. Prefer the
        // refund number, never the original purchase order number.
        val number=if(kind==Kind.REFUND) refundTrade.find(raw) ?: trade.findAll(raw).firstOrNull {
            !it.value.contains("订单号") && !raw.take(it.range.first).endsWith("原")
        } else trade.find(raw)
        // Some banks reuse both the Android key and notification.when across
        // updates. The bank time only disambiguates this key, never identifies
        // a transaction by itself or merges different callbacks by the minute.
        val reference=if(posting==null)who else "$who|bank-time|${posting.bankTime}"
        val ref = number?.let { digest("${n.source}|${kind.name}|${it.groupValues[1]}") }
            ?: n.postedReference(reference)
        return Entry(at=n.posted,modified=n.posted,kind=kind,amount=value?:0L,category=category,who=who,source=n.source,
            via=channel,event=event,trade=ref,review=if (value==null) "金额缺失或有多个候选" else "")
    }
}
