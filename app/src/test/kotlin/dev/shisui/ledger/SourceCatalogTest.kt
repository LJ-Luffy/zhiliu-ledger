package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class SourceCatalogTest {
    @Test fun catalogueIsDistinctAndSearchable() {
        assertEquals(152,builtInSources.size)
        assertEquals(153,sources.size)
        assertEquals(sources.size,bySourceId.size)
        assertEquals(sources.size,bySourceName.size)
        assertEquals(55,sources.count { it.group==SourceGroup.BANK })
        assertEquals(10,sources.count { it.group==SourceGroup.CREDIT })
        sources.forEach {
            assertTrue(it.name,it.id==SMS_ID || it.id.matches(Regex("""[a-zA-Z]\w*(\.\w+)+""")))
            assertTrue(it.name,it.name.isNotBlank() && it.name.length<=12)
            assertTrue(it.name,it.matches(it.name))
            assertTrue(it.name,it.matches(it.id))
            if(it.isBank)assertEquals(it.name,SourceGroup.BANK,bySourceName[it.institution]?.group)
        }
        for(term in listOf("工行","ICBC","icbc","工商银行","中国工商银行","95588","com.icbc")) {
            assertTrue(term,bySourceId.getValue("com.icbc").matches(term))
        }
        assertEquals("美团外卖",builtInSources["com.sankuai.meituan.takeoutnew"])
        assertEquals("数字人民币",builtInSources["cn.gov.pbc.dcep"])
        assertFalse(builtInSources.contains("com.tencent.mm.clone"))
    }

    @Test fun migrationHonoursUnknownAndDisabledApps() {
        val old=setOf("com.tencent.mm","com.eg.android.AlipayGphone","com.unionpay","cmb.pb","com.bankcomm.Bankcomm",
            "com.bankcomm.maidanba","com.cmbchina.ccd.pluto.cmbActivity",SMS_ID)
        assertEquals(old,startingSources(true,emptySet(),emptyMap()))
        val custom=mapOf("com.icbc" to "工资卡","example.payment" to "家用")
        val chosen=startingSources(true,setOf(CMB,"买单吧",SMS),custom)
        assertEquals((old-setOf("cmb.pb","com.bankcomm.maidanba",SMS_ID))+custom.keys,chosen)
        assertEquals("工资卡",sourceRows(custom).single { it.id=="com.icbc" }.name)
        assertEquals(154,sourceRows(custom).size)
        assertTrue(startingSources(true,old.mapTo(hashSetOf()){bySourceId.getValue(it).name},emptyMap()).isEmpty())
        val fresh=startingSources(false,emptySet(),emptyMap())
        assertEquals(84,fresh.size)
        assertTrue(fresh.containsAll(old))
        assertTrue(fresh.containsAll(listOf("com.finshell.wallet","com.huawei.wallet","com.hihonor.wallet",
            "com.vivo.wallet","com.samsung.android.spay","com.mipay.wallet")))
        assertFalse("com.tencent.mobileqq" in fresh)
        assertTrue(fresh.none { bySourceId.getValue(it).isOrder })
        assertTrue("com.icbc" in fresh)
    }

    @Test fun bankSendersMatchAsWholeNumbersAndNeverByTailAlone() {
        val numbers=hashSetOf<String>()
        for(bank in sources.filter { it.group==SourceGroup.BANK }) {
            val ids=listOf(bank.number).filter { it.isNotEmpty() }+bankRoutes[bank.name].orEmpty()
            for(number in ids) {
                assertTrue(number,numbers.add(number))
                assertTrue(bank.matches(number))
                val text="您尾号0000的卡支出人民币18.32元，余额201.38元。"
                for(sender in listOf(number,"+86$number","86-$number",bank.name+"("+number+")")) {
                    val notice=Notice(SMS,sender,text,1_798_000_000_000L)
                    val entry=PaymentParser.parse(notice)!!
                    assertEquals(bank.institution,entry.via)
                    assertEquals(1832L,entry.amount)
                    assertNull(PaymentParser.parse(notice.copy(body=text+"验证码000000")))
                    val other=if(bank.name==CMB)BOCOM else CMB
                    assertNull(PaymentParser.parse(notice.copy(body="【$other】$text")))
                }
                assertNull(Institutions.smsBank("10691234"+number,""))
                assertNull(Institutions.smsBank("1"+number,""))
            }
        }
        for(sender in listOf("1069195561","1069295561","1065502195559","96588","95188","10695588")) {
            assertNull(sender,Institutions.smsBank(sender,""))
        }
        assertEquals("农业银行",Institutions.smsBank("10690955998",""))
        assertEquals("天津银行",Institutions.smsBank("1069100956056",""))
        assertTrue(bankRoutes.keys.all { bySourceName[it]?.isBank==true })
    }

    @Test fun displayedRoutingNumberMustMatchEveryDigitAndAnIndependentBankWhenShortened() {
        for((name,routes) in bankRoutes)for(route in routes) {
            val pretty=route.chunked(3).joinToString("-")
            val local=route.drop(1)
            assertEquals(name,Institutions.smsBank(pretty,""))
            assertEquals(name,Institutions.smsBank("+86 "+pretty,""))
            assertNull(Institutions.smsBank(local,"无署名"))
            assertNull(Institutions.smsBank(local,"【招商银行】账户收入1.01元"))
            assertEquals(name,Institutions.smsBank(local,"【$name】账户收入1.01元"))
            assertEquals(name,Institutions.smsBank(local,"账户收入1.01元【$name】"))
            assertNull(Institutions.smsBank("+86 "+local,"【$name】账户收入1.01元"))
        }
        assertEquals("兴业银行",Institutions.smsBank("(106) 579-5561",""))
        assertNull(Institutions.smsBank("(106) 919-5561","【兴业银行】支出人民币7.10元"))
        val text="【中国农业银行】向您尾号0000账户完成转账交易人民币18.33，余额91.42。"
        val items=NotificationFields(title="(069) 095-5998",message=LatestMessage(text,"10690955998",1000))
        val observed=items.notice(SMS,SMS_ID,1000,1000,"test",990)
        assertEquals("农业银行",PaymentParser.parse(observed!!)!!.via)
        assertNull(items.copy(title="95588").notice(SMS,SMS_ID,1000,1000,"test",990))
    }

    @Test fun smsRoutingIsLimitedToMessagingApps() {
        assertEquals(SMS_ID,sourceId("my.sms","my.sms"))
        assertEquals(SMS_ID,sourceId("com.coloros.mms",null))
        assertEquals(SMS_ID,sourceId("com.samsung.android.messaging",null))
        assertEquals("my.sms",sourceId("my.sms",null))
        assertEquals("com.tencent.mm",sourceId("com.tencent.mm","example.messenger"))
    }
}
