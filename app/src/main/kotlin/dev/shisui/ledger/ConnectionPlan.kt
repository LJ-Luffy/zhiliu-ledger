package dev.shisui.ledger

/** Time here is monotonic (elapsedRealtime), never a payment timestamp. */
internal enum class Access { UNKNOWN, GRANTED, DENIED }
internal enum class Link { CHECKING, IDLE, NO_ACCESS, UNSUPPORTED, CONNECTING, RESTORING, ONLINE, STALLED, UNKNOWN }
internal enum class Recovery { NONE, BIND, REFRESH }
internal enum class Probe { IDLE, WAITING, PASSED, POST_BLOCKED, TIMEOUT, ERROR }

internal data class LinkState(
    val link: Link=Link.CHECKING,
    val access: Access=Access.UNKNOWN,
    val probe: Probe=Probe.IDLE,
    val checkedAt: Long=0L,
    val connectedAt: Long=0L,
    val checkUnavailable:Boolean=false
) {
    val active get()=link==Link.ONLINE
    val unverified get()=active && probe==Probe.TIMEOUT
    val busy get()=link==Link.CHECKING || link==Link.CONNECTING || link==Link.RESTORING
    val needsHelp get()=unverified || link in listOf(Link.NO_ACCESS,Link.UNSUPPORTED,Link.STALLED,Link.UNKNOWN)
    val summary get()=when(link) {
        Link.IDLE -> "已暂停"
        Link.CHECKING -> "检查中"
        Link.NO_ACCESS -> "待授权"
        Link.UNSUPPORTED -> "系统受限"
        Link.CONNECTING -> "连接中"
        Link.RESTORING -> "重连中"
        Link.ONLINE -> if(unverified)"待检查" else "运行中"
        Link.STALLED -> "待修复"
        Link.UNKNOWN -> "待检查"
    }
}

internal data class Step(val link: Link, val action: Recovery=Recovery.NONE, val waitMs: Long?=null)

// An IPC error while querying permission must neither enable new background
// work nor tear down an approved check. A real revocation always wins.
internal enum class CheckPolicy { ENABLE, CANCEL, UNCHANGED }
internal fun checkPolicy(access:Access,enabled:Boolean,supported:Boolean):CheckPolicy=when {
    !enabled || !supported || access==Access.DENIED -> CheckPolicy.CANCEL
    access==Access.GRANTED -> CheckPolicy.ENABLE
    else -> CheckPolicy.UNCHANGED
}

/**
 * A permission, a successful binder request and a listener callback are three different things.
 * Never infer a live service from an accepted request. One delayed second
 * chance per outage, then wait for Android, an unlock, or explicit user input.
 */
internal class ConnectionPlan {
    private var owner: Any?=null
    private var started: Long?=null
    private var stage=0
    private var lastRefresh: Long?=null
    private var dropped=false
    private var delayedTried=false

    fun connected(token: Any) {
        owner=token
        dropped=false
        delayedTried=false
        started=null
        stage=0
    }
    fun disconnected(token: Any):Boolean {
        if(owner!==token)return false
        owner=null
        dropped=true
        return true
    }
    fun owns(token: Any) = owner===token

    fun evaluate(time:Long, access:Access, unsupported:Boolean=false, manual:Boolean=false,
                 enabled:Boolean=true):Step {
        if(access==Access.DENIED) owner=null
        if(owner!=null || unsupported || access!=Access.GRANTED || !enabled) {
            started=null
            stage=0
            dropped=false
            delayedTried=false
            return Step(when {
                owner!=null -> Link.ONLINE
                unsupported -> Link.UNSUPPORTED
                access==Access.DENIED -> Link.NO_ACCESS
                !enabled -> Link.IDLE
                else -> Link.UNKNOWN
            })
        }
        val later=started!=null && stage==4 && time-started!!>=60_000L
        if(manual || started==null || later) {
            if(later)delayedTried=true
            started=time
            stage=0
        }
        val elapsed=time-started!!
        // Give an initial bind time to finish, but ask immediately when our
        // actual owner disconnects. A stale destroy must not trigger a bind.
        if(stage==0 && elapsed<350L && !manual && !dropped) return Step(Link.CONNECTING,waitMs=350L-elapsed)
        if(stage==0) {
            dropped=false
            stage=1
            return Step(Link.CONNECTING, Recovery.BIND, 1_450L)
        }
        if(elapsed<1_450L) return Step(Link.CONNECTING,waitMs=1_450L-elapsed)
        if(stage==1) {
            stage=2
            val announce=lastRefresh?.let { time-it>=15_000L }!=false
            if(announce) lastRefresh=time
            return Step(Link.RESTORING,if(announce)Recovery.REFRESH else Recovery.BIND,2_000L)
        }
        if(elapsed<3_450L) return Step(Link.RESTORING,waitMs=3_450L-elapsed)
        if(stage==2) {
            stage=3
            return Step(Link.RESTORING,Recovery.BIND,11_550L)
        }
        // A package-change broadcast may be batched for ~10 s.
        if(elapsed<15_000L)return Step(Link.RESTORING,waitMs=15_000L-elapsed)
        stage=4
        // The in-process Handler cannot wake a sleeping phone. An elapsed
        // interval also counts sleep if the next event is an unlock.
        return Step(Link.STALLED,waitMs=if(!delayedTried)(60_000L-elapsed).coerceAtLeast(1L) else null)
    }
}
