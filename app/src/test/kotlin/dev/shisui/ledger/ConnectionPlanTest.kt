package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class ConnectionPlanTest {
    private val yes=Access.GRANTED

    @Test fun systemCheckOnlyRunsWithPermissionAndAnActiveSource() {
        for(access in Access.entries)for(enabled in listOf(false,true))for(supported in listOf(false,true)) {
            val policy=checkPolicy(access,enabled,supported)
            if(!enabled || !supported || access==Access.DENIED)assertEquals(CheckPolicy.CANCEL,policy)
            else if(access==yes)assertEquals(CheckPolicy.ENABLE,policy)
            else assertEquals(CheckPolicy.UNCHANGED,policy)
        }
    }

    @Test fun aRealDisconnectionAsksImmediatelyButDestructionCannotDoubleRequest() {
        val p=ConnectionPlan()
        val token=Any()
        p.connected(token)
        assertTrue(p.disconnected(token))
        assertEquals(Recovery.BIND,p.evaluate(42L,yes).action)
        assertFalse(p.disconnected(token))
        assertEquals(Recovery.NONE,p.evaluate(48L,yes).action)
        val newOwner=Any()
        p.connected(newOwner)
        assertFalse(p.disconnected(token))
        repeat(200) { assertEquals(Step(Link.ONLINE),p.evaluate(90_000L*it,yes)) }
        assertTrue(p.owns(newOwner))
    }

    @Test fun aLaterSystemCheckStartsANewBurstAfterEarlierRetriesStopped() {
        val p=ConnectionPlan()
        for(t in listOf(0L,350L,1_450L,3_450L))p.evaluate(t,yes)
        assertEquals(Step(Link.STALLED,waitMs=45_000L),p.evaluate(15_000L,yes))
        assertEquals(Step(Link.STALLED,waitMs=1L),p.evaluate(59_999L,yes))
        val later=900_000L
        assertEquals(Step(Link.CONNECTING,waitMs=350L),p.evaluate(later,yes))
        assertEquals(Recovery.BIND,p.evaluate(later+350L,yes).action)
        assertEquals(Step(Link.IDLE),p.evaluate(later+1_450L,yes,enabled=false))
        assertEquals(Step(Link.IDLE),p.evaluate(2*later,yes,enabled=false))
        assertEquals(Step(Link.CONNECTING,waitMs=350L),p.evaluate(2*later+5,yes))
    }

    @Test fun permissionWithdrawalAndPauseNeverStartAnEagerRetry() {
        val p=ConnectionPlan()
        val owner=Any()
        p.connected(owner)
        assertTrue(p.disconnected(owner))
        assertEquals(Step(Link.NO_ACCESS),p.evaluate(1L,Access.DENIED))
        assertEquals(Step(Link.CONNECTING,waitMs=350L),p.evaluate(2L,yes))
        p.connected(owner)
        assertTrue(p.disconnected(owner))
        assertEquals(Step(Link.IDLE),p.evaluate(3L,yes,enabled=false))
        assertEquals(Step(Link.CONNECTING,waitMs=350L),p.evaluate(4L,yes))
    }

    @Test fun missingProbeIsDifferentFromPostingDeniedOrLostPermission() {
        val live=LinkState(Link.ONLINE,Access.GRANTED)
        val filtered=live.copy(probe=Probe.TIMEOUT)
        assertTrue(filtered.active)
        assertTrue(filtered.needsHelp)
        assertEquals("待检查",filtered.summary)
        assertFalse(live.copy(probe=Probe.POST_BLOCKED).needsHelp)
        assertEquals("运行中",live.copy(probe=Probe.PASSED).summary)
    }

    @Test fun approvalIsNotAConnection() {
        val plan=ConnectionPlan()
        assertEquals(Link.NO_ACCESS,plan.evaluate(0,Access.DENIED).link)
        assertEquals(Step(Link.CONNECTING,waitMs=350L),plan.evaluate(14,yes))
        assertEquals(Step(Link.CONNECTING,waitMs=250L),plan.evaluate(114,yes))
        assertEquals(Recovery.BIND,plan.evaluate(364,yes).action)
        assertEquals(Recovery.REFRESH,plan.evaluate(1814,yes).action)
        assertEquals(Recovery.NONE,plan.evaluate(2000,yes).action)
        assertEquals(Recovery.BIND,plan.evaluate(3814,yes).action)
        assertEquals(Link.RESTORING,plan.evaluate(12000,yes).link)
        assertEquals(Step(Link.STALLED,waitMs=44_650L),plan.evaluate(15364,yes))
        assertEquals(Step(Link.STALLED,waitMs=27_903L),plan.evaluate(32111,yes))
        assertEquals(Recovery.BIND,plan.evaluate(33000,yes,manual=true).action)
        assertEquals(Recovery.REFRESH,plan.evaluate(34800,yes).action)
    }

    @Test fun oldCallbackMustNotClearTheNewConnection() {
        val plan=ConnectionPlan()
        val first=Any()
        val second=Any()
        plan.connected(first)
        plan.connected(second)
        assertFalse(plan.disconnected(first))
        assertTrue(plan.owns(second))
        assertFalse(plan.owns(first))
        assertEquals(Step(Link.ONLINE),plan.evaluate(700L,yes,manual=true))
        assertTrue(plan.disconnected(second))
        assertFalse(plan.disconnected(second))
        assertEquals(Link.CONNECTING,plan.evaluate(900L,yes).link)
    }

    @Test fun revokedPermissionStopsRetryAndInvalidatesCallback() {
        val plan=ConnectionPlan()
        val service=Any()
        plan.connected(service)
        assertEquals(Link.ONLINE,plan.evaluate(1,Access.UNKNOWN).link)
        assertEquals(Step(Link.NO_ACCESS),plan.evaluate(4,Access.DENIED))
        assertFalse(plan.owns(service))
        assertEquals(Link.CONNECTING,plan.evaluate(10000,yes).link)
        assertEquals(Recovery.BIND,plan.evaluate(11000,yes).action)
        assertEquals(Step(Link.NO_ACCESS),plan.evaluate(12000,Access.DENIED))
        assertEquals(Step(Link.NO_ACCESS),plan.evaluate(30000,Access.DENIED,manual=true))
        assertEquals(Step(Link.UNKNOWN),plan.evaluate(41000,Access.UNKNOWN))
        assertEquals(Step(Link.UNSUPPORTED),plan.evaluate(50000,yes,true))
    }

    @Test fun repeatedResumesCannotLoopOrCancelASuccess() {
        val plan=ConnectionPlan()
        val actions=(0L..59000L step 62L).map { plan.evaluate(it,yes) }
        assertEquals(1,actions.count { it.action==Recovery.REFRESH })
        assertEquals(2,actions.count { it.action==Recovery.BIND })
        assertEquals(60_000L-59_000L/62*62,actions.last().waitMs)
        assertEquals(Link.CONNECTING,plan.evaluate(61000L,yes).link)
        plan.connected(Any())
        assertEquals(Step(Link.ONLINE),plan.evaluate(61350L,yes))
        assertEquals(Step(Link.ONLINE),plan.evaluate(80000L,yes))
    }

    @Test fun onlyOneDelayedRetryBurstAndANewLossHasItsOwnBudget() {
        val p=ConnectionPlan()
        repeat(2) { round->
            val token=Any()
            p.connected(token)
            assertTrue(p.disconnected(token))
            var time=round*200_000L
            val actions=mutableListOf<Recovery>()
            var steps=0
            while(true) {
                val next=p.evaluate(time,yes)
                if(next.action!=Recovery.NONE)actions+=next.action
                check(++steps<20)
                val wait=next.waitMs ?: break
                assertTrue(wait>0L)
                time+=wait
            }
            assertEquals(2,actions.count { it==Recovery.REFRESH })
            assertEquals(4,actions.count { it==Recovery.BIND })
            assertTrue(time-round*200_000L in 75_000L..76_000L)
            assertEquals(Step(Link.STALLED),p.evaluate(time+1,yes))
        }
    }
}
