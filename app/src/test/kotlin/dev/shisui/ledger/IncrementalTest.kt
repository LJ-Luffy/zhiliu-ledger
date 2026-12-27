package dev.shisui.ledger

import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class IncrementalTest {
    private fun item(i:Int,at:Long=i.toLong())=Entry(id=UUID(1,i.toLong()).toString(),
        at=at,modified=at,kind=Kind.OUT,amount=i+1L,category="其他")

    @Test fun insertionAndEditingAreEquivalentToTheFullStableSort() {
        val random=Random(205)
        var current=Ledger(List(80){item(it)}.shuffled(random))
        repeat(1000) {
            val edit=item(random.nextInt(420),random.nextLong(0,200)).copy(deleted=if(it%10==0)10L else 0L)
            val expected=(listOf(edit)+current.entries.filterNot { old -> old.id==edit.id }).sortedByDescending { it.at }
            val actual=current.change(edit)
            assertEquals(expected,actual.entries)
            val proof=actual.singleChangeFrom(current)!!
            assertSame(edit,proof.entry)
            assertEquals(current.entries.any { old -> old.id==edit.id },proof.existing)
            current=actual
        }
        current.checkValid()
    }
    @Test fun onlySingleRootChangeOnTheIdenticalBaseCanUseTheFastWrite() {
        val original=Ledger(listOf(item(4),item(2)))
        val edit=original.change(item(3))
        assertNotNull(edit.singleChangeFrom(original))
        assertNull(edit.singleChangeFrom(original.copy()))
        assertNull(edit.copy().singleChangeFrom(original))
        assertNull(edit.copy(profile=Profile(budget=26)).singleChangeFrom(original))
        assertNull(edit.change(item(9)).singleChangeFrom(original))
        assertNull(original.change(item(9),item(10)).singleChangeFrom(original))
        assertNull(original.change(item(3).copy(parent=item(2).id)).singleChangeFrom(original))
        assertThrows(UnsupportedOperationException::class.java) { (edit.entries as MutableList).clear() }
        assertThrows(IllegalArgumentException::class.java) { original.change(item(3).copy(parent=item(5).id)).checkValid() }
    }
    @Test fun validatorOnlyAcceptsCanonicalUuidsAndDigests() {
        val sample=item(22)
        val chars=listOf('A','!','-','５','z',' ','/','+','\u0000')
        for(i in sample.id.indices) for(c in chars) {
            val changed=sample.id.replaceRange(i..i,c.toString())
            val same=runCatching { UUID.fromString(changed).toString()==changed }.getOrDefault(false)
            assertEquals(changed,same,runCatching { sample.copy(id=changed).checkValid() }.isSuccess)
        }
        sample.copy(event="f".repeat(64)).checkValid()
        for(invalid in listOf("a".repeat(63),"0".repeat(65),"G".repeat(64),"３".repeat(64)))
            assertThrows(IllegalArgumentException::class.java) { sample.copy(trade=invalid).checkValid() }
    }
    @Test fun dayGroupingHandlesOutOfOrderDeletionsAndMidnight() {
        val entries=listOf(1,2,6,3,7,99,120).mapIndexed { ix,h->
            item(ix,LocalDate.of(2026,11,1).stamp()+3_600_000L*(h-15))
        }.shuffled(Random(909))
        for(name in listOf("America/New_York","Asia/Shanghai","Asia/Kathmandu","Europe/Paris")) {
            val zone=ZoneId.of(name)
            val expected=entries.groupBy { java.time.Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
            val actual=entries.groupByDay(zone)
            assertEquals(expected,actual)
            assertEquals(expected.keys.toList(),actual.keys.toList())
        }
    }

    @Test fun rangesIncludeBothLocalDatesEvenWhenMidnightShifts() {
        val zone=ZoneId.of("America/New_York")
        val spring=LocalDate.of(2026,3,8)
        val fall=LocalDate.of(2026,11,1)
        for((date,hours) in listOf(spring to 23,fall to 25)) {
            val times=(date..date).timestamps(zone)
            assertEquals(hours*3_600_000L,times.last-times.first+1)
            assertTrue(times.first in times)
            assertFalse(date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() in times)
        }
        val skipped=LocalDate.of(2011,12,30)
        assertTrue((skipped..skipped).timestamps(ZoneId.of("Pacific/Apia")).isEmpty())
    }
}
