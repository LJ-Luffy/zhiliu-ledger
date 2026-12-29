package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class ConnectionRecoveryTest {
    private val yes=Access.GRANTED
    private val enabled=CheckPolicy.ENABLE
    private val cancel=CheckPolicy.CANCEL
    private val keep=CheckPolicy.UNCHANGED

    @Test fun backgroundLimitsAreVisibleButNeverFakedAsAServiceDisconnection() {
        val live=LinkState(Link.ONLINE,Access.GRANTED)
        assertTrue(live.ready)
        for(status in listOf(live.copy(backgroundRestricted=true),live.copy(checkUnavailable=true))) {
            assertTrue(status.limited && status.active && status.needsHelp)
            assertFalse(status.ready)
            assertEquals("后台受限",status.summary)
            assertEquals("待检查",status.copy(probe=Probe.TIMEOUT).summary)
            assertEquals("待授权",status.copy(link=Link.NO_ACCESS,access=Access.DENIED).summary)
            assertFalse(status.copy(link=Link.RESTORING).needsHelp)
        }
    }

    @Test fun onlyAConfirmedLossCanQueueAnIndependentRetry() {
        for(policy in CheckPolicy.entries)for(previous in CheckPolicy.entries+listOf(null))
            for(online in listOf(false,true))for(lost in listOf(false,true))for(verify in listOf(false,true)) {
                val change=checkUpdate(policy,previous,online,lost,verify)
                if(policy==keep || (policy==previous && !lost && !verify)) {
                    assertNull(change)
                } else {
                    assertEquals(policy,change!!.periodic)
                    val oneShot=change.once
                    if(online || policy==cancel)assertEquals(cancel,oneShot)
                    else if(lost)assertEquals(enabled,oneShot)
                    else assertEquals(keep,oneShot)
                }
            }
    }

    @Test fun freshProcessAndSystemChecksDoNotRequeueThemselves() {
        assertEquals(CheckUpdate(enabled,enabled),checkUpdate(enabled,enabled,false,true,false))
        for(previous in listOf(null,enabled)) {
            // This could be the one-off itself after the old process died.
            assertEquals(CheckUpdate(enabled,keep),checkUpdate(enabled,previous,false,false,true))
            assertEquals(CheckUpdate(enabled,cancel),checkUpdate(enabled,previous,true,false,true))
        }
        assertNull(checkUpdate(enabled,enabled,false,false,false))
        assertNull(checkUpdate(keep,enabled,false,true,true))
    }

    @Test fun pauseEmptySourcesAndRevocationCancelBothEvenDuringAnOutage() {
        for(access in Access.entries) {
            val status=checkPolicy(access,enabled=false,supported=true)
            assertEquals(CheckUpdate(cancel,cancel),checkUpdate(status,enabled,false,true,true))
        }
        for(policy in listOf(checkPolicy(Access.DENIED,true,true),checkPolicy(yes,true,false))) {
            assertEquals(CheckUpdate(cancel,cancel),checkUpdate(policy,enabled,false,true,false))
        }
    }

    @Test fun verificationRepairsAnEvictedJobEvenWhenThePreviousRequestSucceeded() {
        assertNull(checkUpdate(enabled,enabled,true,false,false))
        assertEquals(CheckUpdate(enabled,cancel),checkUpdate(enabled,enabled,true,false,true))
        assertEquals(CheckUpdate(cancel,cancel),checkUpdate(cancel,cancel,false,false,true))
    }

    @Test fun afterSleepAWakeSignalDoesNotWaitOutAnOldHandlerDelay() {
        for(steps in 0..3) {
            val plan=ConnectionPlan()
            val service=Any()
            plan.connected(service)
            assertTrue(plan.disconnected(service))
            val times=listOf(0L,1450L,3450L,15_000L)
            for(time in times.take(steps+1))plan.evaluate(time,yes)
            val wake=35_000L
            assertEquals(Recovery.BIND,plan.evaluate(wake,yes,opportunity=true).action)
            // Repeated screen-on, unlock and job callbacks share one burst.
            for(delta in 1L..1_400L step 37)
                assertEquals(Recovery.NONE,plan.evaluate(wake+delta,yes,opportunity=true).action)
            assertEquals(Recovery.REFRESH,plan.evaluate(wake+1450,yes).action)
            assertEquals(Recovery.BIND,plan.evaluate(wake+3450,yes).action)
            assertEquals(Step(Link.STALLED),plan.evaluate(wake+15_000,yes))
        }
    }

    @Test fun aWakeWhileConnectedDoesNotInterruptTheSession() {
        val plan=ConnectionPlan()
        val live=Any()
        plan.connected(live)
        repeat(120) { assertEquals(Step(Link.ONLINE),plan.evaluate(it*90_000L,yes,opportunity=true)) }
        assertTrue(plan.owns(live))
        assertTrue(plan.disconnected(live))
        assertFalse(plan.disconnected(live))
        assertEquals(Recovery.BIND,plan.evaluate(11_000_000,yes,opportunity=true).action)
        assertEquals(Recovery.NONE,plan.evaluate(11_000_001,yes,opportunity=true).action)
    }

    @Test fun aPreviouslyApprovedConnectionRechecksOnlyAccessOnTransientErrors() {
        val plan=ConnectionPlan(previouslyGranted=true)
        val ticks=listOf(0L to 1000L,300L to 700L,1000L to 3000L,4000L to 8000L,11999L to 1L)
        for((t,wait) in ticks)assertEquals(Step(Link.UNKNOWN,waitMs=wait),
            plan.evaluate(t,Access.UNKNOWN,opportunity=true))
        assertEquals(Step(Link.UNKNOWN),plan.evaluate(12_000,Access.UNKNOWN))
        assertEquals(Step(Link.UNKNOWN),plan.evaluate(90_000,Access.UNKNOWN,manual=true))
        assertEquals(Step(Link.CONNECTING,waitMs=350L),plan.evaluate(91_000,yes))
        assertEquals(Recovery.BIND,plan.evaluate(91_350,yes).action)
    }

    @Test fun realLossSurvivesOneUnavailableReadButAnExplicitDenialWins() {
        val plan=ConnectionPlan()
        val service=Any()
        plan.connected(service)
        assertTrue(plan.disconnected(service))
        assertEquals(Step(Link.UNKNOWN,waitMs=1000L),plan.evaluate(9000,Access.UNKNOWN))
        assertEquals(Recovery.BIND,plan.evaluate(10_000,yes).action)
        assertEquals(Step(Link.NO_ACCESS),plan.evaluate(10_005,Access.DENIED,opportunity=true))
        assertEquals(Step(Link.UNKNOWN),plan.evaluate(10_009,Access.UNKNOWN))
        assertEquals(Step(Link.UNKNOWN),ConnectionPlan().evaluate(0,Access.UNKNOWN))
        assertNull(ConnectionPlan(true).evaluate(2,Access.UNKNOWN,enabled=false).waitMs)
    }

    @Test fun freshOwnerIgnoresLateCallbacksJobAndPermissionTimers() {
        val plan=ConnectionPlan(true)
        val first=Any()
        val second=Any()
        plan.connected(first)
        assertTrue(plan.disconnected(first))
        plan.evaluate(1,Access.UNKNOWN)
        plan.connected(second)
        assertFalse(plan.disconnected(first))
        assertEquals(Step(Link.ONLINE),plan.evaluate(1001,yes))
        assertEquals(Step(Link.ONLINE),plan.evaluate(20_000,yes,opportunity=true))
        assertTrue(plan.owns(second))
    }
}
