package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class SourceCatalogTest {
    @Test fun catalogueIsDistinctAndSearchable() {
        assertEquals(149,builtInSources.size)
        assertEquals(150,sources.size)
        assertEquals(sources.size,bySourceId.size)
        assertEquals(sources.size,bySourceName.size)
        assertEquals(53,sources.count { it.group==SourceGroup.BANK })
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
        assertEquals(151,sourceRows(custom).size)
        assertTrue(startingSources(true,old.mapTo(hashSetOf()){bySourceId.getValue(it).name},emptyMap()).isEmpty())
        val fresh=startingSources(false,emptySet(),emptyMap())
        assertEquals(81,fresh.size)
        assertTrue(fresh.containsAll(old))
        assertTrue(fresh.containsAll(listOf("com.finshell.wallet","com.huawei.wallet","com.hihonor.wallet",
            "com.vivo.wallet","com.samsung.android.spay","com.mipay.wallet")))
        assertFalse("com.tencent.mobileqq" in fresh)
        assertTrue(fresh.none { bySourceId.getValue(it).isOrder })
        assertTrue("com.icbc" in fresh)
    }

    @Test fun smsRoutingIsLimitedToMessagingApps() {
        assertEquals(SMS_ID,sourceId("my.sms","my.sms"))
        assertEquals(SMS_ID,sourceId("com.coloros.mms",null))
        assertEquals(SMS_ID,sourceId("com.samsung.android.messaging",null))
        assertEquals("my.sms",sourceId("my.sms",null))
        assertEquals("com.tencent.mm",sourceId("com.tencent.mm","example.messenger"))
    }
}
