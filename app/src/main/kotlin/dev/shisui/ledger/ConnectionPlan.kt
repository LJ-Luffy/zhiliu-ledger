package dev.shisui.ledger

/** Time here is monotonic (SystemClock.uptimeMillis), never a payment timestamp. */
internal enum class Access { UNKNOWN, GRANTED, DENIED }
internal enum class Link { CHECKING, NO_ACCESS, UNSUPPORTED, CONNECTING, RESTORING, ONLINE, STALLED, UNKNOWN }
internal enum class Recovery { NONE, BIND, REFRESH }
internal enum class Probe { IDLE, WAITING, PASSED, POST_BLOCKED, TIMEOUT, ERROR }

internal data class LinkState(
    val link: Link=Link.CHECKING,
    val access: Access=Access.UNKNOWN,
    val probe: Probe=Probe.IDLE,
    val checkedAt: Long=0L
) {
    val active get()=link==Link.ONLINE
    val unverified get()=active && probe==Probe.TIMEOUT
    val busy get()=link==Link.CHECKING || link==Link.CONNECTING || link==Link.RESTORING
    val needsHelp get()=unverified || link in listOf(Link.NO_ACCESS,Link.UNSUPPORTED,Link.STALLED,Link.UNKNOWN)
    val summary get()=when(link) {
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

/**
 * A permission, a successful binder request and a listener callback are three different things.
 * Never infer a live service from an accepted request. No retry task is scheduled once terminal.
 */
internal class ConnectionPlan {
    private var owner: Any?=null
    private var started: Long?=null
    private var stage=0
    private var lastRefresh: Long?=null

    fun connected(token: Any) {
        owner=token
        started=null
        stage=0
    }
    fun disconnected(token: Any):Boolean {
        if(owner!==token)return false
        owner=null
        return true
    }
    fun owns(token: Any) = owner===token

    fun evaluate(time:Long, access:Access, unsupported:Boolean=false, manual:Boolean=false):Step {
        if(access==Access.DENIED) owner=null
        if(owner!=null || unsupported || access!=Access.GRANTED) {
            started=null
            stage=0
            return Step(when {
                owner!=null -> Link.ONLINE
                unsupported -> Link.UNSUPPORTED
                access==Access.DENIED -> Link.NO_ACCESS
                else -> Link.UNKNOWN
            })
        }
        if(manual || started==null || (stage==4 && time-started!!>=60_000L)) {
            started=time
            stage=0
        }
        val elapsed=time-started!!
        // Some devices finish binding while the user returns from Settings.
        if(elapsed<350L && !manual) return Step(Link.CONNECTING,waitMs=350L-elapsed)
        if(stage==0) {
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
        return Step(Link.STALLED)
    }
}
