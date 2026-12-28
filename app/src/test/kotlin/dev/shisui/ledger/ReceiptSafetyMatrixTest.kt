package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

/** Combinatorial safety checks, not samples from providers. */
class ReceiptSafetyMatrixTest {
    private val prices=listOf(
        "23.51元","23.51人民币","¥23.51","人民币23.51元","人民币23.51","２３．５１元",
        "CNY 23.51","23.51 RMB"
    )
    private val tails=listOf(
        "","，余额2,370.00元","，余额-62.32元","，可用额度为人民币38.05元","，手续费1.06元",
        "，原交易金额92.30元","，实际余额(人民币)955.65元","，手续费人民币0.12元，当前余额0.00元",
        "，交易后可用余额为-100.16元","，可用信用额度CNY 1,020.76元"
    )
    private val prefixes=listOf(
        "请勿告知他人验证码000000，","转发给朋友：","模拟通知：","示例：","这是一条例子，","假如","如果","如您未",
        "交易记录查询：","拦截提示，","付款码动态码：","演示：","批量汇总：","以下为历史账单："
    )
    private val states=listOf(
        "，支付失败","，支付已取消","，交易被拒绝","，交易已撤回","，交易已撤销","，已冲正","，已作废","，状态：未完成",
        "，未成功","，系统处理中","，短信验证码：000000","，刷脸认证后生效","，等待确认","，对方尚未收款",
        "，本次交易未扣费","，该笔交易未入账","，收到退款申请","，交易已关闭","，请勿向任何人透露","，为演示数据",
        "，仅供参考，非实际交易","，非真实交易","，请在银行确认","，暂未支付","，需要您确认","，实际到账以银行为准",
        "，扣费已取消","，商家尚未收款","，即将到账","，已失效","，如非本人操作请忽略此支付请求"
    )
    private val sideAmounts=listOf(
        "账户余额为-100.16元","可用余额216.12元","余额-190.00元","尾号0000的账户余额为人民币70.14元",
        "账户余额CNY-63.27","可用额度(￥)65.63元","手续费0.12元","交易后余额￥98.35",
        "累计金额32.61元","优惠前56.25元","手续费(人民币)0.28元","余额合计126.84元",
        "剩余额度:882.61元","本次优惠1.38元","欠款192.20元","原订单金额36.78元","原支付金额9.81元",
        "原商品价格99元","本月账单金额16.40元","应还款32.10元","原付款金额:12.34元","已减免25元",
        "到账后余额18.76元","可用信用额度为人民币543.21元","优惠券面额7元"
    )
    private val offers=listOf(
        "可获赠","便可领取","再得","有机会得","即可获得","送您","领","立享","参与活动","加送","可得","即得",
        "即可享受","即可参与","免费送","赚积分","就送","免费领","即享","可免费领取","后领","享受最高","得",
        "可抽取","后赠送"
    )
    private val waiting=listOf(
        "退款原路退回中","退款已提交","退款已发起","退款申请已完成","退款已受理","退款已审核","退款将于下周到账",
        "退款等待到账","退款已完成，预计两个工作日退回","退款审核通过","退款已处理，等待银行入账","退款正在原路退回",
        "退款即将到账","您的退款可在3个工作日内到账","您的退款3-5个工作日后到账","您的退款还有2日到账","已申请退回",
        "预计今天退还","原路退还中","收到退款申请","商家已同意退款","收到一笔退款请求","冲正申请","冲正处理中",
        "冲正失败","退款授权成功","退款没到账","已发出退款，待银行入账","退款已发出，将退回","可退金额","请求退款",
        "退款是否成功","退款到账设置","查询退款是否已到账","查询退款进度"
    )
    private val invalidPrices=listOf(
        "23.509元","23 50元","23. 50元","２１．９９９元","¥23.555","人民币23.578元",
        "1,23.56元","7.2.3元","1234567890.25元","0元","￥***元","**.**元",
        "¥23. 50","人民币230.5 1","￥9,08.20","23.59万美元","人民币9.21万元","人民币5万",
        "¥ 3.4万","20.38港元","加币29.05元","123新加坡元","₹46.66元","15.87USD",
        "¥100.00日圆","1.2e4元","¥3.2e4元","¥22.6%","¥9.70美元","人民币21.36分",
        "¥0.00元","¥36.00/次","***.23元"
    )

    @Test fun checkCnyAndGuardAgainstFalseReceiptsAcrossChannels() {
        val apps=listOf(CMB to "动账通知","农业银行" to "农业银行",BOCOM to "交通银行",
            WECHAT to "微信支付",ALIPAY to "支付宝",UNION to "交易提醒",SMS to "95588","淘宝" to "交易提醒")
        val actions=mapOf("已支付" to Kind.OUT,"收款成功" to Kind.IN,"退款成功" to Kind.REFUND)
        var count=0
        for((source,title) in apps) {
            fun parse(body:String):Entry? {
                count++
                return PaymentParser.parse(Notice(source,title,body,1_798_000_000_000L))
            }
            fun reject(body:String)=assertNull("$source $body",parse(body))
            fun noPosting(body:String)=assertFalse("$source $body",parse(body)?.posted==true)
            for((verb,kind) in actions) {
                for(tail in tails)for(price in prices) {
                    val body=verb+price+tail
                    val row=parse(body)
                    assertEquals("$source $body",kind,row?.kind)
                    assertEquals("$source $body",2351L,row!!.amount)
                    assertTrue("$source $body",row.posted)
                }
                for(prefix in prefixes)reject(prefix+verb+"37.62元")
                for(state in states)reject(verb+"14.37元"+state)
                for(price in invalidPrices)noPosting(verb+price+"，余额-384.50元")
                for(label in sideAmounts)noPosting(verb+"，"+label)
                for(reward in offers)reject(verb+reward+"8.88元红包")
            }
            for(pending in waiting)reject(pending+"，金额36.78元")
        }
        assertEquals(5272,count)
    }
}
