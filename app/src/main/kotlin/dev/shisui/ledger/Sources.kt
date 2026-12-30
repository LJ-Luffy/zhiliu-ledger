package dev.shisui.ledger

/** Each row is a package accepted at the Android boundary, not a promise of a receipt.
 * The app never needs a list of installed packages, remote code or a rules server. */
enum class SourceGroup(val label:String, val direct:Boolean=false) {
    WALLET("支付",true), BANK("银行",true), CREDIT("信用卡",true), POS("收款",true),
    SHOP("购物"), FOOD("餐饮生鲜"), TRAVEL("出行"), LIFE("生活缴费"), MESSAGES("银行短信",true), CUSTOM("自定义")
}

data class Source(
    val id:String, val name:String, val group:SourceGroup,
    val aliases:String="", val institution:String="", val number:String=""
) {
    val isBank get()=group==SourceGroup.BANK || group==SourceGroup.CREDIT
    val isOrder get()=group in orderGroups
    val old get()=name in originalSources
    val searchTerms by lazy {
        (listOf(name,aliases,number,group.label,id,institution)+bankRoutes[name].orEmpty()).joinToString(" ")
    }
    fun matches(input:String)=input.trim().split(' ').all { word -> searchTerms.contains(word,true) }
    val defaultOn get()=group.direct && name!=QQ_PAY
}

const val SMS_ID="@bank-sms"
internal const val CARD_RAIL="银行卡"
const val QQ_PAY="QQ钱包"
private val originalSources=setOf(WECHAT,ALIPAY,CMB,BOCOM,"掌上生活","买单吧",UNION,SMS)
private val orderGroups=setOf(SourceGroup.SHOP,SourceGroup.FOOD,SourceGroup.TRAVEL,SourceGroup.LIFE)
private fun bank(id:String, name:String, number:String="", aliases:String="")=
    Source(id,name,SourceGroup.BANK,aliases,name,number)
private fun credit(id:String, name:String, parent:String, aliases:String="")=
    Source(id,name,SourceGroup.CREDIT,aliases,parent)

val sources=listOf(
    // 支付
    Source("com.tencent.mm","微信",SourceGroup.WALLET,"微信支付 财付通 wechat wx"),
    Source("com.eg.android.AlipayGphone","支付宝",SourceGroup.WALLET,"alipay zfb"),
    Source("com.unionpay","云闪付",SourceGroup.WALLET,"银联 unionpay ysf"),
    Source("cn.gov.pbc.dcep","数字人民币",SourceGroup.WALLET,"数币 数字钱包 ecny"),
    Source("com.jd.jrapp","京东金融",SourceGroup.WALLET,"京东支付 白条"),
    Source("com.miui.tsmclient","小米智能卡",SourceGroup.WALLET,"小米公交 交通卡 NFC"),
    Source("com.mipay.wallet","小米钱包",SourceGroup.WALLET,"小米支付 MiPay"),
    Source("com.finshell.wallet","OPPO钱包",SourceGroup.WALLET,"欢太钱包 欧加 OPPO Pay 一加 realme"),
    Source("com.huawei.wallet","华为钱包",SourceGroup.WALLET,"华为支付 Huawei Pay"),
    Source("com.hihonor.wallet","荣耀钱包",SourceGroup.WALLET,"荣耀卡包 HONOR Pay"),
    Source("com.vivo.wallet","vivo钱包",SourceGroup.WALLET,"vivo Pay iQOO"),
    Source("com.samsung.android.spay","三星钱包",SourceGroup.WALLET,"三星智付 Samsung Pay Samsung Wallet"),
    Source("com.chinatelecom.bestpayclient","翼支付",SourceGroup.WALLET,"电信"),
    Source("com.cmcc.hebao","移动钱包",SourceGroup.WALLET,"和包 中移支付"),
    Source("com.unicom.wopay","沃钱包",SourceGroup.WALLET,"联通"),
    Source("com.suning.mobile.epa","星图金融",SourceGroup.WALLET,"苏宁支付 苏宁金融"),
    Source("com.tencent.mobileqq","QQ钱包",SourceGroup.WALLET,"QQ 财付通 QQ支付"),
    // 银行
    bank("cmb.pb","招商银行","95555","招行 一卡通 CMB"),
    bank("com.bankcomm.Bankcomm","交通银行","95559","交行 太平洋卡 BOCOM"),
    Source("com.icbc.im","工银融e联",SourceGroup.BANK,"工银信使 融e联 ICBC","工商银行"),
    bank("com.icbc","工商银行","95588","中国工商银行 工行 ICBC"),
    bank("com.android.bankabc","农业银行","95599","中国农业银行 农行 农业银行掌上银行 ABC"),
    bank("com.chinamworld.bocmbci","中国银行","95566","中行 BOC"),
    bank("com.chinamworld.main","建设银行","95533","中国建设银行 建行 CCB"),
    bank("com.yitong.mbank.psbc","邮储银行","95580","中国邮政储蓄银行 邮政储蓄银行 邮政银行 邮储 PSBC"),
    bank("com.pingan.paces.ccms","平安银行","95511","平安口袋银行 PAB"),
    bank("com.ecitic.bank.mobile","中信银行","95558","CITIC"),
    bank("cn.com.spdb.mobilebank.per","浦发银行","95528","上海浦东发展银行 浦发 SPDB"),
    bank("com.cib.cibmb","兴业银行","95561","CIB"),
    bank("cn.com.cmbc.newmbank","民生银行","95568","中国民生银行 CMBC"),
    bank("com.cebbank.mobile.cemb","光大银行","95595","中国光大银行 CEB"),
    bank("com.cgbchina.xpt","广发银行","95508","广发信用卡 CGB"),
    bank("com.hxb.mobile.client","华夏银行","95577","HXB"),
    bank("com.czbank.mbank","浙商银行","95527","CZBank"),
    bank("com.webank.wemoney","微众银行","95384","WeBank"),
    bank("com.mybank.android.phone","网商银行","","浙江网商银行 MYbank"),
    bank("com.bankofbeijing.mobilebanking","北京银行","95526","北京银行手机银行"),
    bank("cn.com.shbank.mper","上海银行","95594","上行"),
    bank("com.gzbank.mbank.externalpk","广州银行"),
    bank("com.csii.tianjin.mobilebank","天津银行","956056"),
    bank("com.nbbank","宁波银行","95574","宁行"),
    bank("cn.com.hzb.mobilebank.per","杭州银行","95398"),
    bank("cn.jsb.china","江苏银行","95319"),
    bank("com.yt.sz.szbank","苏州银行"),
    bank("com.hsbank.mobilebank","徽商银行"),
    bank("com.yitong.cd.mbank.android","成都银行","95507"),
    bank("cn.com.cqb.mobilecqcbank.per","重庆银行","956023"),
    bank("com.iss.qilubank","齐鲁银行"),
    bank("com.qdccb.bank","青岛银行"),
    bank("com.csii.zybk.ui","中原银行","95186"),
    bank("cn.com.csbank","长沙银行"),
    bank("com.hebbank.mob","河北银行"),
    bank("com.csii.xm","厦门银行"),
    bank("cn.com.xib.xibpb.v3","厦门国际银行"),
    bank("com.iss.changanbank","长安银行","","长安bank"),
    bank("com.longj.android.ljbank","龙江银行"),
    bank("com.iss.qishangbank","齐商银行"),
    bank("cn.com.msbank.mbank","蒙商银行"),
    bank("com.huaruibank.android.hulubank","华瑞银行","95173","上海华瑞银行"),
    bank("com.xwbank.ebank","新网银行","95394","四川新网银行"),
    bank("com.suning.mobile.snbank","苏商银行","","江苏苏商银行 苏宁银行"),
    bank("cn.com.bjns.mbank","北京农商银行","","北京农商行"),
    bank("com.magicpoint.mobile.bank","重庆农商行","95389","重庆农村商业银行"),
    bank("com.cdrcbperson.mobilebank","成都农商银行"),
    bank("com.nxy.sc","四川农商银行","","四川农信"),
    bank("com.yitong.mbank","江苏农商行","","江苏农信"),
    bank("com.yitong.zjrc.mfs.android","浙江农商银行","","丰收互联 浙江农信"),
    bank("com.ahrcu.mobilebank","安徽农金","","安徽农信"),
    bank("com.sxnxs.mbank","陕西信合","","陕西农信"),
    bank("com.hnnx.eBank.android","湖南农信","96518","湖南农商银行"),
    bank("cn.com.hbnxmbank.Android","湖北农信"),
    bank("com.crcbbank.superapp","长沙农商银行","","长沙农商"),
    // 信用卡
    credit("com.cmbchina.ccd.pluto.cmbActivity","掌上生活","招商银行","招行信用卡"),
    credit("com.bankcomm.maidanba","买单吧","交通银行","交行信用卡"),
    credit("com.spdbccc.app","浦大喜奔","浦发银行"),
    credit("com.citiccard.mobilebank","动卡空间","中信银行"),
    credit("com.cmbc.cc.mbank","全民生活","民生银行"),
    credit("com.cib.xyk","兴业生活","兴业银行"),
    credit("com.cs_credit_bank","发现精彩","广发银行"),
    credit("com.ebank.creditcard","阳光惠生活","光大银行"),
    credit("com.HuaXiaBank.HuaCard","华彩生活","华夏银行"),
    credit("cn.com.gzbank.mbank","广银信用卡","广州银行"),
    // 收款
    Source("com.wosai.cashbar","收钱吧",SourceGroup.POS),
    Source("com.lakala.shqb","拉卡拉",SourceGroup.POS),
    // 购物
    Source("com.taobao.taobao","淘宝",SourceGroup.SHOP,"手机淘宝"),
    Source("com.jingdong.app.mall","京东",SourceGroup.SHOP,"京东商城 JD"),
    Source("com.xunmeng.pinduoduo","拼多多",SourceGroup.SHOP,"PDD"),
    Source("com.tmall.wireless","天猫",SourceGroup.SHOP),
    Source("com.taobao.idlefish","闲鱼",SourceGroup.SHOP),
    Source("com.suning.mobile.ebuy","苏宁易购",SourceGroup.SHOP),
    Source("com.achievo.vipshop","唯品会",SourceGroup.SHOP),
    Source("com.shizhuang.duapp","得物",SourceGroup.SHOP),
    Source("com.alibaba.wireless","阿里巴巴",SourceGroup.SHOP,"1688"),
    Source("com.taobao.litetao","淘宝特价版",SourceGroup.SHOP,"淘特"),
    Source("com.dangdang.buy2","当当",SourceGroup.SHOP),
    Source("com.ss.android.ugc.aweme","抖音",SourceGroup.SHOP,"抖音支付 抖音商城"),
    Source("com.smile.gifmaker","快手",SourceGroup.SHOP,"快手小店"),
    Source("com.xingin.xhs","小红书",SourceGroup.SHOP),
    Source("com.xiaomi.shop","小米商城",SourceGroup.SHOP),
    Source("com.xiaomi.youpin","小米有品",SourceGroup.SHOP),
    Source("com.oppo.store","OPPO商城",SourceGroup.SHOP,"一加商城"),
    Source("com.gome.eshopnew","国美",SourceGroup.SHOP),
    // 餐饮生鲜
    Source("com.sankuai.meituan","美团",SourceGroup.FOOD,"美团支付"),
    Source("com.sankuai.meituan.takeoutnew","美团外卖",SourceGroup.FOOD),
    Source("me.ele","淘宝闪购",SourceGroup.FOOD,"饿了么"),
    Source("com.dianping.v1","大众点评",SourceGroup.FOOD),
    Source("com.wudaokou.hippo","盒马",SourceGroup.FOOD,"盒马鲜生"),
    Source("com.yaya.zone","叮咚买菜",SourceGroup.FOOD),
    Source("com.meituan.retail.v.android","小象超市",SourceGroup.FOOD,"美团买菜"),
    Source("com.pupumall.customer","朴朴超市",SourceGroup.FOOD),
    Source("cn.yonghui.hyd","永辉线上超市",SourceGroup.FOOD,"永辉生活"),
    Source("cn.samsclub.app","山姆会员商店",SourceGroup.FOOD),
    Source("com.crv.wanjia","华润万家",SourceGroup.FOOD),
    Source("com.jingdong.pdj","京东到家",SourceGroup.FOOD),
    Source("com.mcdonalds.gma.cn","麦当劳",SourceGroup.FOOD),
    Source("com.yek.android.kfc.activitys","肯德基",SourceGroup.FOOD,"KFC"),
    Source("com.lucky.luckyclient","瑞幸咖啡",SourceGroup.FOOD),
    Source("com.starbucks.cn","星巴克",SourceGroup.FOOD),
    // 出行
    Source("com.sdu.didi.psnger","滴滴出行",SourceGroup.TRAVEL,"滴滴打车"),
    Source("com.autonavi.minimap","高德地图",SourceGroup.TRAVEL,"高德打车"),
    Source("com.baidu.BaiduMap","百度地图",SourceGroup.TRAVEL),
    Source("com.tencent.map","腾讯地图",SourceGroup.TRAVEL),
    Source("com.jingyao.easybike","哈啰",SourceGroup.TRAVEL,"哈啰出行"),
    Source("com.t3go.passenger","T3出行",SourceGroup.TRAVEL),
    Source("cn.caocaokeji.user","曹操出行",SourceGroup.TRAVEL),
    Source("com.huaxiaozhu.rider","花小猪打车",SourceGroup.TRAVEL),
    Source("com.ichinait.gbpassenger","首汽约车",SourceGroup.TRAVEL),
    Source("com.meituan.qcs.c.android","美团打车",SourceGroup.TRAVEL),
    Source("com.didapinche.booking","嘀嗒出行",SourceGroup.TRAVEL),
    Source("com.ttyongche.ttpinecone","松果出行",SourceGroup.TRAVEL),
    Source("com.MobileTicket","铁路12306",SourceGroup.TRAVEL,"火车票"),
    Source("ctrip.android.view","携程旅行",SourceGroup.TRAVEL),
    Source("com.taobao.trip","飞猪旅行",SourceGroup.TRAVEL),
    Source("com.Qunar","去哪儿旅行",SourceGroup.TRAVEL),
    Source("com.tongcheng.android","同程旅行",SourceGroup.TRAVEL),
    Source("com.yipiao","智行火车票",SourceGroup.TRAVEL),
    Source("cn.com.bmac.nfc","北京一卡通",SourceGroup.TRAVEL),
    Source("com.gzyct.yctwallet","羊城通",SourceGroup.TRAVEL),
    Source("com.szt.pay","深圳通",SourceGroup.TRAVEL),
    Source("cn.shmaas.maas","随申行",SourceGroup.TRAVEL),
    Source("com.bwton.szfreego","苏e行",SourceGroup.TRAVEL),
    // 生活缴费
    Source("com.greenpoint.android.mc10086.activity","中国移动",SourceGroup.LIFE,"10086"),
    Source("com.sinovatech.unicom.ui","中国联通",SourceGroup.LIFE,"10010"),
    Source("com.ct.client","中国电信",SourceGroup.LIFE,"10000"),
    Source("com.sgcc.wsgw.cn","网上国网",SourceGroup.LIFE,"国家电网"),
    Source("com.csg.palmhall","南网在线",SourceGroup.LIFE,"南方电网"),
    Source("com.ccb.longjiLife","建行生活",SourceGroup.LIFE),
    Source("com.icbc.elife","工银e生活",SourceGroup.LIFE),
    Source("com.sf.activity","顺丰速运",SourceGroup.LIFE),
    Source("com.cainiao.wireless","菜鸟",SourceGroup.LIFE,"菜鸟裹裹"),
    Source("cn.damai","大麦",SourceGroup.LIFE,"大麦网"),
    Source("com.sankuai.movie","猫眼",SourceGroup.LIFE,"猫眼电影"),
    Source(SMS_ID,SMS,SourceGroup.MESSAGES,"短信 信息 动账提醒")
)
val bySourceId=sources.associateBy { it.id }
val bySourceName=sources.associateBy { it.name }
val builtInSources=sources.filter { it.id!=SMS_ID }.associate { it.id to it.name }
internal val walletSources=sources.filter { it.group==SourceGroup.WALLET }.mapTo(hashSetOf()) { it.name }
internal val bankSources=sources.filter { it.isBank || it.id==SMS_ID }.mapTo(hashSetOf()) { it.name }
internal val orderSources=sources.filter { it.isOrder }.mapTo(hashSetOf()) { it.name }
internal val merchantSources=sources.filter { it.group==SourceGroup.POS }.mapTo(hashSetOf()) { it.name }
internal fun bankName(label:String)=bySourceName[label]?.institution?.ifBlank { null }
internal val smsPackages=setOf("com.android.mms","com.android.messaging","com.google.android.apps.messaging","com.coloros.mms",
    "com.miui.mms","com.samsung.android.messaging","com.hihonor.mms","com.huawei.mms",
    "com.oplus.mms","com.vivo.mms","com.oneplus.mms")
internal fun sourceId(pkg:String,defaultSms:String?) =
    if(pkg in smsPackages || pkg==defaultSms) SMS_ID else pkg

/**
 * Keep the original seven apps, SMS switch, custom package IDs and opt-outs on upgrade.
 * Existing users opt into the larger catalogue. New users can review it before granting access.
 */
internal fun startingSources(legacy:Boolean,disabled:Set<String>,custom:Map<String,String>):Set<String> =
    sources.filter { (if(legacy)it.old else it.defaultOn) && it.name !in disabled }
        .mapTo(linkedSetOf()) { it.id } + custom.keys

internal fun sourceRows(custom:Map<String,String>):List<Source> {
    if(custom.isEmpty())return sources
    return sources.filterNot { it.id in custom } + custom.map { (id,label)->
        Source(id,label,SourceGroup.CUSTOM,bySourceId[id]?.searchTerms.orEmpty())
    }
}

// Exact alternate senders from bank service notices, including operator-specific
// numbers. See docs/1.2/通知来源.md for sources. Do not infer a bank from the
// last five digits of a long number, or treat an SMS sender as authentication.
internal val bankRoutes=mapOf(
        "农业银行" to listOf("1069095599","10690955998"),
        "建设银行" to listOf("106980095533"),
        "交通银行" to listOf("106980095559"),
        "兴业银行" to listOf("106980095561","106550595561","1065795561","106590595561"),
        "广发银行" to listOf("106980095508"),
        "中国银行" to listOf("106980095566"),
        "浦发银行" to listOf("106980095528","106905695528","1069402595528","1069270395528","106913595528","106934095528","1069116095528","1069039095528"),
        "天津银行" to listOf("106980956056","1069015956056","10690007956056","1069100956056"),
        "成都银行" to listOf("1069028995507")
)

internal object Institutions {
    private val banks=sources.filter { it.group==SourceGroup.BANK }
    private val numbers=buildMap {
        for(bank in banks) {
            if(bank.number.isNotEmpty())put(bank.number,bank.institution)
            for(number in bankRoutes[bank.name].orEmpty())put(number,bank.institution)
        }
    }
    private val aliases=buildMap {
        for(bank in banks) {
            put(bank.name, bank.institution)
            bank.aliases.split(' ').filter { it.length>=2 && it.all { ch->ch in '一'..'龥' } &&
                it !in listOf("一卡通","太平洋卡","上行") }.forEach { put(it,bank.institution) }
        }
        sources.filter { it.group==SourceGroup.CREDIT }.forEach { put(it.name,it.institution) }
    }
    internal fun bankForLabel(label:String):String?=aliases[label]
    private val bankMentions=Regex(aliases.keys.filterNot { it in listOf("掌上生活","全民生活","发现精彩","华彩生活","兴业生活") }
        .sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) })
    private val walletMentions=linkedMapOf(
        "微信" to WECHAT, "财付通" to WECHAT, "支付宝" to ALIPAY, UNION to UNION,
        "京东支付" to "京东金融","京东金融" to "京东金融","翼支付" to "翼支付","数字人民币" to "数字人民币",
        "和包支付" to "移动钱包","沃钱包" to "沃钱包","小米支付" to "小米钱包","QQ钱包" to QQ_PAY,
        "OPPO钱包" to "OPPO钱包","欢太钱包" to "OPPO钱包","华为支付" to "华为钱包","华为钱包" to "华为钱包",
        "荣耀钱包" to "荣耀钱包","vivo钱包" to "vivo钱包","三星钱包" to "三星钱包","三星智付" to "三星钱包"
    )
    private val header=Regex("""^[【\[]([^】\]]{2,16})[】\]]""")
    private val footer=Regex("""[【\[]([^】\]]{2,16})[】\]][。.!]?$""")
    private val smsNumber=Regex("""^(?:\+?86[- ]?)?((?:\(\d{2,4}\)[ -]?)?\d(?:[ -]?\d){2,15})$""")
    private val separators=Regex("""[() \-]""")
    private fun formattedNumber(sender:String):String? =
        smsNumber.matchEntire(sender)?.groupValues?.get(1)?.replace(separators,"")

    // Some dialling plans render 106… as (106) xxx-xxxx, or drop the leading
    // 1 as a country code. The latter is ambiguous. Accept it only if the rest
    // is an entire known route AND an independent bank signature agrees.
    private fun missingPrefix(sender:String,bank:String?):String? {
        if(bank==null || '+' in sender || sender.startsWith("86"))return null
        val local=formattedNumber(sender) ?: return null
        return bank.takeIf { local.startsWith("06") && "1$local" in bankRoutes[bank].orEmpty() }
    }
    private val labelled=Regex("""^([^() ]{2,18})\s*\(([^() ]{2,18})\)$""")
    private val genericTitles=setOf("","短信","信息","消息","Messages","短信通知","新信息","新短信")
    private fun bySender(sender:String):String? {
        val name=sender.removeSuffix("短信通知").removeSuffix("信用卡中心").removeSuffix("信用卡")
        return aliases[sender] ?: aliases[name] ?: numbers[formattedNumber(sender)]
    }
    fun smsBank(title:String,body:String):String? {
        val marked=body.replace('〖','【').replace('〗','】')
        val signed=header.find(marked)?.groupValues?.get(1)?.let(::bySender)
        // A suffix alone can be pasted into an ordinary message. It must not
        // turn an unknown sender into a bank.
        val footerMark=footer.find(marked) ?: if(']' in marked || '】' in marked)
            footer.find(ReceiptTemplates.withoutAdvisory("",marked)) else null
        val suffix=footerMark?.groupValues?.get(1)?.let(::bySender)
        if(suffix!=null && signed!=null && suffix!=signed)return null
        if(title in genericTitles) return signed
        val direct=bySender(title) ?: missingPrefix(title,signed ?: suffix) ?: labelled.matchEntire(title)?.let {
            val first=bySender(it.groupValues[1])
            first?.takeIf { bank->bySender(it.groupValues[2])==bank }
        } ?: return null
        return direct.takeIf { (signed==null || signed==it) && (suffix==null || suffix==it) }
    }

    private val funding=Regex("""(?:付款方式|支付方式|扣款账户|付款账户|付款银行|支付卡)[:为 ]*([^,。;!]{2,38})""")
    private val recipient=Regex("""(?:你|您)(?:已|成功)?向[^,。;!]{1,68}(?:转账|转帐|汇款|付款|支付)""")
    fun channel(source:String,content:String):String {
        if(source !in bankSources) {
            // A recipient's bank is not the payer's funding account.
            val payment=funding.find(content)?.groupValues?.get(1) ?: recipient.replace(content," ")
            val bank=bankMentions.findAll(payment).mapNotNull { aliases[it.value] }.distinct().take(2).toList()
            if(bank.size==1)return bank.first()
            if(bank.size>1)return ""
        }
        if(source in walletSources)return ""
        return walletChannel(content)
    }
    fun walletChannel(content:String)=walletMentions.asSequence()
        .filter { (word,_)->word in content }.map { it.value }
        .distinct().take(2).singleOrNull().orEmpty()
}
