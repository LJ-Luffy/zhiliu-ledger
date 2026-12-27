package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class ParserTest {
    private fun parse(src: String, title: String, body: String) = PaymentParser.parse(Notice(src,title,body,1750030444000))
    @Test fun examples() {
        fun check(src: String,title: String,text: String,kind: Kind,cents: Long,cat: String?=null,shop: String?=null) {
            val entry = parse(src,title,text)
            assertNotNull(text,entry)
            assertEquals(text,kind,entry!!.kind)
            assertEquals(text,cents,entry.amount)
            assertEquals(text,cat ?: entry.category,entry.category)
            assertEquals(text,shop ?: entry.who,entry.who)
            assertEquals(text,"",entry.review)
            entry.checkValid()
        }
        check(WECHAT,"微信支付","微信支付凭证 向星巴克付款 ¥25.80",Kind.OUT,2580,"餐饮","星巴克")
        check(WECHAT,"微信支付","支付成功￥0.01，收款方：春风超市",Kind.OUT,1,"日用","春风超市")
        check(WECHAT,"微信","微信支付：付款成功，金额：3.00元",Kind.OUT,300)
        check(WECHAT,"微信收款助手","小王向你付款18.88元",Kind.IN,1888)
        check(WECHAT,"微信支付","你已转账给小王0.01元",Kind.OUT,1,"转账")
        check(WECHAT,"微信支付","收到小陈的转账￥66.66",Kind.IN,6666,"转账","小陈")
        check(WECHAT,"微信支付","你已发出红包 8.88元",Kind.OUT,888,"红包")
        check(WECHAT,"微信支付","你已收到红包 8.88元",Kind.IN,888,"红包")
        check(ALIPAY,"支付宝","你有一笔12.50元的支出",Kind.OUT,1250)
        check(ALIPAY,"支付宝","你有一笔1,256.35元的收入",Kind.IN,125635)
        check(ALIPAY,"支付宝","付款成功，实付 16.00 元，优惠 3.00 元",Kind.OUT,1600)
        check(ALIPAY,"转账成功","转账金额 200元，手续费 0.5元",Kind.OUT,20000,"转账")
        check(ALIPAY,"支付宝","收到来自小林的转账 2.33元",Kind.IN,233,"转账","小林")
        check(ALIPAY,"收款到账通知","支付宝成功收款 58 元",Kind.IN,5800)
        check(ALIPAY,"付款成功","支付金额：32.50",Kind.OUT,3250)
        check(ALIPAY,"退款到账","原支付金额 128.99元，退款金额 32.12元，已原路退回",Kind.REFUND,3212)
        check(ALIPAY,"支付成功","你已向蓝天面馆成功支付 18.00元",Kind.OUT,1800,"餐饮")
        check(CMB,"招商银行","您尾号1234的账户在12月15日12:05消费人民币25.50元，余额为3,210.88元",Kind.OUT,2550)
        check(CMB,"账户变动通知","账户余额5,123.10元，支出人民币100元",Kind.OUT,10000)
        check(CMB,"动账提醒","您尾号9876的卡代发工资收入人民币12,300.20元，余额13,456元",Kind.IN,1230020,"工资")
        check(CMB,"招商银行","您的账户转入3000.00元，余额3521.09元",Kind.IN,300000,"转账")
        check(CMB,"招商银行","账户支出人民币5.00，余额人民币100.00",Kind.OUT,500)
        check("掌上生活","信用卡交易提醒","消费金额 269.60元，可用额度2100.00元",Kind.OUT,26960)
        check(BOCOM,"交通银行","您的尾号7777账户在地铁消费人民币3.00元，可用余额1860.00元",Kind.OUT,300,"交通","地铁")
        check(BOCOM,"交易提醒","借记卡账户转出人民币 900元",Kind.OUT,90000,"转账")
        check(BOCOM,"账户提醒","入账金额：人民币 800.00元，余额1,600元",Kind.IN,80000)
        check("买单吧","信用卡消费提醒","交易金额：CNY 82.30，商户：秋日咖啡",Kind.OUT,8230,"餐饮","秋日咖啡")
        check(SMS,"95555","您尾号3232招行一卡通06月15日15:20消费人民币25.00元。",Kind.OUT,2500)
        check(SMS,"短信","【交通银行】您尾号6270的卡转入500.00元，可用余额人民币523.00元",Kind.IN,50000)
        check(UNION,"交易提醒","消费成功 金额：¥ 12.68  商户：便利店",Kind.OUT,1268,"日用","便利店")
    }
    @Test fun noFalseTransactions() {
        listOf(
            Triple(WECHAT,"同事群","今天我支付成功 199.00元"),
            Triple(WECHAT,"微信","小林：转账成功 10.00元"),
            Triple(WECHAT,"微信支付","给你发了红包，待领取 8元"),
            Triple(WECHAT,"微信支付","对方已收款，领取了你的转账20元"),
            Triple(ALIPAY,"支付宝","退款申请已提交，2.00元将于3天后到账"),
            Triple(ALIPAY,"支付宝","付款成功，金额0.00元"),
            Triple(ALIPAY,"会员消息","消费满30元送红包"),
            Triple(ALIPAY,"支付宝","限时领取10元红包，消费即享"),
            Triple(CMB,"招商银行","本次消费金额199.00元，验证码123456，请勿告知他人"),
            Triple(CMB,"招商银行","您本次消费支出人民币500元，因余额不足扣款失败"),
            Triple(CMB,"招商银行","账户余额200.00元，可用额度5000元"),
            Triple(CMB,"招商银行","信用卡还款成功 100元"),
            Triple(CMB,"招商银行","尾号6465的信用卡消费美元90.00元"),
            Triple(BOCOM,"交通银行","本期账单应还888元，最低还款88.8元"),
            Triple(BOCOM,"交易提醒","借记卡消费失败 200元"),
            Triple(SMS,"陌生号码","尾号1234消费人民币120元"),
            Triple(SMS,"银行","本月消费500元，账单已出")
        ).forEach { (s,t,b) -> assertNull(b,parse(s,t,b)) }
    }
    @Test fun missingAmountsNeedAttention() {
        listOf("支付成功，余额1250.00元","付款成功，请打开应用查看详情","支付成功 21元 32元").forEach {
            val entry = parse(WECHAT,"微信支付",it)
            assertTrue(it,entry != null && !entry.posted && entry.amount==0L)
        }
    }
    @Test fun learnedCategory() {
        val n=Notice(ALIPAY,"支付成功","实付20元 商家：海岸",1230000)
        val e=PaymentParser.parse(n,Profile(rules=mapOf("OUT|海岸" to "娱乐")))!!
        assertEquals("娱乐",e.category)
    }
}
