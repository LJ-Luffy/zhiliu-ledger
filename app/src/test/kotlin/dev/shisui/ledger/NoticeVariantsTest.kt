package dev.shisui.ledger
import org.junit.Assert.*
import org.junit.Test

/** Synthetic variations. Never require the phone owner's notification history. */
class NoticeVariantsTest {
    private fun parsed(source:String,title:String,body:String)=PaymentParser.parse(Notice(source,title,body,1798235485890L))
    @Test fun walletsAndBankWording() {
        fun check(source:String,title:String,body:String,fen:Long,kind:Kind=Kind.OUT,who:String?=null) {
            val e=parsed(source,title,body)
            assertNotNull(body,e)
            assertEquals(body,fen,e!!.amount)
            assertEquals(body,kind,e.kind)
            if(who!=null)assertEquals(body,who,e.who)
            assertTrue(body,e.posted)
        }
        check(WECHAT,"微信支付","你向秋水书店付款36.80元",3680,who="秋水书店")
        check(WECHAT,"微信支付","你向张三转账20.00元",2000,who="张三")
        check(WECHAT,"微信支付","已向白沙食堂支付￥16.30",1630,who="白沙食堂")
        check(WECHAT,"微信支付","你支付了￥29.50，商户名称：风铃咖啡",2950,who="风铃咖啡")
        check(WECHAT,"微信支付","微信支付凭证：支付金额 ￥12.30",1230)
        check(WECHAT,"微信支付","你已向小陈转账人民币 52.00元",5200)
        check(WECHAT,"微信支付","你已收下小陈的转账 6.66元",666,Kind.IN)
        check(WECHAT,"微信红包","你领取了小周的红包 5.88元",588,Kind.IN)
        check(WECHAT,"微信支付","红包已发送，红包金额 18.88元",1888)
        check(WECHAT,"微信支付","已退还你的转账 20.00元",2000,Kind.REFUND)
        check(ALIPAY,"支付宝","你有一笔支出，￥3.80，来自余额",380)
        check(ALIPAY,"支付宝","支付宝收钱到账 150.00元",15000,Kind.IN)
        check(ALIPAY,"支付宝","你有一笔支出，实际付款 18.20元，原价32元",1820)
        check(ALIPAY,"支付宝","退款到账￥9.82，原实付金额98.20元",982,Kind.REFUND)
        check(ALIPAY,"付款成功","已向七里茶楼成功付款 12.05 元，红包抵扣2.50元",1205,who="七里茶楼")
        check(CMB,"一卡通动账通知","一卡通尾号1234于06月07日10:05网上支付人民币25.00元，余额人民币986.26元",2500)
        check(CMB,"招商银行","您尾号6250的账户银联快捷支付人民币102.13元，可用余额256.50元。",10213)
        check(CMB,"动账提醒","您账户于12月2日支取人民币500.00元，余额为102.23元",50000)
        check(CMB,"账户变动","您尾号1234的卡转账支出1,000.00元，可用余额人民币8,498.52元",100000)
        check(BOCOM,"交通银行","太平洋卡尾号4567电子支付26.01元，余额7,520.33元",2601)
        check(BOCOM,"动账提醒","您尾号1234的交行借记卡收到代发工资10,585.05元，余额30,100元",1058505,Kind.IN)
        check(SMS,"95559","尾号1234借记卡网上支付人民币 1.05元，余额500元。",105)
        check(UNION,"交易通知","您已支付人民币 260元，商户名称：市民服务中心",26000)
    }
    @Test fun ignorePromptsAndFailedTransfers() {
        listOf(
            Triple(WECHAT,"微信支付","请向小红付款￥19.00"),
            Triple(WECHAT,"微信支付","有人向你转账200元，点击确认收款"),
            Triple(WECHAT,"微信支付","向朋友转账100元，可领取优惠券"),
            Triple(WECHAT,"微信支付","你发出的红包被领取了 8.00元"),
            Triple(WECHAT,"微信转账","小明已收下你转账的20.00元"),
            Triple(WECHAT,"微信支付","你领取了2元支付优惠券"),
            Triple(ALIPAY,"转账提醒","小张向你转账100元，待你确认收款"),
            Triple(ALIPAY,"支付提醒","还差￥18.88即可完成支付"),
            Triple(ALIPAY,"消息","收到一张满30元减5元的优惠券"),
            Triple(CMB,"账户变动","您的账户消费额度为 1,000.00 元"),
            Triple(CMB,"招商银行","消费达标 100元领5元红包"),
            Triple(BOCOM,"交通银行","您有一笔即将到期的消费分期，还款金额 199.00元"),
            Triple(SMS,"13995555118","消费人民币100元"),
            Triple(SMS,"非招商银行客服","你已支付19.99元"),
            Triple(CMB,"账户通知","消费金额10.123元，余额2234元")
        ).forEach{(src,title,body)->assertFalse(body,parsed(src,title,body)?.posted==true)}
    }
}
