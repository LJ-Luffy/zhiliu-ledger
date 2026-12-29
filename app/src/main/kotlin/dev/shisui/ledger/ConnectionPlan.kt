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
    val checkUnavailable:Boolean=false,
    val backgroundRestricted:Boolean=false
) {
    val active get()=link==Link.ONLINE
    val unverified get()=active && probe==Probe.TIMEOUT
    val busy get()=link==Link.CHECKING || link==Link.CONNECTING || link==Link.RESTORING
    val limited get()=access==Access.GRANTED && (backgroundRestricted || checkUnavailable)
    val needsHelp get()=unverified || (active && limited) ||
        link in listOf(Link.NO_ACCESS,Link.UNSUPPORTED,Link.STALLED,Link.UNKNOWN)
    val ready get()=active && !unverified && !limited
    val summary get()=when(link) {
        Link.IDLE -> "已暂停"
        Link.CHECKING -> "检查中"
        Link.NO_ACCESS -> "待授权"
        Link.UNSUPPORTED -> "系统受限"
        Link.CONNECTING -> "连接中"
        Link.RESTORING -> "重连中"
        Link.ONLINE -> when {
            unverified -> "待检查"
            limited -> "后台受限"
            else -> "运行中"
        }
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

/** Only an observed loss can add a one-off job. A cold job, resuming an
 * activity or retrying must never queue its own successor. When we cannot
 * establish access, leave both jobs alone until we have an answer. */
internal data class CheckUpdate(val periodic:CheckPolicy, val once:CheckPolicy)

internal fun checkUpdate(policy:CheckPolicy, previous:CheckPolicy?, online:Boolean,
                         lost:Boolean, verify:Boolean):CheckUpdate? {
    if(policy==CheckPolicy.UNCHANGED)return null
    if(!lost && !verify && policy==previous)return null
    val once=when {
        policy==CheckPolicy.CANCEL || online -> CheckPolicy.CANCEL
        lost -> CheckPolicy.ENABLE
        else -> CheckPolicy.UNCHANGED
    }
    return CheckUpdate(policy,once)
}

/**
 * A permission, a successful binder request and a listener callback are three different things.
 * Never infer a live service from an accepted request. One delayed second
 * chance per outage, then wait for a system event or explicit user input.
 */
internal class ConnectionPlan(previouslyGranted:Boolean=false) {
    private var hadGrant=previouslyGranted
    private var owner: Any?=null
    private var started: Long?=null
    private var stage=0
    private var lastRefresh: Long?=null
    private var dropped=false
    private var delayedTried=false
    private var unknownSince:Long?=null

    fun connected(token: Any) {
        owner=token
        hadGrant=true
        unknownSince=null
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
                 enabled:Boolean=true, opportunity:Boolean=false):Step {
        if(access!=Access.UNKNOWN)hadGrant=access==Access.GRANTED
        if(access==Access.DENIED) owner=null
        // A transient permissions IPC failure must not end the recovery window.
        // Recheck only access. Do not request binding based on an old grant.
        if(access==Access.UNKNOWN && hadGrant && enabled && !unsupported && owner==null) {
            val since=unknownSince ?: time.also { unknownSince=it }
            val elapsed=time-since
            val next=when {
                elapsed<1_000L -> 1_000L
                elapsed<4_000L -> 4_000L
                elapsed<12_000L -> 12_000L
                else -> null
            }
            return Step(Link.UNKNOWN,waitMs=next?.minus(elapsed))
        }
        unknownSince=null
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
        // elapsedRealtime includes sleep, Handler delays do not. On a wakeup
        // or system check, skip stale waits even if their callbacks never ran.
        val age=started?.let { time-it } ?: 0L
        val resume=opportunity && age>=15_000L
        val later=stage==4 && age>=60_000L
        if(manual || started==null || later || resume) {
            if(later || resume)delayedTried=true
            started=time
            stage=0
        }
        val elapsed=time-started!!
        // Give an initial bind time to finish, but ask immediately when our
        // actual owner disconnects. A stale destroy must not trigger a bind.
        if(stage==0 && elapsed<350L && !manual && !dropped && !resume) return Step(Link.CONNECTING,waitMs=350L-elapsed)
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
