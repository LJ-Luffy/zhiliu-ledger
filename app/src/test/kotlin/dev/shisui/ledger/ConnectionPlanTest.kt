package dev.shisui.ledger

import org.junit.Assert.*
import org.junit.Test

class ConnectionPlanTest {
    private val yes=Access.GRANTED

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
        assertEquals(Step(Link.STALLED),plan.evaluate(15364,yes))
        assertEquals(Step(Link.STALLED),plan.evaluate(32111,yes))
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
        assertNull(actions.last().waitMs)
        assertEquals(Link.CONNECTING,plan.evaluate(61000L,yes).link)
        plan.connected(Any())
        assertEquals(Step(Link.ONLINE),plan.evaluate(61350L,yes))
        assertEquals(Step(Link.ONLINE),plan.evaluate(80000L,yes))
    }
}
